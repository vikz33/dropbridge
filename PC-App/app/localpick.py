"""File yang baru dipilih lewat pemilih file jendela DropBridge (4.1.1).

Pemilih bawaan WebView2 kadang terbuka diperkecil (hanya bilah kecil di pojok layar), jadi jendela desktop memakai
pemilih miliknya sendiri. Jalur yang dipilih dicatat di sini dengan kode sekali pakai; halaman web mengambil isinya
lewat /api/localpick/<kode> (hanya dari laptop ini), lalu mengirimnya seperti file biasa."""
import os
import secrets
import threading
import time
from pathlib import Path

TTL = 600  # detik
_lock = threading.Lock()
_picked: dict = {}


def register(paths) -> list:
    out = []
    now = time.time()
    with _lock:
        for k in [k for k, v in _picked.items() if now - v[1] > TTL]:
            _picked.pop(k, None)
        for p in paths or []:
            f = Path(p)
            if not f.is_file():
                continue
            st = f.stat()
            tok = secrets.token_urlsafe(16)
            _picked[tok] = (str(f), now)
            out.append({"token": tok, "name": f.name, "size": st.st_size, "mtime": int(st.st_mtime * 1000)})
    return out


def take(tok: str):
    """Jalur file untuk kode ini (sekali pakai), atau None."""
    with _lock:
        v = _picked.pop(tok, None)
    if not v or time.time() - v[1] > TTL or not os.path.isfile(v[0]):
        return None
    return v[0]
