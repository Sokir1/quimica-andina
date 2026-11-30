# Arquitectura · Química Andina

Referencia técnica del control de asistencia: contexto, contenedores, capas, modelo de datos real, flujos y deuda conocida. Está alineada con `src/main/java` y `database/schema-demo.sql`.

- [README](../README.md) · [Guía de usuario](GUIA-USUARIO.md) · [Contribución](../CONTRIBUTING.md)

## 1. Contexto

Química Andina es una empresa de compra y venta de productos químicos. El sistema registra la asistencia diaria del personal y entrega reportes básicos a Recursos Humanos.

| Persona | Necesidad | Uso del sistema |
| --- | --- | --- |
| **Administrador de RRHH** | Mantener al personal y revisar asistencia | Crea, modifica y desactiva trabajadores; asigna área, turno y rol; consulta atrasos, salidas anticipadas, inasistencias y resumen. |
| **Trabajador** | Registrar su jornada | Inicia sesión, marca entrada y salida en su propio portal. |
| **Soporte o DBA** | Operar la instalación | Crea la base, respalda, aplica migraciones y revisa incidentes. |

La aplicación se ejecuta como jar de escritorio en una PC de oficina o un quiosco con Windows y JDK 21. MariaDB vive en la misma máquina o en un servidor de la red local. No hay servidor de aplicaciones, navegador ni API HTTP: Swing se conecta por JDBC.

```mermaid
flowchart LR
    Admin["Administrador de RRHH"]
    Trabajador["Trabajador"]
    App["Aplicación de escritorio<br/>Java 21 + Swing"]
    DB[("MariaDB 11<br/>sistema_asistencia")]
    Admin -->|"gestiona usuarios y reportes"| App
    Trabajador -->|"marca entrada y salida"| App
    App -->|"JDBC, puerto 3306"| DB
```

El sistema asume una sola empresa, una base `sistema_asistencia` y conectividad directa. No está pensado para internet público ni para múltiples organizaciones.

## 2. Contenedores

Hay dos contenedores desplegables: la aplicación de escritorio (Java 21, Swing, JDBC, fat jar) y la base de datos (MariaDB 11, InnoDB, `utf8mb4`). El esquema se versiona en `database/migrations/V1..V6` y se aplica con Flyway; `database/schema-demo.sql` es el snapshot completo para importación manual. El entorno local de MariaDB se levanta con `docker compose up -d db` y el detalle operativo está en [BASE-DE-DATOS.md](BASE-DE-DATOS.md).

```mermaid
flowchart TB
    subgraph Puesto["PC de oficina o quiosco"]
        APP["asistencia-2.0.0-jar-with-dependencies.jar"]
    end
    subgraph Datos["Servidor o instancia local"]
        DB[("MariaDB 11<br/>sistema_asistencia")]
    end
    APP -->|"JDBC"| DB
```

## 3. Capas y regla de dependencia

| Capa | Paquete | Componentes |
| --- | --- | --- |
| Presentación | `ui` | `VentanaLogin`, `VentanaAdmin`, `VentanaTrabajador`, `VistaLogin`, `VistaAdmin`, `VistaTrabajador`, `DialogoEmpleado`, `TareasUI`, `Estilo`, `BotonColor`, `Principal`. |
| Servicio | `servicio` | `ServicioAsistencia` (V1–V6), `ServicioUsuarios`, `ServicioReportes`, `ServicioAuditoria`, `ControlIntentosLogin`, `ExcepcionNegocio`. |
| Persistencia | `dao` | Interfaces DAO (incluidas `FeriadoDao` y `AuditoriaDao`), implementaciones `*DaoJdbc`, `Conexion`, `ResultadoTabla`. |
| Dominio | `modelo` | `Area`, `Empleado`, `Turno`, `Feriado`, `RegistroAsistencia`, `EventoAuditoria`. |

```mermaid
flowchart TB
    subgraph UI["ui · Presentación"]
        Login["VentanaLogin"]
        Admin["VentanaAdmin"]
        Trab["VentanaTrabajador"]
    end
    subgraph Serv["servicio · Reglas"]
        SA["ServicioAsistencia"]
        SU["ServicioUsuarios"]
        SR["ServicioReportes"]
        SAD["ServicioAuditoria"]
    end
    subgraph Dao["dao · Persistencia"]
        IF["Interfaces DAO"]
        IMPL["*DaoJdbc"]
        CON["Conexion"]
    end
    DB[("MariaDB")]
    Login --> SU
    Admin --> SU
    Admin --> SR
    Trab --> SA
    SR --> IF
    SU --> SAD
    SAD --> IF
    SU --> IF
    SA --> IF
    IF --> IMPL
    IMPL --> CON
    CON --> DB
```

