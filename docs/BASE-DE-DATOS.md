# Base de datos · Química Andina

Documentación operativa del esquema `sistema_asistencia`: modelo, diccionario,
cómo levantar MariaDB con Docker, cómo aplicar migraciones, cómo resetear y qué
política seguir al cambiar el esquema.

La fuente de verdad del esquema son las migraciones versionadas de
`database/migrations/`. El archivo `database/schema-demo.sql` es un *snapshot*
del esquema final para importar la base completa en DBeaver o HeidiSQL; no se
edita a mano.

---

## 1. Decisión: migraciones versionadas con Flyway

| Pieza | Rol |
| --- | --- |
| `database/migrations/V*.sql` | Original editable. Historial ordenado e inmutable una vez aplicado. |
| `src/main/resources/db/migration/V*.sql` | Copia que Maven empaqueta en `target/classes` y en el fat jar. La sincroniza `scripts/migrate.ps1`. |
| `src/main/java/.../db/Migrador.java` | Ejecuta Flyway contra `classpath:db/migration` usando `DB_URL`, `DB_USER` y `DB_PASSWORD`. |
| `database/schema-demo.sql` | Snapshot completo (cabecera + V1..V6 concatenadas) para importación manual. |
| `flyway_schema_history` | Tabla que Flyway crea y administra dentro de `sistema_asistencia`. No editarla a mano. |

**Por qué `classpath:` y no `filesystem:`.** Flyway lee la ubicación
`classpath:db/migration`, así el mismo migrador funciona desde el IDE, desde
`target/classes` y desde el jar distribuible sin depender del directorio de
trabajo. El costo es que la copia de recursos debe estar sincronizada; por eso
`scripts/migrate.ps1` copia `database/migrations` → `src/main/resources/db/migration`
antes de compilar, y ambas rutas se versionan en Git. La copia de recursos
**nunca** se edita a mano.

El migrador es idempotente: Flyway compara la versión y el *checksum* contra
`flyway_schema_history` y no vuelve a aplicar una migración ya registrada.

Para conectar `Migrador` al arranque de la aplicación, el coordinador debe llamar
a `cl.quimicaandina.asistencia.db.Migrador.migrar()` antes de abrir el login. El
método devuelve cuántas migraciones aplicó, no imprime por consola fuera del
logger y lanza `IllegalStateException` con un mensaje accionable si falta
`DB_PASSWORD`, la base no responde o una migración falla.

---

## 2. Diagrama del esquema

```mermaid
erDiagram
    AREA ||--o{ EMPLEADO : "agrupa"
    TURNO ||--o{ EMPLEADO : "asigna"
    EMPLEADO ||--o{ REGISTRO_ASISTENCIA : "registra"

    AREA {
        int id_area PK
        varchar nombre_area UK
    }

    TURNO {
        int id_turno PK
        varchar nombre_turno UK
        time hora_entrada
        time hora_salida
    }

    FERIADO {
        int id PK
        date fecha UK
        varchar descripcion
    }

    EMPLEADO {
        int id_empleado PK
        varchar run UK
        varchar nombres
        varchar apellidos
        varchar correo UK
        varchar clave
        varchar telefono
        varchar cargo
        date fecha_contratacion
        int id_turno FK
        int id_area FK
        enum rol
        tinyint activo
    }

    REGISTRO_ASISTENCIA {
        int id_registro PK
        int id_empleado FK
        date fecha
        time hora_entrada
        time hora_salida
        enum estado_entrada
        enum estado_salida
    }

    AUDITORIA_EVENTO {
        bigint id PK
        varchar actor
        varchar accion
        varchar detalle
        timestamp creado_en
    }
```

Reglas estructurales:

- Una fila por empleado y día: `UNIQUE (id_empleado, fecha)` en
  `registro_asistencia`. La doble marcación diaria la rechaza la base.
