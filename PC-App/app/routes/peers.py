"""API untuk tampilan web di laptop ini (hanya dari laptop ini): daftar perangkat, sambung, jawab
Terima/Tolak, kirim lewat antrean, dan jelajah perangkat Tepercaya. Bicara ke perangkat lain lewat dbp/1.
"""
import secrets
import threading
import time
from typing import Optional

from fastapi import APIRouter, Depends, HTTPException, Request
from fastapi.responses import StreamingResponse
from pydantic import BaseModel
from starlette.concurrency import run_in_threadpool
from starlette.requests import ClientDisconnect

from .. import discovery
from ..config import save_setting, settings
from ..peer import client, core, sendq
from . import dbp
from .folders import content_disposition
from .system import _pc_only

router = APIRouter(prefix="/api/peers", dependencies=[Depends(_pc_only)])

_out: dict[str, dict] = {}  # sambung yang dimulai dari sini: pair -> {id, name, kind, os, addr, code, created}
_out_lock = threading.Lock()


def _ago_ok(ts: float, secs: float = 75) -> bool:
    return bool(ts) and time.time() - ts <= secs


@router.get("")
def overview(fresh: int = 0):
    if fresh:
        discovery.scan(0.8)
    near = {n["id"]: n for n in core.nearby()}
    trusted = []
    for t in sorted(core.all_trusted(), key=lambda x: -(x.get("last_seen") or 0)):
        n = near.pop(t["id"], None)
        trusted.append({"id": t["id"], "name": (n or {}).get("name") or t["name"], "kind": t["kind"], "os": t.get("os", ""),
                        "grants": t["grants"], "here": bool(n), "last_seen": t.get("last_seen", 0),
                        "queue": sendq.pending_count(t["id"]), "app": (n or {}).get("app", ""), "until": (n or {}).get("until", 0),
                        "reach": bool(n) or bool(t.get("addrs"))})  # HP 4.1 (tanpa server) tidak bisa dikirimi langsung
    nearby = [{"id": n["id"], "name": n["name"], "kind": n["kind"], "os": n["os"], "app": n["app"], "addr": n["addr"], "until": n.get("until", 0)}
              for n in near.values()]
    return {"me": {"id": settings.device_id, "name": core.my_name(), "accept_unknown": settings.accept_unknown},
            "trusted": trusted, "nearby": nearby, "prompts": dbp.prompts()}


class MeIn(BaseModel):
    name: Optional[str] = None
    accept_unknown: Optional[bool] = None


@router.patch("/me")
def set_me(body: MeIn):
    if body.name is not None:
        settings.device_name = core.clean_name(body.name)
        save_setting("device_name", settings.device_name)
    if body.accept_unknown is not None:
        settings.accept_unknown = body.accept_unknown
        save_setting("accept_unknown", body.accept_unknown)
    return {"name": core.my_name(), "accept_unknown": settings.accept_unknown}


@router.get("/prompts")
def get_prompts():
    return {"prompts": dbp.prompts()}


class AnswerIn(BaseModel):
    accept: bool
    grants: Optional[dict] = None


@router.post("/prompts/{pid}")
def answer(pid: str, body: AnswerIn):
    if pid.startswith("p"):
        return dbp.answer_pair(pid, body.accept, body.grants)
    return dbp.answer_offer(pid, body.accept)


# ---------- Sambung (dari laptop ini ke perangkat lain) ----------
class PairIn(BaseModel):
    id: str = ""
    addr: str = ""  # alamat manual "192.168.1.5:8000" bila perangkat tidak terlihat


def _addr_of(pid: str, addr: str) -> str:
    if addr:
        return addr.replace("http://", "").strip().rstrip("/")
    n = core.nearby_one(pid)
    if n:
        return n["addr"]
    raise HTTPException(status_code=404, detail="Perangkat tidak terlihat di Wi-Fi ini. Isi alamatnya.")


