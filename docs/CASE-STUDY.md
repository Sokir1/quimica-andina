# Engineering case study · Química Andina attendance control

A Java 21 desktop application that records employee clock-in and clock-out for a
chemical-trading company, classifies each mark against the case rules V1–V6, and
gives Human Resources a small set of attendance reports. This case study explains
how the rules were made testable without a database, how a legacy password format
was migrated transparently, how the schema is versioned with Flyway, and what is
still wrong.

- Repository: [Química Andina](../README.en.md) · Spanish README: [README.md](../README.md)
- Stack: Java 21, Swing + FlatLaf, JDBC, MariaDB 11, Flyway, Maven
- Tests: 166 JUnit 5 cases (145 in the short cycle including H2 reports/schema and headless UI, 21 H2 DAO integration, 8 MariaDB/Testcontainers in a separate suite)

## 1. Problem and constraints

Química Andina needs to replace a manual attendance sheet for a single organization.
The scenario is a kiosk or an office PC with a direct connection to MariaDB — no
application server, no HTTP API and no browser. The product rules are simple enough
to state in a table, which makes them a good test of something more interesting:
whether business logic can stay independent of both Swing and JDBC.

The constraints were:

1. **Desktop only.** A fat jar with the MariaDB driver, runnable with `java -jar`.
2. **One database.** MariaDB 11, single schema `sistema_asistencia`, no multi-tenant
   requirements.
3. **Rules that can be tested without infrastructure.** The case rules should be
   exercised without opening a window or a connection.
4. **A schema with a history.** Flyway migrations V1..V6 are the source of truth;
   the demo snapshot is a convenience, not the definition.
5. **No fabricated UI verification.** The screenshots in the README are generated from
   the real panels, headlessly, not captured by hand.

## 2. Business rules as first-class code

`ServicioAsistencia` is deliberately small. It holds two fixed thresholds, a
`RegistroDao`, two public operations (`marcarEntrada` and `marcarSalida`) with
overloads that accept an explicit `LocalDateTime`, and a private weekend guard.

```java
public static final LocalTime HORA_LIMITE_ENTRADA = LocalTime.of(9, 30, 0);
public static final LocalTime HORA_LIMITE_SALIDA = LocalTime.of(17, 30, 0);
```

Two design decisions make the rules testable:

- **Time is a parameter, not an ambient dependency.** The public no-argument methods
  use `LocalDateTime.now()`; the overloads accept a `LocalDateTime` and truncate it
  to seconds. Tests pass fixed Mondays and exact boundary times, so nothing depends
  on when the suite runs.
- **Persistence is an interface.** The service constructor takes a `RegistroDao`; the
  no-argument constructor wires `RegistroDaoJdbc` for the UI. A Mockito double can
  therefore assert both the outcome and the absence of writes.

The validation order is part of the specification:

| Moment    | Order | Rule                                  | Effect                                       |
| --------- | ----- | ------------------------------------- | -------------------------------------------- |
| Clock-in  | 1     | V4: Saturday or Sunday                | Reject before touching the DAO               |
| Clock-in  | 2     | V1: record already exists for the day | Reject                                       |
| Clock-in  | 3     | V5: time after 09:30:00               | Insert as `ATRASADA`; 09:30:00 is `PUNTUAL`  |
| Clock-out | 1     | V4: weekend                           | Reject                                       |
| Clock-out | 2     | V2: no clock-in                       | Reject                                       |
| Clock-out | 3     | V3: clock-out already recorded        | Reject                                       |
| Clock-out | 4     | Clock-out not later than clock-in     | Reject                                       |
| Clock-out | 5     | V6: time before 17:30:00              | Update as `ANTICIPADA`; 17:30:00 is `NORMAL` |

The boundary behaviour is exact: `isAfter` and `isBefore` are strict, and the time is
truncated to seconds first, so 09:30:00 is punctual, 09:30:01 is late, 17:29:59 is
early and 17:30:00 is normal. Those four cases are pinned by named tests.

### 2.1 Concurrency without a transaction manager

Clock-out updates an existing row. A read-then-write sequence would race if the same
employee double-clicked or two kiosks marked the same person. The DAO resolves it in
one conditional statement:

```sql
UPDATE registro_asistencia SET hora_salida = ?, estado_salida = ?
WHERE id_empleado = ? AND fecha = ? AND hora_salida IS NULL AND hora_entrada < ?
```

If zero rows are affected, `RegistroDaoJdbc` raises `ExcepcionNegocio`, so a second
clock-out cannot overwrite the first and a clock-out earlier than the clock-in never
lands. The database also enforces `UNIQUE (id_empleado, fecha)` and
`CHECK (hora_salida IS NULL OR hora_salida > hora_entrada)`, giving two independent
layers. The remaining gap is multi-statement work: there is no unit of work, no pool
and no explicit transaction, because today every operation is a single statement.

### 2.2 Why the rules do not live in the database

Some of the rules are policies, not data invariants:

- V4 (weekends) is a labour policy that can change with a collective agreement.
- V5/V6 thresholds are fixed by the case but should eventually come from `turno`.
- V1–V3 produce user-facing messages that a constraint violation cannot express well.

Structural invariants stay in MariaDB: uniqueness, foreign keys and the
clock-order check. That split is the reason the service can be tested with a fake
DAO and the schema can still reject corrupt rows written by any other path.

## 3. Layering that decouples Swing and JDBC

```mermaid
flowchart TB
    subgraph UI["ui · presentation"]
        Login["VentanaLogin"]
        Admin["VentanaAdmin"]
        Worker["VentanaTrabajador"]
    end
    subgraph Service["servicio · rules"]
        SA["ServicioAsistencia"]
        SU["ServicioUsuarios"]
    end
    subgraph DAO["dao · persistence"]
        IF["DAO interfaces"]
        IMPL["*DaoJdbc"]
        CON["Conexion"]
    end
    subgraph Model["modelo · domain"]
        M["Area · Empleado · Turno · RegistroAsistencia"]
    end
    DB[("MariaDB")]
    Login --> SU
    Admin --> SU
    Worker --> SA
    SA --> IF
    SU --> IF
    IF --> IMPL
    IMPL --> CON
    CON --> DB
    Admin -.->|"read-only reports"| IMPL
```

| Layer        | Package    | Knows                            | Must not know                |
| ------------ | ---------- | -------------------------------- | ---------------------------- |
| Presentation | `ui`       | Services, models, Swing, FlatLaf | SQL or JDBC                  |
| Service      | `servicio` | DAO interfaces, models, rules    | Windows, `JOptionPane`, JDBC |
| Persistence  | `dao`      | SQL, JDBC, MariaDB, models       | Business rules or UI         |
| Domain       | `modelo`   | Nothing                          | Every layer                  |

`VentanaLogin` chooses `VentanaAdmin` or `VentanaTrabajador` based on the
authenticated role. The service layer notifies errors with `ExcepcionNegocio`, which
the UI translates into a friendly message; the service never imports Swing. The DAO
implementations never validate business rules; they map rows to model objects and
raise persistence errors.

The UI reaches reports through `ServicioReportes`, which exposes typed methods
(`atrasos`, `salidasAnticipadas`, `inasistencias`, `resumen`, `registros`) and binds
the optional dates with `PreparedStatement`. The earlier direct call from
`VistaAdmin` to `RegistroDao.consultaTabla(String)` was removed, closing debt #3.

### 3.1 The testing payoff — and its limit

`ServicioAsistencia` accepts its DAO by constructor, so the 19 rule tests use
`@Mock RegistroDao` and never open a connection. Two patterns make the tests
convincing:

- an `ArgumentCaptor` reads the time and status passed to `insertarEntrada` or
  `registrarSalida`, proving the classification, not just the absence of an
  exception;
- `verify(dao, never())` proves that a rejected rule performed no write.

`ServicioUsuarios` used to construct `EmpleadoDaoJdbc`, `AreaDaoJdbc` and
`TurnoDaoJdbc` as field initializers, which forced `ServicioUsuariosTest` to
intercept construction with `mockConstruction`. It now accepts the DAOs,
`ServicioAuditoria` and an injectable `Clock` by constructor, so the login lockout and
audit assertions use plain mocks and a mutable test clock.

