# Química Andina · attendance control

[Leer este README en español](README.md).

![Java 21](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Maven](https://img.shields.io/badge/build-Maven-C71A36?logo=apachemaven&logoColor=white)
![MariaDB 11](https://img.shields.io/badge/database-MariaDB%2011-003545?logo=mariadb&logoColor=white)
![Swing](https://img.shields.io/badge/UI-Swing-315c45)
[![CI](https://github.com/Sokir1/quimica-andina/actions/workflows/ci.yml/badge.svg)](https://github.com/Sokir1/quimica-andina/actions/workflows/ci.yml)
![MIT license](https://img.shields.io/badge/license-MIT-3c873a)

A Java Swing desktop application for recording employee clock-in and clock-out at
Química Andina, and for reviewing lateness, early departures and absences stored in
MariaDB.

The v3.0 line adds the capabilities the first case study called out as missing:
attendance classification follows each employee's shift and the company holiday
calendar, reports move behind a typed service, the schema reaches V6 with holidays
and an audit trail, sign-in gets a real lockout, and JDBC work leaves the Swing
event thread. The password migration to PBKDF2 remains transparent.

> Portfolio project with fictional data. The accounts, national ID numbers and
> records in `database/schema-demo.sql` do not correspond to real people.

## Screenshots

| Sign-in                                | Employee portal                                     |
| -------------------------------------- | --------------------------------------------------- |
| ![Sign-in](docs/screenshots/login.png) | ![Employee portal](docs/screenshots/trabajador.png) |

| Administration · Employees                                   | Administration · Records                                    |
| ------------------------------------------------------------ | ----------------------------------------------------------- |
| ![Employee management](docs/screenshots/admin-empleados.png) | ![Attendance records](docs/screenshots/admin-registros.png) |

![Sign-in with the dark theme](docs/screenshots/login-oscuro.png)

The images are generated headlessly by
`cl.quimicaandina.asistencia.ui.Capturas` from the content panels and demo data,
using FlatLaf and a 1280×800 offscreen buffer.

> The application UI and runtime messages are in Spanish. This file and the case
> study are English entry points; the original documentation is Spanish, starting
> at [README.md](README.md).

## What it solves

The system replaces a manual attendance sheet with an explicit rule set. Each
employee signs in with their corporate email, clocks in and clocks out, and the
application decides the status of every mark. Human Resources manages people,
areas and shifts, and queries the reports. The typed report service reads the same
status values, so screens and reports share one vocabulary.

The case rules are implemented in `ServicioAsistencia`:

| Rule   | Controls                   | Behaviour                                                                                                                         |
| ------ | -------------------------- | --------------------------------------------------------------------------------------------------------------------------------- |
| **V1** | Double clock-in            | If a record already exists for the employee and date, the second clock-in is rejected.                                            |
| **V2** | Clock-out without clock-in | If there is no clock-in for the day, the clock-out is rejected.                                                                   |
| **V3** | Double clock-out           | If the clock-out was already recorded, a second one is rejected.                                                                  |
| **V4** | Weekend                    | Clock-in and clock-out are rejected on Saturday and Sunday; the work week is Monday to Friday.                                  |
| **Calendar** | Holidays               | Clock-in and clock-out are rejected on dates stored in the `feriado` table (V5 migration); the message names the holiday.        |
| **V5** | Late arrival               | A clock-in after the start time of the employee's shift becomes `ATRASADA`; exactly at the shift start it is `PUNTUAL`.           |
| **V6** | Early departure            | A clock-out before the end time of the employee's shift becomes `ANTICIPADA`; exactly at the shift end it is `NORMAL`.            |

The service resolves the employee's schedule through `TurnoDao` and the working
calendar through `FeriadoDao`. The 09:30:00 and 17:30:00 values defined by the case
remain the documented baseline and the values pinned by the boundary tests; the
employee's shift supplies the actual thresholds. The service also confirms each
mark with date, time and status (V7 in the code) and requires the clock-out to be
strictly later than the clock-in. Times are truncated to seconds before
classification.

## Security

- Passwords use PBKDF2-HMAC-SHA256 with 600,000 iterations, a 16-byte random salt
  and a 32-byte derived key. Legacy SHA-256 hashes are upgraded transparently on
  the first successful login.
- Login messages are generic: unknown email, disabled account and wrong password
  produce the same answer, closing the account-enumeration channel.
- `ControlIntentosLogin` applies a five-attempt limit inside a 15-minute window and
  blocks further attempts until the window expires.
- New and changed passwords must be at least 8 characters long.
- `ServicioAuditoria` writes security-relevant events through the audit schema
  added by `V6__auditoria_eventos.sql`.
- The dead `PruebaHumo` console harness was removed from the production tree.

## Architecture

```mermaid
flowchart TB
    subgraph Presentation["Presentation (Swing)"]
        Login["VentanaLogin"]
        Admin["VentanaAdmin"]
        Worker["VentanaTrabajador"]
    end

    subgraph Business["Service layer (business rules)"]
        SA["ServicioAsistencia"]
        SU["ServicioUsuarios"]
        SR["ServicioReportes"]
        SAu["ServicioAuditoria"]
    end

    subgraph Persistence["Data access (JDBC)"]
        DAO["DAO interfaces + JDBC implementations"]
        Connection["Conexion"]
    end

    DB[("MariaDB<br/>sistema_asistencia")]

    Login --> SU
    Admin --> SU
    Admin --> SR
    Worker --> SA
    SA --> DAO
    SU --> DAO
    SR --> DAO
    SAu --> DAO
    DAO --> Connection
    Connection --> DB
```

Dependencies point downwards: the UI knows services and models; services know DAO
interfaces and models; JDBC implementations know SQL and MariaDB; models depend on
nothing. The UI writes no SQL: the read-only report queries live in
`ServicioReportes`, which returns typed results to `VentanaAdmin`. `TareasUI` wraps
JDBC-backed service calls in a `SwingWorker`, so the event dispatch thread only
paints results and error messages.

`ArchitectureRulesTest` enforces the dependency direction in the fast suite:
`modelo` may not import DAO, service, UI, `java.sql`, Swing or AWT; `dao` may not
import service, UI, Swing or AWT; `servicio` may not import UI, Swing, AWT or
`java.sql`; and service and DAO classes may not write to `System.out` or
`System.err`.

The layered design, data model, sequences and decisions are documented in
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Run it

### Requirements

- **JDK 21** or later. `pom.xml` pins `maven.compiler.release` to 21.
- **MariaDB 11** (the schema is compatible with MariaDB 10.4 or later).
- **PowerShell 7** on Windows for the `.\mvnw.cmd` and `.\scripts\*.ps1` commands;
  on Linux or macOS use `./mvnw`.
- **Docker Desktop** for the reproducible database (MariaDB 11.4) and for the
  Testcontainers integration suite. The default `test` cycle needs neither Docker
  nor a database server.

Maven itself is not required: the repository ships the Maven Wrapper.

### 1. Create the database

#### Recommended: Docker + versioned migrations

```bash
cp .env.example .env
docker compose up -d db
```

MariaDB 11.4 is published on host port **3307** to avoid colliding with a local
installation. Then apply Flyway migrations V1..V6, including the holiday calendar
(`V5__feriados.sql`), the audit schema (`V6__auditoria_eventos.sql`) and the demo
data (`V4__datos_demo.sql`):

```powershell
.\scripts\migrate.ps1
```

The script validates `.env`, waits for the container healthcheck, synchronizes
`database/migrations` into `src/main/resources/db/migration`, builds the fat jar if
needed and runs `cl.quimicaandina.asistencia.db.Migrador`. On Linux or macOS,
`bash` can run the equivalent migrator directly:

```bash
./mvnw -B -DskipTests package
export DB_URL='jdbc:mariadb://localhost:3307/sistema_asistencia'
export DB_USER='asistencia'
export DB_PASSWORD='<the MARIADB_PASSWORD from .env>'
java -cp target/asistencia-*-jar-with-dependencies.jar \
  cl.quimicaandina.asistencia.db.Migrador
```

The glob lets the command survive a version bump. The migrator is idempotent:
Flyway compares version and checksum against `flyway_schema_history` and never
re-applies a migration. Schema details, table dictionary, verification queries and
reset instructions are in [docs/BASE-DE-DATOS.md](docs/BASE-DE-DATOS.md).

#### Manual: import the snapshot

Import `database/schema-demo.sql` into a MariaDB instance **without an existing
`sistema_asistencia` database**. The script creates the database, tables, views and
demo data; it does not drop existing databases.

```bash
mariadb -u root -p
```

```sql
source database/schema-demo.sql
```

Then create an application user with minimal grants:

```sql
CREATE USER 'asistencia'@'localhost' IDENTIFIED BY 'a-local-password';
GRANT SELECT, INSERT, UPDATE ON sistema_asistencia.* TO 'asistencia'@'localhost';
```

Normal operation needs only `SELECT`, `INSERT` and `UPDATE`. If the same account
applies schema migrations, add the corresponding DDL grants (`CREATE`, `ALTER`,
`INDEX`).

### 2. Configure the connection

The application reads `DB_URL`, `DB_USER` and `DB_PASSWORD` from the environment.
`DB_PASSWORD` is mandatory: without it, `Conexion` fails with an explicit message.
The built-in default is now `jdbc:mariadb://localhost:3306/sistema_asistencia`, using
the MariaDB driver. The Docker setup listens on 3307, so set `DB_URL` explicitly
when using it.

```bash
export DB_URL='jdbc:mariadb://localhost:3307/sistema_asistencia'
export DB_USER='asistencia'
export DB_PASSWORD='a-local-password'
```

### 3. Build and run

```bash
./mvnw -B clean package
java -jar target/asistencia-*-jar-with-dependencies.jar
```

At start-up `Principal` applies pending Flyway migrations (skippable with
`-Dmigrar=false` or `SKIP_MIGRATIONS=true`), initializes FlatLaf and opens the
sign-in window. The fat jar bundles the MariaDB driver and every runtime dependency;
no manual classpath setup is required.

### Demo accounts

| Role          | Email                    | Password    |
| ------------- | ------------------------ | ----------- |
| Administrator | `admin@example.com`      | `demo12345` |
| Employee      | `empleado01@example.com` | `demo12345` |

These are fictional credentials for the demo database and must not be reused in a
real installation.

## Testing

The default suite covers the business rules with mocked DAOs, PBKDF2 and legacy
password compatibility, the layered architecture, the migration set, and the Swing
panels in headless mode. It needs no database and no display.

```bash
# Fast suite: 192 tests (rules, passwords, reports, migrations and headless UI)
./mvnw -B test

# Full verification: tests, packaging, coverage (61.53% lines / 46.51% branches) and static analysis
./mvnw -B verify

# Complete suite: 222 tests, adding the H2 DAOs (23) and real MariaDB 11.4 (7, Docker)
./mvnw -B verify -Pintegration
```

`verify` writes the JaCoCo coverage report to `target/site/jacoco/index.html` and
runs SpotBugs without failing the build on findings.

Integration tests are tagged `integration` and excluded by default; the
`integration` profile clears that exclusion. `RegistroDaoJdbcTest`,
`EmpleadoDaoJdbcTest`, `FeriadoDaoJdbcTest` and `TurnoDaoJdbcTest` (23 tests) run
against **H2 in MySQL mode** with a schema equivalent to MariaDB, so they need no
server. The same profile binds Failsafe to `MariaDbAsistenciaIT` (7 tests) in a
separate JVM: it starts a real **MariaDB 11.4** container with Testcontainers,
applies Flyway V1..V6 and exercises the demo data, authentication, the DAOs, the
service rules and the database constraints. Testcontainers is disabled when Docker
is not available, so the profile still passes on a machine without it (the seven
MariaDB cases are skipped).

Current totals (verified 2026-12-01 on `mejoras-2026-11-30`; `-Pintegration` runs in CI): **192** tests in `clean verify` (61.53% line / 46.51% branch coverage) and **222** in `verify -Pintegration` (215 + 7).

CI runs the fast suite on a Java 21/25 matrix, uploads the JaCoCo report and the fat
jar, and runs the integration profile in a dedicated job plus the
Testcontainers-only job `integration-mariadb`. CodeQL and the release workflow live in
separate files.

The test strategy is documented in [docs/PRUEBAS.md](docs/PRUEBAS.md).

## Project layout

| Path                                                       | Contents                                                                                          |
| ---------------------------------------------------------- | ------------------------------------------------------------------------------------------------- |
| `pom.xml`, `mvnw`                                          | Maven build for Java 21, executable fat jar and test profiles.                                    |
| `src/main/java/cl/quimicaandina/asistencia/Principal.java` | Entry point: runs migrations, configures the look and feel and opens sign-in.                     |
| `src/main/java/.../modelo/`                                | `Area`, `Empleado`, `Turno`, `Feriado`, `EventoAuditoria`, `RegistroAsistencia` and `ResultadoTabla`. |
| `src/main/java/.../dao/`                                   | DAO interfaces (including `FeriadoDao` and `AuditoriaDao`), JDBC implementations and `Conexion`. |
| `src/main/java/.../servicio/`                              | `ServicioAsistencia` (rules V1–V6, shifts and holidays), `ServicioUsuarios`, `ServicioReportes`, `ServicioAuditoria`, `ControlIntentosLogin` and `ExcepcionNegocio`. |
| `src/main/java/.../ui/`                                    | Swing sign-in, administration and employee windows, `TareasUI`, design system and headless captures. |
| `src/main/java/.../util/`                                  | `PasswordUtil` (PBKDF2) and `HashUtil` (legacy SHA-256).                                          |
| `src/test/java/`                                           | JUnit 5 tests for services, passwords, reports, audit, DAO, schema, architecture, headless UI components and the `MariaDbAsistenciaIT` Testcontainers suite. |
| `database/schema-demo.sql`                                 | Full demo schema, views and fictional data.                                                       |
| `database/migrations/`                                     | Versioned migrations V1..V6; the source of truth for the schema.                                  |
| `docs/`                                                    | Architecture, ADRs, user guide, testing strategy, operations runbook and case study.              |
| `scripts/`                                                 | PowerShell shortcuts for build, tests, execution and migrations.                                  |
| `.github/workflows/ci.yml`                                 | Continuous integration on GitHub Actions.                                                         |

## Scope and known debt

The project deliberately keeps a small, verifiable domain. Explicitly out of scope:

| Out of scope                              | Why                                                                                                                                                                                                 |
| ----------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Payroll and compensation**              | Salaries, bonuses, legal deductions and settlements require labour and accounting rules that vary by legislation and contract. This system records attendance; it does not replace a payroll sheet. |
| **Biometrics or physical access control** | Fingerprints, facial recognition or turnstiles add hardware, consent and sensitive-data processing. The case is solved with email, password and an explicit employee action.                        |
| **Mobile application**                    | The scenario is a kiosk or office PC with a direct MariaDB connection. A mobile app would need an API, authentication, synchronization and its own deployment.                                      |
| **Overnight shifts and overtime**         | Classification is shift-aware for same-day schedules; shifts that cross midnight, overtime accrual and payroll integration are not modelled.                                                        |
| **Multi-company management**              | The model assumes a single organization and a single `sistema_asistencia` database.                                                                                                                 |

The v3.0 and subsequent waves closed the original debt items around fixed thresholds,
report SQL living in the UI, JDBC calls on the Swing event thread, the missing audit
trail, the 6-character minimum, the absent lockout, HikariCP connection pooling, and
atomic JDBC transactions. What remains is narrower: `database/schema-demo.sql` is still
a snapshot generated by concatenating the migrations rather than by CI; raising the
PBKDF2 work factor does not rehash existing passwords automatically; and overnight
shifts and overtime are not modelled. The full list, with impact and mitigation, is in
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#7-deuda-técnica-y-hoja-de-ruta).

Architecture decisions are recorded as ADRs:

- [ADR 0001 · Java Swing for the desktop UI](docs/adr/0001-java-swing-para-escritorio.md)
- [ADR 0002 · JDBC without an ORM](docs/adr/0002-jdbc-sin-orm.md)
- [ADR 0003 · Business rules in the service layer](docs/adr/0003-reglas-de-negocio-en-servicio.md)
- [ADR 0004 · PBKDF2 for passwords](docs/adr/0004-pbkdf2-para-contrasenas.md)
- [ADR 0005 · Testing with JUnit 5](docs/adr/0005-pruebas-con-junit.md)
- [ADR 0006 · Shift-based rules and the holiday calendar](docs/adr/0006-reglas-por-turno-y-calendario-feriados.md)
- [ADR 0007 · Typed report service and administrative audit](docs/adr/0007-servicio-reportes-tipado-y-auditoria.md)
- [ADR 0008 · JDBC outside the Swing event dispatch thread](docs/adr/0008-swingworker-fuera-del-edt.md)
- [ADR 0009 · Fast tests and real MariaDB with Testcontainers](docs/adr/0009-pruebas-integracion-mariadb-testcontainers.md)

The engineering reasoning behind the rules, the password migration, the schema
versioning, the report service and the headless UI verification is written up in
[docs/CASE-STUDY.md](docs/CASE-STUDY.md).

## Documentation

- [Architecture, data model and sequences](docs/ARCHITECTURE.md)
- [Database: Docker, migrations and dictionary](docs/BASE-DE-DATOS.md)
- [User guide](docs/GUIA-USUARIO.md)
- [Testing strategy and per-class breakdown](docs/PRUEBAS.md)
- [Operations runbook](docs/RUNBOOK-OPERACION.md)
- [Architecture decision records](docs/adr/)
- [Spanish README](README.md)
- [Contributing](CONTRIBUTING.md)

## License

Released under the [MIT license](LICENSE). Screenshots and demo data are fictional
and contain no information about real people.

Author: [Sokir1](https://github.com/Sokir1).
