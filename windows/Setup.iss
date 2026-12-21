[Setup]
AppId=SergioFlix.Windows
AppName=SergioFlix
AppVersion=1.0
DefaultDirName={localappdata}\Programs\SergioFlix
DisableDirPage=no
PrivilegesRequired=lowest
OutputDir=..\dist
OutputBaseFilename=SergioFlix-Setup
SetupIconFile=..\dist\SergioFlix.ico
UninstallDisplayIcon={app}\SergioFlix.exe
UninstallFilesDir={app}\dist\uninstall
WizardStyle=modern
CloseApplications=no
[Languages]
Name: "es"; MessagesFile: "compiler:Languages\Spanish.isl"
[Files]
Source: "..\dist\SergioFlix.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "Control.ps1"; DestDir: "{app}"; Flags: ignoreversion
Source: "windows_native.py"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\app\*.py"; DestDir: "{app}\app"; Flags: recursesubdirs; Check: Fresh
Source: "..\frontend\*"; DestDir: "{app}\frontend"; Flags: recursesubdirs; Check: Fresh
Source: "..\tv\*"; DestDir: "{app}\tv"; Flags: recursesubdirs; Check: Fresh
Source: "..\migrations\*.sql"; DestDir: "{app}\migrations"; Check: Fresh
Source: "..\requirements.lock.txt"; DestDir: "{app}"; Check: Fresh
[Icons]
Name: "{userdesktop}\SergioFlix"; Filename: "{app}\SergioFlix.exe"; WorkingDir: "{app}"
Name: "{userprograms}\SergioFlix"; Filename: "{app}\SergioFlix.exe"; WorkingDir: "{app}"
Name: "{userstartup}\SergioFlix"; Filename: "{app}\SergioFlix.exe"; Parameters: "--background"; WorkingDir: "{app}"
[Run]
Filename: "{app}\SergioFlix.exe"; Description: "Abrir SergioFlix"; Flags: nowait postinstall skipifsilent
[Code]
var Existing: Boolean;
function Fresh: Boolean;
begin
  Result := not Existing;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
var Code: Integer;
begin
  Result := '';
  Existing := FileExists(ExpandConstant('{app}\.env'));
  if Existing then begin
    if not (FileExists(ExpandConstant('{app}\app\launcher.py')) and
            FileExists(ExpandConstant('{app}\.venv\Scripts\python.exe')) and
            FileExists(ExpandConstant('{app}\app\postgres_start.py'))) then
      Result := 'Esta carpeta contiene otra configuración. Selecciona una instalación compatible.';
    exit;
  end;
  if DirExists(ExpandConstant('{app}\app')) or DirExists(ExpandConstant('{app}\private')) then
    Result := 'Selecciona una carpeta nueva para conservar los datos existentes.'
  else if not FileExists('C:\Program Files\PostgreSQL\17\bin\initdb.exe') then
    Result := 'Instala PostgreSQL 17 para Windows en su ruta predeterminada.'
  else if not Exec('py.exe','-3.11 -V','',SW_HIDE,ewWaitUntilTerminated,Code) or (Code<>0) then
    Result := 'Instala Python 3.11 de 64 bits con el lanzador py.';
end;

procedure RunChecked(FileName, Args: String);
var Code: Integer;
begin
  if not Exec(FileName,Args,ExpandConstant('{app}'),SW_HIDE,ewWaitUntilTerminated,Code) or (Code<>0) then
    RaiseException('No se pudo preparar SergioFlix. Comprueba Internet, dependencias y puertos.');
end;

procedure CurStepChanged(Step: TSetupStep);
var Python: String;
begin
  if (Step=ssPostInstall) and Fresh then begin
    WizardForm.StatusLabel.Caption := 'Preparando Python y PostgreSQL. Puede tardar varios minutos…';
    RunChecked('py.exe','-3.11 -m venv .venv');
    Python := ExpandConstant('{app}\.venv\Scripts\python.exe');
    RunChecked(Python,'-m pip install -r requirements.lock.txt');
    RunChecked(Python,'-m windows_native init');
  end;
end;
