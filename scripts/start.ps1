$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Push-Location (Join-Path $projectRoot 'backend')
try {
    if (!(Test-Path -LiteralPath '.env')) { throw 'Configure backend/.env first. See README.md.' }
    if (!(Test-Path -LiteralPath 'target/cake-shop-backend-1.0.0-SNAPSHOT.jar')) { throw 'Run scripts/build.ps1 first.' }
    & java -jar target/cake-shop-backend-1.0.0-SNAPSHOT.jar
} finally { Pop-Location }