## 4. Schema history with Flyway

The schema is versioned in `database/migrations/V1..V6`:

| Version | Contents                                                                                                    |
| ------- | ----------------------------------------------------------------------------------------------------------- |
| V1      | `area`, `turno`, `empleado`, `registro_asistencia` and the three report views, InnoDB/`utf8mb4`             |
| V2      | Widens `empleado.clave` to `VARCHAR(255)` so PBKDF2 hashes fit                                              |
| V3      | Unique key on `(id_empleado, fecha)`, report indexes, foreign keys and `CHECK` constraints                  |
| V4      | Fictional demo data: 3 areas, 4 shifts and 25 employees, all seeded with the legacy SHA-256 password format |
| V5      | `feriado` holiday calendar and 16 fictional 2026 holidays                                                   |
| V6      | `auditoria_evento`, the append-only login and employee-management audit trail                               |

Flyway reads `classpath:db/migration`. `scripts/migrate.ps1` synchronizes
`database/migrations` into `src/main/resources/db/migration` before packaging, so the
same migrator runs from the IDE, `target/classes` or the fat jar. `Migrador` reads
`DB_URL`, `DB_USER` and `DB_PASSWORD`, refuses to run without a password, verifies
connectivity and returns the number of applied migrations. It is idempotent because
Flyway compares version and checksum against `flyway_schema_history`; editing an
already-applied file stops the migration with a checksum mismatch.

The application runs the migrator at startup in `Principal`, skippable with
`-Dmigrar=false` or `SKIP_MIGRATIONS=true` when a DBA owns the schema. Errors are
shown with the URL and the `docker compose up -d db` hint instead of a stack trace.

Local MariaDB runs from `docker compose up -d db` (MariaDB 11.4, host port 3307,
`utf8mb4`, `healthcheck.sh --connect --innodb_initialized`). `database/schema-demo.sql`
is a full snapshot for manual imports; it is generated by concatenating the
migrations and is not read by Flyway.

### 4.1 Verification at three levels

1. **Migrations themselves** — `MariaDbAsistenciaIT` applies Flyway V1..V6 to a real
   MariaDB 11.4 container and verifies the applied versions, the demo rows, the three
   report views, the holiday calendar, the audit table and the foreign keys. The
   documented `scripts/migrate.ps1` flow covers local installations.
2. **DAO mapping** — the H2 DAO suites (`RegistroDaoJdbcTest`, `EmpleadoDaoJdbcTest`,
   `FeriadoDaoJdbcTest`, `TurnoDaoJdbcTest`) create an equivalent schema in MySQL mode
   and exercise real JDBC types (`LocalDate`, `LocalTime`, `NULL` clock-out) without a
   server.
3. **Repository schema** — `src/test/resources/schema-h2.sql` mirrors the tables the
   DAO uses, so a mapping regression fails fast in the default test cycle;
   `SchemaMigrationsTest` keeps the migrations, the packaged copies and
   `database/schema-demo.sql` aligned.

The earlier gap between declared and exercised Testcontainers capability is closed by
`MariaDbAsistenciaIT` and its dedicated CI job. The remaining limit is scope: the
suite validates the rules, the DAO and the schema, not every screen interaction.

## 5. Password migration: SHA-256 to PBKDF2

The original version stored `SHA-256(password)` as 64 hexadecimal characters. That
is unsuitable for passwords: it is fast, unsalted and vulnerable to precomputed
tables. The replacement is PBKDF2-HMAC-SHA256 with a random salt, and the migration
had to be transparent to existing users.

`PasswordUtil.hash` produces a self-describing value:

```text
pbkdf2$600000$<base64 16-byte salt>$<base64 32-byte derived key>
```

`PasswordUtil.verificar` supports both generations:

1. If the stored value matches `[a-fA-F0-9]{64}`, it is treated as legacy SHA-256 and
   compared in constant time with `MessageDigest.isEqual`.
2. Otherwise it must have exactly four `$`-separated parts, the algorithm marker
   `pbkdf2`, an iteration count between 100,000 and 1,000,000, a 16-byte salt and a
   32-byte hash. Anything malformed returns `false` without throwing.
