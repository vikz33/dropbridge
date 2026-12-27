"""Kabar "file masuk" untuk halaman Home laptop: siapa mengirim berapa file ke folder mana.

File yang berurutan dari pengirim dan folder yang sama (jarak < 60 detik) digabung jadi satu kabar,
jadi 11 foto = "11 foto masuk dari HONOR Nudis". 4.2.4: disimpan di data/inbox.json supaya "Baru masuk"
di halaman Terima tidak kosong lagi setiap laptop dinyalakan ulang.
"""
import json
import os
import threading
import time

from .config import settings

_lock = threading.Lock()
_batches: list[dict] = []
_seq = 0
MERGE = 60
KEEP = 30

_IMG = (".jpg", ".jpeg", ".png", ".webp", ".heic", ".heif", ".gif")
_FILE = settings.data_dir / "inbox.json"


def _load() -> None:
    global _seq
    try:
        d = json.loads(_FILE.read_text(encoding="utf-8"))
        _batches.extend(b for b in d.get("batches", []) if isinstance(b, dict) and "seq" in b)
        del _batches[:-KEEP]
        _seq = max([int(d.get("seq", 0))] + [b["seq"] for b in _batches])
    except (OSError, ValueError, TypeError, KeyError):
        pass


def _save() -> None:
    try:
        _FILE.parent.mkdir(parents=True, exist_ok=True)
        tmp = _FILE.with_suffix(".tmp")
        tmp.write_text(json.dumps({"seq": _seq, "batches": _batches}, ensure_ascii=False), encoding="utf-8")
        os.replace(tmp, _FILE)
    except OSError:
        pass  # kabar tetap ada di memori


_load()


def add(folder: str, name: str, who: dict) -> None:
    global _seq
    now = time.time()
    img = name.lower().endswith(_IMG)
    with _lock:
        last = _batches[-1] if _batches else None
        if last and last["from"] == who.get("name", "") and last["folder"] == folder and now - last["ts"] < MERGE:
            last["count"] += 1
            last["images"] += 1 if img else 0
            last["ts"] = now
            last["name"] = name
            last["seq"] = _seq = _seq + 1
            _save()
            return
        _seq += 1
        _batches.append({"seq": _seq, "from": who.get("name", ""), "dev": who.get("dev", "hp"), "folder": folder,
                         "count": 1, "images": 1 if img else 0, "name": name, "ts": now,
                         **({"via": who["via"]} if who.get("via") else {})})  # 4.3.4: "bagi" = diunduh sendiri dari pembagian
        del _batches[:-KEEP]
        _save()


def since(seq: int) -> dict:
    with _lock:
        return {"seq": _seq, "batches": [dict(b) for b in _batches if b["seq"] > seq]}