- `empleado.id_area` y `empleado.id_turno` son `NOT NULL` con clave foránea.
- Borrar un empleado con registros está restringido (`ON DELETE RESTRICT`).
- `activo` implementa borrado lógico; los reportes filtran `activo = 1`.
- La regla de fin de semana (V4 del caso) vive en el servicio, no en la base,
  porque es una política laboral que puede cambiar.

---

## 3. Diccionario de tablas

### 3.1 `area`

| Columna | Tipo | Nulo | Descripción |
| --- | --- | --- | --- |
| `id_area` | `INT AUTO_INCREMENT` | No | Clave primaria. |
| `nombre_area` | `VARCHAR(50)` | No | Nombre único del área (`Ventas`, `Bodega`, `Administración`). |

### 3.2 `turno`

| Columna | Tipo | Nulo | Descripción |
| --- | --- | --- | --- |
| `id_turno` | `INT AUTO_INCREMENT` | No | Clave primaria. |
| `nombre_turno` | `VARCHAR(40)` | No | Nombre único del turno. |
| `hora_entrada` | `TIME` | No | Hora teórica de entrada. |
| `hora_salida` | `TIME` | No | Hora teórica de salida; `CHECK (hora_salida > hora_entrada)`. |

### 3.3 `empleado`

| Columna | Tipo | Nulo | Descripción |
| --- | --- | --- | --- |
| `id_empleado` | `INT AUTO_INCREMENT` | No | Clave primaria. |
| `run` | `VARCHAR(12)` | No | RUN chileno con dígito verificador; único. |
| `nombres` | `VARCHAR(60)` | No | Nombres. |
| `apellidos` | `VARCHAR(60)` | No | Apellidos. |
| `correo` | `VARCHAR(100)` | No | Correo de login; único. |
| `clave` | `VARCHAR(255)` | No | Hash PBKDF2; acepta SHA-256 histórico de 64 caracteres. |
| `telefono` | `VARCHAR(20)` | Sí | Teléfono de contacto. |
| `cargo` | `VARCHAR(50)` | No | Cargo del trabajador. |
| `fecha_contratacion` | `DATE` | No | Fecha de contratación. |
| `id_turno` | `INT` | No | FK → `turno.id_turno`. |
| `id_area` | `INT` | No | FK → `area.id_area`. |
| `rol` | `ENUM('ADMINISTRADOR','EMPLEADO')` | No | Rol de acceso; por defecto `EMPLEADO`. |
| `activo` | `TINYINT(1)` | No | Borrado lógico; `CHECK (activo IN (0,1))`. |

La clave se guarda como `pbkdf2$<iteraciones>$<sal base64>$<hash base64>`.
`PasswordUtil.verificar` sigue aceptando el SHA-256 hexadecimal de 64 caracteres
que usaba la versión anterior; al iniciar sesión, ese hash se reemplaza por
PBKDF2. Por eso V2 amplía la columna a `VARCHAR(255)`.

### 3.4 `registro_asistencia`

| Columna | Tipo | Nulo | Descripción |
| --- | --- | --- | --- |
| `id_registro` | `INT AUTO_INCREMENT` | No | Clave primaria. |
| `id_empleado` | `INT` | No | FK → `empleado.id_empleado`, `ON DELETE RESTRICT`. |
| `fecha` | `DATE` | No | Día de la marca; único junto con `id_empleado`. |
| `hora_entrada` | `TIME` | No | Hora real de entrada. |
| `hora_salida` | `TIME` | Sí | Hora real de salida; `NULL` = aún no marcó o la olvidó. |
| `estado_entrada` | `ENUM('PUNTUAL','ATRASADA')` | No | Calculado por el servicio según el turno. |
| `estado_salida` | `ENUM('NORMAL','ANTICIPADA')` | Sí | Calculado por el servicio; `NULL` si no hay salida. |

`CHECK (hora_salida IS NULL OR hora_salida > hora_entrada)`.

### 3.5 `feriado`

| Columna | Tipo | Nulo | Descripción |
| --- | --- | --- | --- |
| `id` | `INT AUTO_INCREMENT` | No | Clave primaria. |
| `fecha` | `DATE` | No | Fecha del feriado; única. |
| `descripcion` | `VARCHAR(120)` | No | Motivo del feriado (`Año Nuevo`, `Independencia Nacional`, etc.). |

