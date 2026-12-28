"""Jalur antarperangkat dbp/1 (design/protocol.md bagian 5): info, sambung, tawaran, kirim, jelajah.

Yang memanggil jalur ini adalah perangkat DropBridge LAIN. Pengguna laptop ini menjawab tawaran/permintaan
sambung lewat /api/peers/prompts (routes/peers.py).
"""
import os
import re
import secrets
import threading
import time
from typing import Optional

from fastapi import APIRouter, HTTPException, Request
from fastapi.responses import FileResponse, JSONResponse, StreamingResponse
from pydantic import BaseModel, ConfigDict, Field
from starlette.requests import ClientDisconnect

from .. import events, inbox
from ..config import settings
from ..peer import core
from ..services import thumbs
from ..services.storage import StorageError, guess_mime, storage
from .clipboard import store as clips
from .folders import content_disposition

router = APIRouter(prefix="/dbp/1")

PAIR_SECONDS = 120
OFFER_SECONDS = 120
MAX_PENDING_PER_SENDER = 3
INBOX_FOLDER = "Masuk"  # folder untuk kiriman dari perangkat belum dikenal / tanpa hak pilih folder

_lock = threading.Condition()
_pairs: dict[str, dict] = {}   # pair -> {from, nonce_a, nonce_b, code, state, created, addr, secret, grants}
_offers: dict[str, dict] = {}  # offer -> {...}
_fails: dict[str, tuple[int, float]] = {}


class DbpError(Exception):
    """Galat dbp/1: dijawab sebagai {"error": kode, "message": kalimat} (lihat main.py)."""

    def __init__(self, status: int, code: str, message: str) -> None:
        self.status, self.code, self.message = status, code, message


def err(status: int, code: str, message: str):
    raise DbpError(status, code, message)


def _ip(request: Request) -> str:
    return request.client.host if request.client else "?"


def _tidy() -> None:
    now = time.time()
    for k in [k for k, p in _pairs.items() if now - p["created"] > PAIR_SECONDS * 2]:
        _pairs.pop(k, None)
    for k in [k for k, o in _offers.items() if now - o["created"] > 86400 or (o["status"] == "pending" and now - o["created"] > OFFER_SECONDS)]:
        o = _offers[k]
        if o["status"] == "pending":
            o["status"] = "expired"
            _lock.notify_all()
        if now - o["created"] > 86400:
            _offers.pop(k, None)


def pair_code(id_a: str, id_b: str, nonce_a: str, nonce_b: str) -> str:
    a, b = sorted([id_a, id_b])
    return f"{int(core.sha(a + b + nonce_a + nonce_b)[:8], 16) % 10000:04d}"


# ---------- Info ----------
@router.get("/info")
def info(request: Request, nonce: str = ""):
    out = {**core.me(), "accept_unknown": settings.accept_unknown}
    # 4.2.10: perangkat Tepercaya yang bertanya minta bukti bahwa ini benar laptop ini (tanpa rahasia dikirim)
    t = core.trusted(request.headers.get("x-dbp-from", ""))
    if t and t.get("secret") and re.fullmatch(r"[0-9a-f]{16,64}", nonce):
        out["proof"] = core.proof(t["secret"], nonce, out["id"], t["id"])
    return out


# ---------- Sambung ----------
class Who(BaseModel):
    id: str
    name: str = ""
    kind: str = "laptop"
    os: str = ""
    port: int = 0


class PairStartIn(BaseModel):
    model_config = ConfigDict(populate_by_name=True)
    sender: Who = Field(alias="from")
    nonce: str


