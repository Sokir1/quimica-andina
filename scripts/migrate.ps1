#Requires -Version 7.0
<#
.SYNOPSIS
    Levanta MariaDB con Docker, espera el healthcheck y aplica las migraciones
    versionadas con el migrador Flyway del proyecto.

.DESCRIPTION
    1. Lee .env (credenciales y puerto) y valida las variables obligatorias.
    2. Ejecuta `docker compose up -d db` y espera a que el contenedor esté
       healthy (no solo "running").
    3. Sincroniza database/migrations con src/main/resources/db/migration,
       que es la copia que empaqueta Maven y lee Flyway desde el classpath.
    4. Compila el fat jar si hace falta y ejecuta:
         java -cp <fat jar más reciente de target> `
              cl.quimicaandina.asistencia.db.Migrador
       El jar se resuelve por glob y por versión, así que subir la versión en
       pom.xml no obliga a editar este script.
    5. Deja DB_URL/DB_USER/DB_PASSWORD en el proceso del migrador; la
       aplicación los recibe por variables de entorno, igual que antes.

.PARAMETER SinCompilar
    Omite la compilación y usa el fat jar existente. Falla si no está.

.PARAMETER EsperaSegundos
    Tiempo máximo de espera del healthcheck. Por defecto, 120 segundos.

.EXAMPLE
    .\scripts\migrate.ps1

.EXAMPLE
    .\scripts\migrate.ps1 -SinCompilar
#>
[CmdletBinding()]
param(
    [switch]$SinCompilar,
    [int]$EsperaSegundos = 120
)

$ErrorActionPreference = 'Stop'
$raiz = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $raiz

# El jar se resuelve por glob y por versión: subir pom.xml no rompe este script.
. (Join-Path $PSScriptRoot 'jar-ejecutable.ps1')

function Leer-ArchivoEnv {
    param([string]$Ruta)

    $valores = @{}
    foreach ($linea in Get-Content -LiteralPath $Ruta -Encoding utf8) {
        $texto = $linea.Trim()
        if ($texto -eq '' -or $texto.StartsWith('#')) { continue }

        $partes = $texto.Split('=', 2)
        if ($partes.Count -ne 2) {
            throw "Línea inválida en .env (se esperaba CLAVE=valor): $linea"
        }

        $clave = $partes[0].Trim()
        $valor = $partes[1].Trim().Trim('"').Trim("'")
        $valores[$clave] = $valor
    }
    return $valores
}

$rutaEnv = Join-Path $raiz '.env'
if (-not (Test-Path -LiteralPath $rutaEnv)) {
    throw "No existe .env en $raiz. Copiá .env.example a .env y ajustá las claves: Copy-Item .env.example .env"
}

$config = Leer-ArchivoEnv $rutaEnv
foreach ($variable in @('MARIADB_ROOT_PASSWORD', 'MARIADB_DATABASE', 'MARIADB_USER', 'MARIADB_PASSWORD', 'DB_PORT')) {
    if (-not $config.ContainsKey($variable) -or [string]::IsNullOrWhiteSpace($config[$variable])) {
        throw "Falta la variable $variable en .env. Revisá .env.example."
    }
}

if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    throw 'No se encontró el comando docker. Instalá Docker Desktop y abrilo antes de migrar.'
}

& docker info *> $null
if ($LASTEXITCODE -ne 0) {
    throw 'El daemon de Docker no responde. Abrí Docker Desktop y volvé a ejecutar este script.'
}

Write-Host '==> Iniciando MariaDB (docker compose up -d db)...' -ForegroundColor Cyan
& docker compose up -d db
if ($LASTEXITCODE -ne 0) {
    throw "docker compose up -d db terminó con código $LASTEXITCODE. Revisá .env y docker-compose.yml."
}

$idContenedor = (& docker compose ps -q db | Select-Object -First 1)
if ([string]::IsNullOrWhiteSpace($idContenedor)) {
    throw 'No se pudo obtener el contenedor de db. Revisá `docker compose ps`.'
}
$idContenedor = $idContenedor.Trim()

Write-Host '==> Esperando el healthcheck de MariaDB...' -ForegroundColor Cyan
$limite = (Get-Date).AddSeconds($EsperaSegundos)
$estado = 'desconocido'
do {
    Start-Sleep -Seconds 2
    $estado = (& docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' $idContenedor 2>$null)
    if ($null -eq $estado) { $estado = 'desconocido' }
    $estado = $estado.Trim()
    Write-Verbose "Estado de db: $estado"
} while ($estado -notin @('healthy', 'unhealthy') -and (Get-Date) -lt $limite)

if ($estado -ne 'healthy') {
    Write-Host '--- Últimas líneas del log de db ---' -ForegroundColor Yellow
    & docker compose logs --tail 40 db
    throw "MariaDB no llegó a 'healthy' en $EsperaSegundos segundos (estado: $estado). Revisá el log anterior."
}

# La copia que lee Flyway desde el classpath se genera desde el original.
$origen = Join-Path $raiz 'database/migrations'
$destino = Join-Path $raiz 'src/main/resources/db/migration'
$destinoAbsoluto = [IO.Path]::GetFullPath($destino)
$raizAbsoluta = [IO.Path]::GetFullPath($raiz)
if (-not $destinoAbsoluto.StartsWith($raizAbsoluta, [StringComparison]::OrdinalIgnoreCase)) {
    throw "Ruta de recursos inesperada: $destinoAbsoluto"
}

$migraciones = Get-ChildItem -LiteralPath $origen -Filter 'V*.sql' -File | Sort-Object Name
if ($migraciones.Count -eq 0) {
    throw "No hay migraciones V*.sql en $origen."
}

New-Item -ItemType Directory -Path $destinoAbsoluto -Force | Out-Null
$nombresOrigen = @{}
$sincronizado = $false
foreach ($migracion in $migraciones) {
    $nombresOrigen[$migracion.Name] = $true
    $copia = Join-Path $destinoAbsoluto $migracion.Name
    $hashOrigen = (Get-FileHash -LiteralPath $migracion.FullName -Algorithm SHA256).Hash
    $hashCopia = if (Test-Path -LiteralPath $copia) {
        (Get-FileHash -LiteralPath $copia -Algorithm SHA256).Hash
    } else {
        ''
    }
    if ($hashOrigen -ne $hashCopia) {
        Copy-Item -LiteralPath $migracion.FullName -Destination $copia -Force
        $sincronizado = $true
    }
}
foreach ($vieja in Get-ChildItem -LiteralPath $destinoAbsoluto -Filter 'V*.sql' -File) {
    if (-not $nombresOrigen.ContainsKey($vieja.Name)) {
        Remove-Item -LiteralPath $vieja.FullName -Force
        $sincronizado = $true
    }
}
if ($sincronizado) {
    Write-Host '==> Copia de migraciones sincronizada en src/main/resources/db/migration.' -ForegroundColor Cyan
}

$jar = Obtener-JarEjecutable -RaizProyecto $raiz
if (-not $SinCompilar) {
    $mvnw = if (Test-Path -LiteralPath (Join-Path $raiz 'mvnw.cmd')) {
        Join-Path $raiz 'mvnw.cmd'
    } else {
        Join-Path $raiz 'mvnw'
    }
    Write-Host '==> Compilando el fat jar (mvnw -B -DskipTests package)...' -ForegroundColor Cyan
    & $mvnw -B '-DskipTests' package
    if ($LASTEXITCODE -ne 0) {
        throw "La compilación terminó con código $LASTEXITCODE. Revisá la salida de Maven."
    }
    # Se resuelve después de compilar para tomar el jar recién generado.
    $jar = Obtener-JarEjecutable -RaizProyecto $raiz
}
if (-not $jar) {
    throw "No hay ningún fat jar asistencia-*-jar-with-dependencies.jar en target. Ejecutá sin -SinCompilar para generarlo."
}
Write-Host "==> Usando $jar" -ForegroundColor Cyan

$env:DB_URL = "jdbc:mariadb://localhost:$($config['DB_PORT'])/$($config['MARIADB_DATABASE'])"
$env:DB_USER = $config['MARIADB_USER']
$env:DB_PASSWORD = $config['MARIADB_PASSWORD']

Write-Host "==> Aplicando migraciones en $env:DB_URL ..." -ForegroundColor Cyan
& java -cp $jar cl.quimicaandina.asistencia.db.Migrador
if ($LASTEXITCODE -ne 0) {
    throw "El migrador terminó con código $LASTEXITCODE. Revisá el mensaje anterior."
}

Write-Host '==> Base de datos lista.' -ForegroundColor Green
Write-Host '    Comprobación: docker compose exec db sh -c ''mariadb -u "$MARIADB_USER" -p"$MARIADB_PASSWORD" "$MARIADB_DATABASE" -e "SHOW TABLES;"'''
