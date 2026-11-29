# Registro de cambios

Todos los cambios notables de este proyecto se documentan en este archivo.

El formato sigue [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/)
y el versionado sigue [Semantic Versioning](https://semver.org/lang/es/).

## [Unreleased]

### Agregado

- Reglas V5 y V6 por turno: el atraso y la salida anticipada se calculan con
  `turno.hora_entrada` y `turno.hora_salida`, con respaldo 09:30:00/17:30:00
  cuando el empleado no tiene turno.
- Calendario de feriados: tabla `feriado` en la migración V5, modelo, DAO JDBC y
  rechazo explícito de marcaciones en fechas feriadas.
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

### Cambiado

- `EmpleadoDaoJdbc.modificar` persiste la columna `activo` y `ServicioUsuarios`
  expone activar/desactivar; el formulario puede desactivar y reactivar cuentas
  sin borrar filas.
- `Conexion.URL` usa `jdbc:mariadb://...` por defecto, alineado con el driver y
  el esquema MariaDB del proyecto.
- El esquema versionado sube a V5 (`database/migrations/V5__feriados.sql`) y el
  snapshot `database/schema-demo.sql` se regenera con esa migración.
- El build pasa de `javac` manual a Maven Wrapper con Java 21, fat jar
  ejecutable, JaCoCo y SpotBugs.
- La integración continua deja de compilar a mano y usa `./mvnw clean verify`
  en la matriz de Java.
- El README y la guía de contribución describen el flujo Maven, los comandos de
  verificación y el formato de commits.
- La interfaz ejecuta login, marcaciones, catálogos, empleados y reportes con
  `TareasUI` (`SwingWorker`) fuera del Event Dispatch Thread, con cursor de
  espera, controles deshabilitados y manejo uniforme de errores.
- La documentación de arquitectura marca como resueltas las deudas #5 (JDBC en
  el EDT) y #9 (snapshot manual), y como mitigada la #11 (cobertura de UI).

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
