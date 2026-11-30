# Engineering case study · Química Andina attendance control

A Java 21 desktop application that records employee clock-in and clock-out for a
chemical-trading company, classifies each mark against the case rules V1–V6 using
the employee's shift and the company holiday calendar, and gives Human Resources a
small set of typed attendance reports. This case study explains how the rules were
made testable without a database, how a legacy password format was migrated
transparently, how the schema is versioned with Flyway, and how the v3.0 wave
addressed the original debt list: shift-aware thresholds, report SQL out of the UI,
a real MariaDB integration suite, an audit trail, login lockout and a non-blocking
Swing UI.

- Repository: [Química Andina](../README.en.md) · Spanish README: [README.md](../README.md)
- Stack: Java 21, Swing + FlatLaf, JDBC, MariaDB 11, Flyway, Maven
- Tests: 147 JUnit 5 cases in the fast suite and 175 with `-Pintegration`
  (21 H2 DAO integration cases plus 7 real MariaDB 11.4 Testcontainers cases)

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
6. **Close the debt without weakening the fast suite.** The v3.0 iteration had to add
   shift-aware rules, reports, security and responsiveness while keeping the
   database-free tests quick and deterministic.

## 2. Business rules as first-class code

`ServicioAsistencia` is deliberately small. It holds the case thresholds, depends on
the DAO interfaces it needs, exposes two public operations (`marcarEntrada` and
`marcarSalida`) with overloads that accept an explicit `LocalDateTime`, and keeps a
working-day guard.

```java
public static final LocalTime HORA_LIMITE_ENTRADA = LocalTime.of(9, 30, 0);
public static final LocalTime HORA_LIMITE_SALIDA = LocalTime.of(17, 30, 0);
```

Two design decisions make the rules testable:

- **Time is a parameter, not an ambient dependency.** The public no-argument methods
  use `LocalDateTime.now()`; the overloads accept a `LocalDateTime` and truncate it
  to seconds. Tests pass fixed Mondays and exact boundary times, so nothing depends
  on when the suite runs.
- **Persistence is an interface.** The service takes its DAO collaborators as
  interfaces; the no-argument constructor wires the JDBC implementations for the UI.
  A Mockito double can therefore assert both the outcome and the absence of writes.

### 2.1 Shift-aware classification and the holiday calendar

The case document fixes 09:30 and 17:30, but the schema has always had a `turno`
table with entry and exit times, referenced by each employee. v3 connects the two
instead of leaving that as permanent debt:

- Before classifying a mark, the service resolves the employee's shift through
  `TurnoDao` and uses the shift's `horaEntrada` and `horaSalida` for V5 and V6.
- The original 09:30:00 and 17:30:00 constants remain the documented case baseline
  and the values pinned by the boundary tests; they are not duplicated in the UI.
- `FeriadoDao` answers the calendar question: the service rejects the holidays
  loaded from the calendar created by `V5__feriados.sql`, in addition to the
  weekend guard that V4 already enforced.

This is the difference between a hard-coded demo and a product rule: the threshold
is data, but the classification and its messages stay in one testable service
instead of escaping into SQL or Swing.

The validation order is part of the specification:

| Moment    | Order | Rule                                            | Effect                                       |
| --------- | ----- | ----------------------------------------------- | -------------------------------------------- |
| Clock-in  | 1     | V4: Saturday or Sunday                          | Reject before touching the DAO               |
| Clock-in  | 2     | Calendar: holiday in `feriado`                  | Reject with the holiday description          |
| Clock-in  | 3     | V1: record already exists for the day           | Reject                                       |
| Clock-in  | 4     | V5: time after the shift start                  | Insert as `ATRASADA`; exactly on time is `PUNTUAL` |
| Clock-out | 1     | V4: Saturday or Sunday                          | Reject                                       |
| Clock-out | 2     | Calendar: holiday in `feriado`                  | Reject with the holiday description          |
| Clock-out | 3     | V2: no clock-in                                 | Reject                                       |
| Clock-out | 4     | V3: clock-out already recorded                  | Reject                                       |
| Clock-out | 5     | Clock-out not later than clock-in               | Reject                                       |
| Clock-out | 6     | V6: time before the shift end                   | Update as `ANTICIPADA`; exactly on time is `NORMAL` |