Las dependencias apuntan hacia abajo: presentación → servicio → persistencia → MariaDB. El paquete `modelo` es transversal: sus clases se usan en las tres capas y no dependen de ellas. Los servicios no conocen ventanas; los DAO no conocen reglas de negocio. La UI ya no arma SQL: `ServicioReportes` expone métodos tipados y concentra las consultas de solo lectura. `ServicioUsuarios` registra accesos y mutaciones de personas mediante `ServicioAuditoria`, y aplica el bloqueo temporal de login. `Principal` configura el Look and Feel y abre el login; `VentanaLogin` elige `VentanaAdmin` o `VentanaTrabajador` según el rol.

## 4. Modelo de datos

El esquema real usa nombres singulares: `area`, `turno`, `empleado`, `feriado` y `registro_asistencia`. **No existe una tabla `usuarios`**: el usuario es un `empleado` con `correo`, `clave` y `rol`.

```mermaid
erDiagram
    AREA ||--o{ EMPLEADO : "agrupa"
    TURNO ||--o{ EMPLEADO : "asigna"
    EMPLEADO ||--o{ REGISTRO_ASISTENCIA : "tiene"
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

- `area`: `id_area` PK autoincremental; `nombre_area` `VARCHAR(50)` único.
- `turno`: `nombre_turno` `VARCHAR(40)` único; `CHECK (hora_salida > hora_entrada)`.
- `empleado`: `run` `VARCHAR(12)` único; `correo` `VARCHAR(100)` único; `clave` `VARCHAR(255)`; `rol` `ENUM('ADMINISTRADOR','EMPLEADO')`; `activo` `TINYINT(1)`; FKs a `turno` y `area`.
- `feriado`: `fecha` `DATE` única; `descripcion` `VARCHAR(120)`; la crea la migración V5 con datos demo de 2026. El servicio consulta esta tabla antes de aceptar una marcación.
- `registro_asistencia`: `UNIQUE (id_empleado, fecha)`; `hora_salida` admite `NULL`; `CHECK (hora_salida IS NULL OR hora_salida > hora_entrada)`; FK `ON DELETE RESTRICT ON UPDATE CASCADE`.
- `auditoria_evento` (V6): `id` `BIGINT` autoincremental; `actor` `VARCHAR(120)`; `accion` `VARCHAR(60)`; `detalle` `VARCHAR(500)`; `creado_en` `TIMESTAMP DEFAULT CURRENT_TIMESTAMP`. Es append-only y no tiene FK: sobrevive a la desactivación de la persona auditada.

`empleado.activo` es borrado lógico: conserva el historial y bloquea el login. `registro_asistencia` guarda una fila por empleado y día; la entrada se inserta con `hora_salida = NULL` y la salida se actualiza de forma condicional para evitar sobrescrituras. `empleado.clave` almacena PBKDF2 (ver [ADR 0004](adr/0004-pbkdf2-para-contrasenas.md)) o un SHA-256 hexadecimal heredado que se migra en el primer login correcto.

El panel usa tres vistas: `vw_reporte_atrasos` (empleados activos con `estado_entrada = 'ATRASADA'`), `vw_reporte_salidas_anticipadas` (`estado_salida = 'ANTICIPADA'`) y `vw_resumen_asistencia` (días registrados, atrasos, anticipadas y salidas sin marcar por empleado, con `LEFT JOIN`). `ServicioReportes` usa las dos primeras con filtros opcionales de fecha. El resumen usa SQL propio porque la vista histórica cuenta como “salida sin marcar” a los empleados sin ningún registro; la consulta nueva suma solo filas con entrada y sin salida. Los reportes de inasistencias, resumen y registros ya no viven en `VentanaAdmin`.

## 5. Secuencias

### 5.1 Login

```mermaid
sequenceDiagram
    autonumber
    actor P as Persona usuaria
    participant UI as VentanaLogin
    participant SU as ServicioUsuarios
    participant DAO as EmpleadoDaoJdbc
    participant AUD as ServicioAuditoria
    participant DB as MariaDB
    P->>UI: correo y clave
    UI->>SU: autenticar(correo, clave)
    alt correo bloqueado por cinco fallos en 15 minutos
        SU->>AUD: loginFallido(correo, bloqueo)
        SU-->>UI: ExcepcionNegocio (mensaje de bloqueo)
    else no bloqueado
        SU->>DAO: buscarPorCorreo(correo)
        DAO->>DB: SELECT ... WHERE correo = ?
        DB-->>DAO: fila o NULL
        alt sin registro, inactivo o clave incorrecta
            SU->>SU: registrarFallo (el quinto activa el bloqueo)
            SU->>AUD: loginFallido(correo, motivo)
            SU-->>UI: ExcepcionNegocio (mensaje genérico)
        else correcta
            opt hash SHA-256 heredado de 64 hex
                SU->>DAO: actualizarClave(id, PBKDF2)
                DAO->>DB: UPDATE empleado SET clave = ?
            end
            SU->>SU: limpiar fallos acumulados
            SU->>AUD: loginExitoso(correo, rol)
            SU-->>UI: Empleado autenticado
            UI->>UI: abrir panel segun rol
        end
    end
