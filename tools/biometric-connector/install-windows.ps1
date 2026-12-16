# Workzen HR biometric connector -- Windows service installer (Wave BF).
# Run from an elevated PowerShell prompt in this folder:
#   powershell -ExecutionPolicy Bypass -File .\install-windows.ps1
#
# Creates a dedicated service account folder, copies the connector, and
# registers a Windows Service via Python's launcher (requires Python 3.10+
# on PATH). The service runs connector.py with connector.json next to it.
# Uninstall: .\install-windows.ps1 -Uninstall

param(
    [string]$InstallDir = "$env:ProgramData\WorkzenHR\BiometricConnector",
    [switch]$Uninstall
)

$ErrorActionPreference = "Stop"

if ($Uninstall) {
    sc.exe delete WorkzenBiometricConnector | Out-Null
    Write-Host "Service removed. Files left in $InstallDir (delete manually)."
    return
}

$python = (Get-Command python -ErrorAction Stop).Source
New-Item -ItemType Directory -Force -Path $InstallDir | Out-Null
Copy-Item -Path "$PSScriptRoot\connector.py", "$PSScriptRoot\simulator.py" -Destination $InstallDir -Force

if (-not (Test-Path "$InstallDir\connector.json")) {
    Write-Host "WARNING: connector.json not found in $InstallDir -- create it before starting:"
    Write-Host '  { "base_url": "https://...", "connector_id": "...", "token": "bzk_conn_...", "devices": [...] }'
}

$binPath = "`"$python`" `"$InstallDir\connector.py`" --config `"$InstallDir\connector.json`""
sc.exe create WorkzenBiometricConnector binPath= $binPath start= auto | Out-Null
sc.exe description WorkzenBiometricConnector "Workzen HR biometric connector (LAN device sync)" | Out-Null
sc.exe start WorkzenBiometricConnector | Out-Null
Write-Host "Installed and started WorkzenBiometricConnector."
Write-Host "Logs: the service writes to stdout; redirect with a wrapper if you need file logs."
