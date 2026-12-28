"""4.2.14: bahasa untuk teks dari aplikasi laptop sendiri (menu tray, notifikasi, kotak pesan).

Pilihan disimpan di config ("lang": "" = ikuti sistem, "id", "en"); diubah dari Pengaturan › Bahasa di web
(hanya dari laptop ini). Ikuti sistem: bahasa Windows/Linux Indonesia → id, selain itu → en.
Teks sumber bahasa Indonesia; isian memakai {nama} (str.format). Teks baru wajib ditambahkan ke EN.
"""
from __future__ import annotations

import locale
import os

EN = {
    "Buka DropBridge": "Open DropBridge",
    "Ekosistem: tambah HP (QR)": "Devices: add a phone (QR)",
    "Buka folder penyimpanan": "Open storage folder",
    "Folder penyimpanan": "Storage folder",
    "Sekarang: {path}": "Now: {path}",
    "Simpan di OneDrive kantor (folder DropBridge)": "Save to work OneDrive (DropBridge folder)",
    "Pilih folder lain…": "Choose another folder…",
    "Versi {v}": "Version {v}",
    "Perbarui ke {v}…": "Update to {v}…",
    "Mulai otomatis saat {os} menyala": "Start automatically with {os}",
    "Notifikasi saat file masuk": "Notify when files arrive",
    "Berhenti": "Quit",
    "komputer": "the computer",
    "Ya": "Yes",
    "Tidak": "No",
    "Batal": "Cancel",
    "DropBridge gagal dimulai: ada berkas yang kurang.\n\nDetail di {log}":
        "DropBridge could not start: some files are missing.\n\nDetails in {log}",
    "DropBridge tetap berjalan di tray, HP masih bisa mengirim. Klik ikonnya untuk membuka lagi.":
        "DropBridge keeps running in the tray, so phones can still send. Click its icon to open it again.",
    "DropBridge {v} tersedia. Buka Pengaturan > Tentang untuk memperbarui.":
        "DropBridge {v} is available. Open Settings > About to update.",
    "Pembaruan tersedia": "Update available",
    "HP baru": "New phone",
    "{name} ({ip}) ingin terhubung.\nBuka DropBridge untuk Izinkan atau Tolak.":
        "{name} ({ip}) wants to connect.\nOpen DropBridge to Allow or Decline.",
    "HP baru ingin terhubung": "A new phone wants to connect",
    "{n} file masuk ke {folder}": "{n} file(s) received in {folder}",
    "{n} file masuk ke {k} folder": "{n} file(s) received in {k} folders",
    "\nKlik ikon DropBridge untuk membuka.": "\nClick the DropBridge icon to open it.",
    "File masuk": "Files received",
    "Simpan kiriman baru di:\n{target}\n\nPindahkan juga {n} file yang sudah ada di\n{old}\nke folder baru itu?\n\n"
    "Ya = pindahkan (file yang sudah ada di tujuan tidak ditimpa)\nTidak = biarkan di tempat lama\nBatal = jangan ganti folder":
        "Save new transfers in:\n{target}\n\nAlso move the {n} existing files in\n{old}\nto that new folder?\n\n"
        "Yes = move them (files already at the destination are not overwritten)\nNo = leave them where they are\nCancel = do not change the folder",
    "Folder penyimpanan sekarang:\n{path}": "Storage folder is now:\n{path}",
    "\n\nDipindah: {n} file.": "\n\nMoved: {n} file(s).",
    "\nSudah ada (kembar, dilewati): {n} file.": "\nAlready there (duplicates, skipped): {n} file(s).",
    "\nNama sama tapi isi beda, dibiarkan di folder lama: {n} file.": "\nSame name but different content, left in the old folder: {n} file(s).",
    "\n\nTips OneDrive: klik kanan folder itu > 'Selalu simpan di perangkat ini' supaya thumbnail tetap cepat.":
        "\n\nOneDrive tip: right-click that folder > 'Always keep on this device' so thumbnails stay fast.",
    "Gagal mengatur mulai otomatis: {e}": "Could not set automatic start: {e}",
    "Server DropBridge gagal jalan.\n\nDetail di {log}": "The DropBridge server failed to start.\n\nDetails in {log}",
    "Jendela DropBridge tidak bisa dibuka (WebView2/WebKitGTK tidak tersedia?).\nDropBridge tetap jalan dan dibuka di browser.":
        "The DropBridge window could not open (WebView2/WebKitGTK missing?).\nDropBridge keeps running and opens in the browser.",
    # 4.3 Bagikan ke sekitar
    "Dibagikan": "Shared",
    "Perangkat": "Device",
    "Komputer ini": "This computer",
    "Browser": "Browser",
}


def system_lang() -> str:
    """Bahasa sistem: 'id' bila Indonesia, selain itu 'en'."""
    try:
        if os.name == "nt":
            import ctypes
            lid = ctypes.windll.kernel32.GetUserDefaultUILanguage()
            return "id" if (lid & 0x3FF) == 0x21 else "en"
    except Exception:
        pass
    for key in ("LANGUAGE", "LC_ALL", "LC_MESSAGES", "LANG"):
        v = os.environ.get(key, "")
        if v:
            return "id" if v.lower().startswith(("id", "in_")) else "en"
    try:
        loc = locale.getlocale()[0] or ""
        return "id" if loc.lower().startswith(("id", "indonesian")) else "en"
    except Exception:
        return "id"


def lang() -> str:
    try:
        from .config import settings
        v = getattr(settings, "lang", "")
    except Exception:
        v = ""
    return v if v in ("id", "en") else system_lang()


def tr(text: str, **kw) -> str:
    s = EN.get(text, text) if lang() == "en" else text
    return s.format(**kw) if kw else s
