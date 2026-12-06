; PaperPilot Windows Desktop Installer (Inno Setup 6)
; Invoked automatically by GitHub Actions release pipeline via ISCC.exe

#ifndef MyAppVersion
  #define MyAppVersion "1.0.0"
#endif

#ifndef SourceDir
  #define SourceDir "..\..\..\artifacts\windows-release-x64"
#endif

#ifndef OutputDir
  #define OutputDir "..\..\..\artifacts\windows-installers"
#endif

#ifndef OutputBaseFilename
  #define OutputBaseFilename "PaperPilot-" + MyAppVersion + "-win-x64-Setup"
#endif

[Setup]
AppId={{8D6B9E3A-5A42-4B74-9F1E-3E8C7D2A1F0B}
AppName=PaperPilot
AppVersion={#MyAppVersion}
AppVerName=PaperPilot {#MyAppVersion}
AppPublisher=PaperPilot Software
AppPublisherURL=https://github.com/Milan8972/Paperpilot-
AppSupportURL=https://github.com/Milan8972/Paperpilot-/issues
AppUpdatesURL=https://github.com/Milan8972/Paperpilot-/releases
DefaultDirName={autopf}\PaperPilot
DefaultGroupName=PaperPilot
AllowNoIcons=yes
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
ArchitecturesAllowed=x64
ArchitecturesInstallIn64BitMode=x64
SetupIconFile=PaperPilot.ico
UninstallDisplayIcon={app}\PaperPilot.exe
OutputDir={#OutputDir}
OutputBaseFilename={#OutputBaseFilename}
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
DisableProgramGroupPage=yes

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"; Flags: unchecked

[Files]
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\PaperPilot"; Filename: "{app}\PaperPilot.exe"
Name: "{autodesktop}\PaperPilot"; Filename: "{app}\PaperPilot.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\PaperPilot.exe"; Description: "{cm:LaunchProgram,PaperPilot}"; Flags: nowait postinstall skipifsilent