The boundary behaviour is exact: `isAfter` and `isBefore` are strict, and the time is
truncated to seconds first, so 09:30:00 is punctual, 09:30:01 is late, 17:29:59 is
early and 17:30:00 is normal. Those four cases are pinned by named tests, and the
shift-aware path adds tests where the threshold comes from `turno` rather than from
the constants.

### 2.2 Concurrency without a transaction manager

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

### 2.3 Why the rules do not live in the database

Some of the rules are policies, not data invariants:

- V4 is a labour policy. The calendar is data, but whether a day is workable and how
  to explain a rejection remain product decisions.
- V5/V6 thresholds now come from `turno`, but the classification, the status values
  and the user-facing messages stay in the service.
- V1–V3 produce user-facing messages that a constraint violation cannot express well.

Structural invariants stay in MariaDB: uniqueness, foreign keys and the
clock-order check. That split is the reason the service can be tested with fake
DAOs and the schema can still reject corrupt rows written by any other path.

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
        SR["ServicioReportes"]
        SAu["ServicioAuditoria"]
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
    Admin --> SR
    Worker --> SA
    SA --> IF
    SU --> IF
    SR --> IF
    SAu --> IF
    IF --> IMPL
    IMPL --> CON
    CON --> DB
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

The old conscious violation is gone: the administration UI no longer composes report
SQL or calls `RegistroDao.consultaTabla(String)`. Reports go through
`ServicioReportes`, which returns typed results, and `TareasUI` runs the JDBC-backed
calls in a `SwingWorker`. `ArchitectureRulesTest` now enforces the direction that
the diagram promises: `modelo` imports no DAO, service, UI, `java.sql`, Swing or AWT; `dao`
imports no service, UI, Swing or AWT; `servicio` imports no UI, Swing, AWT or
`java.sql`; and service and DAO classes do not write to `System.out` or
`System.err`.

### 3.1 The testing payoff — and its limit

`ServicioAsistencia` takes its DAO interfaces by constructor, so the rule tests use
`@Mock` collaborators and never open a connection. Two patterns make the tests
convincing:

- an `ArgumentCaptor` reads the time and status passed to `insertarEntrada` or
  `registrarSalida`, proving the classification, not just the absence of an
  exception;
- `verify(dao, never())` proves that a rejected rule performed no write.

`ServicioUsuarios` is the remaining counter-example. It still constructs its JDBC
DAOs as field initializers instead of accepting them everywhere, so its tests have
to intercept construction with Mockito's `mockConstruction`. That works, but it is a
smell: the service is doing dependency resolution, and the test is coupled to an
implementation detail. Constructor injection should be extended there.

`ArchitectureRulesTest` is deliberately dependency-free: it walks `src/main/java`,
replaces comments and literals with spaces so a commented import is not a violation,
extracts the real `import` statements and checks the allowed packages per layer.
The same scanner rejects `System.out`/`System.err` in service and DAO code, which is
how the rule survives refactors instead of being a one-time cleanup.

### 3.2 Typed reports instead of SQL in the UI

The v2 report path was generic: `VistaAdmin` held SQL constants and called
`RegistroDao.consultaTabla(String)`, which returned a `ResultadoTabla` of column
names and `Object[]` rows. It worked, but the UI knew the schema, the queries could
not be tested without the UI, and each report carried its own join semantics.

v3 moves the queries into `ServicioReportes`, which exposes typed report methods and
returns typed report results to the presentation layer. That change made the
missing-clock-out case explicit: a day with a clock-in but no clock-out is an open
day, and a report must neither drop it nor count it as a completed normal day. The
fixed reports anchor on the employee-day set and use a `LEFT JOIN` against
attendance, so an incomplete day is visible as a missing exit instead of
disappearing behind an inner join. The same distinction now has a name and can be
asserted in a test, which is the point of moving it out of a string constant.

### 3.3 The update that wrote the national ID into the phone column

