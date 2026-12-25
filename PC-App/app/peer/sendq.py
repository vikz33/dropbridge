"""Antrean kirim laptop ini ke perangkat lain (dbp/1), pengganti relay 3.x.

Browser di laptop ini mengunggah file ke sini; file disalin ke data/sendq lalu dikirim di latar belakang:
tawaran → (Terima) → isi per potongan, bisa dilanjutkan. Ke perangkat Tepercaya yang sedang tidak terjangkau,
file menunggu sampai 7 hari. Ke perangkat belum dikenal tidak diantrekan: bila tidak terjangkau atau ditolak, gagal.
"""
import json
import os
import secrets
import threading
import time
from pathlib import Path

from ..config import settings
from . import client, core

DIR = settings.data_dir / "sendq"
INDEX = DIR / "index.json"
KEEP_DAYS = 7
DONE_KEEP = 3600  # entri yang selesai/gagal masih ditampilkan sejam
RESUME_FROM = 5 * 1024 * 1024  # file sebesar ini ke atas: tanya posisi dulu supaya bisa lanjut

_lock = threading.Condition()
_kick = threading.Event()


def _load() -> list[dict]:
    try:
        d = json.loads(INDEX.read_text(encoding="utf-8"))
        return d if isinstance(d, list) else []
    except (OSError, ValueError):
        return []


_items: list[dict] = _load()


def _save() -> None:
    try:
        DIR.mkdir(parents=True, exist_ok=True)
        tmp = INDEX.with_suffix(".tmp")
        tmp.write_text(json.dumps(_items, ensure_ascii=False), encoding="utf-8")
        os.replace(tmp, INDEX)
    except OSError:
        pass


def _path(it: dict) -> Path:
    return DIR / (it["qid"] + ".bin")


def new_file() -> tuple[str, Path]:
    DIR.mkdir(parents=True, exist_ok=True)
    qid = "q" + secrets.token_hex(8)
    return qid, DIR / (qid + ".bin")


def add(qid: str, peer: dict, folder: str, name: str, size: int, mtime: float | None) -> dict:
    """peer = {id, name, trusted, addr(untuk yang belum dikenal)}."""
    it = {"qid": qid, "peer": peer["id"], "peer_name": peer.get("name", ""), "trusted": bool(peer.get("trusted")),
          "addr": peer.get("addr", ""), "folder": folder, "name": name, "size": size, "mtime": mtime,
          "created": time.time(), "status": "waiting", "note": "", "saved": "", "offer": "", "done_at": 0}
    with _lock:
        _items.append(it)
        _save()
    _kick.set()
    return dict(it)


def wait_done(qid: str, timeout: float) -> dict | None:
    """Tunggu entri selesai/gagal/menunggu-perangkat (maks timeout)."""
    end = time.time() + timeout
    with _lock:
        while True:
            it = next((x for x in _items if x["qid"] == qid), None)
            if not it or it["status"] in ("done", "failed", "offline") or time.time() >= end:
                return dict(it) if it else None
            _lock.wait(timeout=0.5)


def items(peer: str = "") -> list[dict]:
    with _lock:
        return [dict(x) for x in _items if not peer or x["peer"] == peer]


def pending_count(peer: str) -> int:
    with _lock:
        return sum(1 for x in _items if x["peer"] == peer and x["status"] in ("waiting", "offline", "sending", "asking"))


def cancel(qid: str) -> bool:
    with _lock:
        it = next((x for x in _items if x["qid"] == qid), None)
        if not it or it["status"] == "done":
            return False
        it.update({"status": "failed", "note": "Dibatalkan", "done_at": time.time()})
        _path(it).unlink(missing_ok=True)
        _save()
        _lock.notify_all()
    return True


def drop_peer(peer: str) -> None:
    """Perangkat diputus: buang antreannya."""
    with _lock:
        for it in _items:
            if it["peer"] == peer and it["status"] != "done":
                it.update({"status": "failed", "note": "Sambungan diputus", "done_at": time.time()})
                _path(it).unlink(missing_ok=True)
        _save()
        _lock.notify_all()


def _set(it: dict, **kw) -> None:
    with _lock:
        it.update(kw)
        if kw.get("status") in ("done", "failed"):
            it["done_at"] = time.time()
            _path(it).unlink(missing_ok=True)
        _save()
        _lock.notify_all()


def _tidy() -> None:
    now = time.time()
    with _lock:
        keep = []
        for it in _items:
            if it["status"] in ("done", "failed") and now - (it.get("done_at") or now) > DONE_KEEP:
                continue
            if it["status"] in ("waiting", "offline") and now - it["created"] > KEEP_DAYS * 86400:
                _path(it).unlink(missing_ok=True)
                continue
            keep.append(it)
        if len(keep) != len(_items):
            _items[:] = keep
            _save()


