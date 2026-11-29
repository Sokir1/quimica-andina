# Registro de cambios

Todos los cambios notables de este proyecto se documentan en este archivo.

El formato sigue [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/)
y el versionado sigue [Semantic Versioning](https://semver.org/lang/es/).

## [Unreleased]

### Agregado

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
- `ServicioReportes` con métodos tipados, filtros opcionales de fecha y
  `PreparedStatement`; el resumen corrige el `LEFT JOIN` que contaba a empleados
  sin registros como salidas sin marcar.
- Migración `V6__auditoria_eventos.sql`, `AuditoriaDao`, `AuditoriaDaoJdbc` y
  `ServicioAuditoria`; se registran accesos y altas, modificaciones o
  desactivaciones de empleados.
- Pruebas de `ServicioReportes`, `ServicioAuditoria` y del endurecimiento de
  `ServicioUsuarios`, incluida una base H2 para el caso del `LEFT JOIN`.

### Seguridad

- Mensaje genérico de login para evitar la enumeración de correos.
- Bloqueo en memoria de cinco intentos fallidos por quince minutos, con `Clock`
  inyectable.
- Política de clave mínima de ocho caracteres en altas y cambios.

### Cambiado

- El build pasa de `javac` manual a Maven Wrapper con Java 21, fat jar
  ejecutable, JaCoCo y SpotBugs.
- La integración continua deja de compilar a mano y usa `./mvnw clean verify`
  en la matriz de Java.
- El README y la guía de contribución describen el flujo Maven, los comandos de
  verificación y el formato de commits.
- La UI de reportes ya no arma SQL: `VentanaAdmin` consume `ServicioReportes`.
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