@router.post("/pair/start")
def pair_start(body: PairStartIn, request: Request):
    ip, now = _ip(request), time.time()
    if _fails.get(ip, (0, 0.0))[1] > now:
        err(429, "too_many", "Terlalu banyak percobaan sambung. Coba lagi nanti.")
    if not re.fullmatch(r"[0-9a-f]{16,64}", body.nonce) or not body.sender.id or body.sender.id == settings.device_id:
        err(400, "bad_request", "Permintaan sambung tidak sah.")
    with _lock:
        _tidy()
        if sum(1 for p in _pairs.values() if p["state"] == "asking") >= 3:
            err(429, "too_many", "Terlalu banyak permintaan sambung yang menunggu.")
        pid = "p" + secrets.token_hex(8)
        nonce_b = secrets.token_hex(16)
        port = body.sender.port or 8000
        _pairs[pid] = {"pair": pid, "from": {"id": body.sender.id, "name": core.clean_name(body.sender.name) or ip,
                                            "kind": body.sender.kind, "os": body.sender.os[:20]},
                       "code": pair_code(body.sender.id, settings.device_id, body.nonce, nonce_b),
                       "state": "asking", "created": now, "addr": f"{ip}:{port}"}
        _lock.notify_all()
    events.emit("prompt")
    return {"pair": pid, "nonce": nonce_b, "id": settings.device_id, "name": core.my_name()}


class PairConfirmIn(BaseModel):
    pair: str


@router.post("/pair/confirm")
def pair_confirm(body: PairConfirmIn, request: Request):
    """Pengirim sudah mencocokkan kode. Tunggu (maks 25 dtk) sampai pengguna di sini menekan Sambung/Tolak."""
    end = time.time() + 25
    with _lock:
        while True:
            p = _pairs.get(body.pair)
            if not p:
                err(410, "expired", "Permintaan sambung sudah habis waktunya.")
            if p["state"] != "asking" or time.time() >= end:
                break
            if time.time() - p["created"] > PAIR_SECONDS:
                p["state"] = "expired"
                break
            _lock.wait(timeout=1.0)
    if p["state"] == "accepted":
        return {"ok": True, "status": "accepted", "secret": p["secret"], "grants": p["grants"]}
    if p["state"] == "asking":
        return {"ok": False, "status": "pending"}
    if p["state"] == "rejected":
        n = _fails.get(_ip(request), (0, 0.0))[0] + 1
        _fails[_ip(request)] = (0, time.time() + 600) if n >= 5 else (n, 0.0)
        err(403, "rejected", "Permintaan sambung ditolak.")
    err(410, "expired", "Permintaan sambung sudah habis waktunya.")


ROLE_GRANTS = {  # hak sesi PIN lama (3.x) -> hak Tepercaya; yang boleh dilakukan HP tidak berubah
    "send": {"auto_accept": True, "choose_folder": True, "mkdir": True},
    "view": {"auto_accept": True, "choose_folder": True, "mkdir": True, "view": True},
    "get": {"auto_accept": True, "choose_folder": True, "mkdir": True, "view": True, "download": True},
    "full": dict(core.DEFAULT_GRANTS),
}


class UpgradeIn(BaseModel):
    model_config = ConfigDict(populate_by_name=True)
    sender: Who = Field(alias="from")


@router.post("/pair/upgrade")
def pair_upgrade(body: UpgradeIn, request: Request):
    """HP yang sudah masuk dengan PIN (3.x) langsung jadi Tepercaya tanpa kode (protokol 7.1)."""
    from .. import auth
    try:
        s = auth._session_or_401(request)
    except HTTPException:
        err(401, "not_paired", "Sesi lama tidak berlaku. Sambungkan dengan kode.")
    pid = (body.sender.id or "").strip()
    if s.get("status") != "ok" or s.get("local") or not pid or pid == settings.device_id or len(pid) > 64:
        err(401, "not_paired", "Sesi lama tidak bisa dinaikkan. Sambungkan dengan kode.")
    grants = {k: False for k in core.GRANT_KEYS} | ROLE_GRANTS.get(s.get("role") or "send", ROLE_GRANTS["send"])
    old = core.trusted(pid)
    if old:  # sudah pernah naik kelas: hak yang diatur pengguna tetap
        grants = old["grants"]
    secret = secrets.token_urlsafe(32)
    ip = _ip(request)
    rec = core.put_trusted(pid, body.sender.name or s.get("name") or "HP", body.sender.kind or "phone", body.sender.os,
                           secret, grants, f"{ip}:{body.sender.port}" if body.sender.port else "")
    events.emit("prompt")
    return {"ok": True, "status": "accepted", "secret": secret, "grants": rec["grants"], "me": core.me()}