```

Los fallos usan un mensaje genérico que no distingue correo inexistente, usuario desactivado ni clave incorrecta; así la respuesta no permite enumerar cuentas. El bloqueo es en memoria (cinco fallos por correo, quince minutos) y el `Clock` se inyecta para probarlo. Cada intento y cada éxito quedan en `auditoria_evento` mediante `ServicioAuditoria`.

### 5.2 Entrada

```mermaid
sequenceDiagram
    autonumber
    actor T as Trabajador
    participant UI as VentanaTrabajador
    participant SA as ServicioAsistencia
    participant FD as FeriadoDaoJdbc
    participant DAO as RegistroDaoJdbc
    participant TD as TurnoDaoJdbc
    participant DB as MariaDB
    T->>UI: MARCAR ENTRADA
    UI->>SA: marcarEntrada(id)
    SA->>SA: validar dia habil (V4)
    alt fin de semana
        SA-->>UI: ExcepcionNegocio V4
    else dia habil
        SA->>FD: buscarPorFecha(fecha)
        FD->>DB: SELECT ... FROM feriado
        alt fecha feriado
            SA-->>UI: ExcepcionNegocio de feriado
        else dia habil sin feriado
            SA->>DAO: buscarPorEmpleadoYFecha(id, fecha)
            DAO->>DB: SELECT ...
            alt ya existe registro (V1)
                SA-->>UI: ExcepcionNegocio V1
            else sin registro
                SA->>TD: buscarPorEmpleado(id)
                TD->>DB: SELECT ... JOIN empleado
                SA->>SA: hora > turno.horaEntrada ? ATRASADA : PUNTUAL (V5)
                SA->>DAO: insertarEntrada(id, fecha, hora, estado)
                DAO->>DB: INSERT INTO registro_asistencia ...
                SA-->>UI: confirmacion (V7)
            end
        end
    end
```

Orden de validación: V4 → feriado → V1 → V5. V5 compara contra `turno.hora_entrada`; si el empleado no tiene turno (o el turno no informa esa hora) se usa 09:30:00. La hora se trunca a segundos: con el horario por defecto, 09:30:00 es puntual y 09:30:01 es atrasada.

### 5.3 Salida

```mermaid
sequenceDiagram
    autonumber
    actor T as Trabajador
    participant UI as VentanaTrabajador
    participant SA as ServicioAsistencia
    participant FD as FeriadoDaoJdbc
    participant DAO as RegistroDaoJdbc
    participant TD as TurnoDaoJdbc
    participant DB as MariaDB
    T->>UI: MARCAR SALIDA
    UI->>SA: marcarSalida(id)
    SA->>SA: validar dia habil (V4)
    alt fin de semana
        SA-->>UI: ExcepcionNegocio V4
    else dia habil
        SA->>FD: buscarPorFecha(fecha)
        FD->>DB: SELECT ... FROM feriado
        alt fecha feriado
            SA-->>UI: ExcepcionNegocio de feriado
        else dia habil sin feriado
            SA->>DAO: buscarPorEmpleadoYFecha(id, fecha)
            DAO->>DB: SELECT ...
            alt sin entrada (V2)
                SA-->>UI: ExcepcionNegocio V2
            else con entrada
                alt ya tiene salida (V3)
                    SA-->>UI: ExcepcionNegocio V3
                else salida pendiente
                    alt hora <= hora_entrada
                        SA-->>UI: error, la salida debe ser posterior
                    else hora valida
                        SA->>TD: buscarPorEmpleado(id)
                        TD->>DB: SELECT ... JOIN empleado
                        SA->>SA: hora < turno.horaSalida ? ANTICIPADA : NORMAL (V6)
                        SA->>DAO: registrarSalida(id, fecha, hora, estado)
                        DAO->>DB: UPDATE ... WHERE hora_salida IS NULL AND hora_entrada < ?
                        SA-->>UI: confirmacion (V7)
                    end
                end
            end
        end
    end
