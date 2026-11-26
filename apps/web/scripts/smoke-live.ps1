$ErrorActionPreference = "Stop"
$base = "http://localhost:3000"
function Hit($path, $headers, $body, $method) {
  try {
    $args = @{ Uri = "$base$path"; UseBasicParsing = $true; TimeoutSec = 120; Method = $method; Headers = $headers }
    if ($body) { $args["Body"] = $body; $args["ContentType"] = "application/json" }
    $r = Invoke-WebRequest @args
    Write-Output ("HTTP " + $r.StatusCode + " " + $path + " :: " + $r.Content.Substring(0, [Math]::Min(220, $r.Content.Length)))
  } catch {
    $resp = $_.Exception.Response
    if ($resp) {
      $reader = New-Object System.IO.StreamReader($resp.GetResponseStream())
      $text = $reader.ReadToEnd()
      Write-Output ("HTTP " + [int]$resp.StatusCode + " " + $path + " :: " + $text.Substring(0, [Math]::Min(220, $text.Length)))
    } else {
      Write-Output ("ERR " + $path + " :: " + $_.Exception.Message)
    }
  }
}

$tenant = @{ Host = "acme.localhost:3000" }
$www = @{ Host = "www.workzenhr.in" }

Hit "/api/v1/auth/session" $tenant $null "GET"
Hit "/api/v1/auth/session" $www $null "GET"
Hit "/api/v1/auth/login" $tenant '{"email":"owner@acme.com","password":"Acme@123"}' "POST"

# cookie-bearing session check
try {
  $s = New-Object Microsoft.PowerShell.Commands.WebRequestSession
  $login = Invoke-WebRequest -Uri "$base/api/v1/auth/login" -Method POST -Headers $tenant -ContentType "application/json" -Body '{"email":"owner@acme.com","password":"Acme@123"}' -WebSession $s -UseBasicParsing -TimeoutSec 30
  Write-Output ("HTTP " + $login.StatusCode + " login+session ok")
  $ses = Invoke-WebRequest -Uri "$base/api/v1/auth/session" -Headers $tenant -WebSession $s -UseBasicParsing -TimeoutSec 30
  Write-Output ("tenant session: " + $ses.Content.Substring(0, [Math]::Min(160, $ses.Content.Length)))
  $sesW = Invoke-WebRequest -Uri "$base/api/v1/auth/session" -Headers $www -WebSession $s -UseBasicParsing -TimeoutSec 30
  Write-Output ("www session:    " + $sesW.Content.Substring(0, [Math]::Min(160, $sesW.Content.Length)))
  # payroll read as owner
  $runs = Invoke-WebRequest -Uri "$base/api/v1/tenant/payroll/runs" -Headers $tenant -WebSession $s -UseBasicParsing -TimeoutSec 60
  Write-Output ("payroll runs:   " + $runs.StatusCode + " " + $runs.Content.Substring(0, [Math]::Min(140, $runs.Content.Length)))
} catch {
  Write-Output ("ERR session flow :: " + $_.Exception.Message)
}
