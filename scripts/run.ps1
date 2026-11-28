$ErrorActionPreference = 'Stop'
$raizProyecto = Split-Path $PSScriptRoot -Parent
$jar = Join-Path $raizProyecto 'target/asistencia-2.0.0-jar-with-dependencies.jar'

if ([string]::IsNullOrWhiteSpace($env:DB_PASSWORD)) {
    throw "Falta la variable de entorno DB_PASSWORD. Definila antes de ejecutar, por ejemplo: `$env:DB_PASSWORD = 'tu-clave-local'."
}

if (-not (Test-Path $jar)) {
    throw "No existe el jar ejecutable en target. Ejecutá primero .\scripts\build.ps1."
}

Push-Location $raizProyecto
try {
    & java -jar $jar
    if ($LASTEXITCODE -ne 0) {
        throw "La aplicación terminó con código $LASTEXITCODE."
    }
} finally {
    Pop-Location
}
