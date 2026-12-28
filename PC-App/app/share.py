"""4.3 Bagikan ke sekitar (papan 61–65): laptop ini menaruh file/teks di jaringan selama N menit.

File tetap di tempatnya (atau disalin ke data/share bila diunggah lewat browser); perangkat lain MENGAMBIL
sendiri lewat /dbp/1/share (aplikasi) atau /bagi (browser). Tidak ada yang dikirim ke siapa pun.

Siapa boleh mengambil (mode):
- "trusted": hanya perangkat Tepercaya (dbp/1 Bearer) atau browser yang sudah diizinkan masuk (sesi PIN).
- "all":     siapa pun di jaringan lokal (middleware lan_only tetap berlaku).
- "code":    siapa pun yang memasukkan kode 4 angka; Tepercaya tidak perlu kode.
Waktu habis / Hentikan = berhenti dibagikan; salinan di data/share dihapus, file asli tidak disentuh.
"""
import os
import secrets
import shutil
import threading
import time
from pathlib import Path

from .config import settings

MODES = ("trusted", "all", "code")
MAX_ITEMS = 200
MAX_TEXT = 20000
CODE_TRIES = 5          # salah kode berturut-turut per alamat sebelum diblok
CODE_BLOCK = 60         # detik
CODE_TRIES_ALL = 40     # salah kode dari semua alamat: kode diganti (mencegah tebak bergiliran)

_lock = threading.RLock()
_share: dict | None = None
_fails: dict[str, tuple[int, float]] = {}
_fails_all = 0
_watch: threading.Thread | None = None


class Denied(Exception):
    def __init__(self, status: int, code: str, message: str) -> None:
        self.status, self.code, self.message = status, code, message


def _dir() -> Path:
    return settings.data_dir / "share"


def _now() -> float:
    return time.time()


def _left(s: dict) -> int | None:
    """Sisa detik; None = sampai dihentikan."""
    if not s["until"]:
        return None
    return max(0, int(s["until"] - _now()))


def _active() -> dict | None:
    """Pembagian yang sedang berjalan (berakhir sendiri bila waktunya habis)."""
    global _share
    with _lock:
        s = _share
        if s and s["state"] == "active" and s["until"] and _now() >= s["until"]:
            _end_locked()
            _changed()
            return None
        return s if s and s["state"] == "active" else None


def _end_locked() -> None:
    global _share, _fails_all
    s = _share
    _share = None
    _fails.clear()
    _fails_all = 0
    if s:
        shutil.rmtree(_dir() / s["id"], ignore_errors=True)


def _changed() -> None:
    """Umumkan perubahan ke perangkat sekitar (siaran 'hello' baru) dan ke halaman laptop ini."""
    def run():
        try:
            from . import discovery
            discovery.scan(0.2)
        except Exception:  # noqa: BLE001
            pass
    threading.Thread(target=run, daemon=True).start()
    try:
        from . import events
        events.emit("share")
    except Exception:  # noqa: BLE001
        pass


def _ensure_watch() -> None:
    """Satu benang kecil: begitu waktu habis, pembagian diakhiri dan diumumkan (tanpa menunggu ada yang bertanya)."""
    global _watch
    if _watch and _watch.is_alive():
        return

    def loop():
        while True:
            time.sleep(2)
            with _lock:
                if _share is None:
                    return
            _active()
    _watch = threading.Thread(target=loop, daemon=True)
    _watch.start()


# ---------- Pemilik (laptop ini) ----------
def _draft() -> dict:
    global _share
    with _lock:
        _active()
        if _share is None:
            _share = {"id": "s" + secrets.token_hex(6), "state": "draft", "items": [], "mode": "trusted",
                      "code": "", "until": 0.0, "minutes": 10, "started": 0.0, "takers": {}}
        return _share


def _add(item: dict) -> dict:
    with _lock:
        s = _draft()
        if len(s["items"]) >= MAX_ITEMS:
            raise Denied(400, "too_many", f"Paling banyak {MAX_ITEMS} item sekali bagikan.")
        item.update({"id": "i" + secrets.token_hex(5), "taken": 0})
        s["items"].append(item)
    if s["state"] == "active":
        _changed()
    return item


def add_path(path: str) -> dict:
    p = Path(path)
    st = p.stat()
    return _add({"kind": "file", "name": p.name, "size": st.st_size, "path": str(p), "own": False})


def staging_path(name: str) -> tuple[Path, str]:
    """Tempat salinan file yang diunggah lewat browser (data/share/<id>/)."""
    from .services.storage import storage
    s = _draft()
    d = _dir() / s["id"]
    d.mkdir(parents=True, exist_ok=True)
    clean = storage.sanitize_file(name)
    return d / (secrets.token_hex(4) + "-" + clean), clean


def add_staged(path: Path, name: str) -> dict:
    return _add({"kind": "file", "name": name, "size": path.stat().st_size, "path": str(path), "own": True})


def add_text(text: str) -> dict:
    text = (text or "").strip()
    if not text:
        raise Denied(400, "empty", "Teks kosong.")
    if len(text) > MAX_TEXT:
        raise Denied(400, "too_long", "Teks terlalu panjang.")
    first = text.splitlines()[0][:60]
    return _add({"kind": "text", "name": first, "size": len(text.encode("utf-8")), "text": text})


def remove(iid: str) -> None:
    with _lock:
        s = _share
        if not s:
            return
        for it in list(s["items"]):
            if it["id"] == iid:
                s["items"].remove(it)
                if it.get("own"):
                    Path(it["path"]).unlink(missing_ok=True)
        active = s["state"] == "active"
    if active:
        _changed()