La crea la migración V5 y siembra 16 feriados demo de 2026. El servicio
consulta esta tabla antes de aceptar una marcación de entrada o salida.

### 3.6 `flyway_schema_history`

Tabla creada y administrada por Flyway. Registra `installed_rank`, `version`,
`description`, `type`, `script`, `checksum`, `installed_by`, `installed_on`,
`execution_time` y `success`. **No se modifica a mano**: un cambio invalida el
control de checksums y el migrador se detiene.

### 3.7 Vistas de reporte

| Vista | Contenido |
| --- | --- |
| `vw_reporte_atrasos` | Entradas con `estado_entrada = 'ATRASADA'`, con RUN, nombre, fecha, hora real y turno. |
| `vw_reporte_salidas_anticipadas` | Salidas con `estado_salida = 'ANTICIPADA'`, con RUN, nombre, fecha, hora real y turno. |
| `vw_resumen_asistencia` | Por trabajador activo: días registrados, atrasos, salidas anticipadas y salidas sin marcar. |

Las vistas solo leen; se crean en V1 y no necesitan migración cuando cambian los
datos.

### 3.7 `auditoria_evento`

Creada por la migración **V6**. Registra accesos y mutaciones administrativas;
la aplicación solo inserta y nunca actualiza ni borra estas filas.

| Columna | Tipo | Nulo | Descripción |
| --- | --- | --- | --- |
| `id` | `BIGINT AUTO_INCREMENT` | No | Clave primaria. |
| `actor` | `VARCHAR(120)` | No | Correo de quien actúa; `sistema` si no hay actor explícito. |
| `accion` | `VARCHAR(60)` | No | `LOGIN_EXITOSO`, `LOGIN_FALLIDO`, `EMPLEADO_CREADO`, `EMPLEADO_MODIFICADO` o `EMPLEADO_DESACTIVADO`. |
| `detalle` | `VARCHAR(500)` | Sí | Contexto del evento (rol, RUN, área, turno, motivo del fallo). Nunca guarda claves ni hashes. |
| `creado_en` | `TIMESTAMP` | Sí | Fecha y hora del evento; por defecto `CURRENT_TIMESTAMP`. |

La tabla no tiene clave foránea contra `empleado`: la auditoría debe conservarse
aunque la persona se desactive y el actor puede ser un correo que no llegó a
autenticarse.

---

## 4. Índices y restricciones

| Tabla | Objeto | Definición |
| --- | --- | --- |
| `area` | `UNIQUE` | `nombre_area` |
| `turno` | `UNIQUE` | `nombre_turno` |
| `turno` | `CHECK` | `chk_turno_horario (hora_salida > hora_entrada)` |
| `empleado` | `UNIQUE` | `run`, `correo` |
| `empleado` | Índices | `idx_empleado_area (id_area)`, `idx_empleado_turno (id_turno)` |
| `empleado` | `CHECK` | `chk_empleado_activo (activo IN (0,1))` |
| `empleado` | FK | `fk_empleado_area`, `fk_empleado_turno` |
| `registro_asistencia` | `UNIQUE` | `uk_registro_empleado_fecha (id_empleado, fecha)` |
| `registro_asistencia` | Índice | `idx_registro_fecha (fecha)` |
| `registro_asistencia` | `CHECK` | `chk_registro_horario (hora_salida IS NULL OR hora_salida > hora_entrada)` |
| `registro_asistencia` | FK | `fk_registro_empleado` (`ON DELETE RESTRICT`, `ON UPDATE CASCADE`) |
| `feriado` | `UNIQUE` | `fecha` |

---

## 5. Cómo levantar la base con Docker

Requisitos: Docker Desktop en ejecución (el daemon debe responder) y PowerShell 7.