@router.delete("/pair")
def unpair(request: Request):
    t = core.caller(request)
    if not t:
        err(401, "not_paired", "Perangkat ini tidak tersambung.")
    core.remove_trusted(t["id"])
    events.emit("prompt")
    return {"ok": True}


def answer_pair(pid: str, accept: bool, grants: dict | None) -> dict:
    """Dipanggil dari tampilan laptop ini (routes/peers.py)."""
    with _lock:
        p = _pairs.get(pid)
        if not p or p["state"] != "asking":
            raise HTTPException(status_code=404, detail="Permintaan sambung sudah tidak ada.")
        if accept:
            secret = secrets.token_urlsafe(32)
            f = p["from"]
            g = core.clean_grants(grants)
            core.put_trusted(f["id"], f["name"], f["kind"], f["os"], secret, g, p["addr"])
            # Hak perangkat INI di perangkat itu ditentukan di sana; yang dikirim hanya keterangan.
            p.update({"state": "accepted", "secret": secret, "grants": g})
        else:
            p["state"] = "rejected"
        _lock.notify_all()
    events.emit("prompt")
    return {"ok": True}


# ---------- Tawaran dan kiriman ----------
class FileIn(BaseModel):
    fid: str
    name: str
    size: int
    mtime: Optional[float] = None
    mime: str = ""


class OfferIn(BaseModel):
    model_config = ConfigDict(populate_by_name=True)
    sender: Who = Field(alias="from")
    folder: Optional[str] = None
    name_mode: str = "asli"
    seq: Optional[str] = None
    files: list[FileIn] = []
    text: Optional[str] = None


def _who(o: dict) -> dict:
    return {"name": o["from"]["name"], "dev": "pc" if o["from"].get("kind") == "laptop" else "hp"}


def _skip(folder: str, f: FileIn) -> bool:
    """Sudah ada: nama, ukuran, dan waktu sama (cegah kirim ulang dari antrean)."""
    try:
        st = storage.path_of(folder, storage.sanitize_file(f.name)).stat()
    except (StorageError, OSError):
        return False
    return st.st_size == f.size and (not f.mtime or abs(st.st_mtime - f.mtime) < 2)


