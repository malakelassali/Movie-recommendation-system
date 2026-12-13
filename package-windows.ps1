param(
    [ValidatePattern('^\d+\.\d+\.\d+$')]
    [string]$Version = '0.1.0',
    [switch]$Installer,
    [switch]$SkipInstallerValidation,
    [string]$MavenRepository
)

$ErrorActionPreference = 'Stop'

function Invoke-Checked {
    param([string]$Executable, [string[]]$Arguments)
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$Executable failed with exit code $LASTEXITCODE."
    }
}

if ($env:OS -ne 'Windows_NT') { throw 'Build Windows packages on Windows.' }
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to the Windows x64 JDK used for the release.' }
$jlink = Join-Path $env:JAVA_HOME 'bin/jlink.exe'
if (-not (Test-Path -LiteralPath $jlink)) { throw 'JAVA_HOME must point to a JDK with jlink.' }
if ($Installer) {
    $heat = (Get-Command heat.exe -CommandType Application).Source
    $candle = (Get-Command candle.exe -CommandType Application).Source
    $light = (Get-Command light.exe -CommandType Application).Source
}

Push-Location $PSScriptRoot
try {
    $output = Join-Path $PSScriptRoot "target/windows-$Version"
    if (Test-Path -LiteralPath $output) { throw "Output already exists: $output" }
    $image = Join-Path $output 'MovieRoom'
    $app = Join-Path $image 'app'
    $mavenArgs = @('-B')
    if ($MavenRepository) { $mavenArgs += "-Dmaven.repo.local=$MavenRepository" }
    $mavenArgs += @('test', 'jar:jar', 'org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies',
        '-DincludeScope=runtime', "-DoutputDirectory=$app")
    Invoke-Checked (Join-Path $PSScriptRoot 'mvnw.cmd') $mavenArgs
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'target/movie-recommendation-system-0.1.0-SNAPSHOT.jar') -Destination $app
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'WINDOWS.md') -Destination $image
    Invoke-Checked $jlink @('--output', (Join-Path $image 'runtime'),
        '--add-modules', 'java.se,jdk.unsupported,jdk.crypto.ec', '--strip-debug', '--no-header-files', '--no-man-pages')
    @"
@echo off
start "" "%~dp0runtime\bin\javaw.exe" --enable-native-access=ALL-UNNAMED -cp "%~dp0app\*" com.movierecommender.ui.WindowsLauncher
"@ | Set-Content -LiteralPath (Join-Path $image 'MovieRoom.cmd') -Encoding ascii

    Compress-Archive -LiteralPath $image -DestinationPath (Join-Path $output "MovieRoom-$Version-windows-x64.zip")
    if ($Installer) {
        $wixDir = (New-Item -ItemType Directory (Join-Path $output 'wix')).FullName
        $files = Join-Path $wixDir 'MovieRoomFiles.wxs'
        Invoke-Checked $heat @('dir', $image, '-nologo', '-srd', '-scom', '-sreg', '-dr', 'INSTALLFOLDER',
            '-cg', 'MovieRoomFiles', '-var', 'var.PackageSource', '-ag', '-out', $files)
        Invoke-Checked $candle @('-nologo', '-arch', 'x64', "-dPackageVersion=$Version", "-dPackageSource=$image",
            '-out', "$wixDir/", (Join-Path $PSScriptRoot 'MovieRoom.wxs'), $files)
        $lightArgs = @('-nologo', '-out', (Join-Path $output "MovieRoom-$Version-windows-x64.msi"),
            (Join-Path $wixDir 'MovieRoom.wixobj'), (Join-Path $wixDir 'MovieRoomFiles.wixobj'))
        if ($SkipInstallerValidation) { $lightArgs += '-sval' }
        $linkTemp = (New-Item -ItemType Directory (Join-Path $wixDir 'link-temp')).FullName
        $previousWixTemp = $env:WIX_TEMP
        try {
            $env:WIX_TEMP = $linkTemp
            $lightArgs += '-sacl'
            Invoke-Checked $light $lightArgs
        } finally {
            $env:WIX_TEMP = $previousWixTemp
        }
    }
    Write-Output "Windows package output: $output"
} finally {
    Pop-Location
}
