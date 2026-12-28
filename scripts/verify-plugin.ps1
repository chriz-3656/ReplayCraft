param(
    [string]$Jar = "$PSScriptRoot\..\target\ReplayCraft-1.0.0.jar",
    [string]$JavaHome = "C:\Users\saurav\AppData\Local\Temp\opencode\jdk\jdk-21.0.13.1+2"
)

$ErrorActionPreference = 'Stop'

if (-not (Test-Path $Jar)) {
    throw "Plugin jar not found: $Jar"
}

$java = Join-Path $JavaHome 'bin\java.exe'
$jarTool = Join-Path $JavaHome 'bin\jar.exe'
if (-not (Test-Path $java) -or -not (Test-Path $jarTool)) {
    throw "Java 21 toolchain not found under: $JavaHome"
}

& $jarTool tf $Jar | Out-File "$env:TEMP\replaycraft-jar-entries.txt" -Encoding utf8
$entries = Get-Content "$env:TEMP\replaycraft-jar-entries.txt"

$required = @(
    'plugin.yml',
    'org/replaycraft/ReplayCraftPlugin.class',
    'org/replaycraft/listener/ReplayListener.class',
    'org/replaycraft/ui/Menus.class',
    'org/replaycraft/commands/RcCommands.class',
    'org/replaycraft/entity/ReplayEntitySteve.class',
    'org/replaycraft/entity/ReplayEntityAlex.class'
)

foreach ($entry in $required) {
    if ($entries -notcontains $entry) {
        throw "Missing required jar entry: $entry"
    }
}

$pluginYml = & $jarTool xf $Jar plugin.yml
if (-not $pluginYml) { }
# Extract plugin.yml without polluting the repository by using a temporary directory.
Remove-Item "$env:TEMP\replaycraft-plugin-check" -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force "$env:TEMP\replaycraft-plugin-check" | Out-Null
Push-Location "$env:TEMP\replaycraft-plugin-check"
& $jarTool xf $Jar plugin.yml
Pop-Location

$descriptor = Get-Content "$env:TEMP\replaycraft-plugin-check\plugin.yml" -Raw
foreach ($requiredText in @('main: org.replaycraft.ReplayCraftPlugin', 'api: ["3.0.0"]', 'version: 1.0.0')) {
    if ($descriptor -notmatch [regex]::Escape($requiredText)) {
        throw "Invalid plugin.yml field: $requiredText"
    }
}

$info = Get-Item $Jar
Write-Host "VERIFIED Plugin: $($info.FullName)"
Write-Host "VERIFIED Size: $($info.Length) bytes"
Write-Host "VERIFIED PNX API: 3.0.0"
Write-Host "VERIFIED Main class: org.replaycraft.ReplayCraftPlugin"
Write-Host "VERIFIED Required core classes and custom entities"