@router.post("/pair")
def pair(body: PairIn):
    addr = _addr_of(body.id, body.addr)
    d = client.info(addr)
    if not d:
        raise HTTPException(status_code=502, detail="Perangkat itu tidak terjangkau atau bukan DropBridge 4.")
    if d["id"] == settings.device_id:
        raise HTTPException(status_code=400, detail="Itu komputer ini sendiri.")
    me = core.me()
    nonce = secrets.token_hex(16)
    try:
        st, r = client.call(addr, "POST", "/dbp/1/pair/start", body={"from": {k: me[k] for k in ("id", "name", "kind", "os", "port")}, "nonce": nonce})
    except client.Unreachable:
        raise HTTPException(status_code=502, detail="Perangkat itu tidak terjangkau.")
    if st != 200:
        raise HTTPException(status_code=st, detail=r.get("message") or "Permintaan sambung ditolak.")
    code = dbp.pair_code(settings.device_id, d["id"], nonce, r["nonce"])
    with _out_lock:
        _out[r["pair"]] = {"id": d["id"], "name": d.get("name") or addr, "kind": d.get("kind", "laptop"),
                           "os": d.get("os", ""), "addr": addr, "code": code, "created": time.time()}
    return {"pair": r["pair"], "code": code, "name": d.get("name") or addr}


class ConfirmIn(BaseModel):
    pair: str
    grants: Optional[dict] = None  # hak perangkat itu di laptop ini


@router.post("/pair/confirm")
def pair_confirm(body: ConfirmIn):
    """Kode cocok: tunggu jawaban di perangkat itu (sekali panggil maks ±25 dtk; tampilan mengulang)."""
    with _out_lock:
        o = _out.get(body.pair)
    if not o:
        raise HTTPException(status_code=404, detail="Permintaan sambung sudah habis waktunya.")
    try:
        st, r = client.call(o["addr"], "POST", "/dbp/1/pair/confirm", body={"pair": body.pair}, timeout=35)
    except client.Unreachable:
        return {"status": "pending"}
    if st == 200 and r.get("status") == "accepted":
        core.put_trusted(o["id"], o["name"], o["kind"], o["os"], r["secret"], body.grants or core.DEFAULT_GRANTS, o["addr"])
        with _out_lock:
            _out.pop(body.pair, None)
        return {"status": "accepted", "id": o["id"], "name": o["name"]}
    if st == 200:
        return {"status": "pending"}
    with _out_lock:
        _out.pop(body.pair, None)
    return {"status": r.get("error") or "rejected", "message": r.get("message", "")}


class GrantsIn(BaseModel):
    grants: dict


@router.patch("/{pid}")
def set_grants(pid: str, body: GrantsIn):
    t = core.set_grants(pid, body.grants)
    if not t:
        raise HTTPException(status_code=404, detail="Perangkat tidak tersambung.")
    return {"grants": t["grants"]}


@router.delete("/{pid}")
def forget(pid: str):
    t = core.trusted(pid)
    if not t:
        raise HTTPException(status_code=404, detail="Perangkat tidak tersambung.")
    addr = client.locate(pid)
    if addr:
        try:
            client.call(addr, "DELETE", "/dbp/1/pair", peer=t, timeout=4)
        except client.Unreachable:
            pass
    core.remove_trusted(pid)
    sendq.drop_peer(pid)
    return {"ok": True, "told": bool(addr)}