3. Comparison is constant-time, and the iteration count is read from the stored
   value, so the work factor can be raised without invalidating existing hashes.

The transparent upgrade happens in `ServicioUsuarios.autenticar`: after a successful
verification, if the stored value still looks like SHA-256, the service hashes the
plaintext with PBKDF2, updates the row through `actualizarClave` and updates the
in-memory model. The user notices nothing; the next login uses the new format.
Migration V2 widened the column for the longer value, and V4 deliberately seeds every
demo password as SHA-256 so the upgrade path is exercised by the demo database.

Seven `PasswordUtilTest` cases cover random salts, correct and incorrect
verification, legacy hashes in both cases, ten malformed formats, null parameters and
the absence of a minimum-length policy in the utility. The real cost is visible: 600k
iterations make that class take several seconds, which is the point of a slow hash.

What is still missing: no password pepper or HSM; raising the PBKDF2 iteration
constant does not rehash existing passwords automatically (verification honors the
count stored in each hash); a 6-character minimum; no lockout or rate limiting; and
login messages that distinguish unknown email, disabled user and wrong password
(useful for support, but an account-enumeration channel). Those are product-security
decisions left explicitly in the debt table.

## 6. Accessible FlatLaf UI with headless screenshots

The presentation layer is a small design system, not a collection of hand-styled
windows:

- `Paleta` is a record with light and dark variants for every visible colour.
- `Estilo` centralizes typography sizes, spacing, component helpers and the active
  palette; windows are expected to ask it rather than create colours or fonts.
- `Tema` applies FlatLaf (`FlatLightLaf` / `FlatDarkLaf`), persists the preference in
  `~/.quimicaandina/ui.properties` under the key `tema`, and can switch the theme at
  runtime by re-applying the look and feel.

Accessibility is implemented, not asserted:

- `Estilo.accesible` sets accessible names and descriptions on search fields, date
  filters, report selectors, buttons and the status bar.
- The administration tabs expose accessible names and descriptions for the tabbed
  pane.
- Buttons use mnemonics (`N`, `E`, `L`, `A`, `X`, `C`), tabs use `Alt+1..n`, and
  success/error feedback is announced through the status bar text.

### 6.1 Real screenshots without opening a window

`Capturas` generates the README images in headless mode. It does not use
`java.awt.Robot` and does not display a window: it builds each window's content panel
with demo data, lays it out at **1280×800**, paints it into a `BufferedImage` with
antialiasing, and writes a PNG to `docs/screenshots/`.

```java
panel.setSize(ANCHO, ALTO);
layout(panel);
BufferedImage imagen = new BufferedImage(ANCHO, ALTO, BufferedImage.TYPE_INT_RGB);
panel.printAll(imagen.createGraphics());
```

It applies the light theme for four captures and the dark theme for the sign-in
capture, then refuses to finish if any file is smaller than 20 KB — a cheap guard
against blank or truncated images. The result is reproducible documentation: the
screenshots come from the same panels users see, and regenerating them is a command,
not a manual screenshot session.

The limit is equally clear: the headless component tests verify panel behaviour,
badges, CSV escaping and the asynchronous `TareasUI` contract, but complete windows
and keyboard/focus order are still verified manually with the user guide.

## 7. Test strategy and CI

The suite is 166 JUnit 5 cases in the Maven build:

| Class                            | Type                               | Cases | What it proves                                                             |
| -------------------------------- | ---------------------------------- | ----: | -------------------------------------------------------------------------- |
| `ServicioAsistenciaTest`         | Unit, Mockito                      |    19 | V1–V6, boundary times, happy paths, null moment, delegation                |
| `ServicioAsistenciaTurnosTest`   | Unit, Mockito                      |    26 | V5/V6 per shift, fallback thresholds, holidays and weekend rules           |
| `ServicioUsuariosTest`           | Unit, Mockito + `Clock`            |    22 | Creation, duplicates, generic login, lockout, policy, legacy-hash migration, logical delete, audit |
| `ServicioAuditoriaTest`          | Unit, Mockito                      |     6 | Login and employee events, column truncation and best-effort auditing      |
| `ServicioReportesTest`           | Unit, Mockito                      |    11 | Typed report SQL, optional filters, parameter binding and row mapping      |
| `ServicioReportesH2Test`         | H2, short cycle                    |     7 | Corrected `LEFT JOIN`, missing clock-outs, absences and date filters       |
| `PasswordUtilTest`               | Unit, no mocks                     |     7 | PBKDF2 salts, verification, malformed hashes, SHA-256 compatibility        |
| `PasswordSecurityTest`           | Unit, no mocks                     |    12 | PBKDF2 contract, salt randomness, iteration bounds and legacy migration    |
| UI component suites              | Headless Swing                     |    21 | Login, worker, admin, badges, message banner, CSV and `SwingWorker`        |
| `SchemaMigrationsTest`           | Unit, H2 + files                   |     7 | Consecutive versions, synced copies, exact snapshot and H2 constraints     |
| `ArchitectureRulesTest`          | Unit, source scan                  |     7 | Layer dependency rules and no console output in service/DAO                |
| H2 DAO suites                    | Integration, `@Tag("integration")` |    21 | JDBC mapping for employees, holidays, shifts and attendance records        |
| `MariaDbAsistenciaIT`            | Testcontainers, MariaDB 11.4       |     8 | Flyway V1..V6, real DAO SQL, PBKDF2 migration, UNIQUE/FK/CHECK             |

`./mvnw test` runs 145 unit, H2 and headless component tests. `./mvnw test -Pintegration`
adds the 21 H2 DAO tests, for 166 cases. `MariaDbAsistenciaIT` is executed
explicitly against Docker in its own CI job, so the regular integration profile does
not require a container runtime. The DAO tests set `db.url`, `db.user` and
`db.password` before `Conexion` is loaded, so the real DAO connects to H2 without
modifying production code.

`./mvnw verify` adds JaCoCo (`target/site/jacoco/index.html`) and SpotBugs. SpotBugs
is informative and does not fail the build. CI runs `clean verify` on a Java 21/25
matrix, uploads the JaCoCo report and the fat jar, and runs a separate MariaDB 11.4
service integration job on pushes to `main` plus a dedicated Testcontainers job.

What the strategy buys: every rule boundary has a name and a failing condition, most
of them run in seconds without Docker, and the real-engine suite now validates the
MariaDB-specific behaviour that H2 approximates. What it does not buy: confidence
about full-window layout, keyboard navigation and focus order.

## 8. Trade-offs and lessons

1. **Rules in a service, invariants in the database.** This split gives friendly
   messages and fast unit tests while keeping corrupt rows out. The cost is that the
   same rule can appear twice (for example, the clock order check exists in Java and
   as a `CHECK`), and the two must be kept aligned.
2. **Time must be injectable.** The `marcarEntrada(id, momento)` overload is the
   single most valuable design decision in the service. Without it, the boundary tests
   would depend on the wall clock and would be either flaky or impossible.
3. **Dependency injection is test design.** `ServicioAsistencia` and `ServicioUsuarios`
   take their DAOs, which keeps the services pleasant to test; earlier, the user service
   constructed its DAOs and forced `mockConstruction`. The difference is not academic —
   it changes how confidently the suite can be extended.
4. **One conditional `UPDATE` is a valid concurrency control for one row.** It avoids
   a transaction manager, but it does not generalize to multi-statement operations.
   A pool and explicit transactions are the next step when reports start writing.
5. **A declared capability must become an exercised one.** Testcontainers and the
   MariaDB CI service looked like real-database coverage in the configuration long
   before a committed test connected to them. `MariaDbAsistenciaIT` now closes that
   gap; the lesson is that configuration is not evidence.
6. **Fixed thresholds are a product decision with an expiry date.** The case fixed
   09:30 and 17:30, while `turno` already stored per-employee schedules. V5/V6 now
   use the assigned shift with the historical values only as a fallback, which keeps
   old data working while making the product rule explicit.
7. **Headless screenshots are documentation infrastructure.** Generating them from the
   real panels keeps the README honest and makes visual changes reviewable; they do not
   replace interaction tests.

## 9. If the project continued

Ordered by risk and user impact:

1. **Complete the audit trail** for manual mark corrections and catalogue changes,
   building on `auditoria_evento` (V6) and `ServicioAuditoria`.
2. **Finish password and session hardening**: administrative reset flow, session
   expiry and MFA on top of the 8-character policy, generic login and 15-minute lockout.
3. **Extend the calendar**: justified absences, vacations, night shifts and overtime,
   now that shifts and holidays are first-class data.
4. **Refine absence reports**: date of hiring, working days per period and the
   semantics of the summary percentages.
5. **Add Swing interaction tests** for focus order, keyboard mnemonics and validation
   messages, complementing the headless screenshots and component tests.
6. **Extend `ArchitectureRulesTest` to presentation** and keep the schema snapshot
   guard in CI; `SchemaMigrationsTest` already verifies the exact concatenation.

## 10. Reproducing the evidence

```bash
# Unit, H2 and headless UI suite (145 cases)
./mvnw -B test

# Unit + H2 DAO integration (166 cases)
./mvnw -B test -Pintegration

# Real MariaDB 11.4 suite with Testcontainers (8 cases, needs Docker)
./mvnw -B verify -Pintegration -Dtest=MariaDbAsistenciaIT

# Full verification: tests, fat jar, JaCoCo, SpotBugs
./mvnw -B verify
```

```bash
# MariaDB 11.4 + Flyway migrations + demo data
cp .env.example .env
docker compose up -d db
./mvnw -B -DskipTests package
export DB_URL='jdbc:mariadb://localhost:3307/sistema_asistencia'
export DB_USER='asistencia'
export DB_PASSWORD='<MARIADB_PASSWORD from .env>'
java -cp target/asistencia-2.0.0-jar-with-dependencies.jar \
  cl.quimicaandina.asistencia.db.Migrador
java -jar target/asistencia-2.0.0-jar-with-dependencies.jar
```

```bash
# Regenerate README screenshots headlessly
java -Djava.awt.headless=true \
  -cp target/asistencia-2.0.0-jar-with-dependencies.jar \
  cl.quimicaandina.asistencia.ui.Capturas
```

## 11. Key files

| Concern                                     | File                                                                             |
| ------------------------------------------- | -------------------------------------------------------------------------------- |
| Business rules V1–V6                        | `src/main/java/cl/quimicaandina/asistencia/servicio/ServicioAsistencia.java`     |
| Login, user management, transparent rehash  | `src/main/java/cl/quimicaandina/asistencia/servicio/ServicioUsuarios.java`       |
| PBKDF2 and legacy SHA-256 verification      | `src/main/java/cl/quimicaandina/asistencia/util/PasswordUtil.java`               |
| Legacy hash helper                          | `src/main/java/cl/quimicaandina/asistencia/util/HashUtil.java`                   |
| DAO contracts                               | `src/main/java/cl/quimicaandina/asistencia/dao/RegistroDao.java`                 |
| Conditional clock-out and report queries    | `src/main/java/cl/quimicaandina/asistencia/dao/RegistroDaoJdbc.java`             |
| Connection configuration                    | `src/main/java/cl/quimicaandina/asistencia/dao/Conexion.java`                    |
| Flyway entry point                          | `src/main/java/cl/quimicaandina/asistencia/db/Migrador.java`                     |
| Startup, migrations and global error dialog | `src/main/java/cl/quimicaandina/asistencia/Principal.java`                       |
| Versioned schema                            | `database/migrations/V1..V6`                                                     |
| Design tokens and accessibility helpers     | `src/main/java/cl/quimicaandina/asistencia/ui/Paleta.java`, `Estilo.java`        |
| Theme persistence and FlatLaf               | `src/main/java/cl/quimicaandina/asistencia/ui/Tema.java`                         |
| Headless screenshot generator               | `src/main/java/cl/quimicaandina/asistencia/ui/Capturas.java`                     |
| Rule tests                                  | `src/test/java/cl/quimicaandina/asistencia/servicio/ServicioAsistenciaTest.java` |
| H2 DAO integration test                     | `src/test/java/cl/quimicaandina/asistencia/dao/RegistroDaoJdbcTest.java`         |