One persistence bug surfaced while the real-database suite was being added:
`EmpleadoDaoJdbc.modificar` passed eleven insert-order parameters into a ten-column
`UPDATE`, so the password hash landed in the `telefono` column and MariaDB rejected
the write with `Data too long for column 'telefono'`. v3 fixes the parameter mapping
and the integration suite exercises the update path. The H2 suite did not cover that
path, which is exactly the kind of gap a real-server test closes.

## 4. Schema history with Flyway

The schema is versioned in `database/migrations/V1..V6`:

| Version | Contents                                                                                                    |
| ------- | ----------------------------------------------------------------------------------------------------------- |
| V1      | `area`, `turno`, `empleado`, `registro_asistencia` and the three report views, InnoDB/`utf8mb4`             |
| V2      | Widens `empleado.clave` to `VARCHAR(255)` so PBKDF2 hashes fit                                              |
| V3      | Unique key on `(id_empleado, fecha)`, report indexes, foreign keys and `CHECK` constraints                  |
| V4      | Fictional demo data: 3 areas, 4 shifts and 25 employees, all seeded with the legacy SHA-256 password format |
| V5      | Holiday calendar read by `FeriadoDao`, so V4 can reject holidays as non-working days                        |
| V6      | Audit schema written by `ServicioAuditoria`                                                                 |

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

The built-in JDBC URL now uses the MariaDB driver
(`jdbc:mariadb://localhost:3306/sistema_asistencia`), so a local MariaDB on the
default port works without an override. The Docker setup still publishes 3307, so
`DB_URL` must be set explicitly when using the container.

### 4.1 Verification at four levels

1. **Migrations themselves** — `MariaDbAsistenciaIT` boots MariaDB 11.4 in a
   Testcontainers container and applies the Flyway chain against a real server.
2. **DAO mapping** — `RegistroDaoJdbcTest` creates an equivalent H2 schema in MySQL
   mode and exercises real JDBC types (`LocalDate`, `LocalTime`, `NULL` clock-out)
   without a server.
3. **Migration set** — `SchemaMigrationsTest` covers the versioned files and the
   classpath mirror used by Flyway, so a missing, duplicated or misnamed migration
   fails in the fast suite.
4. **Repository schema** — `src/test/resources/schema-h2.sql` mirrors the tables the
   DAO uses, so a mapping regression fails fast in the default test cycle.

The honest gap from v2 is closed: the Testcontainers suite is committed, it really
connects to MariaDB 11.4, and CI runs it in a dedicated job. The remaining caveat is
the demo snapshot: it is still a concatenation artifact, not a schema generated and
compared in CI.

## 5. Password migration and authentication hardening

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

`PasswordUtilTest` and `PasswordSecurityTest` cover random salts, correct and
incorrect verification, legacy hashes in both cases, malformed formats, iteration
bounds, truncated or tampered hashes, Unicode-normalized inputs and the migration
from a legacy value to a valid PBKDF2 value. The tests also pin the format described
in ADR 0004: 600,000 iterations, a 16-byte salt and a 32-byte derived key.

v3 adds the account-level policies the utility cannot express:

- **Generic login errors.** Unknown email, disabled user and wrong password return
  the same message, closing the account-enumeration channel the case study used to
  call out.
- **Lockout.** `ControlIntentosLogin` blocks further attempts for 15 minutes after
  five failures inside that window.
- **Minimum length.** New and changed passwords must be at least 8 characters,
  raised from the previous 6-character floor.
- **Audit trail.** `ServicioAuditoria` writes security-relevant events through the
  audit schema added by `V6__auditoria_eventos.sql`.
- **Less dead surface.** The unused `PruebaHumo` console harness was deleted, so the
  production tree no longer carries a second, unmaintained entry point.

What is still missing: no password pepper or HSM, and raising the PBKDF2 iteration
constant does not rehash existing passwords automatically (verification honors the
count stored in each hash). Those are product-security decisions left explicitly in
the debt table.

## 6. Accessible FlatLaf UI with headless verification

The presentation layer is a small design system, not a collection of hand-styled
windows:

- `Paleta` is a record with light and dark variants for every visible colour.
- `Estilo` centralizes typography sizes, spacing, component helpers and the active
  palette; windows are expected to ask it rather than create colours or fonts.