@router.post("/offer")
def offer(body: OfferIn, request: Request):
    t = core.caller(request)
    if body.sender.id == settings.device_id:
        err(400, "bad_request", "Tawaran tidak sah.")
    if t is None and body.sender.id and core.trusted(body.sender.id):
        err(401, "not_paired", "Sambungan dengan perangkat ini sudah diputus. Sambungkan lagi.")
    if t is None and not settings.accept_unknown:
        err(403, "forbidden", "Komputer ini tidak menerima kiriman dari perangkat yang belum dikenal.")
    if not body.files and not (body.text or "").strip():
        err(400, "bad_request", "Tawaran kosong.")
    if len(body.files) > 500 or len({f.fid for f in body.files}) != len(body.files):
        err(400, "bad_request", "Daftar file tidak sah.")
    total = sum(max(0, f.size) for f in body.files)
    if t is None and total > core.UNKNOWN_MAX_BYTES:
        err(413, "too_large", "Kiriman dari perangkat yang belum dikenal maksimal 2 GB.")
    if not storage.has_space(total):
        err(507, "disk_full", "Disk komputer penuh. Kosongkan sebagian ruang di komputer, lalu kirim lagi.")
    for f in body.files:
        if f.size < 0 or f.size > settings.max_upload_bytes:
            err(413, "too_large", f"{f.name}: melebihi batas {settings.max_upload_mb} MB.")
    grants = (t or {}).get("grants", {})
    folder = ""
    if body.files:
        want = body.folder if grants.get("choose_folder") and body.folder is not None else INBOX_FOLDER
        try:
            folder, _ = storage.ensure_folder(want)
        except StorageError as e:
            err(400, "bad_path", e.message)
    ip = _ip(request)
    sender = {"id": body.sender.id or ("anon-" + ip), "name": (t or {}).get("name") or core.clean_name(body.sender.name) or ip,
              "kind": (t or {}).get("kind") or body.sender.kind}
    oid = "o" + secrets.token_hex(8)
    files = {f.fid[:40]: {"fid": f.fid[:40], "name": storage.sanitize_file(f.name) or "file", "size": f.size,
                          "mtime": f.mtime, "done": False, "saved": "", "dup": False} for f in body.files}
    with _lock:
        _tidy()
        if t is None and sum(1 for o in _offers.values() if o["status"] == "pending" and o["from"]["id"] == sender["id"]) >= MAX_PENDING_PER_SENDER:
            err(429, "too_many", "Terlalu banyak kiriman yang menunggu jawaban.")
        o = {"offer": oid, "from": sender, "trusted": t is not None, "folder": folder, "seq": (body.seq or "").strip()
             if body.name_mode == "otomatis" else "", "files": files, "text": (body.text or "").strip()[:20000],
             "total": total, "created": time.time(), "status": "pending"}
        skip = [fid for fid, f in files.items() if _skip(folder, FileIn(fid=fid, name=f["name"], size=f["size"], mtime=f["mtime"]))]
        for fid in skip:
            files[fid].update({"done": True, "dup": True, "saved": files[fid]["name"]})
        _offers[oid] = o
        if t and grants.get("auto_accept"):
            _accept(o)
    if t:
        core.seen(t["id"], f"{ip}:{body.sender.port}" if body.sender.port else "")
    if o["status"] == "pending":
        events.emit("prompt")
        return JSONResponse({"offer": oid, "status": "pending"}, status_code=202)
    return {"offer": oid, "status": "accepted", "folder": folder, "skip": skip}


def _accept(o: dict) -> None:
    o["status"] = "accepted"
    if o["text"]:
        clips.add(o["text"], _who(o)["dev"], o["from"]["name"])
        events.emit("clip")
    _lock.notify_all()


def answer_offer(oid: str, accept: bool) -> dict:
    with _lock:
        o = _offers.get(oid)
        if not o or o["status"] != "pending":
            raise HTTPException(status_code=404, detail="Kiriman ini sudah tidak menunggu jawaban.")
        if accept:
            _accept(o)
        else:
            o["status"] = "rejected"
            _lock.notify_all()
    events.emit("prompt")
    return {"ok": True}


def prompts() -> list[dict]:
    """Yang menunggu jawaban pengguna laptop ini: permintaan sambung dan tawaran dari yang belum dikenal."""
    now = time.time()
    out = []
    with _lock:
        _tidy()
        for p in _pairs.values():
            if p["state"] == "asking" and now - p["created"] <= PAIR_SECONDS:
                out.append({"kind": "pair", "id": p["pair"], "from": p["from"], "code": p["code"],
                            "left": int(PAIR_SECONDS - (now - p["created"]))})
        for o in _offers.values():
            if o["status"] == "pending":
                fl = list(o["files"].values())
                out.append({"kind": "offer", "id": o["offer"], "from": o["from"], "count": len(fl), "total": o["total"],
                            "files": [{"name": f["name"], "size": f["size"]} for f in fl[:5]], "folder": o["folder"],
                            "text": o["text"][:200], "left": int(OFFER_SECONDS - (now - o["created"]))})
    return out


@router.get("/offer/{oid}")
def offer_status(oid: str):
    """Pengirim menunggu jawaban (long-poll, maks 25 dtk)."""
    end = time.time() + 25
    with _lock:
        while True:
            _tidy()
            o = _offers.get(oid)
            if not o:
                err(410, "expired", "Kiriman sudah habis waktunya.")
            if o["status"] != "pending" or time.time() >= end:
                break
            _lock.wait(timeout=1.0)
        res = {"offer": oid, "status": o["status"], "folder": o["folder"]}
        if o["status"] == "accepted":
            res["skip"] = [fid for fid, f in o["files"].items() if f["dup"]]
    return res


