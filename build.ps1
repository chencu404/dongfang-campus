# Run the same build as Android Studio. Avoid parallel SDK or signing configurations.
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    # Without the release key there is only a trial package with the developer signature.
    $kind = if (Test-Path '.keys/release.properties') { 'release' } else { 'preview' }
    $name = [regex]::Match((Get-Content -Raw 'android/build.gradle'), "versionName '([^']+)'").Groups[1].Value
    & .\gradlew.bat ":android:assemble$kind" :android:testDebugUnitTest :android:lintDebug ":android:lint$kind" testCampus --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed ($LASTEXITCODE)" }
    New-Item -ItemType Directory -Force out | Out-Null
    $apk = "out/dongfang-campus-$name$(if ($kind -eq 'preview') { '-preview' }).apk"
    Copy-Item -LiteralPath "android/build/outputs/apk/$kind/android-$kind.apk" -Destination $apk
    Get-FileHash -LiteralPath $apk
} finally {
    Pop-Location
}