# ---------- Kirim ----------
@router.post("/send")
async def send(request: Request, id: str, name: str, folder: str = "", last_modified: Optional[int] = None):
    """Browser mengunggah file ke laptop ini; laptop ini mengirimkannya ke perangkat `id` lewat antrean.

    Menunggu sampai ±20 dtk supaya kiriman kecil langsung terlihat selesai; selebihnya lanjut di latar belakang.
    """
    t = core.trusted(id)
    n = core.nearby_one(id)
    if not t and not n:
        raise HTTPException(status_code=404, detail="Perangkat tujuan tidak terlihat. Muat ulang daftar perangkat.")
    qid, path = sendq.new_file()
    size = 0
    try:
        with open(path, "wb") as out:
            async for chunk in request.stream():
                size += len(chunk)
                if size > settings.max_upload_bytes:
                    raise HTTPException(status_code=413, detail=f"File melebihi {settings.max_upload_mb} MB.")
                out.write(chunk)
    except (ClientDisconnect, HTTPException):
        path.unlink(missing_ok=True)
        raise
    peer = {"id": id, "name": (t or n)["name"], "trusted": bool(t), "addr": (n or {}).get("addr", "")}
    sendq.add(qid, peer, folder, core.clean_name(name).replace("/", "_") or "file", size,
              last_modified / 1000 if last_modified else None)
    it = await run_in_threadpool(sendq.wait_done, qid, 20)
    st = (it or {}).get("status", "waiting")
    res = {"folder": folder, "queued": st not in ("done", "failed"), "status": st, "note": (it or {}).get("note", ""),
           "saved": [{"name": it.get("saved") or name, "size": size, "duplicate": it.get("note") == "Sudah ada di tujuan"}] if st == "done" else [],
           "errors": [it.get("note") or "Gagal"] if st == "failed" else []}
    return res


@router.get("/queue")
def queue(id: str = ""):
    return {"items": sendq.items(id)}


@router.delete("/queue/{qid}")
def cancel(qid: str):
    return {"ok": sendq.cancel(qid)}


# ---------- Jelajah perangkat Tepercaya ----------
def _peer_addr(pid: str) -> tuple[dict, str]:
    t = core.trusted(pid)
    if not t:
        raise HTTPException(status_code=404, detail="Perangkat tidak tersambung.")
    addr = client.locate(pid)
    if not addr:
        raise HTTPException(status_code=502, detail=f"{t['name']} tidak terjangkau sekarang.")
    return t, addr


def _relay(pid: str, method: str, path: str, body=None):
    t, addr = _peer_addr(pid)
    try:
        st, d = client.call(addr, method, path, peer=t, body=body)
    except client.Unreachable:
        raise HTTPException(status_code=502, detail=f"{t['name']} tidak terjangkau sekarang.")
    if st >= 400:
        raise HTTPException(status_code=st, detail=d.get("message") or "Ditolak perangkat itu.")
    return d


@router.get("/folders")
def folders(id: str):
    return _relay(id, "GET", "/dbp/1/folders")


@router.get("/files")
def files(id: str, folder: str = ""):
    return _relay(id, "GET", f"/dbp/1/files?folder={client.q(folder)}")


class MkdirIn(BaseModel):
    id: str
    path: str


@router.post("/mkdir")
def mkdir(body: MkdirIn):
    return _relay(body.id, "POST", "/dbp/1/folders", {"path": body.path})


@router.get("/zip")
def zip_folder(id: str, folder: str):
    """4.3.9: Unduh semua (ZIP) satu folder di perangkat Tepercaya (lembar Lihat isi)."""
    return download(id, (folder.rsplit("/", 1)[-1] or "folder") + ".zip", folder, 0, zip_=True)


@router.get("/download")
def download(id: str, name: str, folder: str = "", thumb: int = 0, zip_: bool = False):
    t, addr = _peer_addr(id)
    if zip_:
        path = f"/dbp/1/zip?folder={client.q(folder)}"
    else:
        path = ("/dbp/1/thumb" if thumb else "/dbp/1/download") + f"?folder={client.q(folder)}&name={client.q(name)}"
    try:
        conn, r = client.open_stream(addr, path, t)
    except client.Unreachable:
        raise HTTPException(status_code=502, detail=f"{t['name']} tidak terjangkau sekarang.")
    if r.status != 200:
        conn.close()
        raise HTTPException(status_code=r.status, detail="Tidak bisa diambil dari perangkat itu.")

    def gen():
        try:
            while chunk := r.read(256 * 1024):
                yield chunk
        finally:
            conn.close()

    headers = {} if thumb else {"Content-Disposition": content_disposition(name)}
    if r.getheader("Content-Length"):
        headers["Content-Length"] = r.getheader("Content-Length")
    return StreamingResponse(gen(), media_type=r.getheader("Content-Type") or "application/octet-stream", headers=headers)