@router.delete("/offer/{oid}")
def offer_cancel(oid: str):
    with _lock:
        o = _offers.pop(oid, None)
        _lock.notify_all()
    if o:
        for fid in o["files"]:
            try:
                storage.discard(storage.resume_tmp(o["folder"], oid + fid))
            except StorageError:
                pass
        events.emit("prompt")
    return {"ok": True}


def _accepted(oid: str, fid: str) -> tuple[dict, dict]:
    o = _offers.get(oid)
    if not o:
        err(410, "expired", "Kiriman sudah habis waktunya.")
    if o["status"] != "accepted":
        err(403, "rejected" if o["status"] == "rejected" else "forbidden", "Kiriman belum diterima.")
    f = o["files"].get(fid)
    if not f:
        err(404, "bad_request", "File tidak ada dalam kiriman ini.")
    return o, f


def _rkey(o: dict, oid: str, fid: str) -> str:
    """Kunci file setengah jadi. Dari Tepercaya tetap sama walau tawarannya baru, jadi kiriman yang putus bisa dilanjutkan."""
    return ("t" + core.sha(o["from"]["id"] + "/" + fid)[:24]) if o["trusted"] else oid + fid


@router.get("/upload")
def upload_pos(offer: str, fid: str):
    o, f = _accepted(offer, fid)
    if f["done"]:
        return {"received": f["size"], "saved": f["saved"], "duplicate": f["dup"]}
    tmp = storage.resume_tmp(o["folder"], _rkey(o, offer, fid))
    try:
        return {"received": tmp.stat().st_size}
    except OSError:
        return {"received": 0}


@router.put("/upload")
async def upload(request: Request, offer: str, fid: str, offset: int = 0):
    o, f = _accepted(offer, fid)
    if f["done"]:
        return {"saved": f["saved"], "duplicate": f["dup"]}
    tmp = storage.resume_tmp(o["folder"], _rkey(o, offer, fid))
    have = tmp.stat().st_size if tmp.exists() else 0
    if offset != have:
        return JSONResponse({"error": "offset", "message": "Posisi kiriman tidak cocok.", "received": have}, status_code=409)
    size = offset
    out = open(tmp, "ab" if offset else "wb")
    try:
        async for chunk in request.stream():
            size += len(chunk)
            if size > f["size"]:
                out.close()
                storage.discard(tmp)
                err(409, "too_large", "Ukuran tidak cocok dengan tawaran, kirim ulang dari awal.")
            out.write(chunk)
    except ClientDisconnect:
        return JSONResponse({"error": "disconnect", "message": "Koneksi putus.", "received": size}, status_code=400)
    finally:
        out.close()
    if size < f["size"]:
        return {"received": size}
    if o["seq"]:
        final, dup = storage.commit_numbered(tmp, o["folder"], o["seq"], f["name"])
    else:
        final, dup = storage.commit(tmp, o["folder"], f["name"])
    if f["mtime"] and not dup:
        storage.set_mtime(o["folder"], final, int(f["mtime"] * 1000))
    f.update({"done": True, "saved": final, "dup": dup})
    if not dup:
        events.emit("file", o["folder"], final)
        inbox.add(o["folder"], final, _who(o))
    print(f"  [dbp] {final} {size / 1048576:.2f} MB dari {o['from']['name']}", flush=True)
    return {"saved": final, "duplicate": dup, "folder": o["folder"]}


# ---------- Jelajah (Tepercaya + hak) ----------
def _need(request: Request, grant: str) -> dict:
    t = core.caller(request)
    if not t:
        err(401, "not_paired", "Perangkat ini belum tersambung.")
    if not t.get("grants", {}).get(grant):
        err(403, "forbidden", "Perangkat ini tidak punya hak untuk itu.")
    return t


