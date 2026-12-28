"""Identitas laptop ini, daftar perangkat Tepercaya, dan perangkat yang terlihat di sekitar (dbp/1).

Tepercaya disimpan di data/devices.json, dicatat oleh PENERIMA untuk tiap perangkat lain:
{id: {id, name, kind, os, secret_hash, paired, grants{...}, addrs[...], last_seen}}
Rahasia pasangan disimpan utuh di sisi ini juga (`secret`), karena satu rahasia dipakai dua arah.
"""
import hashlib
import json
import os
import secrets
import socket
import threading
import time

from fastapi import Request

from ..config import os_label, settings
from ..version import VERSION

DBP = 1
NEARBY_SECONDS = 90  # perangkat hilang dari "Sekitar" bila selama ini tanpa kabar
UNKNOWN_MAX_BYTES = 2 * 1024 ** 3  # batas tawaran dari perangkat belum dikenal (2 GB)

# Hak bawaan saat sambung (protocol.md bagian 4). manage selalu mati sampai dinyalakan pengguna.
GRANT_KEYS = ("auto_accept", "choose_folder", "view", "download", "mkdir", "manage")
DEFAULT_GRANTS = {"auto_accept": True, "choose_folder": True, "view": True, "download": True, "mkdir": True, "manage": False}

_FILE = settings.data_dir / "devices.json"
_lock = threading.RLock()


def proof(secret: str, nonce: str, responder: str, caller: str) -> str:
    """4.2.10: bukti 'saya tahu rahasia pasangan' tanpa mengirim rahasianya (HMAC-SHA256)."""
    import hmac
    return hmac.new(secret.encode(), f"dbp1|{nonce}|{responder}|{caller}".encode(), hashlib.sha256).hexdigest()


def mark_proves(pid: str) -> None:
    """Perangkat ini pernah membuktikan diri: sejak itu bukti selalu diminta (versi lama tidak bisa membuktikan)."""
    with _lock:
        t = _trusted.get(pid)
        if t and not t.get("proves"):
            t["proves"] = True
            _save()


def rename_trusted(pid: str, name: str) -> None:
    nm = clean_name(name)
    with _lock:
        t = _trusted.get(pid)
        if t and nm and t.get("name") != nm:
            t["name"] = nm
            _save()


