# Run the same build as Android Studio. Avoid parallel SDK or signing configurations.
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    & .\gradlew.bat :android:assemblePreview :android:testDebugUnitTest :android:lintDebug :android:lintPreview testCampus --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed ($LASTEXITCODE)" }
    New-Item -ItemType Directory -Force out | Out-Null
    $apk = 'out/dongfang-native-1.0.0-rc.2.apk'
    Copy-Item -LiteralPath 'android/build/outputs/apk/preview/android-preview.apk' -Destination $apk
    Get-FileHash -LiteralPath $apk
} finally {
    Pop-Location
}