- `Tema` applies FlatLaf (`FlatLightLaf` / `FlatDarkLaf`), persists the preference in
  `~/.quimicaandina/ui.properties` under the key `tema`, and can switch the theme at
  runtime by re-applying the look and feel.

Accessibility is implemented in the UI:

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

### 6.2 Keeping JDBC off the event thread

v2 admitted that report and DAO calls ran on the Swing event dispatch thread, so a
slow or remote database froze the window. v3 moves those calls behind `TareasUI`, a
small helper that wraps each database-backed operation in a `SwingWorker`: the
worker thread performs the service call, and the done handler returns the result or
the translated error to the event thread. The window can keep painting, the status
bar can explain that work is in progress, and the service layer stays synchronous
and easy to test.

The limit is scope, not intent: `TareasUI` removes the blocking I/O from the EDT, but
it does not add a connection pool or a background transaction model. Those remain
infrastructure work for a later iteration.

### 6.3 Headless Swing tests

The suite now builds the real panels and windows with demo data under
`java.awt.headless=true` and asserts their component tree, labels and table contents
without opening a display or using `Robot`. The tests catch the kind of regression
the screenshots cannot: a renamed button, a missing column or a table that no longer
receives its typed rows.

They do not replace interaction testing. Keyboard focus order, real mnemonics and
pixel-level layout still need the manual pass described in the user guide, and the
headless snapshots remain documentation rather than an accessibility audit.

## 7. Test strategy and CI

The suite is deliberately layered so the fast cycle stays database-free:

| Class                           | Type                                 | What it proves                                                                 |
| ------------------------------- | ------------------------------------ | ------------------------------------------------------------------------------ |
| `ServicioAsistenciaTest`        | Unit, Mockito                        | V1–V6, shift and holiday thresholds, boundary times, no write on rejection     |
| `ServicioUsuariosTest`          | Unit, Mockito                        | Creation, duplicates, login by role, legacy-hash migration, logical delete     |
| `PasswordUtilTest`              | Unit, no mocks                       | PBKDF2 format and verification, malformed hashes, SHA-256 compatibility        |
| `PasswordSecurityTest`          | Unit, no mocks                       | Unique salts, iteration bounds, tampered/truncated hashes, legacy migration    |
| `ArchitectureRulesTest`         | Static analysis in JUnit             | Layer direction, no `java.sql` in service, no Swing in DAO/model, no console   |
| `DocumentacionConsistenciaTest` | Documentation checks in JUnit        | Pom version in scripts and docs; documented MariaDB suite count                |
| `SchemaMigrationsTest`          | Migration set                        | Versioned files and classpath mirror stay complete and consistent              |
| `RegistroDaoJdbcTest`           | Integration, `@Tag("integration")`   | Real JDBC mapping against H2 in MySQL mode                                     |
| `MariaDbAsistenciaIT`           | Integration, Testcontainers          | Real MariaDB 11.4: Flyway, demo data, services, DAOs and constraints           |
| Headless Swing UI tests         | UI, headless                         | Real panels and tables built without a display                                 |

`./mvnw test` runs the fast suite (147 tests). `./mvnw verify` adds JaCoCo
(`target/site/jacoco/index.html`) and SpotBugs; SpotBugs is informative and does not
fail the build. `./mvnw verify -Pintegration` clears the `excludedGroups=integration`
property, adding the 21 H2 DAO cases with Surefire and the 7 `MariaDbAsistenciaIT`
cases with Failsafe in a separate JVM, for 175 tests. The MariaDB class is annotated
`@Testcontainers(disabledWithoutDocker = true)`, so the profile degrades to a skip on
a machine without Docker instead of failing.

The Testcontainers test sets its own JDBC URL from the container, applies the Flyway
chain, and then exercises the real path: demo areas, shifts and employees, the
SHA-256-to-PBKDF2 login migration, the user service, `AreaDao`/`TurnoDao`/
`EmpleadoDao`, attendance marks through `ServicioAsistencia` and `RegistroDaoJdbc`,
and the `UNIQUE (id_empleado, fecha)` constraint. That is the difference between a
declared dependency and an exercised one.

