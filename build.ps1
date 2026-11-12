# Build and test XaeroForceDisabler for Purpur 26.2 with JDK 25+.
param([string]$MavenRepository = (Join-Path $env:USERPROFILE '.m2/repository'))
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

function Get-Dependency([string]$RelativePath) {
    $resolved = Join-Path $MavenRepository $RelativePath
    if (-not (Test-Path -LiteralPath $resolved -PathType Leaf)) {
        throw "Missing cached dependency: $resolved. Run mvn test package to resolve dependencies first."
    }
    return (Resolve-Path -LiteralPath $resolved).Path
}

$dependencies = @(
    'org/purpurmc/purpur/purpur-api/26.2.build.2633-stable/purpur-api-26.2.build.2633-stable.jar',
    'net/kyori/adventure-api/5.2.0/adventure-api-5.2.0.jar',
    'net/kyori/adventure-key/5.2.0/adventure-key-5.2.0.jar',
    'net/md-5/bungeecord-chat/1.21-R0.2-deprecated+build.21/bungeecord-chat-1.21-R0.2-deprecated+build.21.jar'
) | ForEach-Object { Get-Dependency $_ }
$testDependencies = @(
    'org/junit/jupiter/junit-jupiter-api/5.11.4/junit-jupiter-api-5.11.4.jar',
    'org/apiguardian/apiguardian-api/1.1.2/apiguardian-api-1.1.2.jar'
) | ForEach-Object { Get-Dependency $_ }
$classpath = $dependencies -join [IO.Path]::PathSeparator

$targetDir = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot 'target'))
$classesDir = Join-Path $targetDir 'classes'
$testsDir = Join-Path $targetDir 'test-classes'
# Clean only these validated build directories.
foreach ($buildDirectory in @($classesDir, $testsDir)) {
    $absoluteBuildDirectory = [IO.Path]::GetFullPath($buildDirectory)
    if (-not $absoluteBuildDirectory.StartsWith($targetDir + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
        throw "Invalid build directory: $absoluteBuildDirectory"
    }
    if (Test-Path -LiteralPath $absoluteBuildDirectory) {
        Remove-Item -LiteralPath $absoluteBuildDirectory -Recurse -Force
    }
    New-Item -ItemType Directory -Path $absoluteBuildDirectory -Force | Out-Null
}
$javaFiles = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'src/main/java') -Filter '*.java' -Recurse | ForEach-Object FullName)
Write-Host 'Compiling for Purpur 26.2...'
& javac --release 21 -cp $classpath -d $classesDir -encoding UTF-8 @javaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed ($LASTEXITCODE)" }

$testClasspath = (@($classesDir) + $testDependencies) -join [IO.Path]::PathSeparator
$testFile = Join-Path $PSScriptRoot 'src/test/java/drqad/fairXaero/XaeroRulesTest.java'
& javac --release 21 -cp $testClasspath -d $testsDir -encoding UTF-8 $testFile
if ($LASTEXITCODE -ne 0) { throw "Test compilation failed ($LASTEXITCODE)" }
& java -cp ($testsDir + [IO.Path]::PathSeparator + $testClasspath) drqad.fairXaero.XaeroRulesTest
if ($LASTEXITCODE -ne 0) { throw "Tests failed ($LASTEXITCODE)" }

Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'src/main/resources') | Copy-Item -Destination $classesDir -Recurse -Force
[xml]$pom = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'pom.xml') -Raw
$outputJar = Join-Path $targetDir ("XaeroForceDisabler-" + $pom.project.version + '.jar')
& jar cf $outputJar -C $classesDir .
if ($LASTEXITCODE -ne 0) { throw "JAR packaging failed ($LASTEXITCODE)" }
Write-Host "Build and tests succeeded: $outputJar ($((Get-Item -LiteralPath $outputJar).Length) bytes)"