def start(mode: str, minutes: int) -> dict:
    if mode not in MODES:
        raise Denied(400, "bad_request", "Pilihan tidak sah.")
    with _lock:
        s = _draft()
        if not s["items"]:
            raise Denied(400, "empty", "Pilih file atau teks dulu.")
        s["mode"] = mode
        s["code"] = f"{secrets.randbelow(9000) + 1000}" if mode == "code" else ""
        s["minutes"] = max(0, min(int(minutes or 0), 24 * 60))
        s["until"] = _now() + s["minutes"] * 60 if s["minutes"] else 0.0
        s["state"] = "active"
        s["started"] = _now()
    _ensure_watch()
    _changed()
    return owner_view()


def extend(minutes: int = 10) -> dict:
    with _lock:
        s = _active()
        if not s:
            raise Denied(404, "not_sharing", "Tidak sedang membagikan apa pun.")
        if s["until"]:
            s["until"] = max(s["until"], _now()) + max(1, min(int(minutes), 240)) * 60
    _changed()
    return owner_view()


def stop() -> None:
    with _lock:
        had = _share is not None and _share["state"] == "active"
        _end_locked()
    if had:
        _changed()


def owner_view() -> dict:
    with _lock:
        _active()
        s = _share
        if not s:
            return {"state": "none"}
        takers = sorted(s["takers"].values(), key=lambda t: -t["last"])
        nfile = sum(1 for i in s["items"] if i["kind"] == "file")
        return {
            "state": s["state"], "id": s["id"], "mode": s["mode"], "code": s["code"], "minutes": s["minutes"],
            "left": _left(s) if s["state"] == "active" else None,
            "items": [{k: v for k, v in i.items() if k not in ("path", "own")} for i in s["items"]],
            "files": nfile, "texts": len(s["items"]) - nfile,
            "total": sum(i["size"] for i in s["items"] if i["kind"] == "file"),
            "takers": [{"name": t["name"], "kind": t["kind"], "got": len(t["got"]), "listed": t["listed"],
                        "bytes": t["bytes"], "last": t["last"]} for t in takers[:50]],
        }


def summary() -> dict | None:
    """Ringkasan untuk siaran 'hello' (tanpa isi): perangkat lain tahu ada yang dibagikan."""
    s = _active()
    if not s:
        return None
    nfile = sum(1 for i in s["items"] if i["kind"] == "file")
    return {"sid": s["id"], "n": nfile, "tx": len(s["items"]) - nfile, "left": _left(s), "mode": s["mode"],
            "total": sum(i["size"] for i in s["items"] if i["kind"] == "file")}


# ---------- Yang mengambil ----------
def check(ip: str, trusted: bool, code: str) -> dict:
    """Boleh mengambil? Kembalikan pembagiannya, atau Denied."""
    global _fails_all
    s = _active()
    if not s:
        raise Denied(404, "not_sharing", "Tidak sedang membagikan apa pun.")
    if trusted or s["mode"] == "all":
        return s
    if s["mode"] == "trusted":
        raise Denied(403, "not_allowed", "Hanya untuk perangkat tepercaya.")
    with _lock:
        n, until = _fails.get(ip, (0, 0.0))
        if until > _now():
            raise Denied(429, "too_many", "Terlalu banyak kode salah. Coba lagi sebentar lagi.")
        if not code:
            raise Denied(401, "need_code", "Masukkan kode dari perangkat yang membagikan.")
        if secrets.compare_digest(code.strip(), s["code"]):
            _fails.pop(ip, None)
            return s
        n += 1
        _fails[ip] = (0, _now() + CODE_BLOCK) if n >= CODE_TRIES else (n, 0.0)
        _fails_all += 1
        if _fails_all >= CODE_TRIES_ALL:
            s["code"] = f"{secrets.randbelow(9000) + 1000}"  # pemilik melihat kode baru di layarnya
            _fails_all = 0
    raise Denied(403, "bad_code", "Kode salah.")


def note(key: str, name: str, kind: str, iid: str = "", nbytes: int = 0) -> None:
    with _lock:
        s = _share
        if not s:
            return
        t = s["takers"].setdefault(key, {"name": name, "kind": kind, "got": set(), "listed": False, "bytes": 0, "last": 0.0})
        t["name"], t["last"] = name or t["name"], _now()
        if iid:
            if iid not in t["got"]:
                t["got"].add(iid)
                for it in s["items"]:
                    if it["id"] == iid:
                        it["taken"] += 1
            t["bytes"] += nbytes
        else:
            t["listed"] = True
    try:
        from . import events
        events.emit("share")
    except Exception:  # noqa: BLE001
        pass


def public(s: dict) -> dict:
    from .peer import core
    nfile = sum(1 for i in s["items"] if i["kind"] == "file")
    return {"sid": s["id"], "id": settings.device_id, "name": core.my_name(), "kind": "laptop", "mode": s["mode"],
            "left": _left(s), "files": nfile, "texts": len(s["items"]) - nfile,
            "items": [{"id": i["id"], "kind": i["kind"], "name": i["name"], "size": i["size"],
                       **({"text": i["text"]} if i["kind"] == "text" else {})} for i in s["items"]]}


def item(s: dict, iid: str) -> dict:
    for it in s["items"]:
        if it["id"] == iid and it["kind"] == "file":
            if not os.path.isfile(it["path"]):
                raise Denied(410, "gone", "File ini sudah tidak ada di komputer pembagi.")
            return it
    raise Denied(404, "not_found", "Tidak ditemukan.")
