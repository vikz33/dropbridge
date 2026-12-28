"""Fitur khusus laptop/PC ini: folder penyimpanan, buka Explorer, halaman Selamat datang, notifikasi,
dan unduhan aplikasi Android untuk HP."""
import re
from pathlib import Path
from typing import Optional

from fastapi import APIRouter, Depends, HTTPException, Request
from fastapi.responses import FileResponse
from pydantic import BaseModel

from .. import auth, events
from ..config import FROZEN, save_setting, settings
from ..services import storage_admin
from ..services.storage import StorageError
from ..version import VERSION

router = APIRouter(prefix="/api")

_APK_RE = re.compile(r"^DropBridge-(\d+(?:\.\d+){1,3})\.apk$", re.IGNORECASE)


def _ver_key(v: str) -> tuple:
    return tuple(int(x) for x in v.split("."))


def android_apk() -> Optional[tuple[Path, str]]:
    """APK Android terbaru (DropBridge-<versi>.apk) yang ikut terpasang, atau hasil build_apk.bat."""
    best = None
    for d in settings.apk_dirs:
        try:
            for p in d.iterdir():
                m = _APK_RE.match(p.name)
                if m and p.is_file() and (best is None or _ver_key(m.group(1)) > _ver_key(best[1])):
                    best = (p, m.group(1))
        except OSError:
            continue
    return best


def android_info() -> dict:
    a = android_apk()
    return {"available": bool(a), "version": a[1] if a else "", "size": a[0].stat().st_size if a else 0}


def _pc_only(request: Request) -> None:
    """Hanya dari laptop/PC ini (bukan dari HP), dan sudah masuk."""
    auth.require_auth(request)
    if not auth.is_this_pc(request):
        raise HTTPException(status_code=403, detail="Hanya bisa dari komputer tempat DropBridge berjalan.")


# ---------- Halaman Terima di laptop (4.1.1) ----------
@router.get("/receiving", dependencies=[Depends(_pc_only)])
def receiving():
    """Sedang menerima? + kiriman terakhir (dari kabar file masuk)."""
    from .. import activity, inbox
    b = inbox.since(0)["batches"]
    return {"busy": activity.busy(quiet=4), "last": b[-1] if b else None, "recent": list(reversed(b[-30:]))}  # 4.3.3: Kotak masuk per pengirim


# ---------- File dari pemilih jendela DropBridge (4.1.1) ----------
@router.get("/localpick/{tok}", dependencies=[Depends(_pc_only)])
def localpick_file(tok: str):
    from .. import localpick
    p = localpick.take(tok)
    if not p:
        raise HTTPException(status_code=404, detail="File pilihan sudah kedaluwarsa. Pilih lagi.")
    return FileResponse(p, media_type="application/octet-stream")


# ---------- Aplikasi Android ----------
@router.get("/app/android")
def download_android():
    """Unduh APK dari PC ini (tanpa login, supaya HP baru bisa memasang aplikasinya)."""
    a = android_apk()
    if not a:
        raise HTTPException(status_code=404, detail="APK belum ada di komputer ini.")
    return FileResponse(a[0], media_type="application/vnd.android.package-archive", filename=a[0].name)


# ---------- Folder penyimpanan ----------
class StorageIn(BaseModel):
    path: str
    move: bool = False


@router.get("/storage", dependencies=[Depends(_pc_only)])
def storage_info():
    od = storage_admin.onedrive_work()
    return {
        "path": str(settings.shared_dir),
        "files": storage_admin.count_files(settings.shared_dir),
        "onedrive": str(od) if od else "",
        "imported_from": settings.imported_from,
    }


@router.post("/storage/pick", dependencies=[Depends(_pc_only)])
def storage_pick():
    """Buka dialog pilih folder Windows di layar PC ini, lalu kembalikan pilihannya (belum dipakai)."""
    od = storage_admin.onedrive_work()
    p = storage_admin.pick_folder(od if od else settings.shared_dir)
    if p is None:
        return {"path": ""}
    try:
        storage_admin.check_target(p)
    except StorageError as e:
        return {"path": str(p), "error": e.message}
    return {"path": str(p), "files": storage_admin.count_files(settings.shared_dir)}


@router.post("/storage", dependencies=[Depends(_pc_only)])
def storage_switch(body: StorageIn):
    return storage_admin.switch(Path(body.path), body.move)


class OpenIn(BaseModel):
    folder: str = ""


