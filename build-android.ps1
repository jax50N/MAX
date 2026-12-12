$ErrorActionPreference = 'Stop'
$projectRoot = $PSScriptRoot

Push-Location $projectRoot
try {
  npm ci
  Push-Location (Join-Path $projectRoot 'android')
  try {
    .\gradlew.bat --no-daemon assembleDebug
  } finally {
    Pop-Location
  }
  $apk = Join-Path $projectRoot 'android\app\build\outputs\apk\debug\app-debug.apk'
  if (-not (Test-Path -LiteralPath $apk)) { throw "Build finished without producing $apk" }
  Write-Output "Installable APK: $apk"
} finally {
  Pop-Location
}
