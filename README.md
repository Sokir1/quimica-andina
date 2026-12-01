# Química Andina · Control de asistencia

[Read this README in English](README.en.md).

![Java 21](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Maven](https://img.shields.io/badge/build-Maven-C71A36?logo=apachemaven&logoColor=white)
![MariaDB 11](https://img.shields.io/badge/database-MariaDB%2011-003545?logo=mariadb&logoColor=white)
![Swing](https://img.shields.io/badge/UI-Swing-315c45)
[![CI](https://github.com/Sokir1/quimica-andina/actions/workflows/ci.yml/badge.svg)](https://github.com/Sokir1/quimica-andina/actions/workflows/ci.yml)
![Licencia MIT](https://img.shields.io/badge/licencia-MIT-3c873a)

Aplicación de escritorio en Java Swing para registrar la entrada y la salida del personal de Química Andina y consultar atrasos, salidas anticipadas e inasistencias sobre MariaDB.

> Proyecto de portafolio con datos ficticios. Las cuentas, RUN y registros incluidos en `database/schema-demo.sql` no corresponden a personas reales.

## Capturas

| Inicio de sesión | Portal del trabajador |
| --- | --- |
| ![Inicio de sesión](docs/screenshots/login.png) | ![Portal del trabajador](docs/screenshots/trabajador.png) |

| Administración · Empleados | Administración · Registros |
| --- | --- |
| ![Administración de empleados](docs/screenshots/admin-empleados.png) | ![Registros de asistencia](docs/screenshots/admin-registros.png) |

![Inicio de sesión en tema oscuro](docs/screenshots/login-oscuro.png)

Las imágenes se generan con `cl.quimicaandina.asistencia.ui.Capturas` en modo headless, a partir de los paneles de contenido y datos de demostración.

## Qué resuelve

El sistema reemplaza la planilla de asistencia manual por un flujo con reglas explícitas. Cada trabajador inicia sesión con su correo, marca su entrada y su salida, y el sistema decide el estado de cada marca. El área de Recursos Humanos administra a las personas, sus áreas, sus turnos y consulta reportes.

Las reglas del caso están implementadas en `ServicioAsistencia`:

| Regla | Qué controla | Comportamiento |
| --- | --- | --- |
| **V1** | Doble marcación de entrada | Si ya existe un registro del trabajador para la fecha, rechaza la segunda entrada. |
| **V2** | Salida sin entrada | Si no hay entrada registrada ese día, rechaza la salida. |
| **V3** | Doble marcación de salida | Si la salida ya fue registrada, rechaza una segunda salida. |
| **V4** | Fin de semana | Rechaza entradas y salidas sábado y domingo; la jornada es de lunes a viernes. |
| **V5** | Atraso | Una entrada después de la **hora de entrada de su turno** queda como `ATRASADA`; exactamente a esa hora queda `PUNTUAL`. Sin turno asignado se usa 09:30:00. |
| **V6** | Salida anticipada | Una salida antes de la **hora de salida de su turno** queda como `ANTICIPADA`; exactamente a esa hora queda `NORMAL`. Sin turno asignado se usa 17:30:00. |
| **Calendario** | Feriados | Rechaza entradas y salidas en las fechas registradas en la tabla `feriado` (migración V5). |

Además, el sistema confirma cada marcación con fecha, hora y estado (V7 en el código), y exige que la salida sea posterior a la entrada.

V5 y V6 se calculan con el turno asignado al trabajador (`turno.hora_entrada` y `turno.hora_salida`). Si no tiene turno, se conservan los umbrales históricos de 09:30:00 y 17:30:00. Los feriados se consultan en la tabla `feriado`; la migración V5 incluye 16 feriados demo de 2026.

El login usa un mensaje genérico ante cualquier fallo y bloquea temporalmente el correo después de cinco intentos fallidos (quince minutos). Los accesos y las altas, modificaciones o desactivaciones de personas quedan registrados en `auditoria_evento`. Los reportes se consultan con métodos tipados de `ServicioReportes`, que aceptan un rango opcional de fechas.

## Arquitectura

```mermaid
flowchart TB
    subgraph Presentacion["Presentación (Swing)"]
        Login["VentanaLogin"]
        Admin["VentanaAdmin"]
        Trabajador["VentanaTrabajador"]
    end

    subgraph Negocio["Servicio (reglas de negocio)"]
        SA["ServicioAsistencia"]
        SU["ServicioUsuarios"]
        SR["ServicioReportes"]
        SAD["ServicioAuditoria"]
    end

    subgraph Persistencia["Acceso a datos (JDBC)"]
        DAO["Interfaces DAO + implementaciones JDBC"]
        Conexion["Conexion"]
    end

    DB[("MariaDB<br/>sistema_asistencia")]

    Login --> SU
    Admin --> SU
    Admin --> SR
    Trabajador --> SA
    SA --> DAO
    SU --> DAO
    SU --> SAD
    SAD --> DAO
    SR --> DAO
    DAO --> Conexion
    Conexion --> DB
```

La regla de dependencia es descendente: la interfaz conoce servicios y modelos; los servicios conocen interfaces DAO y modelos; las implementaciones JDBC conocen SQL y MariaDB; los modelos no dependen de ninguna capa. La interfaz no escribe SQL: los reportes pasan por `ServicioReportes` con métodos tipados, y `ServicioUsuarios` audita accesos y mutaciones con `ServicioAuditoria`. No hay dependencias inversas desde datos hacia interfaz.

El detalle de capas, el modelo de datos, las secuencias y las decisiones está en [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Cómo ejecutarlo

### Requisitos

- **JDK 21** o superior. El `pom.xml` fija `maven.compiler.release` en 21.
- **MariaDB 11** (el esquema usa sintaxis compatible con MariaDB 10.4 o superior).
- **PowerShell** en Windows para los comandos `.\mvnw.cmd`; en Linux o macOS se usa `./mvnw`.
- **Docker Desktop** para la base reproducible (MariaDB 11.4) y para las pruebas de integración con Testcontainers.

No hace falta instalar Maven: el repositorio incluye Maven Wrapper.

### 1. Crear la base de datos

#### Opción recomendada: Docker + migraciones versionadas

```powershell
Copy-Item .env.example .env
docker compose up -d db
.\scripts\migrate.ps1
```

MariaDB 11.4 queda en el puerto **3307** (para no chocar con una instalación
local) y `scripts/migrate.ps1` aplica las migraciones de `database/migrations/`
con Flyway, incluidos los datos demo. El detalle del esquema, las consultas de
comprobación y el reset están en
[docs/BASE-DE-DATOS.md](docs/BASE-DE-DATOS.md).

La base se publica **solo en loopback** (`DB_BIND=127.0.0.1`): un clon recién
bajado no queda accesible desde la red local. Lo mismo vale para Adminer
(`docker compose --profile tools up -d`, <http://localhost:8081>), que también
escucha solo en loopback (`ADMINER_BIND`). Si necesitás conectar desde otra
máquina de confianza, poné `DB_BIND=0.0.0.0` en `.env` y recreá el contenedor
con `docker compose up -d db`; en una red compartida eso deja la base expuesta
sin TLS, así que no lo dejes como default.

#### Opción manual: importar el snapshot

Importá `database/schema-demo.sql` en una instancia de MariaDB **sin una base `sistema_asistencia` previa**. El script crea la base, las tablas, las vistas y los datos de demostración; no elimina bases existentes.

Podés hacerlo con DBeaver, HeidiSQL o la consola de MariaDB:

```powershell
mariadb -u root -p
```

```sql
source database/schema-demo.sql
```

Después creá un usuario de aplicación con permisos mínimos. Ajustá la clave de ejemplo:

```sql
CREATE USER 'asistencia'@'localhost' IDENTIFIED BY 'una-clave-local';
GRANT SELECT, INSERT, UPDATE ON sistema_asistencia.* TO 'asistencia'@'localhost';
```

La operación normal solo necesita `SELECT`, `INSERT` y `UPDATE`. Si la misma cuenta aplica migraciones de esquema, agregá los permisos de DDL que correspondan (`CREATE`, `ALTER`, `INDEX`).

### 2. Configurar la conexión

La aplicación lee `DB_URL`, `DB_USER` y `DB_PASSWORD` del entorno. `DB_PASSWORD` es obligatoria: si falta, el arranque de la conexión falla con un mensaje explícito.

```powershell
$env:DB_URL = 'jdbc:mariadb://localhost:3307/sistema_asistencia'
$env:DB_USER = 'asistencia'
$env:DB_PASSWORD = 'una-clave-local'
```

### 3. Compilar y ejecutar

```powershell
.\mvnw.cmd clean package
java -jar target\asistencia-3.0.0-jar-with-dependencies.jar
```

El fat jar incluye el driver de MariaDB y las dependencias de ejecución; no hay que copiar librerías a mano. Si no querés escribir la versión, `.\scripts\run.ps1` resuelve el jar más reciente de `target` (`asistencia-*-jar-with-dependencies.jar`) antes de arrancar.

### Cuentas de demostración

| Rol | Correo | Clave |
| --- | --- | --- |
| Administrador | `admin@example.com` | `demo12345` |
| Trabajador | `empleado01@example.com` | `demo12345` |

Son credenciales ficticias para la base demo. No deben reutilizarse en una instalación real.

## Cómo se prueba

El ciclo corto no necesita MariaDB: los servicios se prueban con dobles de los DAO, los reportes y las migraciones usan H2 en memoria y las contraseñas se prueban sin infraestructura. Los paneles Swing se prueban en modo headless (`-Djava.awt.headless=true`), sin abrir ventanas reales.

```powershell
# Ciclo corto: 192 pruebas unitarias, H2 y de componentes headless (2026-12-01)
.\mvnw.cmd test

# Verificación completa: pruebas, empaquetado, cobertura (61,53 % líneas / 46,51 % ramas) y análisis estático
.\mvnw.cmd verify
```

`verify` genera el informe de cobertura JaCoCo en `target/site/jacoco/index.html` y ejecuta SpotBugs sin frenar el build ante hallazgos.

Las pruebas de integración están etiquetadas con `integration` y se excluyen por defecto. Para incluirlas:

```powershell
.\mvnw.cmd verify -Pintegration
```

El perfil `integration` quita esa exclusión y suma las 23 pruebas de DAO contra H2 en modo MySQL y las 7 de `MariaDbAsistenciaIT` contra **MariaDB 11.4** real con Testcontainers, para un total de **222 pruebas** (215 sin Docker). La suite MariaDB corre en una JVM aparte con Failsafe: aplica Flyway V1..V6 y valida los DAO JDBC, la migración de contraseñas a PBKDF2 y las restricciones reales. Sin Docker se omite (`@Testcontainers(disabledWithoutDocker = true)`) y el perfil sigue pasando con las 215 restantes. Nota: `-Pintegration` no se re-ejecutó en la verificación local del 2026-12-01 (corre en CI).

Las pruebas de componentes cubren los paneles, los badges, el exportador CSV, el panel de mensajes y el contrato asincrónico de `TareasUI`; `ArchitectureRulesTest` fija las reglas de dependencia entre capas y `PasswordSecurityTest` el contrato PBKDF2. Las ventanas completas se validan con las capturas headless de `Capturas`. El detalle está en [docs/PRUEBAS.md](docs/PRUEBAS.md).

## Estructura del proyecto

| Ruta | Contenido |
| --- | --- |
| `pom.xml`, `mvnw.cmd` | Build Maven con Java 21, fat jar ejecutable y perfiles de prueba. |
| `src/main/java/cl/quimicaandina/asistencia/Principal.java` | Punto de entrada: configura el Look and Feel y abre el login. |
| `src/main/java/.../modelo/` | `Area`, `Empleado`, `Turno`, `Feriado`, `EventoAuditoria`, `RegistroAsistencia` y `ResultadoTabla`. |
| `src/main/java/.../dao/` | Interfaces DAO (incluidas `FeriadoDao` y `AuditoriaDao`), implementaciones JDBC y `Conexion`. |
| `src/main/java/.../servicio/` | `ServicioAsistencia` (reglas V1–V6, turnos y feriados), `ServicioUsuarios`, `ServicioReportes`, `ServicioAuditoria`, `ControlIntentosLogin` y `ExcepcionNegocio`. |
| `src/main/java/.../ui/` | Ventanas Swing de login, administración y trabajador, `TareasUI`, estilos y capturas headless. |
| `src/main/java/.../util/` | `PasswordUtil` (PBKDF2) y `HashUtil` (SHA-256 heredado). |
| `src/test/java/` | Pruebas JUnit 5 de servicios, contraseñas, reportes, auditoría, DAO, componentes Swing headless, migraciones, arquitectura y la suite `MariaDbAsistenciaIT` con Testcontainers. |
| `database/schema-demo.sql` | Esquema, vistas y datos ficticios de demostración. |
| `database/migrations/` | Migraciones versionadas V1..V6; fuente de verdad del esquema. |
| `docs/` | Arquitectura, ADRs 0001–0009, guía de usuario, pruebas, runbook de operación, caso de estudio y operación de la base. |
| `scripts/` | Atajos de PowerShell para build, pruebas y ejecución. |
| `.github/workflows/ci.yml` | Integración continua en GitHub Actions. |

## Decisiones y alcance

El proyecto prioriza un dominio pequeño y verificable. Por eso quedan explícitamente fuera de alcance:

| Fuera de alcance | Por qué |
| --- | --- |
| **Nómina y remuneraciones** | Calcular sueldos, bonos, descuentos legales y finiquitos exige reglas laborales y contables que cambian por legislación y contrato. El sistema registra asistencia, no reemplaza una planilla de pago. |
| **Biometría o control de acceso físico** | Huella, reconocimiento facial o torniquetes agregan hardware, consentimiento y tratamiento de datos sensibles. El caso se resuelve con correo, clave y una acción explícita del trabajador. |
| **Aplicación móvil** | El escenario es un quiosco o una PC de oficina con conexión directa a MariaDB. Una app móvil requiere API, autenticación, sincronización y despliegue propios. |
| **Permisos, vacaciones y turnos nocturnos** | Los feriados ya están modelados y las reglas V5/V6 respetan el turno asignado, pero las ausencias justificadas, vacaciones y jornadas nocturnas requieren reglas y datos que el caso no define. |
| **Gestión multiempresa** | El modelo asume una sola organización y una única base `sistema_asistencia`. |

Las decisiones de arquitectura están registradas como ADR:

- [ADR 0001 · Java Swing para la interfaz de escritorio](docs/adr/0001-java-swing-para-escritorio.md)
- [ADR 0002 · JDBC sin ORM](docs/adr/0002-jdbc-sin-orm.md)
- [ADR 0003 · Reglas de negocio en la capa de servicio](docs/adr/0003-reglas-de-negocio-en-servicio.md)
- [ADR 0004 · PBKDF2 para contraseñas](docs/adr/0004-pbkdf2-para-contrasenas.md)
- [ADR 0005 · Pruebas con JUnit 5](docs/adr/0005-pruebas-con-junit.md)
- [ADR 0006 · Reglas por turno y calendario de feriados](docs/adr/0006-reglas-por-turno-y-calendario-feriados.md)
- [ADR 0007 · Reportes tipados y auditoría de operaciones administrativas](docs/adr/0007-servicio-reportes-tipado-y-auditoria.md)
- [ADR 0008 · JDBC fuera del hilo de eventos de Swing](docs/adr/0008-swingworker-fuera-del-edt.md)
- [ADR 0009 · Pruebas rápidas y MariaDB real con Testcontainers](docs/adr/0009-pruebas-integracion-mariadb-testcontainers.md)

## Documentación

- [Arquitectura, modelo de datos y secuencias](docs/ARCHITECTURE.md)
- [Base de datos: Docker, migraciones y diccionario](docs/BASE-DE-DATOS.md)
- [Guía de usuario](docs/GUIA-USUARIO.md)
- [Pruebas automatizadas](docs/PRUEBAS.md)
- [Runbook de operación](docs/RUNBOOK-OPERACION.md)
- [Case study en inglés](docs/CASE-STUDY.md)
- [Cómo contribuir](CONTRIBUTING.md)

## Licencia

Distribuido bajo licencia [MIT](LICENSE). Las capturas y los datos de demostración
son ficticios; no incluyen información de personas reales.

Autor: [Sokir1](https://github.com/Sokir1).
