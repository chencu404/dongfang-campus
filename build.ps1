# Run the same build as Android Studio. Avoid parallel SDK or signing configurations.
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    & .\gradlew.bat :android:assembleDebug testCampus :android:lintDebug --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed ($LASTEXITCODE)" }
    New-Item -ItemType Directory -Force out | Out-Null
    $apk = 'out/dongfang-0.1.0.apk'
    Copy-Item -LiteralPath 'android/build/outputs/apk/debug/android-debug.apk' -Destination $apk
    Get-FileHash -LiteralPath $apk
} finally {
    Pop-Location
}