def sha(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def my_name() -> str:
    return settings.device_name or socket.gethostname()


def me() -> dict:
    out = {"dbp": DBP, "id": settings.device_id, "name": my_name(), "kind": "laptop",
           "os": os_label().lower(), "app": VERSION, "port": settings.port, "tls": False,
           "pc_id": settings.pc_id}
    from .. import share  # 4.3: ringkasan "sedang membagikan" ikut diumumkan
    sh = share.summary()
    if sh:
        out["share"] = sh
    return out


def _clean_share(raw) -> dict | None:
    """4.3: ringkasan pembagian dari siaran perangkat lain (hanya angka dan pilihan yang dikenal)."""
    if not isinstance(raw, dict):
        return None
    try:
        left = raw.get("left")
        return {"sid": str(raw.get("sid") or "")[:24], "n": max(0, int(raw.get("n") or 0)), "tx": max(0, int(raw.get("tx") or 0)),
                "left": None if left is None else max(0, int(left)), "total": max(0, int(raw.get("total") or 0)),
                "mode": raw.get("mode") if raw.get("mode") in ("trusted", "all", "code") else "trusted"}
    except (TypeError, ValueError):
        return None


def _until(left) -> float:
    """4.3.2: HP yang menerima "10 menit" mengumumkan sisa detiknya; disimpan sebagai jam laptop ini (0 = tidak dibatasi)."""
    try:
        left = int(left)
    except (TypeError, ValueError):
        return 0.0
    return round((time.time() + left) / 60) * 60.0 if 0 < left <= 86400 else 0.0  # dibulatkan per menit: tampilan tidak berkedip


# ---------- Tepercaya ----------
def _load() -> dict:
    try:
        d = json.loads(_FILE.read_text(encoding="utf-8"))
        return d if isinstance(d, dict) else {}
    except (OSError, ValueError):
        return {}


_trusted: dict[str, dict] = _load()


def _save() -> None:
    try:
        _FILE.parent.mkdir(parents=True, exist_ok=True)
        tmp = _FILE.with_suffix(".tmp")
        tmp.write_text(json.dumps(_trusted, ensure_ascii=False), encoding="utf-8")
        os.replace(tmp, _FILE)
    except OSError:
        pass


def clean_grants(g: dict | None, base: dict | None = None) -> dict:
    out = dict(base or DEFAULT_GRANTS)
    for k in GRANT_KEYS:
        if g and k in g:
            out[k] = bool(g[k])
    return out


def trusted(pid: str) -> dict | None:
    with _lock:
        t = _trusted.get(pid)
        return dict(t) if t else None


def all_trusted() -> list[dict]:
    with _lock:
        return [dict(t) for t in _trusted.values()]


def put_trusted(pid: str, name: str, kind: str, os_name: str, secret: str, grants: dict, addr: str = "") -> dict:
    with _lock:
        cur = _trusted.get(pid, {})
        addrs = [a for a in cur.get("addrs", []) if a != addr]
        rec = {"id": pid, "name": clean_name(name) or "Perangkat", "kind": kind if kind in ("laptop", "phone", "tablet") else "laptop",
               "os": (os_name or "")[:20], "secret": secret, "secret_hash": sha(secret), "paired": time.time(),
               "grants": clean_grants(grants), "addrs": ([addr] if addr else []) + addrs[:4], "last_seen": time.time()}
        _trusted[pid] = rec
        _save()
        return dict(rec)


def set_grants(pid: str, grants: dict) -> dict | None:
    with _lock:
        t = _trusted.get(pid)
        if not t:
            return None
        t["grants"] = clean_grants(grants, t.get("grants"))
        _save()
        return dict(t)


def remove_trusted(pid: str) -> bool:
    with _lock:
        gone = _trusted.pop(pid, None) is not None
        if gone:
            _save()
        return gone


def seen(pid: str, addr: str = "") -> None:
    """Perangkat Tepercaya baru saja terlihat / menghubungi: catat waktu dan alamatnya (terbaru di depan)."""
    with _lock:
        t = _trusted.get(pid)
        if not t:
            return
        t["last_seen"] = time.time()
        if addr and (not t.get("addrs") or t["addrs"][0] != addr):
            t["addrs"] = [addr] + [a for a in t.get("addrs", []) if a != addr][:4]
            _save()


def caller(request: Request) -> dict | None:
    """Perangkat Tepercaya yang memanggil (header X-DBP-From + Bearer rahasia), atau None = belum dikenal."""
    pid = request.headers.get("x-dbp-from", "")
    auth = request.headers.get("authorization", "")
    if not pid or not auth.lower().startswith("bearer "):
        return None
    t = trusted(pid)
    if not t or not secrets.compare_digest(sha(auth[7:].strip()), t.get("secret_hash", "")):
        return None
    return t


def clean_name(raw: str) -> str:
    return "".join(c for c in (raw or "") if c.isprintable()).strip()[:60]


# ---------- Sekitar (dari siaran UDP) ----------
_nearby: dict[str, dict] = {}


def note_hello(msg: dict, ip: str) -> None:
    pid = str(msg.get("id") or "")
    if not pid or pid == settings.device_id or int(msg.get("dbp") or 0) != DBP:
        return
    try:
        port = int(msg.get("port") or 8000)
    except (TypeError, ValueError):
        return
    addr = f"{ip}:{port}"
    with _lock:
        _nearby[pid] = {"id": pid, "name": clean_name(str(msg.get("name") or "")) or ip, "kind": str(msg.get("kind") or "laptop"),
                        "os": str(msg.get("os") or "")[:20], "app": str(msg.get("app") or "")[:20], "addr": addr, "ts": time.time(),
                        "share": _clean_share(msg.get("share")), "until": _until(msg.get("recv_left"))}
        t = _trusted.get(pid)
        changed = bool(t) and (not t.get("addrs") or t["addrs"][0] != addr or t.get("name") != _nearby[pid]["name"])
    # 4.2.10: siaran UDP tidak bisa dipercaya begitu saja (siapa pun bisa mengaku perangkat ini).
    # Alamat dan nama baru perangkat Tepercaya baru dicatat setelah ia membuktikan diri.
    if changed:
        from . import client
        client.confirm_later(pid, addr)
    elif t:
        seen(pid)


def probe_missing(stale: float = 35) -> int:
    """4.3.9: perangkat Tepercaya yang siarannya tidak terdengar ditanya langsung ke alamat terakhirnya.

    Siaran UDP mudah hilang (router 5 GHz/mesh, HP layar mati), sehingga perangkat tampak
    muncul-hilang di Sekitar. GET /dbp/1/info (unicast HTTP, 2 detik) jauh lebih andal; jawaban
    yang id-nya cocok dicatat seperti "hello". Mengembalikan jumlah perangkat yang ditanya.
    """
    import json as _json
    import urllib.request
    now = time.time()
    with _lock:
        fresh = {pid for pid, v in _nearby.items() if now - v["ts"] < stale}
        todo = [(pid, list(t.get("addrs") or [])[:2]) for pid, t in _trusted.items() if pid not in fresh and t.get("addrs")]

    def ask(pid: str, addrs: list[str]) -> None:
        for addr in addrs:
            if ":" not in addr:
                continue
            try:
                req = urllib.request.Request(f"http://{addr}/dbp/1/info", headers={"User-Agent": "DropBridge", "X-DBP-From": settings.device_id})
                with urllib.request.urlopen(req, timeout=2) as r:
                    info = _json.loads(r.read(64 * 1024).decode("utf-8", "replace"))
            except Exception:  # noqa: BLE001 - tidak terjangkau = biarkan hilang
                continue
            if isinstance(info, dict) and info.get("id") == pid:
                host, _, port = addr.rpartition(":")
                note_hello({**info, "port": port}, host)  # alamat yang benar-benar menjawab
                return

    threads = [threading.Thread(target=ask, args=(pid, addrs), daemon=True) for pid, addrs in todo]
    for th in threads:
        th.start()
    for th in threads:
        th.join(timeout=5)
    return len(todo)


def nearby() -> list[dict]:
    now = time.time()
    with _lock:
        for pid in [p for p, v in _nearby.items() if now - v["ts"] > NEARBY_SECONDS]:
            _nearby.pop(pid, None)
        return [dict(v) for v in _nearby.values()]


def nearby_one(pid: str) -> dict | None:
    for n in nearby():
        if n["id"] == pid:
            return n
    return None
