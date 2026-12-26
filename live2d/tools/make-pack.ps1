param(
  [Parameter(Mandatory = $true)][string]$ModelDir,
  [Parameter(Mandatory = $true)][string]$OutDir
)

# Assemble a phone-ready Live2D pack: player runtime + character files.
# Usage: powershell -File live2d/tools/make-pack.ps1 -ModelDir live2d/packs/rikka -OutDir build/rikka

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$player = Join-Path $repoRoot 'live2d\player'

if (-not (Test-Path $player)) { throw "player runtime not found: $player" }
if (-not (Test-Path $ModelDir)) { throw "model dir not found: $ModelDir" }

$charSrc = Join-Path $ModelDir 'character'
if (-not (Test-Path $charSrc)) {
  $charSrc = $ModelDir   # allow pointing straight at the character dir
}
if (-not (Test-Path (Join-Path $charSrc 'index.json'))) {
  throw "index.json not found under $charSrc"
}

if (Test-Path $OutDir) { Remove-Item -Recurse -Force $OutDir }
New-Item -ItemType Directory -Force -Path (Join-Path $OutDir 'runtime') | Out-Null
New-Item -ItemType Directory -Force -Path (Join-Path $OutDir 'character') | Out-Null

Copy-Item (Join-Path $player 'index.html') (Join-Path $OutDir 'runtime') -Force
Copy-Item (Join-Path $player 'app.js') (Join-Path $OutDir 'runtime') -Force
Copy-Item (Join-Path $player 'live2dcubismcore.min.js') (Join-Path $OutDir 'runtime') -Force
Copy-Item (Join-Path $charSrc '*') (Join-Path $OutDir 'character') -Recurse -Force

$sum = (Get-ChildItem $OutDir -Recurse -File | Measure-Object Length -Sum).Sum
Write-Output ("pack ready: " + (Resolve-Path $OutDir).Path)
Write-Output ("size: " + [math]::Round($sum / 1MB, 2) + " MB")
