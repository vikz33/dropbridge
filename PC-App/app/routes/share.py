"""4.3 Bagikan ke sekitar: jalur pemilik (laptop ini), penerima (laptop ini mengambil dari perangkat lain),
perangkat lain beraplikasi (/dbp/1/share) dan browser tamu (/bagi, /api/bagi)."""
import threading
import time
from urllib.parse import unquote

from fastapi import APIRouter, Depends, HTTPException, Request
from fastapi.responses import FileResponse, JSONResponse
from pydantic import BaseModel

from .. import auth, events, inbox, share
from ..config import settings
from ..i18n import tr
from ..peer import client, core
from ..services.storage import StorageError, storage
from .folders import content_disposition
from .system import _pc_only

router = APIRouter()


def _ip(request: Request) -> str:
    return request.client.host if request.client else "?"


def _api_err(e: share.Denied):
    raise HTTPException(status_code=e.status, detail=e.message)


# ---------- Pemilik: laptop ini membagikan ----------
@router.get("/api/share", dependencies=[Depends(_pc_only)])
def owner_status():
    return share.owner_view()


class TokensIn(BaseModel):
    tokens: list[str]


@router.post("/api/share/local", dependencies=[Depends(_pc_only)])
def add_local(body: TokensIn):
    """File dari pemilih jendela DropBridge: dibagikan langsung dari tempatnya (tidak disalin)."""
    from .. import localpick
    added = 0
    for tok in body.tokens[: share.MAX_ITEMS]:
        p = localpick.take(tok)
        if not p:
            continue
        try:
            share.add_path(p)
            added += 1
        except share.Denied as e:
            _api_err(e)
        except OSError:
            continue
    return {"added": added, **share.owner_view()}


@router.post("/api/share/upload", dependencies=[Depends(_pc_only)])
async def add_upload(request: Request):
    """Cadangan bila pemilih jendela tidak ada (mis. dibuka di browser): file disalin ke data/share."""
    name = unquote(request.headers.get("x-name", "")) or "file"
    try:
        dest, clean = share.staging_path(name)
    except share.Denied as e:
        _api_err(e)
    try:
        with open(dest, "wb") as f:
            async for chunk in request.stream():
                f.write(chunk)
    except Exception:
        dest.unlink(missing_ok=True)
        raise HTTPException(status_code=400, detail="Gagal membaca file.")
    try:
        share.add_staged(dest, clean)
    except share.Denied as e:
        dest.unlink(missing_ok=True)
        _api_err(e)
    return share.owner_view()


class TextIn(BaseModel):
    text: str


@router.post("/api/share/text", dependencies=[Depends(_pc_only)])
def add_text(body: TextIn):
    try:
        share.add_text(body.text)
    except share.Denied as e:
        _api_err(e)
    return share.owner_view()


@router.delete("/api/share/items/{iid}", dependencies=[Depends(_pc_only)])
def remove_item(iid: str):
    share.remove(iid)
    return share.owner_view()


class StartIn(BaseModel):
    mode: str = "trusted"
    minutes: int = 10


@router.post("/api/share/start", dependencies=[Depends(_pc_only)])
def start(body: StartIn):
    try:
        return share.start(body.mode, body.minutes)
    except share.Denied as e:
        _api_err(e)


class ExtendIn(BaseModel):
    minutes: int = 10


@router.post("/api/share/extend", dependencies=[Depends(_pc_only)])
def extend(body: ExtendIn):
    try:
        return share.extend(body.minutes)
    except share.Denied as e:
        _api_err(e)


@router.post("/api/share/stop", dependencies=[Depends(_pc_only)])
def stop():
    share.stop()
    return share.owner_view()


# ---------- Penerima: yang dibagikan perangkat lain di sekitar ----------
def _left_now(n: dict) -> int | None:
    left = n["share"]["left"]
    return None if left is None else max(0, int(left - (time.time() - n["ts"])))


@router.get("/api/share/nearby", dependencies=[Depends(_pc_only)])
def nearby():
    out = []
    for n in core.nearby():
        sh = n.get("share")
        if not sh:
            continue
        left = _left_now(n)
        if left == 0:
            continue
        trusted = core.trusted(n["id"]) is not None
        if sh["mode"] == "trusted" and not trusted:
            continue  # bukan untuk laptop ini
        got = min(len(_have.get(sh.get("sid") or "", ())), int(sh["n"]))
        out.append({"id": n["id"], "name": n["name"], "kind": n["kind"], "os": n["os"], "mode": sh["mode"], "sid": sh.get("sid") or "", "got": got,
                    "files": sh["n"], "texts": sh["tx"], "total": sh["total"], "left": left, "trusted": trusted,
                    "need_code": sh["mode"] == "code" and not trusted})
    out.sort(key=lambda x: x["name"].lower())
    return {"shares": out, "jobs": _jobs_view()}


