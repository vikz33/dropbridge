"""Aplikasi FastAPI: gabungkan router dan sajikan halaman web."""
import io
import socket
import ipaddress

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse, Response
from fastapi.staticfiles import StaticFiles

from . import activity, auth, discovery
from .config import os_label, settings
from .version import VERSION
from .netinfo import is_tailscale, lan_urls, remote_urls, tailscale_name
from .peer import core as peer_core, sendq
from .routes import clipboard, dbp, files, folders, outbox, peers, share as share_routes, update
from .services import thumbs
from .services.storage import StorageError, storage
from .routes import system

storage.clean_stale_parts()  # sisa kiriman putus yang tidak pernah dilanjutkan

app = FastAPI(
    title="DropBridge",
    docs_url="/docs" if settings.enable_docs else None,
    redoc_url=None,
    openapi_url="/openapi.json" if settings.enable_docs else None,
)

thumbs.cleanup()
discovery.start(settings.port)


def _is_local(host: str) -> bool:
    try:
        ip = ipaddress.ip_address(host)
    except ValueError:
        return False
    if ip.version == 6 and ip.ipv4_mapped:
        ip = ip.ipv4_mapped
    # Tailscale: jaringan pribadi terenkripsi milik pengguna sendiri, diperlakukan seperti LAN.
    return ip.is_private or ip.is_loopback or ip.is_link_local or is_tailscale(str(ip))


@app.exception_handler(dbp.DbpError)
async def dbp_error_handler(request: Request, exc: dbp.DbpError):
    return JSONResponse({"error": exc.code, "message": exc.message}, status_code=exc.status)


@app.exception_handler(StorageError)
async def storage_error_handler(request: Request, exc: StorageError):
    return JSONResponse({"detail": exc.message, **exc.extra}, status_code=exc.status)


@app.middleware("http")
async def guard(request: Request, call_next):
    # Catatan: jika nanti memakai tunnel, koneksi tampak berasal dari 127.0.0.1.
    # Saat itu ganti pemeriksaan ini dengan aturan khusus tunnel.
    client = request.client.host if request.client else ""
    if settings.lan_only and not _is_local(client):
        return JSONResponse({"detail": "Hanya bisa diakses dari jaringan lokal."}, status_code=403)

    if request.method == "POST" and request.url.path in ("/api/files/upload", "/api/files/upload-raw", "/api/peers/send", "/api/share/upload"):
        try:
            length = int(request.headers.get("content-length", "0"))
        except ValueError:
            length = 0
        if length > settings.max_upload_bytes + 1024 * 1024:
            return JSONResponse(
                {"detail": f"File terlalu besar (maks {settings.max_upload_mb} MB)."}, status_code=413
            )
        if not storage.has_space(length):
            return JSONResponse({"detail": "Disk komputer penuh. Kosongkan sebagian ruang di komputer, lalu kirim lagi."}, status_code=507)

    if request.method in ("POST", "PUT") and request.url.path in activity.UPLOADS:
        activity.begin()
        try:
            response = await call_next(request)
        finally:
            activity.end()
    else:
        response = await call_next(request)
    response.headers["X-Content-Type-Options"] = "nosniff"
    # 4.2.10: halaman DropBridge tidak boleh dimuat di dalam halaman lain (penipuan klik)
    response.headers["X-Frame-Options"] = "DENY"
    response.headers["Content-Security-Policy"] = "frame-ancestors 'none'"
    if not request.url.path.startswith("/api/"):
        response.headers["Cache-Control"] = "no-cache"
    return response


@app.get("/api/info")
def info(request: Request):
    return {
        "this_pc": _from_this_pc(request),
        "name": "DropBridge",
        "pc_name": peer_core.my_name(),  # 4.2.6: nama yang diatur di Terima, bukan nama komputer
        "pc_id": settings.pc_id,
        "device_id": settings.device_id,
        "os": os_label(),
        "version": VERSION,
        "storage_dir": str(settings.shared_dir) if _from_this_pc(request) else "",
        "android": system.android_info(),
        "welcome": system.welcome_due() and _from_this_pc(request),
        "updated": system.just_updated() and _from_this_pc(request),
        "notify": settings.notify if _from_this_pc(request) else None,
        "lang": (settings.lang or "system") if _from_this_pc(request) else None,
        "urls": lan_urls(settings.port),
        # Akses dari luar jaringan lewat Tailscale (kosong bila Tailscale tidak aktif di PC)
        "remote_urls": remote_urls(settings.port),
        "remote_name": tailscale_name(),
        "via": "tailscale" if is_tailscale(request.client.host if request.client else "") else "lan",
        "max_upload_mb": settings.max_upload_mb,
        "photo_max_kb": settings.photo_max_kb,
        "thumbnails": thumbs.AVAILABLE,
    }


def _from_this_pc(request: Request) -> bool:
    return auth.is_this_pc(request)


@app.get("/api/qr")
def qr_code(request: Request, i: int = 0, pin: int = 0, remote: int = 0, apk: int = 0, share: int = 0):
    """Kode QR (SVG) berisi alamat PC ini. Dari PC sendiri, bisa sekalian memuat PIN agar HP langsung masuk."""
    try:
        import segno
    except ImportError:
        return JSONResponse({"detail": "Paket segno belum terpasang."}, status_code=404)
    urls = remote_urls(settings.port) if remote else lan_urls(settings.port)
    if not urls:
        return JSONResponse({"detail": "Alamat komputer tidak terdeteksi."}, status_code=404)
    text = urls[i] if 0 <= i < len(urls) else urls[0]
    if share:
        from . import share as sharing  # 4.3: halaman /bagi; kode ikut di QR (hanya dari layar laptop ini)
        code = sharing.owner_view().get("code") if _from_this_pc(request) else ""
        text = text.rstrip("/") + "/bagi" + (f"?k={code}" if code else "")
    elif apk:
        text = text.rstrip("/") + "/api/app/android"  # HP langsung mengunduh APK dari PC ini
    elif pin and _from_this_pc(request):
        text = text.rstrip("/") + "/?pin=" + settings.pin
    buf = io.BytesIO()
    segno.make(text, error="m").save(buf, kind="svg", scale=6, border=2, xmldecl=False, svgns=True, dark="#0b1f1c", light="#ffffff")
    return Response(buf.getvalue(), media_type="image/svg+xml", headers={"Cache-Control": "no-store"})


app.include_router(auth.router)
app.include_router(folders.router)
app.include_router(files.router)
app.include_router(clipboard.router)
app.include_router(system.router)
app.include_router(outbox.router)
app.include_router(dbp.router)
app.include_router(peers.router)
app.include_router(share_routes.router)  # 4.3 Bagikan ke sekitar
sendq.start()  # antrean kirim ke perangkat lain (dbp/1)
update.start()  # cek pembaruan berkala di latar belakang
app.include_router(update.router)

# Harus paling akhir agar tidak menimpa rute /api.
app.mount("/", StaticFiles(directory=settings.web_dir, html=True), name="web")
