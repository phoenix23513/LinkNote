param(
    [string]$Destination = ("outputs/windows_rc_" + (Get-Date -Format "yyyyMMdd_HHmmss")),
    [string]$Maven = "mvn.cmd",
    [string]$JdkHome = $env:JAVA_HOME,
    [switch]$Offline
)
$ErrorActionPreference = "Stop"
Push-Location (Split-Path -Parent $PSScriptRoot)
$previousJava = $env:JAVA_HOME
try {
    if (!$JdkHome) { $JdkHome = Split-Path -Parent (Split-Path -Parent (Get-Command jpackage.exe).Source) }
    $env:JAVA_HOME = $JdkHome
    $packager = Join-Path $JdkHome "bin/jpackage.exe"
    if ((& $packager --version) -notmatch '^21(\.|$)') { throw "Use JDK 21" }
    $out = [IO.Path]::GetFullPath($Destination, (Get-Location).Path)
    if (Test-Path -LiteralPath $out) { throw "Choose a new output folder: $out" }
    $build = Join-Path (Get-Location) ("target/image_" + [guid]::NewGuid().ToString("N"))
    $inputDir = Join-Path $build "input"
    $modules = Join-Path $build "modules"
    New-Item -ItemType Directory -Path $inputDir,$modules | Out-Null
    $params = @("-B","-Pwindows-image","-Dmaven.jar.forceCreation=true","package")
    if ($Offline) { $params += "-o" }
    & $Maven @params
    if ($LASTEXITCODE -ne 0) { throw "Maven build failed" }
    $pom = [xml](Get-Content -LiteralPath pom.xml -Raw)
    $version = $pom.project.version
    $jar = "linknote-$version.jar"
    $repo = Join-Path $HOME ".m2/repository"
    if (Test-Path .maven-local/settings.xml) {
        $config = [xml](Get-Content -LiteralPath .maven-local/settings.xml -Raw)
        $repo = $config.settings.localRepository
    }
    Copy-Item -LiteralPath "target/$jar" -Destination $inputDir
    # Maven resolves the runtime classpath. Keep JavaFX on jlink's module path.
    $archive = [IO.Compression.ZipFile]::OpenRead((Join-Path $inputDir $jar))
    try {
        $reader = [IO.StreamReader]::new($archive.GetEntry("META-INF/MANIFEST.MF").Open())
        $manifest = $reader.ReadToEnd() -replace "\r?\n ",""
        $reader.Dispose()
    } finally { $archive.Dispose() }
    if ($manifest -notmatch "(?m)^Class-Path: ([^\r\n]+)") { throw "No Maven runtime classpath" }
    $runtime = $Matches[1].Trim().Split(" ")
    $notices = Join-Path $out "dependency_licenses"
    New-Item -ItemType Directory -Path $notices | Out-Null
    foreach ($relative in $runtime) {
        $source = Join-Path $repo $relative
        $name = Split-Path -Leaf $source
        if ($name -like 'javafx-*') {
            if ($name -notlike '*-win.jar') { continue }
            Copy-Item -LiteralPath $source -Destination $modules
        } else {
            Copy-Item -LiteralPath $source -Destination $inputDir
        }
        $library = [IO.Compression.ZipFile]::OpenRead($source)
        try {
            $i = 0
            foreach ($entry in $library.Entries) {
                if ($entry.Name -match '^(LICENSE|NOTICE|COPYING)([._-].*)?$') {
                    $i++
                    [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $notices "$name-$i-$($entry.Name)"))
                }
            }
        } finally { $library.Dispose() }
    }
    $modulePath = (Join-Path $JdkHome "jmods") + ";" + $modules
    & $packager --type app-image --name LinkNote --app-version $version --input $inputDir --dest $out --main-jar $jar --main-class linknote.LinkNoteApp --module-path $modulePath --add-modules java.se,javafx.controls,javafx.web,jdk.charsets,jdk.crypto.ec,jdk.zipfs,jdk.unsupported --java-options "--add-modules=javafx.controls,javafx.web"
    if ($LASTEXITCODE -ne 0) { throw "jpackage failed" }
    $app = Join-Path $out "LinkNote"
    $samples = Join-Path $app "sample_vault/notes"
    New-Item -ItemType Directory -Path $samples | Out-Null
    foreach ($example in "bayes","conditional","total","rod","paper_reading","matrix_blocking","cache_locality") {
        Copy-Item -LiteralPath "sample_vault/notes/$example.md" -Destination $samples
    }
    $guide = Join-Path $out "docs"
    New-Item -ItemType Directory -Path $guide | Out-Null
    Copy-Item -LiteralPath docs/images -Destination $guide -Recurse
    Copy-Item -LiteralPath docs/guide.md -Destination $guide
    Get-Content -LiteralPath README.md -Raw -Encoding utf8 | ForEach-Object {
        $_ -replace '\]\((src/|sample_vault/|docs/dependency_notices.md)', '](https://github.com/phoenix23513/LinkNote/tree/main/$1'
    } | Set-Content -LiteralPath (Join-Path $out "README.md") -Encoding utf8
    Copy-Item -LiteralPath docs/dependency_notices.md -Destination $notices
    $base = git rev-parse HEAD
    $dirty = [bool](git --no-optional-locks status --porcelain)
    $hash = (Get-FileHash -LiteralPath (Join-Path $app "app/$jar")).Hash
    @("Base $base", "Working tree modified $dirty", "JAR SHA256 $hash", "Built $(Get-Date -Format o)") |
        Set-Content -LiteralPath (Join-Path $out "build_info.txt") -Encoding utf8
    $zip = Join-Path $out "linknote-windows-x64.zip"
    Compress-Archive -LiteralPath $app,$notices,$guide,(Join-Path $out "README.md"),(Join-Path $out "build_info.txt") -DestinationPath $zip
    Get-FileHash -LiteralPath $zip
} finally {
    $env:JAVA_HOME = $previousJava
    Pop-Location
}
