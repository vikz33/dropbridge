"""Apakah ada kiriman masuk yang sedang berjalan? Dipakai supaya pembaruan tidak memutus kiriman (4.1.1)."""
import threading
import time

UPLOADS = ("/api/files/upload", "/api/files/upload-raw", "/dbp/1/upload")
_lock = threading.Lock()
_n = 0
_last = 0.0


def begin() -> None:
    global _n, _last
    with _lock:
        _n += 1
        _last = time.time()


def end() -> None:
    global _n, _last
    with _lock:
        _n = max(0, _n - 1)
        _last = time.time()


def busy(quiet: float = 20) -> bool:
    """Ada unggahan berjalan, atau baru selesai < quiet detik lalu (jeda antarfile dalam satu kiriman)."""
    with _lock:
        return _n > 0 or (_last > 0 and time.time() - _last < quiet)
