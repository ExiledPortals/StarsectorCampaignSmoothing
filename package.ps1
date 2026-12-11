<#
.SYNOPSIS
  Build Campaign Smoothing and package it as dist\CampaignSmoothing.zip, ready to unzip into a mods folder.
#>
$ErrorActionPreference = 'Stop'
$jdk = 'C:\Program Files\Java\jdk-17\bin'
$root = $PSScriptRoot

& (Join-Path $root 'build.ps1')

$modInfo = Get-Content (Join-Path $root 'mod_info.json') -Raw | ConvertFrom-Json
$version = '{0}.{1}.{2}' -f $modInfo.version.major, $modInfo.version.minor, $modInfo.version.patch
$versionFile = Join-Path $root 'CampaignSmoothing.version'
$checkerVersion = (Get-Content $versionFile -Raw | ConvertFrom-Json).modVersion
$checkerVersionText = '{0}.{1}.{2}' -f $checkerVersion.major, $checkerVersion.minor, $checkerVersion.patch
if ($checkerVersionText -ne $version) { throw "CampaignSmoothing.version says $checkerVersionText but mod_info.json says $version" }

$dist = Join-Path $root 'dist'
$stage = Join-Path $dist 'stage'
$modFolder = Join-Path $stage 'Campaign Smoothing'
Remove-Item -Recurse -Force $stage -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $modFolder | Out-Null

Copy-Item (Join-Path $root 'mod_info.json') $modFolder
Copy-Item $versionFile $modFolder
Copy-Item (Join-Path $root 'data') $modFolder -Recurse
Copy-Item (Join-Path $root 'jars') $modFolder -Recurse
Copy-Item (Join-Path $root 'agent') $modFolder -Recurse
Copy-Item (Join-Path $root 'LICENSE') $modFolder
$readme = (Get-Content (Join-Path $root 'release-readme.txt') -Raw).Replace('{VERSION}', $version)
[IO.File]::WriteAllText((Join-Path $modFolder 'README.txt'), $readme, (New-Object System.Text.UTF8Encoding($false)))

$zipPath = Join-Path $dist 'CampaignSmoothing.zip'
Remove-Item -Force $zipPath -ErrorAction SilentlyContinue
& "$jdk\jar.exe" --create --no-manifest --file $zipPath -C $stage 'Campaign Smoothing'
if ($LASTEXITCODE -ne 0) { throw 'zip failed' }
Remove-Item -Recurse -Force $stage
Write-Host "Packaged $zipPath"
