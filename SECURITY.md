# Política de seguridad

Este documento explica cómo reportar una vulnerabilidad, qué cubre el proyecto
y qué datos personales maneja la aplicación. La aplicación es un proyecto de
portafolio con datos ficticios, pero su modelo de datos es el de un sistema real
de asistencia laboral y debe tratarse con el mismo cuidado.

## Versiones soportadas

| Versión | Soporte |
| --- | --- |
| 3.x | Sí. Se aplican correcciones sobre la rama `main`. |
| 2.x | No. Versión histórica sin mantenimiento. |
| 1.x | No. Versión histórica sin mantenimiento. |

La versión vigente se declara en `pom.xml`; los releases publican el fat jar
`asistencia-<versión>-jar-with-dependencies.jar`.

## Cómo reportar una vulnerabilidad

**No abras un issue público.** Usá el reporte privado de GitHub:

1. Entrá a <https://github.com/Sokir1/quimica-andina/security/advisories/new>.
2. Describí el problema con el mayor detalle posible:
   - versión o commit afectado;
   - pasos para reproducirlo;
   - impacto esperado (confidencialidad, integridad o disponibilidad);
   - entorno (Java, MariaDB, sistema operativo);
   - una prueba de concepto mínima, si la tenés.
3. No adjuntes datos personales reales, contraseñas ni volcados de la base.

Si el formulario privado no está disponible, abrí un issue mínimo pidiendo un
canal privado, **sin incluir detalles explotables**.

### Qué esperar

El proyecto no tiene SLA ni programa de recompensas. Se atiende por mejor
esfuerzo: se confirma la recepción, se evalúa el impacto, se prepara la
corrección y se coordina la divulgación con quien reportó. Se pide no publicar
los detalles hasta que exista una versión corregida o hayan pasado 90 días,
lo que ocurra primero.

## Alcance

**En alcance:**

- Código Java de `src/main/java`, incluida la autenticación, las reglas de
  negocio y el acceso a datos.
- Esquema, vistas y migraciones de `database/`.
- Scripts de `scripts/` y workflows de `.github/`.
- El fat jar distribuido en los releases.
- Documentación que describe el comportamiento de seguridad.

**Fuera de alcance:**

- La instalación local de MariaDB, el sistema operativo y la red: hardening,
  actualizaciones, cortafuegos y respaldos son responsabilidad de quien despliega.
- Vulnerabilidades en dependencias de terceros. Deben reportarse al proyecto
  upstream; acá se actualizan con Dependabot.
- Las credenciales de demostración publicadas (`demo12345`,
  `admin@example.com`): son datos ficticios intencionales, no una filtración.
- Ingeniería social, acceso físico a un equipo desbloqueado y denegación de
  servicio contra una aplicación de escritorio local.
- La plataforma de GitHub (Actions, CodeQL, advisories).

## Datos que maneja la aplicación

La aplicación registra **asistencia de personas identificadas**, por lo que
todos estos datos son datos personales:

| Categoría | Datos | Dónde |
| --- | --- | --- |
| Identificación | RUN, nombres, apellidos, correo, teléfono opcional | tabla `empleado` |
| Datos laborales | cargo, área, turno, fecha de contratación, rol, estado activo | tablas `empleado`, `area`, `turno` |
| Asistencia | fecha, hora de entrada y salida, estado (`PUNTUAL`, `ATRASADA`, `NORMAL`, `ANTICIPADA`) | tabla `registro_asistencia` |
| Auditoría | correo del actor, acción, detalle y fecha del evento | tabla `auditoria_evento` |
| Credenciales | hash PBKDF2 con sal (o SHA-256 heredado); nunca la contraseña en claro | columna `empleado.clave` |

No se almacenan datos biométricos, de salud, de remuneraciones ni de terceros.
Los datos de `database/schema-demo.sql` son ficticios y no corresponden a
personas reales.

La asistencia permite inferir presencia, ausencia, atrasos y jornada de una
persona identificada. En Chile aplica la Ley 19.628 sobre protección de la vida
privada y, desde diciembre de 2026, la Ley 21.719 de protección de datos
personales. Este documento no es asesoría legal.

## Controles implementados

- Contraseñas nuevas con **PBKDF2-HMAC-SHA256**, 600 000 iteraciones y sal
  aleatoria de 16 bytes.
- Comparación de hashes en tiempo constante (`MessageDigest.isEqual`).
- Los hashes SHA-256 heredados se aceptan solo para lectura y se reemplazan por
  PBKDF2 en el siguiente inicio de sesión exitoso.
- Las operaciones de escritura y búsqueda usan `PreparedStatement`; los reportes
  ejecutan SQL fijo definido en la aplicación, no SQL armado con datos del usuario.
- `DB_PASSWORD` es obligatoria por variable de entorno o propiedad de la JVM; no
  hay contraseñas de base embebidas en el código.