```powershell
# 1. Crear el archivo local de variables (está ignorado por Git).
Copy-Item .env.example .env

# 2. Levantar MariaDB 11.4 en http://localhost:3307.
docker compose up -d db

# 3. Esperar a que el healthcheck diga "healthy".
docker compose ps

# 4. Aplicar las migraciones versionadas con Flyway.
.\scripts\migrate.ps1
```

`docker compose up -d db` crea la base vacía `sistema_asistencia`; las tablas,
las vistas y los datos demo llegan en el paso 4. El contenedor publica
`3307:3306` para no chocar con un MariaDB local en el 3306.

Salida real de la verificación (2026-11-28):

```text
NAME              IMAGE          COMMAND                  SERVICE   CREATED          STATUS                    PORTS
qui-docker-db-1   mariadb:11.4   "docker-entrypoint.s…"   db        57 seconds ago   Up 55 seconds (healthy)   0.0.0.0:3307->3306/tcp, [::]:3307->3306/tcp
```

```text
2026-11-28 21:01:35.209 INFO  o.f.core.internal.command.DbMigrate - Migrating schema `sistema_asistencia` to version "1 - esquema inicial"
2026-11-28 21:01:35.333 INFO  o.f.core.internal.command.DbMigrate - Migrating schema `sistema_asistencia` to version "2 - password length"
2026-11-28 21:01:35.408 INFO  o.f.core.internal.command.DbMigrate - Migrating schema `sistema_asistencia` to version "3 - indices y reglas"
2026-11-28 21:01:35.920 INFO  o.f.core.internal.command.DbMigrate - Migrating schema `sistema_asistencia` to version "4 - datos demo"
2026-11-28 21:01:35.982 INFO  o.f.core.internal.command.DbMigrate - Successfully applied 4 migrations to schema `sistema_asistencia`, now at version v4 (execution time 00:00.567s)
```

### 5.1 Adminer (perfil `tools`)

```powershell
docker compose --profile tools up -d adminer
```

Abrí <http://localhost:8081>, elegí el motor **MariaDB**, servidor `db`, usuario
y clave de `.env`, base `sistema_asistencia`.

### 5.2 Comprobar tablas, datos y versiones

```powershell
docker compose exec db sh -c 'mariadb -u "$MARIADB_USER" -p"$MARIADB_PASSWORD" "$MARIADB_DATABASE" -e "SHOW TABLES; SELECT COUNT(*) AS empleados FROM empleado; SELECT COUNT(*) AS areas FROM area; SELECT COUNT(*) AS turnos FROM turno; SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank;"'
```

Salida esperada después de V6 (2026-11-29):

```text
Tables_in_sistema_asistencia
area
auditoria_evento
empleado
feriado
flyway_schema_history
registro_asistencia
turno
vw_reporte_atrasos
vw_reporte_salidas_anticipadas
vw_resumen_asistencia
empleados
25
areas
3
turnos
4
version  description        success
1        esquema inicial    1
2        password length    1
3        indices y reglas   1
4        datos demo         1
5        feriados           1
6        auditoria eventos  1
```

Los datos demo traen 3 áreas, 4 turnos, 25 empleados ficticios y 16 feriados de
2026; **no** siembran marcaciones de asistencia ni eventos de auditoría. Desde
V5 la consulta anterior también lista `feriado` y desde V6 lista
`auditoria_evento`; `flyway_schema_history` termina en la versión 6. Las
cuentas de demostración usan la clave `demo12345`:

| Rol | Correo |
| --- | --- |
| Administrador | `admin@example.com` |
| Trabajador | `empleado01@example.com` |

---

## 6. Cómo migrar

### 6.1 Camino recomendado: `scripts/migrate.ps1`

```powershell
.\scripts\migrate.ps1
```

El script, en orden:

1. Valida que exista `.env` y las variables `MARIADB_*` y `DB_PORT`.
2. Comprueba que el daemon de Docker responda y ejecuta `docker compose up -d db`.
3. Espera el estado `healthy` (hasta 120 s por defecto; `-EsperaSegundos N`).
4. Sincroniza `database/migrations` → `src/main/resources/db/migration`.
5. Compila el fat jar (`.\mvnw.cmd -B -DskipTests package`).
6. Ejecuta `Migrador` con `DB_URL`, `DB_USER` y `DB_PASSWORD` del `.env`.