CI runs `clean verify` on a Java 21/25 matrix, uploads the JaCoCo report and the fat
jar, and keeps a separate MariaDB 11.4 integration job for pushes to `main`. The
`integration-mariadb` job runs `MariaDbAsistenciaIT` with the `integration` profile on
a GitHub runner, where Testcontainers can start its own container. CodeQL and the
release workflow are separate files.

What the strategy buys: every rule boundary has a name and a failing condition, the
fast suite runs in seconds without Docker, and the database semantics now have a
real-server test. What it still does not buy: a pool and transaction tests for
multi-statement work, and keyboard/focus interaction coverage for the UI.

## 8. Trade-offs and lessons

1. **Rules in a service, invariants in the database.** This split gives friendly
   messages and fast unit tests while keeping corrupt rows out. The cost is that the
   same rule can appear twice (for example, the clock order check exists in Java and
   as a `CHECK`), and the two must be kept aligned.
2. **Time must be injectable.** The `marcarEntrada(id, momento)` overload is the
   single most valuable design decision in the service. Without it, the boundary tests
   would depend on the wall clock and would be either flaky or impossible.
3. **Dependency injection is test design.** `ServicioAsistencia` takes its DAOs and is
   pleasant to test; `ServicioUsuarios` still constructs its own and forces
   `mockConstruction`. The difference is not academic — it changes how confidently the
   suite can be extended.
4. **One conditional `UPDATE` is a valid concurrency control for one row.** It avoids
   a transaction manager, but it does not generalize to multi-statement operations.
   A pool and explicit transactions are the next step when reports start writing.
5. **A declared capability is not an exercised one.** Testcontainers and the MariaDB
   CI service looked like real-database coverage in v2, but the committed test still
   ran on H2. v3 turned that configuration into a suite that actually boots MariaDB
   11.4 and asserts against it.
6. **Configuration must move with the rules.** Fixed thresholds were convenient for
   the demo and wrong for the product. The shift-aware service now reads `turno`;
   the case baseline survives in the tests, not as the only branch in the code.
7. **Offload I/O at the UI boundary.** `TareasUI` gives the Swing layer one place to
   manage `SwingWorker` and error translation, while services stay synchronous and
   testable. Mixing threading into the service would make every rule test care about
   the EDT.
8. **Security defaults are product decisions.** Generic errors, a five-attempt
   lockout and an 8-character minimum are small code changes with large product
   consequences; an audit trail is what lets support explain a lockout without
   leaking account existence.
9. **Headless screenshots are documentation infrastructure.** Generating them from the
   real panels keeps the README honest and makes visual changes reviewable; headless
   UI tests go one step further by checking structure and state, but neither replaces
   interaction tests.

The v3 decisions are recorded in [ADRs 0006–0009](adr/), and the operational
procedures for startup, migrations, backup and incident triage live in
[RUNBOOK-OPERACION.md](RUNBOOK-OPERACION.md).

## 9. If the project continued

Ordered by risk and user impact:

1. **Model overnight shifts and overtime.** Same-day shift times cover the current
   case, but a night shift or an overtime balance needs calendar arithmetic and an
   explicit policy.
2. **Add a connection pool and explicit transactions.** Every current operation is a
   single statement; reports, audit writes and future batch corrections will need a
   unit of work.
3. **Make PBKDF2 work-factor upgrades self-healing.** Rehash on successful login when
   the stored iteration count is below the current constant, and consider a pepper or
   HSM-backed secret.
4. **Regenerate `database/schema-demo.sql` in CI** from the migrations, with a hash
   check that fails when the snapshot drifts.
5. **Add Swing interaction tests** for focus order, keyboard mnemonics and validation
   messages, complementing the headless screenshots and component tests.

## 10. Reproducing the evidence

```bash
# Fast suite (147 tests: rules, passwords, architecture, migrations, headless UI)
./mvnw -B test

# Full verification: tests, fat jar, JaCoCo, SpotBugs
./mvnw -B verify

# Complete suite: 175 tests, adding 21 H2 DAOs and 7 real MariaDB 11.4 cases
# (Docker required; without it the MariaDB cases are skipped)
./mvnw -B verify -Pintegration
```