- El borrado de personas es lógico (`activo = 0`) para no perder el historial.
- El alta de personas valida el formato del correo y el inicio de sesión rechaza
  usuarios desactivados.
- El login devuelve un mensaje genérico ante correo inexistente, usuario inactivo
  o clave incorrecta, para no permitir la enumeración de cuentas.
- Después de cinco intentos fallidos, el correo queda bloqueado quince minutos en
  un rastreador en memoria; el bloqueo también se aplica a correos inexistentes.
- Las claves nuevas o cambiadas deben tener al menos ocho caracteres.
- La tabla `auditoria_evento` (migración V6) registra inicios de sesión exitosos y
  fallidos, altas, modificaciones y desactivaciones de personas, con actor,
  acción, detalle y fecha. La escritura de auditoría es de mejor esfuerzo: un
  fallo no bloquea la operación de negocio, pero queda como advertencia en el log.

## Limitaciones conocidas

- **Sin TLS por defecto:** el proyecto no configura cifrado en el transporte
  hacia MariaDB; el conector usa su valor por defecto. Es obligatorio habilitarlo
  en un despliegue real.
- **Conexión directa a la base:** el cliente de escritorio necesita las
  credenciales de MariaDB. Un equipo comprometido puede acceder a la base con
  esos permisos.
- **Sin MFA y sin caducidad de sesión.** El bloqueo por intentos fallidos es en
  memoria y por proceso: reiniciar la aplicación lo libera y no se comparte entre
  equipos. No reemplaza un rate limiting centralizado.
- **La auditoría es append-only desde la aplicación, pero no está encadenada
  criptográficamente.** Un administrador de la base todavía podría alterar filas;
  para eso hacen falta permisos restringidos y respaldos.
- **Sin cifrado propio en reposo:** depende de MariaDB, del sistema de archivos
  y de los respaldos.
- **Roles en la aplicación, no en la base:** el usuario JDBC tiene los mismos
  permisos para toda la aplicación; la separación administrador/empleado se
  valida en la interfaz y los servicios.
- **La interfaz Swing no tiene pruebas automatizadas de seguridad.**

## Recomendaciones de despliegue

1. **Nunca uses las cuentas demo en producción.** Creá usuarios reales con
   contraseñas únicas y largas (12 caracteres o más), y desactivá las cuentas de
   demostración.
2. **Habilitá TLS en la base de datos.** Por ejemplo:
   `DB_URL=jdbc:mariadb://db.interna:3306/sistema_asistencia?sslMode=verify-full`,
   con la CA de la empresa en el truststore de la JVM. No uses `sslMode=trust`
   ni aceptes certificados sin validar.
3. **Usá un usuario de base con privilegios mínimos:** `SELECT`, `INSERT` y
   `UPDATE` sobre `sistema_asistencia.*`. El flujo normal no actualiza ni borra
   `auditoria_evento`; si separás permisos, no le des `UPDATE`/`DELETE` en esa
   tabla. Las migraciones deben ejecutarse con una cuenta separada que tenga solo
   los permisos DDL necesarios. No uses `root` para la aplicación.
4. **No expongas MariaDB a Internet.** Dejá el puerto 3306 en una red privada,
   con cortafuegos y, si es remoto, VPN o túnel SSH.
5. **Gestioná el secreto fuera del repositorio.** `DB_PASSWORD` debe venir de un
   gestor de secretos o del entorno del equipo; no la escribas en archivos
   versionados, scripts ni capturas. Rotala si se sospecha una filtración.
6. **Respaldá y protegé los respaldos.** Los backups contienen datos personales:
   cifralos, guardalos fuera del equipo, restringí el acceso y probá la
   restauración periódicamente.
7. **Minimizá el acceso y la retención.** Limitá quién puede consultar la base y
   los reportes, eliminá o anonimizá registros antiguos según la política de la
   empresa, y no copies exportaciones a equipos compartidos.
8. **Endurecé el equipo cliente:** disco cifrado, bloqueo de pantalla, sistema
   actualizado, antivirus y una cuenta de usuario sin privilegios de
   administrador.
9. **No registres datos sensibles en logs.** Si agregás logging, no incluyas
   contraseñas, hashes, RUN ni correos completos.
10. **Revisá los avisos de Dependabot y CodeQL** y aplicá las actualizaciones de
    seguridad en la rama `main`.

## Si sospechás una filtración

1. Rotá la contraseña del usuario de base y la de las cuentas afectadas.
2. Desactivá las cuentas comprometidas y revisá los accesos recientes en MariaDB.
3. Preservá los registros y la evidencia antes de limpiar.
4. Evaluá la notificación a las personas afectadas y a la autoridad según la
   normativa aplicable.
5. Documentá el incidente y las medidas tomadas.

---

Última revisión: 2026-11-29.
