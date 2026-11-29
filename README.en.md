# Química Andina · attendance control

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
installation. Then apply Flyway migrations V1..V4, including the demo data:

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

Unit tests need no database: services are tested with DAO doubles and password
hashing is tested without infrastructure.

```bash
# Short cycle: unit tests only (41)
./mvnw -B test

# Full verification: tests, packaging, coverage and static analysis
./mvnw -B verify

# Include the integration tests (50 total)
./mvnw -B verify -Pintegration
```

`verify` writes the JaCoCo coverage report to `target/site/jacoco/index.html` and
runs SpotBugs without failing the build on findings.

Integration tests are tagged `integration` and excluded by default; the
`integration` profile clears that exclusion. The committed DAO integration suite
(`RegistroDaoJdbcTest`) runs against **H2 in MySQL mode** with a schema equivalent
to MariaDB, so it needs no server. The project also declares the Testcontainers
JUnit 5 and MariaDB modules, and the CI integration job provisions a real
**MariaDB 11.4** service and runs `verify -Pintegration` on pushes to `main`.

The Swing UI has no automated UI tests; it is verified manually with the user guide.
The test strategy and per-class breakdown are documented in [docs/PRUEBAS.md](docs/PRUEBAS.md).

## Project layout

| Path                                                       | Contents                                                                       |
| ---------------------------------------------------------- | ------------------------------------------------------------------------------ |
| `pom.xml`, `mvnw`                                          | Maven build for Java 21, executable fat jar and test profiles.                 |
| `src/main/java/cl/quimicaandina/asistencia/Principal.java` | Entry point: runs migrations, configures the look and feel and opens sign-in.  |
| `src/main/java/.../modelo/`                                | `Area`, `Empleado`, `Turno` and `RegistroAsistencia`.                          |
| `src/main/java/.../dao/`                                   | DAO interfaces, JDBC implementations, `Conexion` and `ResultadoTabla`.         |
| `src/main/java/.../servicio/`                              | `ServicioAsistencia` (rules V1–V6), `ServicioUsuarios` and `ExcepcionNegocio`. |
| `src/main/java/.../ui/`                                    | Swing sign-in, administration and employee windows, plus the design system.    |
| `src/main/java/.../util/`                                  | `PasswordUtil` (PBKDF2), `HashUtil` (legacy SHA-256) and `PruebaHumo`.         |
| `src/test/java/`                                           | JUnit 5 tests for services, passwords and the JDBC DAO.                        |
| `database/schema-demo.sql`                                 | Full demo schema, views and fictional data.                                    |
| `database/migrations/`                                     | Versioned migrations V1..V4; the source of truth for the schema.               |
| `docs/`                                                    | Architecture, ADRs, user guide and database operations.                        |
| `scripts/`                                                 | PowerShell shortcuts for build, tests, execution and migrations.               |
| `.github/workflows/ci.yml`                                 | Continuous integration on GitHub Actions.                                      |

## Scope and known debt

The project deliberately keeps a small, verifiable domain. Explicitly out of scope:

| Out of scope                              | Why                                                                                                                                                                                                 |
| ----------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Payroll and compensation**              | Salaries, bonuses, legal deductions and settlements require labour and accounting rules that vary by legislation and contract. This system records attendance; it does not replace a payroll sheet. |
| **Biometrics or physical access control** | Fingerprints, facial recognition or turnstiles add hardware, consent and sensitive-data processing. The case is solved with email, password and an explicit employee action.                        |
| **Mobile application**                    | The scenario is a kiosk or office PC with a direct MariaDB connection. A mobile app would need an API, authentication, synchronization and its own deployment.                                      |
| **Holidays, night shifts and overtime**   | The case rule is Monday–Friday with fixed 09:30 and 17:30 thresholds. Extending it requires a work calendar and per-shift rules that do not exist yet.                                              |
| **Multi-company management**              | The model assumes a single organization and a single `sistema_asistencia` database.                                                                                                                 |

Known technical debt includes fixed thresholds versus the `turno` table, read-only
report SQL living in the UI, JDBC calls on the Swing event thread, no audit trail, a
6-character minimum password with no lockout, and a hand-generated
`database/schema-demo.sql` snapshot. The full list, with impact and mitigation, is
in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#7-deuda-técnica-y-hoja-de-ruta).

Architecture decisions are recorded as ADRs:

- [ADR 0001 · Java Swing for the desktop UI](docs/adr/0001-java-swing-para-escritorio.md)
- [ADR 0002 · JDBC without an ORM](docs/adr/0002-jdbc-sin-orm.md)
- [ADR 0003 · Business rules in the service layer](docs/adr/0003-reglas-de-negocio-en-servicio.md)
- [ADR 0004 · PBKDF2 for passwords](docs/adr/0004-pbkdf2-para-contrasenas.md)
- [ADR 0005 · Testing with JUnit 5](docs/adr/0005-pruebas-con-junit.md)

The engineering reasoning behind the rules, the password migration and the headless
UI verification is written up in [docs/CASE-STUDY.md](docs/CASE-STUDY.md).

## Documentation

- [Architecture, data model and sequences](docs/ARCHITECTURE.md)
- [Database: Docker, migrations and dictionary](docs/BASE-DE-DATOS.md)
- [User guide](docs/GUIA-USUARIO.md)
- [Contributing](CONTRIBUTING.md)

## License

Released under the [MIT license](LICENSE). Screenshots and demo data are fictional
and contain no information about real people.

Author: [Sokir1](https://github.com/Sokir1).
