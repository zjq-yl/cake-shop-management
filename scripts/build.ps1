param([string]$MavenCommand = 'mvn.cmd', [switch]$InstallDependencies)
$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Push-Location (Join-Path $projectRoot 'frontend')
try {
    if ($InstallDependencies -or !(Test-Path -LiteralPath 'node_modules/.bin/vite.cmd')) {
        & npm.cmd ci
        if ($LASTEXITCODE -ne 0) { throw 'Dependency installation failed. Stop the Vite dev server before retrying on Windows.' }
    }
    & npm.cmd run build
    if ($LASTEXITCODE -ne 0) { throw 'Frontend build failed.' }
} finally { Pop-Location }
Push-Location (Join-Path $projectRoot 'backend')
try {
    & $MavenCommand clean package -Pweb
    if ($LASTEXITCODE -ne 0) { throw 'Java packaging failed.' }
} finally { Pop-Location }
Write-Host 'Website ready: backend/target/cake-shop-backend-1.0.0-SNAPSHOT.jar'