def _send_one(it: dict) -> None:
    pid = it["peer"]
    peer = core.trusted(pid)
    if it["trusted"] and not peer:
        _set(it, status="failed", note="Sambungan dengan perangkat ini sudah diputus")
        return
    addr = client.locate(pid) if peer else (it.get("addr") or (core.nearby_one(pid) or {}).get("addr"))
    if not addr:
        if peer:
            _set(it, status="offline", note="Menunggu perangkat terjangkau")
        else:
            _set(it, status="failed", note="Perangkat tidak terjangkau")
        return
    src = _path(it)
    if not src.exists():
        _set(it, status="failed", note="File antrean hilang")
        return
    me = core.me()
    try:
        oid = it.get("offer") or ""
        st = 0
        if oid:  # lanjutkan tawaran lama bila masih ada di penerima
            st, d = client.call(addr, "GET", f"/dbp/1/upload?offer={oid}&fid=f1", peer=peer)
            if st != 200:
                oid = ""
        if not oid:
            body = {"from": {k: me[k] for k in ("id", "name", "kind", "os", "port")}, "folder": it["folder"],
                    "files": [{"fid": "f1", "name": it["name"], "size": it["size"], "mtime": it["mtime"]}]}
            st, d = client.call(addr, "POST", "/dbp/1/offer", peer=peer, body=body)
            if st == 401 and peer:
                _set(it, status="failed", note="Perangkat itu sudah memutus sambungan. Sambungkan lagi.")
                return
            if st not in (200, 202):
                _set(it, status="failed", note=(d.get("message") or f"Ditolak ({st})"))
                return
            oid = d["offer"]
            _set(it, offer=oid)
            if d.get("status") == "pending":
                _set(it, status="asking", note=f"Menunggu {it['peer_name'] or 'penerima'} menekan Terima")
                deadline = time.time() + 130
                while time.time() < deadline:
                    st, d = client.call(addr, "GET", f"/dbp/1/offer/{oid}", peer=peer, timeout=35)
                    if st != 200 or d.get("status") != "pending":
                        break
                if st != 200 or d.get("status") != "accepted":
                    why = {"rejected": "Ditolak penerima", "expired": "Tidak dijawab penerima"}.get(d.get("status"), "Ditolak")
                    _set(it, status="failed", note=why)
                    return
            if "f1" in (d.get("skip") or []):
                _set(it, status="done", saved=it["name"], note="Sudah ada di tujuan")
                return
        _set(it, status="sending", note="")
        have = 0
        if it["size"] >= RESUME_FROM or it.get("offer_reused"):
            st, d = client.call(addr, "GET", f"/dbp/1/upload?offer={oid}&fid=f1", peer=peer)
            have = int(d.get("received") or 0) if st == 200 else 0
        with open(src, "rb") as f:
            f.seek(have)
            st, d = client.call(addr, "PUT", f"/dbp/1/upload?offer={oid}&fid=f1&offset={have}", peer=peer,
                                stream=f, length=it["size"] - have, timeout=60)
        if st == 409 and "received" in d:
            _set(it, status="waiting", note="Melanjutkan…", offer_reused=True)
            return
        if st != 200 or not d.get("saved"):
            _set(it, status="waiting", note=d.get("message") or f"Gagal ({st}), dicoba lagi")
            return
        _set(it, status="done", saved=d["saved"], note="Sudah ada di tujuan" if d.get("duplicate") else "")
    except client.Unreachable:
        _set(it, status="offline" if peer else "failed", note="Perangkat tidak terjangkau")


def _worker() -> None:
    while True:
        _kick.wait(timeout=10)
        _kick.clear()
        _tidy()
        for it in [x for x in _items if x["status"] in ("waiting", "offline")]:
            if it["trusted"]:
                _safe(it)
            else:  # menunggu Terima di sana bisa 2 menit: jangan tahan antrean lain
                _set(it, status="asking", note="Menghubungi…")
                threading.Thread(target=_safe, args=(it,), daemon=True).start()


def _safe(it: dict) -> None:
    try:
        _send_one(it)
    except Exception as e:  # noqa: BLE001 - satu file rusak tidak boleh menghentikan antrean
        _set(it, status="failed", note=f"Galat: {e.__class__.__name__}")


def kick() -> None:
    _kick.set()


def start() -> None:
    with _lock:
        for it in _items:  # yang terputus saat server berhenti: coba lagi
            if it["status"] in ("sending", "asking"):
                it["status"] = "waiting"
        _save()
    threading.Thread(target=_worker, daemon=True).start()
