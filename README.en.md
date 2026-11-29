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
areas and shifts, and queries the reports.

The case rules are implemented in `ServicioAsistencia`:

| Rule   | Controls                   | Behaviour                                                                                      |
| ------ | -------------------------- | ---------------------------------------------------------------------------------------------- |
| **V1** | Double clock-in            | If a record already exists for the employee and date, the second clock-in is rejected.         |
| **V2** | Clock-out without clock-in | If there is no clock-in for the day, the clock-out is rejected.                                |
| **V3** | Double clock-out           | If the clock-out was already recorded, a second one is rejected.                               |
| **V4** | Weekend                    | Clock-in and clock-out are rejected on Saturday and Sunday; the work week is Monday to Friday. |
| **V5** | Lateness                   | A clock-in after **09:30:00** becomes `ATRASADA`; exactly 09:30:00 is `PUNTUAL`.               |
| **V6** | Early departure            | A clock-out before **17:30:00** becomes `ANTICIPADA`; exactly 17:30:00 is `NORMAL`.            |

The service also confirms each mark with date, time and status (V7 in the code) and
requires the clock-out to be strictly later than the clock-in. Times are truncated
to seconds before classification.

The 09:30 and 17:30 thresholds are fixed exactly as the case defines them. The
`turno` table stores per-employee schedules and is used for assignment and reports,
but it does not yet drive these thresholds; that gap is documented in
[technical debt](docs/ARCHITECTURE.md#7-deuda-técnica-y-hoja-de-ruta).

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
    end

    subgraph Persistence["Data access (JDBC)"]
        DAO["DAO interfaces + JDBC implementations"]
        Connection["Conexion"]
    end

    DB[("MariaDB<br/>sistema_asistencia")]

    Login --> SU
    Admin --> SU
    Admin -.->|"read-only reports"| DAO
    Worker --> SA
    SA --> DAO
    SU --> DAO
    DAO --> Connection
    Connection --> DB
```

Dependencies point downwards: the UI knows services and models; services know DAO
interfaces and models; JDBC implementations know SQL and MariaDB; models depend on
nothing. The UI writes no SQL, with one conscious exception: `VentanaAdmin` runs
read-only report queries through `RegistroDao`. There are no reverse dependencies
from data to UI.

The layered design, data model, sequences and decisions are documented in
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Run it

### Requirements

- **JDK 21** or later. `pom.xml` pins `maven.compiler.release` to 21.
- **MariaDB 11** (the schema is compatible with MariaDB 10.4 or later).
- **PowerShell 7** on Windows for the `.\mvnw.cmd` and `.\scripts\*.ps1` commands;
  on Linux or macOS use `./mvnw`.
- **Docker Desktop** for the reproducible database (MariaDB 11.4); the committed
  integration profile runs on H2 and does not require it.

Maven itself is not required: the repository ships the Maven Wrapper.

### 1. Create the database

#### Recommended: Docker + versioned migrations

```bash
cp .env.example .env
docker compose up -d db
```

MariaDB 11.4 is published on host port **3307** to avoid colliding with a local
installation. Then apply Flyway migrations V1..V5, including the demo data:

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
java -cp target/asistencia-2.0.0-jar-with-dependencies.jar \
  cl.quimicaandina.asistencia.db.Migrador
```

The migrator is idempotent: Flyway compares version and checksum against
`flyway_schema_history` and never re-applies a migration. Schema details, table
dictionary, verification queries and reset instructions are in
[docs/BASE-DE-DATOS.md](docs/BASE-DE-DATOS.md).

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
Set `DB_URL` explicitly — the application's built-in default still points to
`jdbc:mysql://localhost:3306`, while the Docker setup listens on 3307.

```bash
export DB_URL='jdbc:mariadb://localhost:3307/sistema_asistencia'
export DB_USER='asistencia'
export DB_PASSWORD='a-local-password'
```

### 3. Build and run

```bash
./mvnw -B clean package
java -jar target/asistencia-2.0.0-jar-with-dependencies.jar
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

Unit tests need no database: services are tested with DAO doubles, password
hashing runs without infrastructure and Swing components are painted headlessly
with `-Djava.awt.headless=true`.

```bash
# Short cycle: 96 unit and headless component tests
./mvnw -B test

# Full verification: tests, packaging, coverage and static analysis
./mvnw -B verify

# Include the 20 H2 integration tests (116 total)
./mvnw -B verify -Pintegration
```

`verify` writes the JaCoCo coverage report to `target/site/jacoco/index.html` and
runs SpotBugs without failing the build on findings.

Integration tests are tagged `integration` and excluded by default; the
`integration` profile clears that exclusion. The committed DAO and schema suite
(`RegistroDaoJdbcTest`, `EmpleadoDaoJdbcTest`, `FeriadoDaoJdbcTest`,
`TurnoDaoJdbcTest`) runs against **H2 in MySQL mode** with a schema equivalent to
MariaDB, so it needs no server. The separate `MariaDbAsistenciaIT` suite (8 tests)
applies Flyway V1..V5 and exercises the JDBC DAOs, the PBKDF2 password migration
and the real constraints against **MariaDB 11.4 in Testcontainers**. It runs in
the dedicated CI job and locally with Docker:

```bash
./mvnw -B verify -Pintegration -Dtest=MariaDbAsistenciaIT
```

The Swing panels, badges, CSV exporter and message banner have headless component
tests; complete windows are still validated with the headless screenshots produced
by `Capturas`.
The test strategy and per-class breakdown are documented in [docs/PRUEBAS.md](docs/PRUEBAS.md).

## Project layout

| Path                                                       | Contents                                                                       |
| ---------------------------------------------------------- | ------------------------------------------------------------------------------ |
| `pom.xml`, `mvnw`                                          | Maven build for Java 21, executable fat jar and test profiles.                 |
| `src/main/java/cl/quimicaandina/asistencia/Principal.java` | Entry point: runs migrations, configures the look and feel and opens sign-in.  |
| `src/main/java/.../modelo/`                                | `Area`, `Empleado`, `Turno`, `Feriado` and `RegistroAsistencia`.               |
| `src/main/java/.../dao/`                                   | DAO interfaces (including `FeriadoDao`), JDBC implementations, `Conexion` and `ResultadoTabla`. |
| `src/main/java/.../servicio/`                              | `ServicioAsistencia` (rules V1–V6, shifts and holidays), `ServicioUsuarios` and `ExcepcionNegocio`. |
| `src/main/java/.../ui/`                                    | Swing sign-in, administration and employee windows, plus the design system.    |
| `src/main/java/.../util/`                                  | `PasswordUtil` (PBKDF2), `HashUtil` (legacy SHA-256) and `PruebaHumo`.         |
| `src/test/java/`                                           | JUnit 5 tests for services, passwords, DAO and schema, headless UI components and the `MariaDbAsistenciaIT` Testcontainers suite. |
| `database/schema-demo.sql`                                 | Full demo schema, views and fictional data.                                    |
| `database/migrations/`                                     | Versioned migrations V1..V5; the source of truth for the schema.               |
| `docs/`                                                    | Architecture, ADRs, user guide, testing strategy, operations runbook and case study. |
| `scripts/`                                                 | PowerShell shortcuts for build, tests, execution and migrations.               |
| `.github/workflows/ci.yml`                                 | Continuous integration on GitHub Actions.                                      |

## Scope and known debt

The project deliberately keeps a small, verifiable domain. Explicitly out of scope:

| Out of scope                              | Why                                                                                                                                                                                                 |
| ----------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Payroll and compensation**              | Salaries, bonuses, legal deductions and settlements require labour and accounting rules that vary by legislation and contract. This system records attendance; it does not replace a payroll sheet. |
| **Biometrics or physical access control** | Fingerprints, facial recognition or turnstiles add hardware, consent and sensitive-data processing. The case is solved with email, password and an explicit employee action.                        |
| **Mobile application**                    | The scenario is a kiosk or office PC with a direct MariaDB connection. A mobile app would need an API, authentication, synchronization and its own deployment.                                      |
| **Holidays, night shifts and overtime**   | Holidays are modelled in V5 and V5/V6 honour each employee's shift, but justified absences, night shifts and overtime still need rules and data the case does not define. |
| **Multi-company management**              | The model assumes a single organization and a single `sistema_asistencia` database.                                                                                                                 |

Current technical debt is tracked in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#7-deuda-técnica-y-hoja-de-ruta):
typed report services and an audit trail (ADR 0007), report semantics for
absences, password policy, justified absences and night shifts. The per-shift
thresholds, JDBC work outside the Swing event thread and the schema snapshot
consistency test are already resolved in this version.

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
versioning and the headless UI verification is written up in
[docs/CASE-STUDY.md](docs/CASE-STUDY.md).

## Documentation

- [Architecture, data model and sequences](docs/ARCHITECTURE.md)
- [Database: Docker, migrations and dictionary](docs/BASE-DE-DATOS.md)
- [User guide](docs/GUIA-USUARIO.md)
- [Testing strategy and per-class breakdown](docs/PRUEBAS.md)
- [Operations runbook](docs/RUNBOOK-OPERACION.md)
- [Spanish README](README.md)
- [Contributing](CONTRIBUTING.md)

## License

Released under the [MIT license](LICENSE). Screenshots and demo data are fictional
and contain no information about real people.

Author: [Sokir1](https://github.com/Sokir1).