```

El `UPDATE` condicional evita que dos peticiones simultáneas sobrescriban una salida. Si no actualiza una fila, el DAO lanza una excepción de negocio. V6 compara contra `turno.hora_salida`; si el empleado no tiene turno se usa 17:30:00.

### 5.4 Reportes

```mermaid
sequenceDiagram
    autonumber
    actor A as Administrador de RRHH
    participant UI as VentanaAdmin
    participant SR as ServicioReportes
    participant DAO as RegistroDaoJdbc
    participant DB as MariaDB
    A->>UI: abre una pestana
    UI->>SR: atrasos / inasistencias / resumen / registros(desde, hasta)
    SR->>DAO: consultaTabla(SQL fijo, parametros)
    DAO->>DB: SELECT sobre vista o consulta
    DB-->>DAO: columnas y filas
    DAO-->>SR: ResultadoTabla
    SR-->>UI: ReporteTabla con filas tipadas
    UI->>UI: llenar JTable y contador
```

Pestañas: Gestión de Usuarios, Reporte de Atrasos, Salidas Anticipadas, Inasistencias, Resumen por Trabajador y Turnos. Las cinco últimas son de solo lectura. Las consultas de la ventana se ejecutan con `TareasUI` (un envoltorio de `SwingWorker`): el trabajo JDBC corre fuera del hilo de eventos y la tabla se llena cuando el resultado vuelve al EDT, con cursor de espera y controles deshabilitados mientras tanto. `ServicioReportes` valida el rango, liga las fechas con `PreparedStatement` y traduce las filas JDBC a registros tipados.

### 5.5 Validaciones

| Código | Validación | Operación | Efecto |
| --- | --- | --- | --- |
| V1 | Ya existe entrada para el empleado y la fecha | Entrada | Bloquea. |
| V2 | No existe entrada para la fecha | Salida | Bloquea. |
| V3 | Ya existe salida para la fecha | Salida | Bloquea. |
| V4 | Fecha sábado o domingo | Entrada y salida | Bloquea. |
| V5 | Entrada posterior a `turno.hora_entrada` (09:30:00 sin turno) | Entrada | Marca `ATRASADA`; no bloquea. |
| V6 | Salida anterior a `turno.hora_salida` (17:30:00 sin turno) | Salida | Marca `ANTICIPADA`; no bloquea. |
| — | Fecha registrada en la tabla `feriado` | Entrada y salida | Bloquea con un mensaje que incluye la descripción del feriado. |
| V7 | Confirmación al usuario | Entrada y salida | Mensaje informativo. |

La salida anterior o igual a la entrada también bloquea, aunque no tenga un código V propio.

## 6. Decisiones de diseño

- [ADR 0001 · Java Swing para la interfaz de escritorio](adr/0001-java-swing-para-escritorio.md): fat jar sin servidor web para oficina o quiosco.
- [ADR 0002 · JDBC sin ORM](adr/0002-jdbc-sin-orm.md): SQL explícito y DAO para un modelo pequeño.
- [ADR 0003 · Reglas de negocio en el servicio](adr/0003-reglas-de-negocio-en-servicio.md): V1–V6 en `ServicioAsistencia` y probadas sin base.
- [ADR 0004 · PBKDF2 para contraseñas](adr/0004-pbkdf2-para-contrasenas.md): sal e iteraciones, con migración desde SHA-256.
- [ADR 0005 · Pruebas con JUnit 5](adr/0005-pruebas-con-junit.md): suite automatizada con Mockito, AssertJ y perfil de integración.
- [ADR 0006 · Clasificar la asistencia según el turno y rechazar feriados](adr/0006-reglas-por-turno-y-calendario-feriados.md): V5/V6 usan `turno.hora_entrada` y `turno.hora_salida`; la tabla `feriado` de V5 bloquea marcaciones en el calendario.
- [ADR 0007 · Reportes tipados y auditoría administrativa](adr/0007-servicio-reportes-tipado-y-auditoria.md): reemplaza el SQL libre de la UI por un servicio de reportes y registra las operaciones administrativas; implementado con `ServicioReportes`, `ServicioAuditoria` y la migración V6.
- [ADR 0008 · JDBC fuera del hilo de eventos de Swing](adr/0008-swingworker-fuera-del-edt.md): `TareasUI` ejecuta login, marcaciones, catálogos y reportes con `SwingWorker`, sin bloquear el EDT.
- [ADR 0009 · Pruebas rápidas y MariaDB real con Testcontainers](adr/0009-pruebas-integracion-mariadb-testcontainers.md): H2 para el ciclo rápido y `MariaDbAsistenciaIT` contra MariaDB 11.4 en CI.

## 7. Deuda técnica y hoja de ruta

| # | Deuda | Impacto | Mitigación |
| --- | --- | --- | --- |
| 1 | ~~**Umbrales fijos vs turnos**~~ **Resuelto** | V5 y V6 ya se calculan con el horario del turno asignado; un turno de 07:00 a 16:00 o de 12:00 a 20:00 se clasifica contra su propia jornada. | Implementado con `TurnoDao.buscarPorEmpleado` y respaldo 09:30/17:30 cuando no hay turno. |
| 2 | **Reportes limitados** — parcialmente resuelto | Las inasistencias ya solo cuentan días hábiles (lunes a viernes), excluyen los feriados de V5 y descartan las fechas anteriores a `fecha_contratacion`; el porcentaje sigue usando todos los días con algún registro y, al no persistirse la fecha de desactivación, los empleados inactivos se excluyen por completo. El `LEFT JOIN` que contaba a empleados sin registros como “salida sin marcar” ya está corregido en `ServicioReportes`. | Modelar ausencias justificadas y fecha de desactivación; revisar la semántica del resumen. |
| 3 | ~~**DAO desde la UI**~~ **Resuelto** | `ServicioReportes` expone métodos tipados (`atrasos`, `salidasAnticipadas`, `inasistencias`, `resumen`, `registros`), liga fechas con `PreparedStatement` y la UI ya no arma SQL. `RegistroDao.consultaTabla` sigue disponible para pruebas y consultas internas con parámetros. | Implementado (ADR 0007). |
| 4 | **Conexiones por operación** | No hay unidad de trabajo para varias escrituras. | Pool y transacciones explícitas cuando existan operaciones compuestas. |
| 5 | ~~**JDBC en el hilo de eventos**~~ **Resuelto** | Login y consultas bloqueaban la interfaz. | `TareasUI` ejecuta login, marcaciones, catálogos, empleados y reportes fuera del EDT, con cursor de espera, botones deshabilitados y manejo uniforme de errores (ADR 0008). |
| 6 | **Sin auditoría** — parcialmente resuelto | `auditoria_evento` (V6) registra login exitoso/fallido y altas, modificaciones y desactivaciones de empleados. Aún no se auditan correcciones manuales de marcas ni cambios de catálogos. | Completar eventos cuando existan esas operaciones. |
| 7 | **Contraseñas y sesión** — parcialmente resuelto | Clave mínima de 8, mensaje genérico de login y bloqueo temporal de 5 intentos por 15 minutos. Quedan autoservicio, expiración y MFA. | Recuperación administrada, caducidad de sesión y segundo factor. |
| 8 | **Calendario parcial** — parcialmente resuelto | Los feriados ya se validan (V5), pero faltan permisos, vacaciones, turnos nocturnos y horas extra. | Ampliar el calendario con ausencias justificadas y reglas para jornadas nocturnas. |
| 9 | ~~**Snapshot generado a mano**~~ **Resuelto** | Las migraciones versionadas son la fuente de verdad y `database/schema-demo.sql` se regenera concatenándolas. | `SchemaMigrationsTest` verifica versiones consecutivas, copias idénticas en recursos, concatenación exacta del snapshot y validez del esquema H2; se ejecuta en `mvn test` y en CI. |
| 10 | ~~**Código y comentarios heredados**~~ **Resuelto** | `PruebaHumo` y `EmpleadoDao.autenticar` se retiraron; los comentarios de `Empleado` y `EmpleadoDao` describen PBKDF2 y la migración del SHA-256 heredado. | Implementado. |
| 11 | ~~**Cobertura de UI e integración**~~ **Resuelta** | Pruebas de componentes en modo headless (`TareasUI`, `VistaLogin`, `VistaTrabajador`, `VistaAdmin`, `DialogoEmpleado`, `BadgeEstado`, `ExportadorCsv`, `PanelMensaje`), `ArchitectureRulesTest` y `PasswordSecurityTest`; `MariaDbAsistenciaIT` aplica Flyway V1..V6 y ejercita los DAO contra MariaDB 11.4 real con Testcontainers en un job de CI dedicado. | Implementado. |
| 12 | **Nomenclatura** | Tablas singulares en español frente a “usuarios”, “áreas” y “registros” del caso. | Documentar el mapeo; renombrar solo con migración. |
| 13 | ~~**Estado activo no persistido al modificar**~~ **Resuelto** | `EmpleadoDaoJdbc.modificar` ya incluye `activo` en el `UPDATE` y `ServicioUsuarios` expone activar y desactivar. | Implementado; la prueba H2 verifica desactivación y reactivación. |
| 14 | ~~**URL por defecto heredada**~~ **Resuelto** | `Conexion.URL` usa `jdbc:mariadb://localhost:3306/sistema_asistencia` por defecto. | Implementado; el esquema y el driver MariaDB quedan alineados. |

