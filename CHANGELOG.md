# Registro de cambios

Todos los cambios notables de este proyecto se documentan en este archivo.

El formato sigue [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/)
y el versionado sigue [Semantic Versioning](https://semver.org/lang/es/).

## [Unreleased]

### Agregado

- **Integración Wave 2 final:** se fusionan en una sola rama Stage 1 (reglas por
  turno y feriados, UI asincrónica, Testcontainers, documentación en inglés y
  ADR 0006–0009), la capa de reportes tipados con auditoría y el endurecimiento de
  login, y las pruebas de arquitectura y seguridad PBKDF2.
- **Integración Stage 1:** se fusionan las ramas de reglas por turno y feriados,
  UI asincrónica con pruebas headless, pruebas de integración con Testcontainers,
  documentación en inglés y ADR 0006–0009 sobre la base V3 consolidada.
- Reglas V5 y V6 por turno: el atraso y la salida anticipada se calculan con
  `turno.hora_entrada` y `turno.hora_salida`, con respaldo 09:30:00/17:30:00
  cuando el empleado no tiene turno.
- Calendario de feriados: tabla `feriado` en la migración V5, modelo, DAO JDBC y
  rechazo explícito de marcaciones en fechas feriadas.
- Suite `MariaDbAsistenciaIT` (7 pruebas) que aplica Flyway V1..V6 sobre
  **MariaDB 11.4 real** con Testcontainers y valida los DAO JDBC, la migración de
  contraseñas a PBKDF2, las vistas de reporte y las restricciones UNIQUE/FK/CHECK.
  El perfil `integration` la ejecuta con Failsafe en una JVM aparte.
- Job de integración `integration-mariadb` en GitHub Actions para ejecutar
  `MariaDbAsistenciaIT` sin depender del servicio MariaDB del job principal.
- ADR [0006](docs/adr/0006-reglas-por-turno-y-calendario-feriados.md),
  [0007](docs/adr/0007-servicio-reportes-tipado-y-auditoria.md),
  [0008](docs/adr/0008-swingworker-fuera-del-edt.md) y
  [0009](docs/adr/0009-pruebas-integracion-mariadb-testcontainers.md), más el
  [runbook de operación](docs/RUNBOOK-OPERACION.md).
- `README.en.md` y `docs/CASE-STUDY.md` con la versión en inglés del proyecto y
  el caso de ingeniería.
- Pruebas de turnos (temprano, estándar y tarde), feriados, persistencia de
  `activo` y DAO de feriados/turnos contra H2.
- Pipeline de integración continua con matriz de Java 21 y 25, caché de Maven,
  informe de cobertura JaCoCo y publicación del fat jar como artefacto.
- Job de pruebas de integración sobre MariaDB 11.4, reservado para los push a
  `main` y ejecutado con el perfil `integration`.
- Análisis de seguridad con CodeQL para Java en push, pull request y una
  ejecución semanal programada.
- Publicación automática de releases al empujar un tag `v*`, con notas
  autogeneradas y el fat jar adjunto.
- Actualizaciones semanales de Dependabot para Maven y GitHub Actions.
- Plantillas de issue para errores y mejoras, plantilla de pull request con
  checklist de verificación y `CODEOWNERS`.
- Política de seguridad en `SECURITY.md`: reporte privado, alcance, datos
  personales tratados y recomendaciones de despliegue.
- Documentación de arquitectura, ADRs, guía de usuario y guía de contribución.
- Infraestructura de pruebas declarada en el `pom.xml`: JUnit 5, Mockito,
  AssertJ, H2, Testcontainers y perfil `integration`.
- Pruebas de componentes Swing en modo headless para login, portal del
  trabajador, panel de administración, badges, panel de mensajes y exportación
  CSV, más una prueba del contrato asincrónico de `TareasUI`.
- `SchemaMigrationsTest`: verifica versiones consecutivas, copia sincronizada de
  migraciones en recursos, concatenación exacta de `database/schema-demo.sql` y
  validez/restricciones de `schema-h2.sql`.
- `ServicioReportes` con métodos tipados, filtros opcionales de fecha y
  `PreparedStatement`; el resumen corrige el `LEFT JOIN` que contaba a empleados
  sin registros como salidas sin marcar.
- Migración `V6__auditoria_eventos.sql`, `AuditoriaDao`, `AuditoriaDaoJdbc` y
  `ServicioAuditoria`; se registran accesos y altas, modificaciones o
  desactivaciones de empleados.
- Pruebas de `ServicioReportes`, `ServicioAuditoria` y del endurecimiento de
  `ServicioUsuarios`, incluida una base H2 para el caso del `LEFT JOIN`.
- `ArchitectureRulesTest`, que verifica las reglas de dependencia entre capas y
  la ausencia de salida por consola en servicio/DAO.
- `PasswordSecurityTest`, que fija el contrato PBKDF2 de `PasswordUtil`.

### Seguridad

- Mensaje genérico de login para evitar la enumeración de correos.
- Bloqueo en memoria de cinco intentos fallidos por quince minutos, con `Clock`
  inyectable.
- Política de clave mínima de ocho caracteres en altas y cambios.

### Cambiado

- `EmpleadoDaoJdbc.modificar` persiste la columna `activo` y `ServicioUsuarios`
  expone activar/desactivar; el formulario puede desactivar y reactivar cuentas
  sin borrar filas.
- `Conexion.URL` usa `jdbc:mariadb://...` por defecto, alineado con el driver y
  el esquema MariaDB del proyecto.
- El esquema versionado sube a V6 (`V5__feriados.sql` y
  `V6__auditoria_eventos.sql`) y el snapshot `database/schema-demo.sql` se
  regenera con ambas migraciones.
- `SchemaMigrationsTest` se alinea con el esquema H2 fusionado (`CREATE TABLE IF
  NOT EXISTS`, vistas idempotentes y restricciones nombradas) sin perder las
  comprobaciones de UNIQUE, FK, CHECK y del snapshot.
- Los README, `docs/ARCHITECTURE.md` y `docs/PRUEBAS.md` reflejan el estado
  integrado de Wave 2: 145 pruebas en el ciclo corto (unitarias, H2 y UI
  headless) y 173 con el perfil `integration` (145 + 21 H2 + 7 Testcontainers),
  con enlaces a los ADR 0006–0009 y al runbook.
- El build pasa de `javac` manual a Maven Wrapper con Java 21, fat jar
  ejecutable, JaCoCo y SpotBugs.
- La integración continua deja de compilar a mano y usa `./mvnw clean verify`
  en la matriz de Java.
- El README y la guía de contribución describen el flujo Maven, los comandos de
  verificación y el formato de commits.
- La interfaz ejecuta login, marcaciones, catálogos, empleados y reportes con
  `TareasUI` (`SwingWorker`) fuera del Event Dispatch Thread, con cursor de
  espera, controles deshabilitados y manejo uniforme de errores.
- La documentación de arquitectura marca como resueltas las deudas #1 (turnos),
  #3 (DAO desde la UI), #5 (JDBC en el EDT), #9 (snapshot manual), #10 (código
  heredado) y #11 (cobertura de UI e integración), y como parcialmente resueltas
  #6 (auditoría), #7 (contraseñas) y #8 (calendario).
- La UI de reportes ya no arma SQL: `VistaAdmin` consume `ServicioReportes`.
- Se retiraron `PruebaHumo` y `EmpleadoDao.autenticar`, y los comentarios de
  `Empleado`/`EmpleadoDao` describen PBKDF2 y la migración del SHA-256 heredado.

## [1.0.0] - 2026-10-04

Primera versión publicada de la aplicación de asistencia.

### Agregado

- Aplicación de escritorio en Java Swing con login, marcación de entrada y
  salida, administración de personas y reportes de asistencia.
- Reglas de negocio V1–V6 (doble entrada, salida sin entrada, doble salida, fin
  de semana, atraso y salida anticipada) y validaciones complementarias.
- Esquema MariaDB con datos ficticios de demostración, vistas de reporte y la
  migración `001_password_length.sql`.
- Contraseñas con PBKDF2 y compatibilidad de lectura con hashes SHA-256
  históricos.
- Comprobaciones de regresión ejecutables sin base de datos.
- Scripts de PowerShell para compilar, ejecutar y probar.
- Integración continua inicial con `javac` y ejecución de las comprobaciones.
- README y guía de contribución iniciales.
