# Runbook de operación · Química Andina

Guía para soporte, DBA y administración del sistema de control de asistencia.
Cubre la operación diaria, la configuración de conexión, los respaldos y la
restauración, los fallos de Flyway, el diagnóstico del pool de conexiones y de la
interfaz Swing, y el procedimiento de reactivación de cuentas.

> **Alcance.** Está escrito para la instalación de escritorio con Java 21 y
> MariaDB 11.4 que describe [ARCHITECTURE.md](ARCHITECTURE.md). El detalle del
> esquema y del entorno Docker está en [BASE-DE-DATOS.md](BASE-DE-DATOS.md); las
> decisiones de diseño están en `docs/adr/`.
>
> **Convenciones.** Los comandos suponen PowerShell 7, la raíz del repositorio
> como directorio de trabajo y Docker Compose v2 para el entorno local. En una
> instalación con MariaDB nativo, reemplazá `docker compose exec ...` por el
> cliente `mariadb`/`mariadb-dump` del servidor y usá las mismas variables.
> **Nunca ejecutes `docker compose down -v` en producción**: borra el volumen de
> datos.

## 0. Índice de urgencias

| Situación | Ir a |
| --- | --- |
| La aplicación no abre o muestra un error de base de datos | [3](#3-configuración-de-conexión) y [7](#7-flyway-fallos-y-checksum-mismatch) |
| La migración falla al arrancar | [7](#7-flyway-fallos-y-checksum-mismatch) |
| La ventana queda congelada o "No responde" | [9](#9-congelamiento-de-la-interfaz-edt) |
| El sistema dice que una persona no puede entrar | [10](#10-bloqueo-de-contraseña-y-reactivación-de-cuentas) |
| Hay que respaldar antes de un cambio | [5](#5-respaldos) |
| Hay que restaurar una base o un respaldo | [6](#6-restauración) |
| MariaDB rechaza conexiones o el pool está agotado | [8](#8-pool-de-conexiones-y-diagnóstico-hikaricp) |
| Sospecha de incidente de seguridad | [11](#11-procedimientos-de-emergencia) y [SECURITY.md](../SECURITY.md) |

## 1. Sistema, componentes y responsabilidades

| Componente | Dónde vive | Qué administra |
| --- | --- | --- |
| Aplicación de escritorio | PC de oficina o quiosco, JDK 21, fat jar | Login, portal del trabajador, panel de administración, reportes, migraciones al arrancar. |
| MariaDB 11.4 | Servidor de la red local o instancia local | Base `sistema_asistencia`, tablas, vistas, `flyway_schema_history`, tabla de auditoría. |
| Docker Compose | Solo entorno local o de pruebas | MariaDB reproducible en el puerto `DB_PORT` (por defecto `3307`), Adminer opcional. |
| Archivos del repositorio | Equipo de soporte | `database/migrations` es la fuente de verdad del esquema; `src/main/resources/db/migration` es la copia que empaqueta Maven. |

Variables y secretos relevantes:

| Variable | Obligatoria | Uso |
| --- | --- | --- |
| `DB_URL` | Recomendada siempre | URL JDBC de la base. Si falta, hay valores por defecto distintos entre la aplicación y el migrador. |
| `DB_USER` | Recomendada | Usuario de base de la aplicación (por defecto `asistencia`). |
| `DB_PASSWORD` | Sí | Clave del usuario de base. No tiene valor por defecto. |
| `SKIP_MIGRATIONS` | No | `true` evita que la aplicación aplique Flyway al arrancar; solo si un DBA administra el esquema. |
| `LOG_LEVEL` | No | Nivel de SLF4J/Logback (`INFO` por defecto, `DEBUG` para diagnóstico). |
| `MARIADB_ROOT_PASSWORD`, `MARIADB_DATABASE`, `MARIADB_USER`, `MARIADB_PASSWORD`, `DB_PORT` | Solo Compose | Credenciales y puerto del contenedor local. Se leen de `.env`. |

Roles de soporte:

- **Administrador de RRHH:** crea, modifica, desactiva y reactiva cuentas; no
  toca la base directamente.
- **Soporte de aplicación:** diagnostica login, interfaz y errores de conexión;
  escala a DBA cuando el problema es de base o de migraciones.
- **DBA:** respaldos, restauración, migraciones, locks, conexiones y permisos.
- **Responsable de seguridad:** incidentes de cuentas, accesos y datos personales.

Los datos de empleados y marcas son datos personales. No los copies a tickets,
chats ni equipos compartidos. Los respaldos y volcados deben viajar cifrados y con
acceso restringido.

## 2. Preparación del puesto

Requisitos del entorno local:

- JDK 21 (`java -version`).
- Docker Desktop con el daemon respondiendo para el entorno de desarrollo.
- PowerShell 7.
- El repositorio con `mvnw.cmd`, `docker-compose.yml`, `.env.example` y
  `scripts/migrate.ps1`.

Comprobaciones:

```powershell
java -version
.\mvnw.cmd -version
docker version
docker compose version
```

Si es la primera vez:

```powershell
Copy-Item .env.example .env
# Editar .env con valores locales; nunca confirmar .env en Git.
```

`.env` está ignorado por Git. No pongas credenciales reales en `README.md`,
tickets, capturas ni variables de un script versionado.

## 3. Configuración de conexión

### 3.1 Orden de resolución

La aplicación (`Conexion`) resuelve cada valor en este orden:

1. Propiedad JVM: `-Ddb.url=...`, `-Ddb.user=...`, `-Ddb.password=...`.
2. Variable de entorno: `DB_URL`, `DB_USER`, `DB_PASSWORD`.
3. Valor por defecto del código.

`Conexion` resuelve `URL` y `USUARIO` al crear el pool (en la primera conexión),
y la clave en esa misma creación. Si cambiás `DB_URL` o `DB_USER`, reiniciá la
aplicación para que el próximo pool use los valores nuevos; no alcanza con
volver al login.

`Migrador` lee **solo variables de entorno** (`DB_URL`, `DB_USER`,
`DB_PASSWORD`); no lee `-Ddb.*`. Para migrar desde consola, exportá las variables
en la misma sesión de PowerShell.

> **Cuidado con los valores por defecto.** El código trae defaults distintos:
> `Conexion.url()` apunta por defecto a
> `jdbc:mariadb://localhost:3306/sistema_asistencia`,
> mientras que `Migrador.URL_POR_DEFECTO` apunta a
> `jdbc:mariadb://localhost:3307/sistema_asistencia`. Definí siempre `DB_URL`
> para no migrar una base y abrir otra.

### 3.2 Variables para la sesión

```powershell
$env:DB_URL    = 'jdbc:mariadb://localhost:3307/sistema_asistencia'
$env:DB_USER   = 'asistencia'
$env:DB_PASSWORD = Read-Host 'DB_PASSWORD' -MaskInput
```

Para una base remota, usá el host y el puerto reales. Si el servidor exige TLS:

```powershell
$env:DB_URL = 'jdbc:mariadb://db.interna:3306/sistema_asistencia?sslMode=verify-full&connectTimeout=5000&socketTimeout=30000&tcpKeepAlive=true'
```

No uses `sslMode=trust` en producción ni aceptes certificados sin validar. La CA
de la empresa debe estar en el truststore de la JVM.

### 3.3 Arrancar la aplicación y el migrador

Aplicación:

```powershell
# El script resuelve el fat jar más reciente de target; no fija la versión.
.\scripts\run.ps1
```

Migrador suelto (sin abrir la interfaz):

```powershell
$jar = (Get-ChildItem target\asistencia-*-jar-with-dependencies.jar |
        Sort-Object LastWriteTime | Select-Object -Last 1).FullName
java -cp $jar cl.quimicaandina.asistencia.db.Migrador
```

El jar versionado queda en `target\asistencia-<versión>-jar-with-dependencies.jar`;
los scripts lo ubican solos, así que subir la versión en `pom.xml` no obliga a
editar los comandos.

El arranque normal de `Principal` ejecuta `Migrador.migrar()` antes de abrir el
login, salvo que se indique `-Dmigrar=false` o `SKIP_MIGRATIONS=true`. Es
idempotente: si la base está al día, no aplica nada. `SKIP_MIGRATIONS` es una
medida de contingencia cuando el DBA ya administró el esquema; no es una forma de
"saltear" una migración fallida.

### 3.4 Verificar conectividad

```powershell
Test-NetConnection localhost -Port 3307
docker compose ps
docker compose exec -T db sh -c 'mariadb -u"$MARIADB_USER" -p"$MARIADB_PASSWORD" "$MARIADB_DATABASE" -e "SELECT 1;"'
```

En una base remota, reemplazá `localhost:3307` por el host y puerto reales. Si
`Test-NetConnection` falla, el problema es red/firewall/VPN antes que la
aplicación.

### 3.5 Errores de configuración frecuentes

| Mensaje o síntoma | Causa probable | Acción |
| --- | --- | --- |
| `Falta la variable de entorno DB_PASSWORD` | Se ejecutó el migrador sin la clave. | Exportar `DB_PASSWORD` o usar `scripts/migrate.ps1`. |
| `No se pudo conectar a la base de datos en ...` | Contenedor apagado, URL/puerto incorrecto o base inexistente. | Revisar `docker compose ps`, `.env`, `DB_URL`; sección 3.4. |
| `Access denied for user 'asistencia'@...` | Usuario o clave de base incorrectos, o permisos insuficientes. | Corregir `DB_USER`/`DB_PASSWORD`; el DBA revisa grants. |
| `Unknown database 'sistema_asistencia'` | La base no existe o `DB_URL` apunta a otro nombre. | Crear/migrar la base correcta; no crear una vacía "por si acaso". |
| `Communications link failure` | Red, firewall, VPN o MariaDB caído. | `Test-NetConnection`, logs de MariaDB, escalar a red/DBA. |
| `Migration checksum mismatch` | Migración aplicada editada o copia de recursos distinta. | Sección 7. |
| `El daemon de Docker no responde` | Docker Desktop cerrado. | Abrir Docker Desktop y reintentar. |
| `MariaDB no llegó a 'healthy'` | Puerto ocupado, volumen corrupto o poca memoria. | `docker compose logs --tail 100 db`; evaluar `down -v` solo en desarrollo. |

No escribas la clave en la línea de comandos (`-p...`) en un equipo compartido:
queda en el historial y en la lista de procesos. Usá variables de entorno,
`Read-Host -MaskInput` o el gestor de secretos de la empresa.

## 4. Operación diaria

### 4.1 Arranque local

```powershell
docker compose up -d db
docker compose ps
.\scripts\migrate.ps1
.\scripts\run.ps1
```

Esperá a que `docker compose ps` muestre `healthy` antes de migrar. El script
`migrate.ps1` levanta la base si hace falta, sincroniza las migraciones, compila
el jar y ejecuta `Migrador` con las credenciales de `.env`.

### 4.2 Detención

```powershell
# Cerrar la aplicación primero (ventana o Ctrl+C en la consola).
docker compose stop db      # conserva el volumen y los datos
docker compose down         # detiene y elimina el contenedor; conserva el volumen
# docker compose down -v   # ¡DESTRUCTIVO! borra el volumen datos-db
```

No uses `down -v` como "reinicio rápido" fuera de un entorno descartable.

### 4.3 Salud de la base y de la aplicación

```powershell
docker compose ps
docker compose logs --tail 100 db
```

Comprobaciones SQL útiles:

```sql
SHOW TABLES;
SELECT COUNT(*) AS empleados FROM empleado;
SELECT COUNT(*) AS registros FROM registro_asistencia;
SELECT version, description, success, installed_on
FROM flyway_schema_history
ORDER BY installed_rank;
```

La aplicación registra por consola con Logback. Para diagnóstico temporal:

```powershell
$env:LOG_LEVEL = 'DEBUG'
.\scripts\run.ps1
```

No dejes `DEBUG` en producción: puede exponer detalles de SQL y datos. Si
necesitás conservar la salida:

```powershell
New-Item -ItemType Directory -Force .\logs | Out-Null
.\scripts\run.ps1 *> "logs\asistencia-$(Get-Date -Format yyyyMMdd-HHmmss).log"
```

### 4.4 Cuentas de demostración

La base demo trae `admin@example.com` y `empleado01@example.com` con la clave
`demo12345`. Son ficticias. Nunca las uses en una instalación real ni dejes esas
cuentas activas en producción.

## 5. Respaldos

### 5.1 Qué respaldar

- La base completa `sistema_asistencia`, incluida `flyway_schema_history` y
  `auditoria_evento`. Un respaldo sin el historial de Flyway no sirve para una
  restauración normal.
- El archivo `.env` o el secreto equivalente, **por separado** y cifrado. El
  respaldo de la base no incluye las credenciales de la aplicación.
- La versión del jar y el commit desplegado, para saber qué esquema y qué código
  corresponde al respaldo.
- Los logs de la aplicación y de MariaDB según la política de retención, fuera del
  mismo disco.

### 5.2 Política mínima sugerida

Ajustá estos valores a la política de la empresa y a la criticidad del sistema:

| Tipo | Frecuencia | Retención | Ubicación |
| --- | --- | --- | --- |
| Diario | Una vez por día, fuera del horario de marcaciones | 30 días | Disco distinto del servidor. |
| Semanal | Una vez por semana | 12 semanas | Copia fuera del sitio. |
| Mensual | Una vez por mes | 12 meses | Almacenamiento cifrado con acceso restringido. |
| Antes de cada migración o release | Manual | Hasta validar el cambio | Igual que el diario. |

Definí con el negocio el RPO (cuánto dato se puede perder) y el RTO (cuánto puede
tardar la restauración). Con un respaldo diario, el RPO es de hasta 24 horas; si
eso no alcanza, hacen falta respaldos más frecuentes o binlogs de MariaDB.

### 5.3 Respaldo lógico con `mariadb-dump`

Se ejecuta con el contenedor arriba y sin transacciones DDL en curso. No requiere
detener la aplicación si solo hay InnoDB y se usa `--single-transaction`, pero para
un cambio de esquema conviene detener las marcaciones o hacerlo en una ventana de
mantenimiento.

```powershell
$marca = Get-Date -Format 'yyyyMMdd-HHmmss'
New-Item -ItemType Directory -Force .\backups | Out-Null

docker compose exec -T db sh -c 'mariadb-dump -u"$MARIADB_USER" -p"$MARIADB_PASSWORD" --single-transaction --quick --skip-lock-tables --routines --triggers --default-character-set=utf8mb4 "$MARIADB_DATABASE" > /tmp/sistema_asistencia.sql'

docker compose cp db:/tmp/sistema_asistencia.sql ".\backups\sistema_asistencia-$marca.sql"
docker compose exec -T db rm -f /tmp/sistema_asistencia.sql
```

El volcado no lleva `--databases`, así que no incluye `CREATE DATABASE` ni `USE`;
se restaura indicando la base destino. Eso evita que un archivo de otro entorno
sobrescriba una base distinta por accidente.

Verificación mínima:

```powershell
$archivo = ".\backups\sistema_asistencia-$marca.sql"
Get-Item $archivo | Select-Object Length, LastWriteTime
Get-Content $archivo -TotalCount 25
Select-String -Path $archivo -Pattern 'Dump completed' | Select-Object -Last 1
(Get-FileHash $archivo -Algorithm SHA256).Hash
```

El archivo debe tener un tamaño coherente, contener `CREATE TABLE` y terminar con
`Dump completed`. Si el archivo está vacío o cortado, no lo consideres un
respaldo.

Para reducir espacio:

```powershell
Compress-Archive -Path $archivo -DestinationPath "$archivo.zip"
```

Cifrá el archivo y copialo fuera del servidor con la herramienta aprobada por la
empresa. No lo dejes en la carpeta `backups` del repositorio ni en un equipo
compartido.

### 5.4 Respaldo del volumen (alternativa)

Si el DBA prefiere una copia física, se puede detener MariaDB y archivar el
volumen:

```powershell
$volumen = docker volume ls --format '{{.Name}}' |
  Where-Object { $_ -like '*_datos-db' } | Select-Object -First 1
if (-not $volumen) { throw 'No encontré el volumen datos-db. Revisá `docker volume ls`.' }
Write-Host "Volumen a respaldar: $volumen"
docker compose stop db
docker run --rm -v "${volumen}:/datos:ro" -v "${PWD}\backups:/backup" alpine `
  tar czf "/backup/datos-db-$(Get-Date -Format yyyyMMdd-HHmmss).tgz" -C /datos .
docker compose start db
```

El nombre del volumen depende del proyecto de Compose; el comando lo busca en
lugar de asumirlo. Esta copia es menos portable que el volcado lógico, no se puede
inspeccionar tan fácil y no sirve si la versión de MariaDB cambia. El respaldo
lógico sigue siendo el método principal.

### 5.5 Verificación de respaldos

Un respaldo no verificado no es un respaldo. Como mínimo:

- Revisar que el archivo exista, tenga tamaño y termine con `Dump completed`.
- Una vez por mes (o por trimestre, según criticidad), restaurarlo en una base
  descartable y consultar conteos e historial de Flyway.
- Registrar la fecha, el responsable y el resultado de la prueba.
- Alertar si un respaldo diario no se generó.

## 6. Restauración

### 6.1 Antes de restaurar

1. Confirmá el alcance: restauración completa, recuperación de una tabla o
   corrección puntual. Para una tabla o filas, es preferible restaurar en una base
   descartable y extraer lo necesario; no importes tablas sueltas en producción sin
   revisar claves foráneas.
2. Abrí una ventana de mantenimiento y detené la aplicación y cualquier cliente
   (Adminer, scripts, otra PC) para que no haya escrituras durante la restauración.
3. Tomá un respaldo de seguridad de la base actual, aunque esté dañada. Puede
   servir para recuperar datos posteriores al respaldo que vas a restaurar.
4. Verificá el archivo que vas a restaurar: fecha, tamaño, hash y que el volcado
   haya terminado bien.
5. Confirmá la versión de esquema del respaldo (`flyway_schema_history`) y la
   versión del jar que se va a usar. Un jar viejo contra un esquema nuevo puede
   fallar.

### 6.2 Restauración completa en el entorno Compose

```powershell
# 1. Levantar la base y esperar healthy.
docker compose up -d db
docker compose ps

# 2. Recrear la base vacía (destructivo: ya tomaste el respaldo de seguridad).
docker compose exec -T db sh -c 'mariadb -u root -p"$MARIADB_ROOT_PASSWORD" -e "DROP DATABASE IF EXISTS sistema_asistencia; CREATE DATABASE sistema_asistencia CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"'

# 3. Copiar el volcado y restaurarlo.
docker compose cp .\backups\sistema_asistencia-AAAAmmdd-HHmmss.sql db:/tmp/restore.sql
docker compose exec -T db sh -c 'mariadb -u root -p"$MARIADB_ROOT_PASSWORD" sistema_asistencia < /tmp/restore.sql'
docker compose exec -T db rm -f /tmp/restore.sql
```

Si el volcado incluye `CREATE DATABASE`/`USE` (por ejemplo, porque se generó con
`--databases`), no ejecutes el `DROP/CREATE` a ciegas: revisá el archivo y
adaptá el destino. El procedimiento de este repositorio genera volcados sin esas
sentencias.

### 6.3 Verificación posterior

```sql
SHOW TABLES;
SELECT COUNT(*) FROM empleado;
SELECT COUNT(*) FROM registro_asistencia;
SELECT version, description, success, installed_on
FROM flyway_schema_history
ORDER BY installed_rank;
CHECK TABLE registro_asistencia;
```

Comprobá:

- Que estén todas las tablas y vistas esperadas, incluidas `feriado` y
  `auditoria_evento` si el respaldo es de una versión con V5/V6.
- Que `flyway_schema_history` no tenga filas con `success = 0`.
- Que los conteos tengan sentido respecto del respaldo.
- Que la aplicación abra, el login funcione y un reporte de solo lectura muestre
  datos. No hagas marcaciones de prueba en producción; si necesitás probar el
  flujo, usá una base descartable.

Después de restaurar, comunicá el fin de la ventana, revisá los logs de la
aplicación y registrá el incidente y el respaldo usado.

### 6.4 Prueba de restauración en un contenedor descartable

Nunca pruebes la restauración directamente sobre producción. Un contenedor
separado evita sorpresas:

```powershell
$env:RESTORE_ROOT = Read-Host 'Clave root del contenedor de prueba' -MaskInput

docker run --rm -d --name qui-restore-test `
  -e MARIADB_ROOT_PASSWORD=$env:RESTORE_ROOT `
  -e MARIADB_DATABASE=sistema_asistencia `
  -e MARIADB_USER=asistencia `
  -e MARIADB_PASSWORD=asistencia `
  mariadb:11.4

# Esperar a que responda (máximo 2 minutos).
$listo = $false
for ($i = 0; $i -lt 60 -and -not $listo; $i++) {
  Start-Sleep -Seconds 2
  docker exec qui-restore-test healthcheck.sh --connect --innodb_initialized
  $listo = ($LASTEXITCODE -eq 0)
}
if (-not $listo) {
  docker logs --tail 100 qui-restore-test
  throw 'El contenedor de prueba no llegó a estar listo.'
}

docker cp .\backups\sistema_asistencia-AAAAmmdd-HHmmss.sql qui-restore-test:/tmp/restore.sql
docker exec qui-restore-test sh -c 'mariadb -u root -p"$MARIADB_ROOT_PASSWORD" sistema_asistencia < /tmp/restore.sql'
docker exec qui-restore-test sh -c 'mariadb -u root -p"$MARIADB_ROOT_PASSWORD" sistema_asistencia -e "SELECT COUNT(*) FROM empleado; SELECT version, success FROM flyway_schema_history ORDER BY installed_rank;"'
docker rm -f qui-restore-test
```

El contenedor de prueba no publica puertos al host y se elimina al terminar. Usá
una clave temporal.

### 6.5 Fallos de restauración

| Error | Causa probable | Acción |
| --- | --- | --- |
| `ERROR 1044`/`1045` | Clave root o permisos incorrectos. | Verificar `MARIADB_ROOT_PASSWORD`; no seguir probando claves a ciegas. |
| `ERROR 1007 (HY000): Can't create database ... already exists` | El volcado trae `CREATE DATABASE` y la base ya existe. | Revisar el archivo; recrear la base vacía o quitar el `CREATE` según corresponda. |
| `ERROR 1217 (23000): Foreign key constraint` | Volcado incompleto o restauración de tablas sueltas con FKs. | Restaurar el volcado completo; para tablas sueltas, hacerlo en una base descartable y con orden de FKs. |
| `ERROR 1114`/`ERROR 28` | Disco lleno. | Liberar espacio; no reintentar sobre el mismo disco sin margen. |
| Caracteres corruptos (`Ã`, `?`) | Charset/cliente distinto de `utf8mb4`. | Restaurar con `--default-character-set=utf8mb4`; revisar la conexión. |
| `Found non-empty schema(s) ... without schema history table` al arrancar | Se restauró un snapshot sin `flyway_schema_history`. | No iniciar la aplicación; restaurar el historial o planificar una línea base con DBA (sección 7). |

## 7. Flyway: fallos y checksum mismatch

### 7.1 Cómo funciona en este sistema

- La fuente de verdad es `database/migrations/V*.sql`.
- `scripts/migrate.ps1` copia esos archivos a
  `src/main/resources/db/migration`; Maven los empaqueta en el fat jar.
- `Migrador` ejecuta Flyway contra `classpath:db/migration` con
  `baselineOnMigrate(false)`. Flyway compara versión y checksum contra
  `flyway_schema_history` y no vuelve a aplicar una migración registrada.
- `Principal` llama a `Migrador.migrar()` antes de abrir el login. Si falla,
  muestra un diálogo y no abre la interfaz.
- No hay rollback automático. Flyway no deshace una migración.

Reglas de oro:

1. Una migración aplicada es inmutable. No la edites.
2. No edites `flyway_schema_history` a mano.
3. No edites la copia de `src/main/resources/db/migration` a mano; se sincroniza
   desde `database/migrations`.
4. Antes de migrar en producción, tomá un respaldo.
5. Un cambio nuevo se hace con una migración nueva (`V7`, `V8`, ...), no
   reescribiendo una anterior.

### 7.2 Primer diagnóstico

1. **Capturá el error completo.** El diálogo muestra un resumen; la consola o el
   log tiene la causa. Anotá versión, fecha, URL y acción que lo disparó.
2. **Descartá configuración.** Revisá `DB_URL`, `DB_USER`, `DB_PASSWORD`,
   `docker compose ps` y `SELECT 1` (sección 3.4).
3. **Consultá el historial:**

   ```powershell
   docker compose exec -T db sh -c 'mariadb -u"$MARIADB_USER" -p"$MARIADB_PASSWORD" "$MARIADB_DATABASE" -e "SELECT installed_rank, version, description, script, checksum, success, installed_on FROM flyway_schema_history ORDER BY installed_rank;"'
   ```

4. **Revisá la copia de recursos y el árbol Git:**

   ```powershell
   git status --short
   Get-ChildItem database\migrations\V*.sql | Sort-Object Name |
     ForEach-Object { '{0}  {1}' -f $_.Name, (Get-FileHash $_.FullName -Algorithm SHA256).Hash }
   Get-ChildItem src\main\resources\db\migration\V*.sql | Sort-Object Name |
     ForEach-Object { '{0}  {1}' -f $_.Name, (Get-FileHash $_.FullName -Algorithm SHA256).Hash }
   ```

5. **Decidí si es desarrollo o una base con datos.** En desarrollo, un entorno
   descartable se puede resetear. En producción, no borres el volumen ni edites
   el historial sin respaldo y aprobación del DBA.

### 7.3 `Migration checksum mismatch`

**Qué significa.** Flyway calculó un checksum distinto para una versión ya
registrada. La causa habitual es que se editó una migración ya aplicada, que la
copia de recursos no coincide con el original, que se cambió el final de línea o
que se ejecutó un jar construido con otra rama.

**Desarrollo con datos descartables:**

```powershell
docker compose down -v   # borra el volumen datos-db
docker compose up -d db
.\scripts\migrate.ps1
```

Esto deja la base limpia y vuelve a aplicar V1..Vn. Nunca lo hagas en producción.

**Base con datos:**

1. Compará el archivo actual con el que se aplicó:

   ```powershell
   git diff -- database/migrations
   git log -p -- database/migrations/V5__feriados.sql
   ```

2. Si el archivo se editó por error, restaurá el contenido original desde Git.
   La copia de recursos se regenera con `scripts/migrate.ps1`.
3. Si el cambio era necesario, **no modifiques la migración aplicada**: creá una
   migración nueva que haga el cambio de forma segura sobre el esquema existente.
4. Si el DBA confirma que el cambio de checksum es intencional y el esquema ya
   está en el estado correcto, se puede evaluar `flyway repair` con Flyway CLI
   (actualiza el historial, no ejecuta SQL de negocio). No está envuelto en
   `Migrador`; requiere revisión, respaldo y registro del cambio. No lo uses para
   "arreglar" una migración que todavía no se aplicó correctamente.
5. Volvé a ejecutar el migrador y verificá el historial.

### 7.4 Migración fallida

Cuando una migración falla, Flyway deja una fila con `success = 0` y las
siguientes ejecuciones se detienen. En MariaDB, el DDL no es transaccional: una
migración puede haber dejado tablas o columnas a medio crear.

- **Desarrollo:** `docker compose down -v`, volver a migrar.
- **Producción con datos:** no reintentes a ciegas. Inspeccioná el esquema, el
  historial y el SQL fallido. Si el cambio parcial es reversible, el DBA lo
  revierte; si no, se restaura el respaldo previo a la migración. Después se
  corrige el SQL en una migración nueva (si no llegó a aplicarse) o se repara el
  historial con `flyway repair` **solo** cuando el esquema quedó en el estado que
  Flyway espera. Documentá todo en el ticket.

### 7.5 Otros errores de Flyway

| Error | Causa | Acción |
| --- | --- | --- |
| `Found non-empty schema(s) ... without schema history table` | Se importó `schema-demo.sql` o una base vieja sin historial. | Desarrollo: `down -v` y migrar. Producción: no habilitar `baselineOnMigrate` a ciegas; restaurar el historial o planificar una línea base con DBA. |
| `Detected resolved migration not applied to database` / versión fuera de orden | Se agregó una versión menor a la actual o se renombró una aplicada. | No renombres migraciones aplicadas; creá la siguiente versión. En desarrollo, resetear. |
| `Detected failed migration` | Hay una fila con `success = 0`. | Ver 7.4. |
| `Invalid version` / versión duplicada | Dos archivos con la misma versión o nombre inválido. | Renombrar el archivo **antes** de aplicarlo; si ya se aplicó, crear una versión nueva. |
| `Access denied` durante migración | El usuario no tiene permisos DDL. | Usar la cuenta de migración correcta o pedir grants al DBA; no usar `root` para la aplicación. |
| `Too many connections` | Aplicación y migrador compitiendo por conexiones. | Cerrar la aplicación antes de migrar; sección 8. |
| `No space left on device` | Disco lleno en MariaDB. | Liberar espacio; verificar el volumen; no reintentar sin margen. |
| `Lock wait timeout exceeded` | Otra sesión tiene un lock. | Revisar `SHOW PROCESSLIST` e `INNODB_TRX`; esperar o cancelar la consulta con aprobación; no reinicies la base. |

### 7.6 Procedimiento de release con migraciones

1. Congelar marcaciones o abrir ventana de mantenimiento.
2. Tomar respaldo lógico (sección 5) y verificar el archivo.
3. Desplegar el jar y las migraciones nuevas (ambas rutas, con el script de
   sincronización).
4. Ejecutar `.\scripts\migrate.ps1` o el `Migrador` con las variables correctas.
5. Verificar `flyway_schema_history`: última versión, `success = 1`, sin fallos.
6. Abrir la aplicación, hacer login y consultar un reporte de solo lectura.
7. Revisar logs y comunicar el fin de la ventana.

Si la migración falla, no abras la aplicación "igual": `Principal` no lo hará si
la migración es obligatoria, y forzar `SKIP_MIGRATIONS` puede dejar el código
contra un esquema incompatible.

**Rollback.** No hay rollback automático. Opciones, en orden de preferencia:
migración compensatoria que deshaga el cambio; restaurar el respaldo previo si el
cambio fue destructivo; volver a un jar anterior solo si el esquema sigue siendo
compatible. Cualquier opción se planifica antes de aplicar, no después.

## 8. Pool de conexiones y diagnóstico HikariCP

### 8.1 Estado actual del código

En la versión de referencia, `Conexion` usa `DriverManager` y abre/cierra una
conexión por operación. HikariCP está declarado en `pom.xml` (6.3.3) pero no se
inicializa en `Conexion`, así que no hay un pool Hikari activo. Verificalo en el
build que estás operando:

```powershell
Select-String -Path src\main\java\cl\quimicaandina\asistencia\dao\Conexion.java -Pattern 'Hikari|DriverManager'
```

Si no aparece `HikariDataSource`, los mensajes de Hikari no existen en los logs y
el agotamiento de conexiones es del MariaDB, no de un pool. Si el build consolidado
activa un `HikariDataSource`, aparecen líneas como `HikariPool-1 - Starting...` y
`HikariPool-1 - Start completed`.

### 8.2 Síntomas y causas

| Síntoma | Causa probable | Acción |
| --- | --- | --- |
| `Connection is not available, request timed out after 30000ms` | Pool agotado, consultas largas o leak. | Revisar processlist, pool y consultas lentas; no reiniciar la base como primera medida. |
| `Apparent connection leak detected` | Una conexión no se cerró; el umbral de leak detection se superó. | Buscar `Connection` sin try-with-resources; revisar el DAO de la operación; capturar thread dump. |
| `ERROR 1040 (08004): Too many connections` | `max_connections` del servidor alcanzado. | Ver sección 8.3; cerrar clientes, corregir leaks, ajustar límite con capacidad. |
| `ERROR 1045 (28000): Access denied` | Credenciales o grants. | No es un problema de pool; corregir usuario/clave/permisos. |
| `Communications link failure` | Red, firewall, MariaDB caído o timeout. | `Test-NetConnection`; logs del servidor; revisar timeout JDBC. |
| `Threads_connected` alto y `Threads_running` bajo | Muchas conexiones idle (pool grande o leak). | Revisar duración, pool y cierres; bajar `minimumIdle` si hay pool. |
| `Threads_running` alto | Consultas costosas o locks. | Processlist, planes, índices; limitar rango de reportes. |

### 8.3 Diagnóstico en MariaDB

```sql
SHOW VARIABLES LIKE 'max_connections';
SHOW VARIABLES LIKE 'wait_timeout';
SHOW STATUS LIKE 'Threads_connected';
SHOW STATUS LIKE 'Threads_running';
SHOW STATUS LIKE 'Aborted_connects';
SHOW FULL PROCESSLIST;

SELECT ID, USER, HOST, DB, COMMAND, TIME, STATE, LEFT(INFO, 200) AS INFO
FROM information_schema.PROCESSLIST
WHERE DB = 'sistema_asistencia'
ORDER BY TIME DESC;
```

Buscá conexiones de la aplicación con `TIME` alto, estado
`Waiting for table metadata lock`, `Waiting for lock` o consultas de reportes sin
rango. Para transacciones y locks:

```sql
SELECT * FROM information_schema.INNODB_TRX ORDER BY trx_started;
SHOW ENGINE INNODB STATUS;
```

`SHOW ENGINE INNODB STATUS` es grande; mirá `LATEST DETECTED DEADLOCK` y
`TRANSACTIONS`. No ejecutes `KILL` sobre una conexión sin identificar la consulta
y sin aprobación: podés interrumpir una migración o una marcación.

```sql
KILL QUERY <id>;       -- cancela la consulta, deja la conexión
KILL CONNECTION <id>;  -- cierra la conexión
```

### 8.4 Configuración si Hikari está activo

Si el build usa `HikariDataSource`, revisá estos valores (los nombres son los de
Hikari; el proyecto puede exponerlos como propiedades o constantes):

| Parámetro | Valor de partida | Por qué |
| --- | --- | --- |
| `maximumPoolSize` | 5–10 por instancia de escritorio | Más conexiones no aceleran si la base es el cuello de botella; el total de todas las instancias debe quedar por debajo de `max_connections`. |
| `minimumIdle` | 1–2 | No mantener conexiones idle innecesarias en una app de escritorio. |
| `connectionTimeout` | 5–10 s para la UI | Un timeout de 30 s se siente como una ventana congelada; mejor fallar y mostrar un mensaje. |
| `idleTimeout` | 10–15 min | Libera conexiones inactivas. |
| `maxLifetime` | 30 min | Debe ser menor que `wait_timeout` de MariaDB (por defecto 8 h) para reciclar conexiones antes de que el servidor las corte. |
| `leakDetectionThreshold` | 20 s o más | Ayuda a detectar conexiones no cerradas; un valor menor que la consulta más larga genera falsos positivos. |
| `validationTimeout` | 5 s | No colgar la validación de una conexión. |
| `poolName` | `asistencia-pool` | Facilita leer los logs y el JMX. |

Si no hay pool, `DriverManager.setLoginTimeout(10)` limita el login JDBC, pero no
el tiempo de una consulta. Los timeouts de socket se configuran en la URL
(`connectTimeout`, `socketTimeout`).

### 8.5 Plan de acción ante agotamiento

1. Confirmá si hay pool o no (8.1).
2. Medí `Threads_connected`, `Threads_running` y la lista de procesos (8.3).
3. Identificá consultas largas o locks; resolvé la causa (índice, rango de fechas,
   consulta que falta, bloqueo de migración).
4. Revisá leaks: cada `Connection`, `PreparedStatement` y `ResultSet` debe estar en
   try-with-resources. Un leak se ve como `Threads_connected` que sube y no baja
   después de la operación.
5. Si hay pool, ajustá `maximumPoolSize`/`connectionTimeout` con criterio y
   reiniciá la aplicación; no cambies el pool y la base al mismo tiempo.
6. Si `max_connections` está en el límite, el DBA puede subirlo con capacidad
   disponible. No es una solución si hay leaks o consultas sin índice.
7. Reiniciar MariaDB es el último recurso: corta todas las conexiones, puede
   perder transacciones en curso y borra evidencia. Si hay que hacerlo, respaldá y
   documentá primero.

## 9. Congelamiento de la interfaz (EDT)

### 9.1 Síntomas

- La ventana muestra "No responde", no repinta y no atiende clics.
- El cursor de espera queda fijo o el botón parece no responder.
- El proceso Java sigue vivo y consume CPU o está bloqueado en I/O.
- Al cabo de un tiempo, la operación termina y la ventana vuelve, a veces con el
  resultado de un clic que la persona creía perdido.

El EDT es el hilo que pinta Swing. Si una operación JDBC, un hash PBKDF2 o una
espera de pool corre en ese hilo, la ventana no puede repintarse. El diseño
correcto está en [ADR 0008](adr/0008-swingworker-fuera-del-edt.md).

### 9.2 Primeros 60 segundos

1. No cierres la aplicación de inmediato: si podés, capturá evidencia.
2. Anotá la hora, la persona, la acción (login, reporte, marcación) y el mensaje.
3. Revisá la base y la red (sección 8.3 y `Test-NetConnection`).
4. Tomá un thread dump del proceso Java.

```powershell
Get-Process java | Select-Object Id, CPU, WorkingSet, MainWindowTitle, StartTime

# Elegí la ruta de jcmd según el entorno.
$jcmd = if ($env:JAVA_HOME) {
  Join-Path $env:JAVA_HOME 'bin\jcmd.exe'
} else {
  Join-Path (Split-Path (Get-Command java).Source -Parent) 'jcmd.exe'
}
& $jcmd -l
```

Elegí el PID de la aplicación (no el de Maven) y generá el dump. Los bloques
siguientes se ejecutan en la misma sesión de PowerShell, donde ya quedó definido
`$jcmd`:

```powershell
New-Item -ItemType Directory -Force .\diagnostico | Out-Null
$pidApp = Read-Host 'PID de la aplicación Java'
& $jcmd $pidApp Thread.print -l > ".\diagnostico\edt-$(Get-Date -Format yyyyMMdd-HHmmss).txt"
```

También sirve `jstack <PID>`, si está disponible. Adjuntá el archivo al ticket;
no lo pegues completo si contiene datos personales.

### 9.3 Leer el thread dump

Buscá el hilo `"AWT-EventQueue-0"` y su stack. Ejemplos de causas:

- `java.net.SocketInputStream.read`, `org.mariadb.jdbc...` o
  `java.sql.DriverManager.getConnection`: JDBC en el EDT.
- `com.zaxxer.hikari.pool.HikariPool.getConnection`: espera de pool en el EDT.
- `cl.quimicaandina.asistencia.util.PasswordUtil...` o `PBKDF2`: login calculando
  el hash en el EDT.
- `javax.swing.SwingWorker.get` o `FutureTask.get` dentro del EDT: alguien espera
  el resultado de una tarea desde el hilo de interfaz; es un error de diseño.
- `Object.wait` en un diálogo modal: hay un diálogo abierto esperando una acción;
  puede ser normal, pero revisá si se abrió desde un hilo de trabajo.

Si el stack del EDT está limpio, la ventana puede estar esperando un lock del
modelo de tablas o un repintado; revisá también los hilos de `SwingWorker` y los
de conexión.

### 9.4 Causas frecuentes y acciones

| Causa | Señal | Acción |
| --- | --- | --- |
| Login con PBKDF2 (600.000 iteraciones) | EDT en `PasswordUtil`; CPU alta por unos segundos. | Es esperable; el login debe ser asíncrono (ADR 0008). No bajes iteraciones sin decisión de seguridad. |
| Reporte grande o sin rango | EDT en JDBC; `Threads_running` alto. | Acotar fechas, revisar índices, ejecutar el reporte por `TareasUI`; no ejecutarlo en el EDT. |
| Lock de base | `Waiting for table metadata lock` o `Waiting for lock`. | Identificar la transacción; esperar o cancelar con aprobación; no reiniciar la base. |
| Pool agotado | EDT en `HikariPool.getConnection` o timeout de conexión. | Sección 8; corregir consultas/leaks; ajustar pool. |
| Red lenta o DNS | EDT en socket; `Test-NetConnection` lento. | Revisar VPN, firewall, host; agregar `connectTimeout`/`socketTimeout`; no esperar 30 s en la UI. |
| `SwingWorker.get()` en el EDT | Stack con `FutureTask.get` en `AWT-EventQueue-0`. | Corregir la vista: usar callbacks en `done()`, nunca bloquear el EDT. |
| Diálogo modal abierto desde un hilo de trabajo | Stack en `Object.wait`/`JOptionPane`. | Mostrar diálogos solo en el EDT; revisar `TareasUI`. |
| GC/heap | Pausas largas, CPU alta, `GC.heap_info` con presión. | Revisar `jcmd <PID> GC.heap_info`; ajustar `-Xmx` con evidencia; no adivinar. |

### 9.5 Recuperación inmediata

- Si la ventana lleva pocos minutos y la base responde, esperá a que termine la
  operación; matar el proceso puede dejar una marcación a medias.
- Si lleva más de 5 minutos, hay riesgo de duplicados o la persona necesita
  operar, capturá el thread dump y los logs, y reiniciá la aplicación.
- Después de reiniciar, verificá que no haya doble entrada/salida ni reportes
  inconsistentes; revisá la sección 10 y el historial de la base.
- No reinicies MariaDB para "descongelar" Swing: el problema suele estar en el
  cliente o en una consulta, y el reinicio afecta a todas las sesiones.

### 9.6 Prevención

- Todo JDBC/servicio pesado debe pasar por `TareasUI` (ADR 0008).
- Acotar los reportes por fecha y agregar índices cuando corresponda.
- Configurar timeouts de conexión y socket en `DB_URL`.
- Revisar el pool y los leaks (sección 8).
- Medir con `LOG_LEVEL=DEBUG` en un entorno de prueba, no en producción de forma
  permanente.
- Probar con una base remota lenta antes de desplegar cambios de reportes.

## 10. Bloqueo de contraseña y reactivación de cuentas

### 10.1 Cómo autentica el sistema

El login es local contra `empleado`: correo y clave. La clave se guarda como
PBKDF2 (`pbkdf2$...`); un SHA-256 hexadecimal de 64 caracteres se acepta solo para
cuentas históricas y se migra en el primer login correcto. `empleado.activo = 0`
es un borrado lógico: conserva el historial y bloquea el login.

Limitaciones actuales, documentadas en [SECURITY.md](../SECURITY.md):

- No hay bloqueo automático por intentos fallidos ni límite de frecuencia.
- No hay autoservicio de recuperación de clave.
- No hay MFA ni caducidad de sesión.
- No hay una pantalla para que la persona cambie su propia clave; la asigna o
  restablece el administrador.

Por eso, cuando alguien dice "estoy bloqueado", en la práctica suele ser una
cuenta desactivada, una clave olvidada/incorrecta, un correo mal escrito o un
problema de base. No hay un contador de intentos que consultar.

### 10.2 Mensajes y significado

| Mensaje en la interfaz | Causa | Acción |
| --- | --- | --- |
| `El correo ingresado no esta registrado en el sistema.` | Correo mal escrito o cuenta inexistente. | Verificar el correo con la persona; si corresponde, crear la cuenta con autorización de RRHH. |
| `El usuario esta desactivado. Contacte al administrador.` | `empleado.activo = 0`. | Procedimiento de reactivación (10.5). |
| `La clave es incorrecta.` | Clave distinta o hash que no verifica. | Restablecer la clave (10.4). |
| `No se pudo preparar la base de datos...` al abrir | Flyway o conexión. | Secciones 3 y 7; no es un bloqueo de la cuenta. |
| `Access denied for user 'asistencia'@...` | Credenciales de base de la aplicación. | DBA; no es la clave de la persona. |
| `Too many connections` | Límite de conexiones. | Sección 8. |

Un mensaje específico ayuda a soporte, pero también permite enumerar correos.
Es una limitación aceptada del diseño actual, no un indicio de ataque por sí solo.

### 10.3 Triaje de una cuenta

1. Pedí el correo exacto y el mensaje literal; no pidas la clave.
2. Verificá la identidad de la persona por el canal de RRHH antes de cambiar una
   cuenta.
3. Consultá la fila (lectura, sin exponer el hash):

   ```sql
   SELECT id_empleado, run, correo, rol, activo, id_area, id_turno,
          CASE
            WHEN clave LIKE 'pbkdf2$%' THEN 'PBKDF2'
            WHEN clave REGEXP '^[0-9a-fA-F]{64}$' THEN 'SHA256'
            ELSE 'OTRO'
          END AS formato_clave
   FROM empleado
   WHERE correo = '<correo>';
   ```

   Usá Adminer o un cliente con acceso restringido; no dejes el RUN ni el correo
   en el ticket. No selecciones la columna `clave` completa salvo que sea
   imprescindible; el formato alcanza para el triaje.

4. Clasificá:

   - `activo = 0`: reactivación.
   - `activo = 1` y clave incorrecta: restablecimiento.
   - `rol` incorrecto: corregir en administración, con autorización.
   - `formato_clave = OTRO` o columna vacía: restablecer; no intentes "reparar" el
     hash a mano.
   - `formato_clave = SHA256`: es histórico; el primer login correcto lo migra.
   - Sin fila: cuenta inexistente o correo distinto.

5. Si el login falla para todas las personas, no es una cuenta: revisá base,
   migraciones, red y pool (secciones 3, 7 y 8).

### 10.4 Restablecer una clave

Procedimiento preferido, desde la aplicación:

1. Ingresá como administrador.
2. Abrí **Gestión de Usuarios**, seleccioná la persona y **Editar**.
3. Escribí una clave nueva (mínimo 8 caracteres por la validación actual;
   recomendado 12 o más), confirmala y guardá.
4. Verificá que aparezca el mensaje de éxito y que la persona pueda iniciar
   sesión. No leas, muestres ni envíes el hash.
5. Entregá la clave por un canal seguro (en persona o por el procedimiento de la
   empresa); no la envíes por correo/chat en texto plano ni la dejes en un ticket.

Si no hay interfaz disponible, la contingencia es generar el hash con
`PasswordUtil` y actualizarlo con un cliente SQL, con aprobación del DBA y registro
en el ticket. Es un procedimiento excepcional: evita la auditoría normal, expone
el hash en la sesión y puede dejar la clave en el historial. La opción preferida
sigue siendo la aplicación. Nunca escribas una clave en texto plano en la base ni
reemplaces el hash por SHA-256.

Después de un restablecimiento:

- Si la cuenta tenía un hash SHA-256, el login correcto lo migra a PBKDF2.
- Si el login sigue fallando con la clave nueva, verificá que se guardó el hash
  correcto (`clave LIKE 'pbkdf2$%'`), que el correo es el mismo y que la cuenta
  está activa.
- Si el cambio se hizo por un incidente, revisá `auditoria_evento` y los registros
  de la cuenta, y considerá rotar otras credenciales.

### 10.5 Reactivar una cuenta

La reactivación es un cambio administrativo, no un botón de "desbloquear" de
soporte. Requiere autorización de RRHH y, si la baja fue por seguridad, del
responsable de seguridad.

**Precondiciones:**

- Identidad verificada y autorización registrada.
- Motivo de la desactivación conocido; si fue por incidente, incidente cerrado o
  medidas de seguridad completadas.
- Datos laborales actuales: área, turno y rol correctos.
- No hay otra cuenta con el mismo correo/RUN (las restricciones únicas lo impiden,
  pero conviene revisar antes de modificar).

**Procedimiento con la aplicación:**

1. Ingresá como administrador.
2. **Gestión de Usuarios** → seleccioná la persona desactivada → **Editar**.
3. Marcá la casilla **Activo** y guardá.
4. Verificá en la tabla que la columna **Activo** muestre **Sí**.
5. Pedile a la persona que inicie sesión; si no puede, revisá 10.3/10.4.

En builds anteriores a la corrección de la deuda #13, la casilla "Activo" podía no
persistirse en el `UPDATE`. Si después de guardar la fila sigue en `0`, no insistas
con la interfaz: usá el servicio `ServicioUsuarios.activarEmpleado(id)` del build
consolidado o el procedimiento SQL de contingencia, y verificá el resultado.

**Contingencia SQL** (solo con aprobación y ticket; preferir la aplicación):

```sql
UPDATE empleado
SET activo = 1
WHERE id_empleado = <id_numérico>;
```

Verificá que afectó exactamente una fila y que `activo = 1`; nunca uses un
`UPDATE` masivo por área, turno o correo. Si la tabla de auditoría existe, el
evento esperado es `REACTIVAR_EMPLEADO`; si el cambio se hizo por SQL, dejá el
registro en el ticket y avisá al DBA.

**Verificación posterior:**

```sql
SELECT id_empleado, correo, rol, activo, id_area, id_turno
FROM empleado
WHERE id_empleado = <id_numérico>;

SELECT fecha_hora, id_actor, accion, id_empleado_afectado, detalle
FROM auditoria_evento
WHERE id_empleado_afectado = <id_numérico>
ORDER BY fecha_hora DESC
LIMIT 10;
```

La segunda consulta solo aplica si V6 (`auditoria_evento`) está instalada. Si no
hay evento y el cambio se hizo por la aplicación, revisá el log de auditoría; si
se hizo por SQL, documentalo.

**Si la cuenta se desactivó por un incidente de seguridad:**

- No la reactives hasta cerrar el incidente.
- Rotá la clave antes de reactivar; revisá los accesos y registros.
- Revisá `auditoria_evento` y los logs de MariaDB; preservá evidencia.
- Notificá según [SECURITY.md](../SECURITY.md).

### 10.6 Bloqueo de la cuenta de base de datos

Si MariaDB rechaza la conexión de la aplicación con `Access denied`, no es el
login de una persona. El DBA debe revisar:

```sql
SELECT User, Host FROM mysql.user WHERE User = 'asistencia';
SHOW CREATE USER 'asistencia'@'<host>';
```

Si la cuenta de base está bloqueada, vencida o sin grants, se corrige con la
política del servidor (`ALTER USER`/`SET PASSWORD` según la versión y el mecanismo
de autenticación). No ejecutes comandos de desbloqueo de memoria: verificá la
versión y la causa con el DBA. `Too many connections` (1040) es un problema de
límite, no de clave; sección 8.

### 10.7 Prevención

- Usá cuentas individuales; no compartas `admin@example.com` ni claves demo.
- Exigí claves largas y únicas; el mínimo actual es de 8 caracteres.
- Restringí el acceso a MariaDB y a los respaldos; la aplicación usa un solo
  usuario JDBC con permisos amplios sobre la base.
- Revisá periódicamente las cuentas activas y las que deberían estar inactivas.
- Monitoreá `auditoria_evento` y los logs; la aplicación bloquea el correo quince
  minutos después de cinco intentos fallidos y registra cada intento.
- Recordá que el bloqueo vive en memoria del proceso: reiniciar la aplicación lo
  libera, y no hay desbloqueo administrativo separado. Si se agrega un almacén
  compartido, definí primero el proceso de desbloqueo y autoservicio.

## 11. Procedimientos de emergencia

### 11.1 MariaDB no responde

1. `docker compose ps` y `docker compose logs --tail 100 db` (o el servicio del
   servidor).
2. `Test-NetConnection <host> -Port <puerto>`.
3. Si el contenedor está detenido, `docker compose up -d db`; si está unhealthy,
   revisar disco, memoria y logs antes de reiniciar.
4. Si hay corrupción o el volumen no monta, no borres el volumen: restaurar desde
   el último respaldo verificado (sección 6), con el DBA.
5. Comunicar la ventana de mantenimiento y no permitir marcaciones hasta validar
   la restauración.

### 11.2 Disco lleno

- MariaDB puede fallar con `ERROR 1114`/`ERROR 28`.
- Liberar espacio en el volumen y en el host; revisar `docker system df` en
  desarrollo.
- No borres tablas ni el historial de Flyway para "hacer lugar".
- Programar limpieza de logs y respaldos viejos según la política.

### 11.3 Desactivación masiva accidental

- Detener la aplicación y las escrituras.
- No hacer un `UPDATE` masivo de reactivación sin identificar las filas
  afectadas.
- Tomar respaldo del estado actual; reconstruir la lista de personas desde los
  registros de auditoría, tickets o el respaldo anterior.
- Si hay respaldo reciente y pérdida de datos aceptable, restaurar; si no,
  reactivar una por una con autorización y registrar cada cambio.

### 11.4 La aplicación no arranca después de una migración

- No usar `SKIP_MIGRATIONS=true` como solución permanente.
- Capturar el error y seguir la sección 7.
- Si el esquema quedó a medias, restaurar el respaldo previo o completar la
  migración con el DBA; no abrir la aplicación contra un esquema incierto.

### 11.5 Incidente de seguridad

Seguir [SECURITY.md](../SECURITY.md): rotar credenciales, desactivar cuentas
comprometidas, preservar evidencia, evaluar notificación y documentar. No borres
logs ni eventos de auditoría durante la investigación.

## 12. Mantenimiento y checklist

### Diario

- [ ] Respaldo generado, con tamaño y `Dump completed` verificados.
- [ ] Espacio libre suficiente en el servidor y en el destino de respaldos.
- [ ] MariaDB healthy; sin errores repetidos en el log.
- [ ] Aplicación abre y un login de prueba funciona.
- [ ] Sin procesos de reporte anormalmente largos ni crecimiento de conexiones.

### Semanal

- [ ] Revisar logs de la aplicación y de MariaDB.
- [ ] Revisar `Threads_connected`/`Threads_running` y consultas lentas.
- [ ] Revisar cuentas activas/inactivas y altas pendientes.
- [ ] Revisar eventos administrativos en `auditoria_evento`, si V6 está aplicada.
- [ ] Confirmar que los respaldos se copiaron fuera del servidor.

### Mensual

- [ ] Prueba de restauración en un entorno descartable.
- [ ] Revisar el calendario de feriados del mes siguiente y del año.
- [ ] Revisar usuarios que ya no trabajan y deben desactivarse.
- [ ] Revisar capacidad de disco y crecimiento de `registro_asistencia` y
      `auditoria_evento`.
- [ ] Revisar dependencias y avisos de seguridad del repositorio.

### Trimestral / anual

- [ ] Rotar credenciales de base según la política.
- [ ] Revisar retención de respaldos, auditoría y logs.
- [ ] Probar el procedimiento de recuperación ante desastre.
- [ ] Actualizar el calendario oficial de feriados del año siguiente con una
      migración nueva (no editar V5).
- [ ] Revisar índices y tiempos de los reportes con datos representativos.

### Antes de un release

- [ ] Respaldo verificado y ventana comunicada.
- [ ] Migraciones nuevas revisadas y sincronizadas a ambas rutas.
- [ ] `schema-demo.sql` regenerado si cambió el esquema.
- [ ] Pruebas unitarias, H2 y MariaDB/Testcontainers en verde (ADR 0009).
- [ ] Plan de rollback/compensación definido.
- [ ] Después: verificar `flyway_schema_history`, login, reporte de solo lectura y
      logs.

## 13. Referencias

- [Arquitectura](ARCHITECTURE.md) · [Base de datos](BASE-DE-DATOS.md) · [Pruebas](PRUEBAS.md) · [Guía de usuario](GUIA-USUARIO.md)
- [ADR 0002 · JDBC sin ORM](adr/0002-jdbc-sin-orm.md) · [ADR 0003 · Reglas en el servicio](adr/0003-reglas-de-negocio-en-servicio.md) · [ADR 0004 · PBKDF2](adr/0004-pbkdf2-para-contrasenas.md)
- [ADR 0006 · Turnos y feriados](adr/0006-reglas-por-turno-y-calendario-feriados.md) · [ADR 0007 · Reportes y auditoría](adr/0007-servicio-reportes-tipado-y-auditoria.md)
- [ADR 0008 · SwingWorker fuera del EDT](adr/0008-swingworker-fuera-del-edt.md) · [ADR 0009 · Pruebas con MariaDB real](adr/0009-pruebas-integracion-mariadb-testcontainers.md)
- [Seguridad](../SECURITY.md) · [Contribución](../CONTRIBUTING.md) · [Script de migración](../scripts/migrate.ps1)
- [Flyway · documentación](https://documentation.red-gate.com/flyway) · [MariaDB · respaldo y restauración](https://mariadb.com/kb/en/backup-and-restore-overview/)
