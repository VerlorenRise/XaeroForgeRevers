# Build script for XaeroForceDisabler (Purpur 26.2)
$ErrorActionPreference = "Stop"

$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Definition
Set-Location $scriptDir

# Purpur API 26.2 and transitive dependencies
$purpurJar = "C:\Users\Admin\.m2\repository\org\purpurmc\purpur\purpur-api\26.2.build.2633-stable\purpur-api-26.2.build.2633-stable.jar"
if (-not (Test-Path $purpurJar)) {
    $purpurJar = (Get-ChildItem -Path "C:\Users\Admin\.gradle\caches\modules-2\files-2.1\org.purpurmc.purpur\purpur-api\26.2.build.2633-stable" -Recurse -Filter "*.jar" | Select-Object -First 1).FullName
}

$advApi = (Get-ChildItem -Path "C:\Users\Admin\.m2\repository\net\kyori\adventure-api" -Recurse -Filter "*.jar" | Sort-Object FullName -Descending | Select-Object -First 1).FullName
$advKey = (Get-ChildItem -Path "C:\Users\Admin\.m2\repository\net\kyori\adventure-key" -Recurse -Filter "*.jar" | Sort-Object FullName -Descending | Select-Object -First 1).FullName
$bungee = (Get-ChildItem -Path "C:\Users\Admin\.m2\repository\net\md-5\bungeecord-chat" -Recurse -Filter "*.jar" | Sort-Object FullName -Descending | Select-Object -First 1).FullName

$classpath = @($purpurJar, $advApi, $advKey, $bungee) -join ";"

Write-Host "Compiling with Purpur API 26.2..."
Write-Host "Purpur: $purpurJar"

$targetDir = "$scriptDir\target"
$classesDir = "$targetDir\classes"
if (Test-Path $classesDir) {
    Remove-Item -Recurse -Force $classesDir
}
New-Item -ItemType Directory -Force -Path $classesDir | Out-Null

$javaFiles = Get-ChildItem "$scriptDir\src\main\java" -Filter "*.java" -Recurse | ForEach-Object { $_.FullName }
& javac -cp $classpath -d $classesDir -encoding UTF-8 $javaFiles

Write-Host "Copying resources..."
Copy-Item "$scriptDir\src\main\resources\*" $classesDir -Recurse -Force

$outputJar = "$targetDir\XaeroForceDisabler-1.5.jar"
Write-Host "Packaging JAR: $outputJar"
& jar cf $outputJar -C $classesDir .

# Copy to Downloads
$dlOutput = "C:\Users\Admin\Downloads\XaeroForceDisabler-1.5-purpur-26.2.jar"
Copy-Item $outputJar $dlOutput -Force
Copy-Item $outputJar "C:\Users\Admin\Downloads\XaeroForceDisabler-1.5.jar" -Force

Write-Host "Build complete successfully!"
Write-Host "Target: $outputJar ($((Get-Item $outputJar).Length) bytes)"
Write-Host "Downloads: $dlOutput"