**Verificación actual (Wave 2):** `.\mvnw.cmd -B clean verify` ejecuta **145 pruebas**
del ciclo corto (unitarias, H2 y UI headless) y empaqueta el fat jar con JaCoCo y
SpotBugs. `.\mvnw.cmd -B verify -Pintegration` suma **21 pruebas de DAO contra H2**
y **7 pruebas de `MariaDbAsistenciaIT`** con Testcontainers contra MariaDB 11.4 real
(en un fork de Failsafe), para un total de **173 pruebas**. Sin Docker, la suite
MariaDB se omite y el perfil ejecuta 166.

**Corto plazo:** semántica de inasistencias y porcentaje, auditoría de correcciones de marcas y cambios de catálogos.

**Mediano plazo:** autoservicio y caducidad de sesión, ampliar el calendario con feriados por año y ausencias justificadas, pool y transacciones, y extender la verificación de arquitectura a la capa de presentación.

**Largo plazo:** API y app web/móvil si el negocio lo necesita, integración con nómina sin convertir esto en una planilla de pago, y biometría solo con consentimiento y base legal.

## 8. Referencias

- [README](../README.md) · [English README](../README.en.md) · [Guía de usuario](GUIA-USUARIO.md) · [Contribución](../CONTRIBUTING.md)
- [Pruebas automatizadas](PRUEBAS.md) · [Runbook de operación](RUNBOOK-OPERACION.md) · [Case study en inglés](CASE-STUDY.md)
- [Esquema de demostración](../database/schema-demo.sql) · [Base de datos y migraciones](BASE-DE-DATOS.md) · [Migración V2](../database/migrations/V2__password_length.sql) · [Migración V5](../database/migrations/V5__feriados.sql) · [Migración V6 de auditoría](../database/migrations/V6__auditoria_eventos.sql)
- [ADR 0006](adr/0006-reglas-por-turno-y-calendario-feriados.md) · [ADR 0007](adr/0007-servicio-reportes-tipado-y-auditoria.md) · [ADR 0008](adr/0008-swingworker-fuera-del-edt.md) · [ADR 0009](adr/0009-pruebas-integracion-mariadb-testcontainers.md)
- [ServicioAsistencia](../src/main/java/cl/quimicaandina/asistencia/servicio/ServicioAsistencia.java) · [ServicioUsuarios](../src/main/java/cl/quimicaandina/asistencia/servicio/ServicioUsuarios.java) · [ServicioReportes](../src/main/java/cl/quimicaandina/asistencia/servicio/ServicioReportes.java) · [ServicioAuditoria](../src/main/java/cl/quimicaandina/asistencia/servicio/ServicioAuditoria.java)
- [PasswordUtil](../src/main/java/cl/quimicaandina/asistencia/util/PasswordUtil.java)
