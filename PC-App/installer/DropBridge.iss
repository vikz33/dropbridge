; Installer DropBridge (Inno Setup 6). Dibangun oleh build_exe.bat, versi dari app\version.py.
#define MyVer GetEnv("DB_VERSION")
#if MyVer == ""
  #define MyVer "0.0.0"
#endif

[Setup]
AppId={{6F2B8C1E-4D7A-4B3F-9E21-DB0B1D6E2026}
AppName=DropBridge
AppVersion={#MyVer}
AppVerName=DropBridge {#MyVer}
AppPublisher=DropBridge
VersionInfoVersion={#MyVer}
DefaultDirName={autopf}\DropBridge
DefaultGroupName=DropBridge
DisableProgramGroupPage=yes
OutputDir=..\..\Rilis
OutputBaseFilename=DropBridge-Setup-{#MyVer}
SetupIconFile=..\build\dropbridge.ico
UninstallDisplayIcon={app}\DropBridge.exe
UninstallDisplayName=DropBridge {#MyVer}
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
PrivilegesRequired=admin
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
CloseApplications=yes
; 4.2.14: dua bahasa; dipilih otomatis dari bahasa Windows (Indonesia → id, lainnya → English)
ShowLanguageDialog=no
LanguageDetectionMethod=uilanguage

[Languages]
Name: "en"; MessagesFile: "compiler:Default.isl"
Name: "id"; MessagesFile: "Indonesian.isl"

[Messages]
en.FinishedLabel=DropBridge {#MyVer} is installed.%n%nPrevious settings (PIN, devices, storage folder) are kept, so phones do not need to be connected again.%n%nIf the start.bat version of DropBridge is still running, stop it first from the tray icon > Quit.
id.FinishedLabel=DropBridge {#MyVer} sudah terpasang.%n%nPengaturan sebelumnya (PIN, perangkat, folder penyimpanan) tetap dipakai, jadi HP tidak perlu dihubungkan ulang.%n%nKalau DropBridge versi start.bat masih jalan, hentikan dulu lewat ikon tray > Berhenti.

[CustomMessages]
en.Opts=Options:
id.Opts=Pilihan:
en.TaskAuto=Start automatically when Windows starts
id.TaskAuto=Jalankan otomatis saat Windows menyala
en.TaskFw=Allow in Windows Firewall (Private and Public networks, needed for phones and Tailscale)
id.TaskFw=Izinkan di Windows Firewall (jaringan Private dan Public, perlu untuk HP dan Tailscale)
en.TaskDesk=Create a Desktop icon
id.TaskDesk=Buat ikon di Desktop
en.RunNow=Run DropBridge now
id.RunNow=Jalankan DropBridge sekarang

[Tasks]
Name: "autostart"; Description: "{cm:TaskAuto}"; GroupDescription: "{cm:Opts}"
Name: "firewall"; Description: "{cm:TaskFw}"; GroupDescription: "{cm:Opts}"
Name: "desktopicon"; Description: "{cm:TaskDesk}"; GroupDescription: "{cm:Opts}"; Flags: unchecked

[Files]
Source: "..\dist\DropBridge\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[InstallDelete]
; versi lama di folder yang sama: buang berkas program lama (pengaturan di AppData tidak tersentuh)
Type: filesandordirs; Name: "{app}\_internal"

[Icons]
Name: "{group}\DropBridge"; Filename: "{app}\DropBridge.exe"
Name: "{autodesktop}\DropBridge"; Filename: "{app}\DropBridge.exe"; Tasks: desktopicon

[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "DropBridge"; ValueData: """{app}\DropBridge.exe"" --tray"; Tasks: autostart; Flags: uninsdeletevalue

[Run]
Filename: "{sys}\netsh.exe"; Parameters: "advfirewall firewall delete rule name=""DropBridge"""; Flags: runhidden; Tasks: firewall
Filename: "{sys}\netsh.exe"; Parameters: "advfirewall firewall add rule name=""DropBridge"" dir=in action=allow program=""{app}\DropBridge.exe"" enable=yes profile=private,public"; Flags: runhidden; Tasks: firewall
Filename: "{app}\DropBridge.exe"; Description: "{cm:RunNow}"; Flags: nowait postinstall skipifsilent runasoriginaluser
; Pembaruan dari dalam aplikasi (pemasangan senyap): buka DropBridge lagi sendiri
Filename: "{app}\DropBridge.exe"; Flags: nowait runasoriginaluser; Check: WizardSilent

[UninstallRun]
Filename: "{sys}\taskkill.exe"; Parameters: "/f /im DropBridge.exe"; Flags: runhidden; RunOnceId: "StopApp"
Filename: "{sys}\netsh.exe"; Parameters: "advfirewall firewall delete rule name=""DropBridge"""; Flags: runhidden; RunOnceId: "DelFirewall"

[Code]
function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  R: Integer;
begin
  { DropBridge yang sedang jalan dihentikan supaya berkasnya bisa diganti }
  Exec(ExpandConstant('{sys}\taskkill.exe'), '/f /im DropBridge.exe', '', SW_HIDE, ewWaitUntilTerminated, R);
  Result := '';
end;