@router.get("/waiting")
def waiting(request: Request):
    """4.3.8: file yang antre di komputer ini untuk perangkat pemanggil (layar Antrean di HP: "Menunggu untuk HP ini")."""
    t = core.caller(request)
    if not t:
        err(401, "not_paired", "Perangkat ini belum tersambung.")
    from ..peer import sendq
    live = ("waiting", "offline", "sending", "asking")
    items = [{"qid": x["qid"], "name": x["name"], "size": x.get("size", 0), "status": x["status"], "note": x.get("note", ""),
              "created": x.get("created", 0)} for x in sendq.items(t["id"]) if x["status"] in live]
    return {"from": core.my_name(), "items": items}


@router.post("/waiting/kick")
def waiting_kick(request: Request):
    """4.3.8: "Terima sekarang" dari HP: coba kirim antrean untuk perangkat itu saat ini juga."""
    t = core.caller(request)
    if not t:
        err(401, "not_paired", "Perangkat ini belum tersambung.")
    from ..peer import sendq
    sendq.kick()
    return {"ok": True}


@router.get("/folders")
def folders(request: Request):
    _need(request, "view")
    return storage.list_folders()


@router.get("/clips")
def clip_list(request: Request):
    """Riwayat Teks untuk HP yang disambung dengan kode (4.2)."""
    _need(request, "view")
    return {"clips": clips.all()}


@router.delete("/clips/{clip_id}")
def clip_remove(clip_id: str, request: Request):
    """4.2.9: hapus Teks dari HP sambung-kode (dulu hanya lewat PIN)."""
    _need(request, "view")
    if not clips.remove(clip_id):
        err(404, "not_found", "Tidak ditemukan.")
    return {"ok": True}


@router.post("/clips/{clip_id}/restore")
def clip_restore(clip_id: str, request: Request):
    _need(request, "view")
    item = clips.restore(clip_id)
    if not item:
        err(410, "gone", "Sudah tidak bisa dikembalikan.")
    return item


@router.get("/files")
def files(request: Request, folder: str = ""):
    _need(request, "view")
    return {"folder": folder, "files": storage.list_files(folder)}


@router.get("/thumb")
def thumb(request: Request, name: str, folder: str = ""):
    _need(request, "view")
    p = storage.path_of(folder, name)
    t = thumbs.make_thumb(p, f"{folder}/{name}") if thumbs.thumbable(guess_mime(p.name)) else None
    if not t:
        err(404, "not_found", "Tidak ada gambar kecil.")
    return FileResponse(t, media_type="image/jpeg", headers={"Cache-Control": "private, max-age=86400"})


@router.get("/download")
def download(request: Request, name: str, folder: str = ""):
    _need(request, "download")
    p = storage.path_of(folder, name)
    return FileResponse(p, media_type=guess_mime(name), headers={"Content-Disposition": content_disposition(name)})


@router.get("/zip")
def zip_folder(request: Request, folder: str):
    _need(request, "download")
    name, it = storage.zip_stream(folder)
    return StreamingResponse(it, media_type="application/zip", headers={"Content-Disposition": content_disposition(name)})


class PathIn(BaseModel):
    path: str


@router.post("/folders")
def mkdir(body: PathIn, request: Request):
    _need(request, "mkdir")
    name, created = storage.ensure_folder(body.path)
    return {"folder": name, "created": created}


class MoveIn(BaseModel):
    folder: str = ""
    name: str
    to: str


@router.post("/move")
def move(body: MoveIn, request: Request):
    _need(request, "manage")
    to, name = storage.move(body.folder, body.name, body.to)
    return {"folder": to, "name": name}


class RenameIn(BaseModel):
    folder: str
    name: str


@router.post("/rename")
def rename(body: RenameIn, request: Request):
    _need(request, "manage")
    return {"folder": storage.rename_folder(body.folder, body.name)}


@router.delete("/files")
def delete(request: Request, name: str, folder: str = ""):
    _need(request, "manage")
    storage.delete(folder, name)
    return {"ok": True}
