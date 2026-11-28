$ErrorActionPreference = 'Stop'
$raizProyecto = Split-Path $PSScriptRoot -Parent
$mvnw = if ($env:OS -eq 'Windows_NT') { Join-Path $raizProyecto 'mvnw.cmd' } else { Join-Path $raizProyecto 'mvnw' }

if (-not (Test-Path $mvnw)) {
    throw "No se encontró Maven Wrapper en $raizProyecto."
}

Push-Location $raizProyecto
try {
    & $mvnw -B test
    if ($LASTEXITCODE -ne 0) {
        throw "Fallaron las pruebas (código $LASTEXITCODE)."
    }
} finally {
    Pop-Location
}