Opciones:

```powershell
# No recompilar: usar el jar ya generado en target/.
.\scripts\migrate.ps1 -SinCompilar

# Dar más tiempo al primer arranque del contenedor.
.\scripts\migrate.ps1 -EsperaSegundos 180
```

### 6.2 Comando exacto sin el script

```powershell
.\mvnw.cmd -B -DskipTests package

$env:DB_URL = 'jdbc:mariadb://localhost:3307/sistema_asistencia'
$env:DB_USER = 'asistencia'
$env:DB_PASSWORD = '<la misma MARIADB_PASSWORD de .env>'

# Sin el script hay que ubicar el fat jar: su nombre lleva la versión del pom.
$jar = (Get-ChildItem target\asistencia-*-jar-with-dependencies.jar |
        Sort-Object LastWriteTime | Select-Object -Last 1).FullName
java -cp $jar cl.quimicaandina.asistencia.db.Migrador
```

`Migrador` usa por defecto `jdbc:mariadb://localhost:3306/sistema_asistencia` y
el usuario `asistencia`; `DB_PASSWORD` es obligatoria y no tiene valor por
defecto. Con el MariaDB de `docker compose`, que publica el 3307, hay que
definir `DB_URL` igual que para la aplicación. Si la base no responde, el
proceso termina con código 1 y un mensaje que indica la URL y el comando de
Docker a revisar.

Podés ejecutarlo dos veces seguidas: la segunda debe informar
`La base ya estaba al día: no había migraciones pendientes.` y devolver 0.

### 6.3 Conectar la aplicación

La aplicación (`Conexion`) lee `DB_URL`, `DB_USER` y `DB_PASSWORD` del entorno o
de propiedades JVM (`-Ddb.url=...`, `-Ddb.user=...`, `-Ddb.password=...`).
Para el contenedor de este repositorio:

```powershell
$env:DB_URL = 'jdbc:mariadb://localhost:3307/sistema_asistencia'
$env:DB_USER = 'asistencia'
$env:DB_PASSWORD = '<la misma MARIADB_PASSWORD de .env>'
.\scripts\run.ps1
```

> La URL por defecto de `Conexion` es
> `jdbc:mariadb://localhost:3306/sistema_asistencia`. Con Docker hay que definir
> `DB_URL` para apuntar al 3307; sin esa variable la aplicación intentaría el
> 3306.

---

## 7. Cómo resetear

```powershell
# Detener y borrar el contenedor, la red y el volumen de datos.
docker compose down -v

# Si además levantaste Adminer (perfil tools), incluí el perfil:
docker compose --profile tools down -v

# Volver a empezar desde cero.
docker compose up -d db
.\scripts\migrate.ps1
```

`docker compose down` sin `-v` conserva el volumen `datos-db` y los datos entre
reinicios. `down -v` es destructivo: elimina la base completa. Un `down` sin
`--profile tools` no elimina el contenedor de Adminer; por eso el reset completo
con herramientas usa `docker compose --profile tools down -v`.

### 7.1 Importar el snapshot manualmente

`database/schema-demo.sql` es una alternativa para una base **nueva** y sin
Flyway (por ejemplo, una instalación histórica):

```powershell
mariadb -h 127.0.0.1 -P 3307 -u root -p
```

```sql
source database/schema-demo.sql
```

No importes el snapshot en una base que después vaya a migrar con Flyway: el
esquema ya existe pero `flyway_schema_history` no, y Flyway se detiene con
`Found non-empty schema(s) ... without schema history table`. Para ese caso,
reseteá con `docker compose down -v` y usá `scripts/migrate.ps1`.

---

## 8. Política de cambios de esquema