def _peer(pid: str) -> tuple[str, dict | None, dict]:
    n = core.nearby_one(pid)
    t = core.trusted(pid)
    addr = client.locate(pid) if t else (n or {}).get("addr")
    if not addr:
        raise HTTPException(status_code=404, detail="Perangkat itu sudah tidak terlihat di Wi-Fi ini.")
    return addr, t, n or {"name": (t or {}).get("name", ""), "kind": (t or {}).get("kind", "laptop")}


def _remote_err(st: int, d: dict):
    msg = d.get("message") or d.get("detail") or "Perangkat itu menolak."
    raise HTTPException(status_code=st if 400 <= st < 500 else 502, detail=msg)


@router.get("/api/share/peer/{pid}", dependencies=[Depends(_pc_only)])
def peer_list(pid: str, code: str = ""):
    addr, t, _n = _peer(pid)
    try:
        st, d = client.call(addr, "GET", "/dbp/1/share?code=" + client.q(code), peer=t, timeout=6)
    except client.Unreachable:
        raise HTTPException(status_code=502, detail="Perangkat itu tidak bisa dihubungi.")
    if st != 200:
        _remote_err(st, d)
    d["have"] = sorted(_have.get(str(d.get("sid") or ""), ()))  # 4.3.4: ✓ sudah diunduh laptop ini
    return d


class FetchIn(BaseModel):
    ids: list[str]
    code: str = ""


_jobs: dict[str, dict] = {}
_jobs_lock = threading.Lock()
# 4.3.4: item yang sudah diunduh laptop ini per pembagian (sid → id item); pembagian hanya beberapa menit, cukup di memori
_have: dict[str, set] = {}


def _jobs_view() -> list[dict]:
    with _jobs_lock:
        now = time.time()
        for k in [k for k, j in _jobs.items() if j["state"] != "run" and now - j["ts"] > 600]:
            _jobs.pop(k, None)
        return [{k: v for k, v in j.items() if k != "ids"} for j in _jobs.values()]


@router.post("/api/share/peer/{pid}/fetch", dependencies=[Depends(_pc_only)])
def peer_fetch(pid: str, body: FetchIn):
    """Ambil item yang dipilih ke folder Dibagikan › nama perangkat (di latar; lihat /api/share/nearby → jobs)."""
    addr, t, n = _peer(pid)
    with _jobs_lock:
        if pid in _jobs and _jobs[pid]["state"] == "run":
            raise HTTPException(status_code=409, detail="Masih mengunduh dari perangkat ini.")
    try:
        st, d = client.call(addr, "GET", "/dbp/1/share?code=" + client.q(body.code), peer=t, timeout=6)
    except client.Unreachable:
        raise HTTPException(status_code=502, detail="Perangkat itu tidak bisa dihubungi.")
    if st != 200:
        _remote_err(st, d)
    want = set(body.ids)
    items = [i for i in d.get("items", []) if i.get("kind") == "file" and (not want or i.get("id") in want)]
    if not want:  # 4.3.4: "Unduh semua" = yang belum diunduh laptop ini (semua lagi bila sudah semua)
        have = _have.get(str(d.get("sid") or ""), set())
        items = [i for i in items if str(i.get("id")) not in have] or items
    if not items:
        raise HTTPException(status_code=400, detail="Tidak ada file untuk diunduh.")
    total = sum(int(i.get("size") or 0) for i in items)
    if not storage.has_space(total):
        raise HTTPException(status_code=507, detail="Disk komputer penuh. Kosongkan sebagian ruang di komputer, lalu kirim lagi.")
    who = core.clean_name(str(d.get("name") or n.get("name") or "")) or tr("Perangkat")
    try:
        folder, _ = storage.ensure_folder(f"{tr('Dibagikan')}/{who}")
    except StorageError as e:
        raise HTTPException(status_code=400, detail=e.message)
    job = {"id": pid, "sid": str(d.get("sid") or ""), "name": who, "folder": folder, "count": len(items), "done": 0, "total": total, "bytes": 0,
           "state": "run", "error": "", "ts": time.time()}
    with _jobs_lock:
        _jobs[pid] = job
    threading.Thread(target=_fetch_run, args=(job, addr, t, items, body.code, n.get("kind", "laptop")), daemon=True).start()
    return job