```bash
# MariaDB 11.4 + Flyway migrations + demo data
cp .env.example .env
docker compose up -d db
./mvnw -B -DskipTests package
export DB_URL='jdbc:mariadb://localhost:3307/sistema_asistencia'
export DB_USER='asistencia'
export DB_PASSWORD='<MARIADB_PASSWORD from .env>'
java -cp target/asistencia-*-jar-with-dependencies.jar \
  cl.quimicaandina.asistencia.db.Migrador
java -jar target/asistencia-*-jar-with-dependencies.jar
```

```bash
# Regenerate README screenshots headlessly
java -Djava.awt.headless=true \
  -cp target/asistencia-*-jar-with-dependencies.jar \
  cl.quimicaandina.asistencia.ui.Capturas
```

## 11. Key files

| Concern                                          | File                                                                             |
| ------------------------------------------------ | -------------------------------------------------------------------------------- |
| Business rules V1–V6                             | `src/main/java/cl/quimicaandina/asistencia/servicio/ServicioAsistencia.java`     |
| Shift and holiday lookup                         | `src/main/java/cl/quimicaandina/asistencia/dao/TurnoDao.java`, `FeriadoDao.java` |
| Typed reports                                    | `src/main/java/cl/quimicaandina/asistencia/servicio/ServicioReportes.java`       |
| Audit events                                     | `src/main/java/cl/quimicaandina/asistencia/servicio/ServicioAuditoria.java`      |
| Login lockout policy                             | `src/main/java/.../ControlIntentosLogin.java`                                    |
| Login, user management, transparent rehash       | `src/main/java/cl/quimicaandina/asistencia/servicio/ServicioUsuarios.java`       |
| PBKDF2 and legacy SHA-256 verification           | `src/main/java/cl/quimicaandina/asistencia/util/PasswordUtil.java`               |
| Legacy hash helper                               | `src/main/java/cl/quimicaandina/asistencia/util/HashUtil.java`                   |
| DAO contracts                                     | `src/main/java/cl/quimicaandina/asistencia/dao/RegistroDao.java`                 |
| Conditional clock-out and report queries         | `src/main/java/cl/quimicaandina/asistencia/dao/RegistroDaoJdbc.java`             |
| Connection configuration                         | `src/main/java/cl/quimicaandina/asistencia/dao/Conexion.java`                    |
| Flyway entry point                               | `src/main/java/cl/quimicaandina/asistencia/db/Migrador.java`                     |
| Startup, migrations and global error dialog      | `src/main/java/cl/quimicaandina/asistencia/Principal.java`                       |
| Versioned schema                                 | `database/migrations/V1..V6`                                                     |
| Design tokens and accessibility helpers          | `src/main/java/cl/quimicaandina/asistencia/ui/Paleta.java`, `Estilo.java`        |
| Theme persistence and FlatLaf                    | `src/main/java/cl/quimicaandina/asistencia/ui/Tema.java`                         |
| Off-EDT work helper                              | `src/main/java/cl/quimicaandina/asistencia/ui/TareasUI.java`                     |
| Headless screenshot generator                    | `src/main/java/cl/quimicaandina/asistencia/ui/Capturas.java`                     |
| Rule tests                                       | `src/test/java/cl/quimicaandina/asistencia/servicio/ServicioAsistenciaTest.java` |
| Architecture fitness tests                       | `src/test/java/cl/quimicaandina/asistencia/ArchitectureRulesTest.java`           |
| Migration set test                               | `src/test/java/.../SchemaMigrationsTest.java`                                    |
| Real MariaDB integration test                    | `src/test/java/cl/quimicaandina/asistencia/dao/MariaDbAsistenciaIT.java`         |
| H2 DAO integration test                          | `src/test/java/cl/quimicaandina/asistencia/dao/RegistroDaoJdbcTest.java`         |
| Operations runbook                               | `docs/RUNBOOK-OPERACION.md`                                                      |
| Architecture decisions                           | `docs/adr/`                                                                      |
