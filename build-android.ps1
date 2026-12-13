$ErrorActionPreference = 'Stop'
$projectRoot = $PSScriptRoot

Push-Location $projectRoot
try {
  npm ci
  $debugKey = Join-Path $projectRoot 'android\app\debug.keystore'
  if (-not (Test-Path -LiteralPath $debugKey)) {
    & keytool -genkeypair -v -storepass android -keypass android -keystore $debugKey -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Android Debug,O=Android,C=US'
    if ($LASTEXITCODE -ne 0) { throw 'Could not create the temporary Android debug signing key.' }
  }
  Push-Location (Join-Path $projectRoot 'android')
  try {
    .\gradlew.bat --no-daemon assembleRelease
  } finally {
    Pop-Location
  }
  $apk = Join-Path $projectRoot 'android\app\build\outputs\apk\release\app-release.apk'
  if (-not (Test-Path -LiteralPath $apk)) { throw "Build finished without producing $apk" }
  Write-Output "Installable APK: $apk"
} finally {
  Pop-Location
}
