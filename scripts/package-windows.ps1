param(
    [string]$JdkHome = $env:JAVA_HOME,
    [string]$Destination = "",
    [switch]$SkipTests
)
$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
if (!(Test-Path -LiteralPath (Join-Path $JdkHome 'bin/jpackage.exe'))) { throw 'A complete Windows JDK 21 with jpackage is required. Set JAVA_HOME or pass -JdkHome.' }
$releaseFile = Get-Content -LiteralPath (Join-Path $JdkHome 'release') -Raw
if ($releaseFile -notmatch 'JAVA_VERSION="21[.\"]') { throw 'Packaging requires JDK 21.' }
if (!$Destination) { $Destination = Join-Path $projectRoot ('target/windows-' + (Get-Date -Format 'yyyyMMdd-HHmmss')) }
$Destination = [IO.Path]::GetFullPath($Destination)
if (Test-Path -LiteralPath (Join-Path $Destination 'LinkNote')) { throw 'Destination already contains LinkNote. Choose a fresh -Destination; existing releases are preserved.' }
$env:JAVA_HOME = $JdkHome
$env:Path = (Join-Path $JdkHome 'bin') + ';' + $env:Path
Push-Location -LiteralPath $projectRoot
try {
    $goals = @('-B', 'package', 'dependency:copy-dependencies', '-DincludeScope=runtime')
    if ($SkipTests) { $goals += '-DskipTests' }
    & mvn @goals
    if ($LASTEXITCODE -ne 0) { throw 'Maven build failed.' }
    $stage = Join-Path $projectRoot ('target/package-input-' + [guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $stage | Out-Null
    Copy-Item -LiteralPath (Join-Path $projectRoot 'target/linknote-1.2.0.jar') -Destination $stage
    Get-ChildItem -LiteralPath (Join-Path $projectRoot 'target/dependency') -Filter '*.jar' | ForEach-Object { Copy-Item -LiteralPath $_.FullName -Destination $stage }
    & (Join-Path $JdkHome 'bin/jpackage.exe') --type app-image --name LinkNote --app-version 1.2.0 --vendor 'LinkNote Team' --input $stage --main-jar linknote-1.2.0.jar --main-class linknote.LinkNoteLauncher --dest $Destination --add-modules java.base,java.desktop,java.logging,java.net.http,java.xml,jdk.jsobject,jdk.unsupported --java-options '-Dfile.encoding=UTF-8'
    if ($LASTEXITCODE -ne 0) { throw 'jpackage failed.' }
    Copy-Item -LiteralPath (Join-Path $projectRoot 'README.md') -Destination (Join-Path $Destination 'README.md')
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $licenseRoot = Join-Path $Destination 'dependency_licenses'
    New-Item -ItemType Directory -Force -Path $licenseRoot | Out-Null
    Get-ChildItem -LiteralPath $stage -Filter '*.jar' | ForEach-Object {
        $archive = [IO.Compression.ZipFile]::OpenRead($_.FullName)
        try {
            $jarName = $_.BaseName
            foreach ($entry in $archive.Entries) {
                if ($entry.Name -match '^(?i:LICENSE|NOTICE|COPYING)([._-].*)?
    $isDirty = -not [string]::IsNullOrEmpty((& git status --porcelain | Out-String).Trim())
    $info = @("Source commit: $sourceRevision", "Built: $(Get-Date -Format o)", 'Runtime: OpenJDK 21 / JavaFX 21 Windows x64', "Source tree dirty: $isDirty")
    $info | Set-Content -LiteralPath (Join-Path $Destination 'BUILD_INFO.txt') -Encoding utf8
    Write-Output "Windows application image: $Destination\LinkNote\LinkNote.exe"
} finally { Pop-Location }
) {
                    $entryName = $entry.FullName -replace '[^A-Za-z0-9._-]', '_'
                    [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $licenseRoot ($jarName + '-' + $entryName)), $true)
                }
            }
        } finally { $archive.Dispose() }
    }
    Copy-Item -LiteralPath (Join-Path $projectRoot 'docs/THIRD_PARTY_NOTICES.md') -Destination $licenseRoot
    $sourceRevision = (& git rev-parse HEAD).Trim()
    $info = @("Source commit: $sourceRevision", "Built: $(Get-Date -Format o)", "JDK: $JdkHome", 'Verify clean git status before distributing; local changes may be included.')
    $info | Set-Content -LiteralPath (Join-Path $Destination 'BUILD_INFO.txt') -Encoding utf8
    Write-Output "Windows application image: $Destination\LinkNote\LinkNote.exe"
} finally { Pop-Location }