@router.post("/storage/open", dependencies=[Depends(_pc_only)])
def storage_open(body: OpenIn):
    storage_admin.open_in_explorer(body.folder)
    return {"ok": True}


@router.post("/storage/open-data", dependencies=[Depends(_pc_only)])
def storage_open_data():
    """Buka folder data & catatan (server.log) DropBridge, untuk dikirim bila ada masalah."""
    try:
        storage_admin.open_path(settings.data_dir)
    except StorageError as e:
        raise HTTPException(status_code=400, detail=str(e))
    return {"ok": True}


# ---------- Selamat datang dan notifikasi ----------
@router.post("/welcomed", dependencies=[Depends(_pc_only)])
def welcomed():
    save_setting("welcomed", VERSION)
    settings.welcomed = VERSION
    return {"ok": True}


class NotifyIn(BaseModel):
    on: bool


@router.post("/settings/notify", dependencies=[Depends(_pc_only)])
def set_notify(body: NotifyIn):
    save_setting("notify", body.on)
    settings.notify = body.on
    return {"ok": True, "notify": body.on}


class LangIn(BaseModel):
    lang: str


@router.post("/settings/lang", dependencies=[Depends(_pc_only)])
def set_lang(body: LangIn):
    """4.2.14: bahasa menu tray dan notifikasi laptop ("system" = ikuti sistem)."""
    v = body.lang if body.lang in ("id", "en") else ""
    save_setting("lang", v)
    settings.lang = v
    return {"ok": True, "lang": v or "system"}


# ---------- Jendela desktop ----------
@router.post("/desktop/show")
def desktop_show(request: Request, path: str = ""):
    """Dipanggil saat DropBridge dibuka lagi padahal sudah jalan: munculkan jendela yang ada."""
    host = request.client.host if request.client else ""
    if host not in ("127.0.0.1", "::1"):
        raise HTTPException(status_code=403, detail="Hanya dari komputer ini.")
    events.emit("show", path)
    return {"ok": True}


def welcome_due() -> bool:
    """Halaman Selamat datang: hanya sekali, saat pertama dipasang (4.2.1). Setelah update cukup pesan kecil."""
    return FROZEN and not settings.welcomed


def just_updated() -> bool:
    """Versi terpasang baru saja diperbarui (pernah dipakai, versi berubah): tampilkan 'Diperbarui ke …' sekali."""
    return FROZEN and bool(settings.welcomed) and settings.welcomed != VERSION


@router.get("/diag", dependencies=[Depends(_pc_only)])
def diag():
    """4.2.6: "Salin info masalah" — teks pendek untuk laporan bug. Tanpa PIN, token, rahasia, atau isi file."""
    import time as _t
    from .. import inbox
    from ..config import os_label
    from ..peer import core, sendq
    now = _t.time()
    near = {n["id"] for n in core.nearby()}
    tr = core.all_trusted()
    with auth._lock:
        pins = sum(1 for s in auth._sessions.values() if auth._alive(s, now) and not s.get("local"))
    q = [x for x in sendq.items() if x["status"] in ("waiting", "offline", "sending", "asking")]
    hm = lambda ts: _t.strftime("%d/%m %H.%M", _t.localtime(ts))
    lines = [
        f"DropBridge PC {VERSION} · {os_label()}",
        f"Laptop: {core.my_name()} · terima dari yang belum dikenal: {'nyala' if settings.accept_unknown else 'mati'}",
        f"Tepercaya: {len(tr)} ({sum(1 for p in tr if p.get('id') in near)} terjangkau) · di sekitar: {len(near)} · HP lewat PIN aktif: {pins}",
        f"Antrean kirim: {len(q)}",
        "Kejadian terakhir:",
    ]
    ev = [(b["ts"], f"terima {b['count']} file dari {b['from'] or 'perangkat'} → {b['folder'] or '(utama)'}") for b in inbox.since(0)["batches"]]
    ev += [(x.get("done_at") or x.get("created", 0), f"kirim ke {x.get('peer_name') or 'perangkat'} → {x['folder'] or '(utama)'}: {x['status']}{(' · ' + x['note']) if x.get('note') else ''}")
           for x in sendq.items()]
    ev = sorted(ev, key=lambda e: e[0])[-10:]
    lines += [f" {hm(ts)} {t}" for ts, t in reversed(ev)] or [" (belum ada)"]
    return {"text": "\n".join(lines)}