def _fetch_run(job: dict, addr: str, t: dict | None, items: list[dict], code: str, kind: str) -> None:
    who = {"name": job["name"], "dev": "pc" if kind == "laptop" else "hp", "via": "bagi"}
    for it in items:
        tmp = None
        try:
            conn, r = client.open_stream(addr, f"/dbp/1/share/{client.q(str(it['id']))}?code={client.q(code)}", t, timeout=30)
            try:
                if r.status != 200:
                    raise RuntimeError("Perangkat itu menolak.")
                tmp = storage.new_tmp(job["folder"])
                got = 0
                with open(tmp, "wb") as f:
                    while chunk := r.read(1 << 20):
                        f.write(chunk)
                        got += len(chunk)
                        job["bytes"] += len(chunk)
            finally:
                conn.close()
            if got != int(it.get("size") or 0):
                raise RuntimeError("Unduhan terputus.")
            final, dup = storage.commit(tmp, job["folder"], str(it.get("name") or "file"))
            tmp = None
            job["done"] += 1
            with _jobs_lock:
                _have.setdefault(job["sid"], set()).add(str(it["id"]))
                for k in list(_have)[:-30]:
                    _have.pop(k, None)
            if not dup:
                events.emit("file", job["folder"], final)
                inbox.add(job["folder"], final, who)
        except Exception as e:  # noqa: BLE001 - satu file gagal tidak menghentikan yang lain
            if tmp is not None:
                storage.discard(tmp)
            job["error"] = str(e) if isinstance(e, RuntimeError) else "Perangkat itu tidak bisa dihubungi."
    job["state"] = "done" if job["done"] == job["count"] else "error"
    job["ts"] = time.time()


# ---------- Perangkat lain beraplikasi (dbp/1) ----------
def _dbp(e: share.Denied):
    from .dbp import DbpError
    raise DbpError(e.status, e.code, e.message)


def _who_dbp(request: Request) -> tuple[bool, str, str, str]:
    t = core.caller(request)
    if t:
        return True, t["id"], t["name"], t.get("kind", "laptop")
    ip = _ip(request)
    for n in core.nearby():
        if n["addr"].rsplit(":", 1)[0] == ip:
            return False, ip, n["name"], n["kind"]
    return False, ip, ip, "laptop"


@router.get("/dbp/1/share")
def dbp_list(request: Request, code: str = ""):
    trusted, key, name, kind = _who_dbp(request)
    try:
        s = share.check(_ip(request), trusted, code)
    except share.Denied as e:
        _dbp(e)
    share.note(key, name, kind)
    return share.public(s)


def _thumb(it: dict):
    """4.3.2: gambar kecil foto yang dibagikan (layar isi di HP penerima). None = bukan foto / gagal."""
    from pathlib import Path
    from ..services import thumbs
    from ..services.storage import guess_mime
    if not thumbs.thumbable(guess_mime(it["name"])):
        return None
    t = thumbs.make_thumb(Path(it["path"]), "share/" + it["id"])
    return FileResponse(t, media_type="image/jpeg", headers={"Cache-Control": "private, max-age=3600"}) if t else None


@router.get("/dbp/1/share/{iid}")
def dbp_item(iid: str, request: Request, code: str = "", thumb: int = 0):
    trusted, key, name, kind = _who_dbp(request)
    try:
        s = share.check(_ip(request), trusted, code)
        it = share.item(s, iid)
    except share.Denied as e:
        _dbp(e)
    if thumb:
        t = _thumb(it)
        if t is None:
            _dbp(share.Denied(404, "not_found", "Tidak ada gambar kecil."))
        return t  # gambar kecil tidak dihitung "diambil"
    share.note(key, name, kind, iid, it["size"])
    return FileResponse(it["path"], filename=None, headers={"Content-Disposition": content_disposition(it["name"])})


# ---------- Browser tamu: /bagi ----------
def _who_guest(request: Request) -> tuple[bool, str, str]:
    if auth.is_this_pc(request):
        return True, "pc", tr("Komputer ini")
    try:
        auth.require_auth(request)
        s = auth.sender(request)
        return True, "b:" + (auth.device_key(request) or _ip(request)), s.get("name") or tr("Browser")
    except HTTPException:
        return False, "b:" + _ip(request), tr("Browser") + " · " + _ip(request)


@router.get("/bagi")
def guest_page():
    return FileResponse(settings.web_dir / "bagi.html", media_type="text/html", headers={"Cache-Control": "no-cache"})


@router.get("/api/bagi")
def guest_list(request: Request, code: str = ""):
    trusted, key, name = _who_guest(request)
    try:
        s = share.check(_ip(request), trusted, code)
    except share.Denied as e:
        return JSONResponse({"detail": e.message, "error": e.code}, status_code=e.status)
    share.note(key, name, "browser")
    return share.public(s)


@router.get("/api/bagi/{iid}")
def guest_item(iid: str, request: Request, code: str = ""):
    trusted, key, name = _who_guest(request)
    try:
        s = share.check(_ip(request), trusted, code)
        it = share.item(s, iid)
    except share.Denied as e:
        return JSONResponse({"detail": e.message, "error": e.code}, status_code=e.status)
    share.note(key, name, "browser", iid, it["size"])
    return FileResponse(it["path"], headers={"Content-Disposition": content_disposition(it["name"])})
