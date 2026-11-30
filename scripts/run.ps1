$ErrorActionPreference = 'Stop'
$raizProyecto = Split-Path $PSScriptRoot -Parent

# El jar se resuelve por glob y por versión: subir pom.xml no rompe este script.
. (Join-Path $PSScriptRoot 'jar-ejecutable.ps1')

if ([string]::IsNullOrWhiteSpace($env:DB_PASSWORD)) {
    throw "Falta la variable de entorno DB_PASSWORD. Definila antes de ejecutar, por ejemplo: `$env:DB_PASSWORD = 'tu-clave-local'."
}

$jar = Obtener-JarEjecutable -RaizProyecto $raizProyecto
if (-not $jar) {
    throw "No hay ningún fat jar asistencia-*-jar-with-dependencies.jar en target. Ejecutá primero .\scripts\build.ps1."
}

Write-Host "==> Ejecutando $jar" -ForegroundColor Cyan

Push-Location $raizProyecto
try {
    & java -jar $jar
    if ($LASTEXITCODE -ne 0) {
        throw "La aplicación terminó con código $LASTEXITCODE."
    }
} finally {
    Pop-Location
}
