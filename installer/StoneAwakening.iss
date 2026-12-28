; Inno Setup 6 (6.3+) script for StoneAwakening Launcher.
; Собирается скриптом scripts\build-installer.ps1 (он подставляет пути и версию через /D...).
; Установка per-user: %APPDATA%\StoneAwakening (C:\Users\<user>\AppData\Roaming\StoneAwakening),
; без прав администратора и без UAC — это нужно для тихого самообновления лаунчера.
; Пользовательские данные в %APPDATA%\.stoneawakening при удалении НЕ затрагиваются.

#ifndef AppVersion
  #define AppVersion "1.0.1"
#endif
#ifndef SourceAppDir
  #define SourceAppDir "..\dist\StoneAwakening"
#endif
#ifndef OutputDir
  #define OutputDir "..\dist\installer"
#endif
#ifndef PayloadDir
  #define PayloadDir "..\payload"
#endif

[Setup]
AppId={{9C4B7E7F-5A2D-4E36-8D7B-3B5E2A61F0C4}
AppName=StoneAwakening Launcher
AppVersion={#AppVersion}
AppVerName=StoneAwakening Launcher {#AppVersion}
AppPublisher=StoneAwakening
AppPublisherURL=https://github.com/BlueScreen120/stone-awakening-launcher
AppSupportURL=https://github.com/BlueScreen120/stone-awakening-launcher/issues
AppUpdatesURL=https://github.com/BlueScreen120/stone-awakening-launcher/releases/latest
VersionInfoVersion={#AppVersion}
VersionInfoCompany=StoneAwakening
VersionInfoDescription=StoneAwakening Launcher Setup
DefaultDirName={userappdata}\StoneAwakening
DefaultGroupName=StoneAwakening
DisableProgramGroupPage=yes
PrivilegesRequired=lowest
UsePreviousAppDir=yes
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir={#OutputDir}
OutputBaseFilename=StoneAwakening-Setup-{#AppVersion}
SetupIconFile=StoneAwakening.ico
UninstallDisplayIcon={app}\StoneAwakening.exe
UninstallDisplayName=StoneAwakening Launcher
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
MinVersion=10.0
CloseApplications=yes
RestartApplications=no
AllowNoIcons=yes

[Languages]
Name: "russian"; MessagesFile: "compiler:Languages\Russian.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"; Flags: unchecked

[Files]
; Основное приложение: StoneAwakening.exe + встроенная runtime (jlink) + jar-библиотеки.
Source: "{#SourceAppDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

; Готовые ресурсы Minecraft и authlib-injector из payload\ (если папка/файл отсутствуют — пропускаются).
Source: "{#PayloadDir}\authlib-injector.jar"; DestDir: "{app}"; Flags: ignoreversion skipifsourcedoesntexist
Source: "{#PayloadDir}\assets\*"; DestDir: "{app}\assets"; Flags: ignoreversion recursesubdirs createallsubdirs skipifsourcedoesntexist
Source: "{#PayloadDir}\libraries\*"; DestDir: "{app}\libraries"; Flags: ignoreversion recursesubdirs createallsubdirs skipifsourcedoesntexist
Source: "{#PayloadDir}\versions\*"; DestDir: "{app}\versions"; Flags: ignoreversion recursesubdirs createallsubdirs skipifsourcedoesntexist

[Icons]
Name: "{group}\StoneAwakening"; Filename: "{app}\StoneAwakening.exe"; IconFilename: "{app}\StoneAwakening.exe"
Name: "{group}\{cm:UninstallProgram,StoneAwakening Launcher}"; Filename: "{uninstallexe}"
Name: "{autodesktop}\StoneAwakening"; Filename: "{app}\StoneAwakening.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\StoneAwakening.exe"; Description: "{cm:LaunchProgram,StoneAwakening Launcher}"; Flags: nowait postinstall skipifsilent
