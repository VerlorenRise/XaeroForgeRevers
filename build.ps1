# Build script for XaeroForceDisabler
$ErrorActionPreference = "Stop"

$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Definition
Set-Location $scriptDir

$spigotJar = "C:\Users\Admin\.gemini\antigravity\scratch\spigot-api.jar"
if (-not (Test-Path $spigotJar)) {
    Write-Host "Downloading Spigot API 1.21..."
    $url = "https://hub.spigotmc.org/nexus/content/repositories/snapshots/org/spigotmc/spigot-api/1.21-R0.1-SNAPSHOT/spigot-api-1.21-R0.1-20240807.214924-87.jar"
    Invoke-WebRequest -Uri $url -OutFile $spigotJar -UseBasicParsing
}

$targetDir = "$scriptDir\target"
$classesDir = "$targetDir\classes"
if (Test-Path $classesDir) {
    Remove-Item -Recurse -Force $classesDir
}
New-Item -ItemType Directory -Force -Path $classesDir | Out-Null

Write-Host "Compiling Java sources..."
$javaFiles = Get-ChildItem "$scriptDir\src\main\java" -Filter "*.java" -Recurse | ForEach-Object { $_.FullName }
& javac -cp $spigotJar -d $classesDir -encoding UTF-8 $javaFiles

Write-Host "Copying resources..."
Copy-Item "$scriptDir\src\main\resources\*" $classesDir -Recurse -Force

$outputJar = "$targetDir\XaeroForceDisabler-1.5.jar"
Write-Host "Packaging JAR: $outputJar"
& jar cf $outputJar -C $classesDir .

Write-Host "Build complete: $outputJar ($((Get-Item $outputJar).Length) bytes)"
