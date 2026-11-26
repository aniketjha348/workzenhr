param([int[]]$Ports = @(3467, 3468, 3469, 3470, 3111))
$ErrorActionPreference = "SilentlyContinue"
foreach ($p in $Ports) {
  try {
    $conns = Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction Stop
  } catch {
    Write-Output ("port " + $p + " free")
    continue
  }
  if (-not $conns) { Write-Output ("port " + $p + " free"); continue }
  foreach ($c in $conns) {
    Write-Output ("port " + $p + " held by PID " + $c.OwningProcess + " -> stopping")
    Stop-Process -Id $c.OwningProcess -Force -ErrorAction SilentlyContinue
  }
}
Start-Sleep -Seconds 1