1. **Una migración nueva por cambio.** Si hay que agregar una tabla, columna,
   índice, `CHECK` o dato, se crea `database/migrations/V7__descripcion_breve.sql`
   (y la siguiente, `V8`, etc.). El nombre va en `snake_case`, sin espacios.
2. **Nunca editar una migración ya aplicada.** Flyway guarda el checksum en
   `flyway_schema_history`; si el archivo cambia, el migrador falla con
   `Migration checksum mismatch`. En desarrollo, la solución es `down -v` y
   volver a migrar; en una base con datos, se corrige con otra migración.
3. **El SQL debe ser compatible con MariaDB 11.4.** Nada de sintaxis exclusiva de
   MySQL 8 (por ejemplo, `CHECK` con funciones no soportadas o columnas
   `JSON` con operadores MySQL).
4. **Orden y datos.** Las migraciones se aplican en orden lexicográfico de
   versión. Los `INSERT` de demo van en `V4` y en `V5` (feriados); una migración
   nueva no debe asumir datos que no existan en cualquier instalación.
5. **Sincronizar la copia de recursos.** Después de crear o editar una migración
   en `database/migrations`, ejecutá `.\scripts\migrate.ps1` (o copiá el archivo a
   `src/main/resources/db/migration`) y commiteá ambas rutas. Verificá que los
   hashes coincidan:

   ```powershell
   Get-FileHash database\migrations\V6__*.sql, src\main\resources\db\migration\V6__*.sql
   ```

6. **Regenerar el snapshot.** `database/schema-demo.sql` debe reflejar V1..Vn.
   Se regenera concatenando las migraciones en orden debajo de la cabecera
   (`CREATE DATABASE IF NOT EXISTS` + `USE`). No contiene `flyway_schema_history`
   porque es para importación manual, no para Flyway. `SchemaMigrationsTest`
   se ejecuta con `.\mvnw.cmd -B test` y falla si las versiones no son
   consecutivas, si la copia de recursos no coincide o si el snapshot no es la
   concatenación exacta de las migraciones.
7. **Revisar antes de aplicar.** En bases con datos, comprobá que las reglas
   nuevas se cumplan. Ejemplos para V3:

   ```sql
   SELECT id_empleado, fecha, COUNT(*) FROM registro_asistencia
   GROUP BY id_empleado, fecha HAVING COUNT(*) > 1;
   SELECT * FROM turno WHERE hora_salida <= hora_entrada;
   SELECT * FROM registro_asistencia
   WHERE hora_salida IS NOT NULL AND hora_salida <= hora_entrada;
   SELECT * FROM empleado WHERE activo NOT IN (0, 1);
   ```

8. **No hay rollback automático.** Flyway no deshace migraciones. Para volver
   atrás en desarrollo, `down -v` y volver a migrar; en producción, una
   migración compensatoria planificada.

---

## 9. Solución de problemas

| Síntoma | Causa probable | Acción |
| --- | --- | --- |
| `El daemon de Docker no responde` | Docker Desktop cerrado | Abrirlo, esperar y reintentar. |
| `MariaDB no llegó a 'healthy'` | Puerto 3307 ocupado o volumen corrupto | Revisar `docker compose logs --tail 50 db`; probar `down -v`. |
| `No se pudo conectar a la base de datos` | Contenedor apagado, puerto o clave incorrectos | `docker compose ps`, revisar `.env` y `DB_PORT`. |
| `Falta la variable de entorno DB_PASSWORD` | Se ejecutó el migrador sin `.env` | Usar `scripts/migrate.ps1` o exportar la clave. |
| `Migration checksum mismatch` | Se editó una migración ya aplicada | Revertir el cambio y crear una migración nueva; en desarrollo, `down -v`. |
| `Found non-empty schema(s)` | Se importó el snapshot o una base vieja sin historial | `down -v`, migrar con Flyway; no importar el snapshot en una base Flyway. |
| La aplicación no ve las tablas | `DB_URL` apunta al 3306 o a otra base | Definir `DB_URL=jdbc:mariadb://localhost:3307/sistema_asistencia`. |
