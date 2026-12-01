# 0009 · Verificar con pruebas rápidas y con MariaDB real en Testcontainers

- **Estado:** aceptado
- **Fecha:** 2026-11-29
- **Decisores:** equipo de Química Andina
- **Contexto técnico:** Maven, JUnit 5, Mockito, AssertJ, H2, Testcontainers, MariaDB 11.4 y Docker

## Contexto y problema

La suite tiene dos velocidades. Las reglas de `ServicioAsistencia`,
`ServicioUsuarios`, `PasswordUtil`, los reportes y la auditoría se prueban con
Mockito y no tocan la base; los DAO se prueban contra H2 en modo MySQL con
`src/test/resources/schema-h2.sql`, bajo la etiqueta `integration` y el perfil
Maven del mismo nombre. La base de partida de esta ola (main antes de consolidar
los cambios) tiene 41 pruebas unitarias y 9 de integración H2; el detalle está en
[PRUEBAS.md](../PRUEBAS.md).

H2 es rápido y cómodo, pero no es MariaDB. El esquema real usa `ENUM`, `CHECK`,
vistas con `LEFT JOIN`, `TIMESTAMPDIFF`, `SUM(condición)`, `ON UPDATE CASCADE`,
`utf8mb4` y migraciones Flyway con el módulo `flyway-mysql`. H2 en modo MySQL
acepta una aproximación, no el dialecto completo. La semántica del resumen que
cuenta una salida faltante para un empleado sin registros no estaba cubierta por
la suite; H2 tampoco reproduce la vista real ni el `LEFT JOIN` con la misma
combinación de datos. Una suite que solo usa H2 puede dar una confianza falsa:
compila, pasa, y el defecto aparece con MariaDB.

El `pom.xml` ya declara Testcontainers (`junit-jupiter` y `mariadb`, versión
1.21.4), y el CI ya tiene un job de integración con MariaDB 11.4. La deuda #11 de
[ARCHITECTURE.md](../ARCHITECTURE.md#7-deuda-técnica-y-hoja-de-ruta) pide pruebas
reales contra MariaDB sin depender de una base levantada a mano.

El problema es incorporar MariaDB real sin convertir cada `mvnw test` en una
prueba lenta que exige Docker, y sin perder la suite rápida que permite iterar en
las reglas de negocio.

## Opciones consideradas

1. **Solo H2 en modo MySQL**, rápido y sin Docker, aceptando la diferencia de
   dialecto.
2. **Solo MariaDB real**, con Testcontainers o un servicio externo, en cada
   ejecución.
3. **Estrategia dual:** suite rápida con Mockito/H2 por defecto y una suite
   MariaDB 11.4 con Testcontainers + Flyway, explícita y separada por etiquetas y
   perfiles Maven.
4. **MariaDB embebido** con MariaDB4j u otra distribución de binarios.
5. **Un servicio MariaDB de Docker Compose** compartido por las pruebas.

## Decisión

Se adopta la opción 3: una suite rápida y dos niveles de integración (H2 y
MariaDB real), con un contrato común.

### Nivel 1: suite rápida (sin Docker)

Se ejecuta con el build normal:

```powershell
.\mvnw.cmd -B test
.\mvnw.cmd -B verify
```

Incluye:

- Reglas V1–V6 y feriados con `ServicioAsistencia` y DAO Mockito, sin reloj real.
- Altas, modificaciones, desactivaciones, reactivaciones, login y migración de
  hash con `ServicioUsuarios` y dobles.
- `PasswordUtil`, sin base.
- `TareasUI` y componentes Swing en modo headless, según
  [ADR 0008](0008-swingworker-fuera-del-edt.md).
- Pruebas de esquema que no necesitan servidor, como la alineación entre
  `database/migrations`, `src/main/resources/db/migration` y
  `database/schema-demo.sql`.

La suite rápida no debe necesitar Docker, red ni una base levantada. Es el ciclo
de iteración de las reglas y de la interfaz: **145 pruebas** en `v3.0.0` (actualmente **192 pruebas** al 2026-12-01 en `mejoras-2026-11-30`, con 61,53 % de líneas y 46,51 % de ramas; `-Pintegration` no se re-ejecutó en esa corrida local).

### Nivel 2: integración H2 (sin Docker)

Se ejecuta con el perfil `integration`:

```powershell
.\mvnw.cmd -B test -Pintegration
```

Las pruebas de DAO contra H2 se mantienen con `@Tag("integration")`:
`RegistroDaoJdbcTest`, `EmpleadoDaoJdbcTest`, `FeriadoDaoJdbcTest` y
`TurnoDaoJdbcTest`, **21 pruebas** en total. H2 en modo MySQL sigue siendo útil
para verificar mapeos JDBC, tipos, `ResultSet`, condiciones de actualización y
restricciones básicas sin el costo de un contenedor. Se etiquetan explícitamente
y siguen fuera del build por defecto.

H2 no reemplaza MariaDB. Cuando una prueba depende de una función específica de
MariaDB, de una vista creada por las migraciones o de una restricción que H2
interpreta distinto, la prueba debe vivir en el nivel 3, no en H2.

### Nivel 3: MariaDB 11.4 real con Testcontainers

Se ejecuta con el mismo perfil `integration`, que incorpora un fork de Failsafe:

```powershell
.\mvnw.cmd -B verify -Pintegration
```

La suite real es una sola clase, `MariaDbAsistenciaIT`, con **7 pruebas**:

| Prueba | Qué verifica |
| --- | --- |
| `flyway_aplica_v1_a_v6_y_siembra_los_datos_demo` | Flyway aplica las 6 migraciones sobre `mariadb:11.4`; `flyway_schema_history` queda con las filas exitosas; áreas, turnos y empleados demo existen. |
| `losDaoLeenAreasTurnosYEmpleadosDemo` | `AreaDao`, `TurnoDao` y `EmpleadoDao` leen los datos sembrados con tipos reales (`TIME`, `ENUM`, `DATE`). |
| `elLoginDemoMigraElHashSha256APbkdf2EnMariaDb` | El hash SHA-256 de V4 se migra a PBKDF2 en el motor real; el segundo login ya verifica PBKDF2 y los errores de credenciales usan el mensaje genérico. |
| `elServicioDeUsuariosPersisteAltasLoginsYReglasDeNegocio` | Alta, login, cambio de clave, duplicado de correo y baja lógica persisten en MariaDB. |
| `lasMarcacionesSePersistenYSeConsultConElDao` | Entrada/salida a través de `ServicioAsistencia` y `RegistroDaoJdbc`, con hora y estado reales. |
| `lasReglasV1yV3RechazanLaDobleMarcacionContraMariaDb` | V1/V3 se aplican contra un servidor real, no contra dobles. |
| `elIndiceUniqueDeV3ImpideDuplicadosEnLaBase` | El `UNIQUE (id_empleado, fecha)` de V3 rechaza el duplicado aunque se saltee el servicio. |

El bloque `@BeforeAll` fija `db.url`, `db.user` y `db.password` con la URL
efímera del contenedor antes de que `Conexion` cargue sus constantes estáticas,
configura Flyway con
`Flyway.configure().dataSource(contenedor.getJdbcUrl(), ...)
.locations("classpath:db/migration").load()` y ejecuta `migrate()` una sola vez.
La clase limpia sus propios datos entre pruebas y restaura el hash SHA-256 demo
para que la migración de credenciales sea repetible.

`@Testcontainers(disabledWithoutDocker = true)` omite la suite cuando no hay
Docker, de modo que el perfil sigue pasando en una máquina sin contenedores:
**173 pruebas con Docker** (145 + 21 + 7) y **166 ejecutadas más 7 omitidas sin
Docker**. Esos son los totales medidos en el commit final.

### Separación de la conexión y fork de Failsafe

`Conexion` resuelve `db.url`, `db.user` y `db.password` al crear el pool, no al
cargar la clase. Eso funciona para H2 porque `H2TestDb` fija las propiedades
antes de la primera conexión, pero no alcanza para convivir con Testcontainers
en la misma JVM: la URL y el puerto se conocen recién cuando el contenedor
arranca, y una clase H2 y una MariaDB pelearían por el mismo pool estático.

La decisión de esta ola es **ejecutar la suite MariaDB en una JVM aparte** con
`maven-failsafe-plugin`, ligado al perfil `integration` en las fases
`integration-test` y `verify`. Failsafe la descubre por la convención `*IT` y la
corre después de Surefire, con lo que el pool se crea con las propiedades del
contenedor y sin compartir fork con las pruebas H2. La alternativa de inyectar
un `DataSource`/`FuenteConexion` en los DAO es más limpia, pero es un cambio
transversal que se posterga como deuda; mientras `Conexion` mantenga un pool
estático, el fork separado es el aislamiento correcto.

La imagen y la versión están fijadas (`mariadb:11.4`), no en `latest`. Una
actualización de MariaDB se prueba como cambio deliberado de la imagen, igual que
una migración. No se depende de un puerto fijo del host: Testcontainers publica
un puerto efímero y el contenedor se detiene con el cierre de la JVM.

### CI

- El job de build por matriz (Java 21 y 25) sigue ejecutando `clean verify` sin
  Docker: 145 pruebas unitarias, H2 y headless.
- Un job de integración ejecuta `verify -Pintegration` y, al tener Docker el
  runner, incluye la suite MariaDB real.
- Un job dedicado, `integration-mariadb`, ejecuta `MariaDbAsistenciaIT` de forma
  explícita para aislar el fallo de Testcontainers del resto del build.
- CodeQL y la publicación de la release viven en workflows separados.

## Consecuencias

### Positivas

- Las reglas y la interfaz siguen teniendo un ciclo rápido sin Docker; el
  desarrollador no espera un contenedor para probar un umbral o un mensaje.
- MariaDB real valida lo que H2 no puede: migraciones Flyway, `ENUM`, `CHECK`,
  vistas, `TIMESTAMPDIFF`, `SUM(condición)`, charset y comportamiento del driver.
- Las pruebas son reproducibles en la máquina local y en CI; no dependen de una
  base levantada a mano ni de un puerto fijo.
- La suite MariaDB corre en una JVM aparte gracias a Failsafe y solo cuando el
  perfil está activo; su costo y su requisito de Docker quedan visibles.
- Los defectos de esquema y de SQL se detectan antes del despliegue; este mismo
  commit encontró y corrigió dos aserciones de login que el endurecimiento v3
  había dejado atrás.
- La separación por etiquetas permite ejecutar la clase o un método concreto sin
  levantar toda la infraestructura.

### Negativas y riesgos

- La verificación completa requiere Docker. Un equipo sin Docker Desktop, con
  WSL mal configurado o con recursos insuficientes corre 166 pruebas y omite las
  7 de MariaDB.
- El arranque del contenedor y la descarga de la imagen suman decenas de segundos
  la primera vez; el build completo es más lento y consume más minutos de CI.
- Testcontainers puede fallar por problemas del daemon, límites de memoria,
  imágenes no cacheadas o puertos, y esos fallos se confunden con fallos de la
  aplicación si no se distingue infraestructura de aserción.
- Mantener dos esquemas de prueba (H2 y MariaDB) duplica el mantenimiento. Si H2
  se queda atrás, da una falsa sensación de cobertura; hay que revisar qué prueba
  pertenece a cada nivel.
- `Conexion` sigue siendo estático: el aislamiento depende del fork de Failsafe y
  no de inyección explícita. Es deuda técnica aceptada y documentada.
- La cobertura agregada de JaCoCo mezcla ejecuciones de H2 y MariaDB; hay que
  revisar que los perfiles no oculten líneas no cubiertas.
- Testcontainers no prueba la interfaz Swing real ni la latencia de una red
  corporativa; sigue siendo una prueba de base de datos y JDBC, no de extremo a
  extremo.

## Alternativas descartadas

- **Solo H2:** es el estado anterior y ya mostró que no detecta diferencias de
  MariaDB. Sirve para el ciclo rápido, no como única verificación.
- **Solo MariaDB real:** da la máxima fidelidad, pero obliga a Docker en cada
  `test` y frena la iteración de reglas que no necesitan base. Además, un fallo de
  infraestructura bloquea pruebas unitarias que podrían correr igual.
- **MariaDB4j u otro embebido:** depende de binarios nativos por plataforma,
  suele quedar atrás de la versión real y no reproduce la imagen `mariadb:11.4`
  que usa el equipo. No es el mismo contrato que producción.
- **Servicio de Docker Compose compartido:** no es hermético, pelea por el puerto
  3307/3306, conserva estado entre ejecuciones y en CI requiere un servicio
  externo. Testcontainers resuelve el ciclo de vida y el aislamiento.
- **Mocks de JDBC para todo:** verifica la forma de las llamadas, no el SQL ni las
  restricciones. No habría detectado el error del `LEFT JOIN` ni una migración que
  no compila en MariaDB.
- **Pruebas de UI con un navegador o Selenium:** no aplica; la interfaz es Swing.
  Las pruebas headless de [ADR 0008](0008-swingworker-fuera-del-edt.md) cubren el
  estado y los callbacks, no la base.

## Referencias

- [Pruebas](../PRUEBAS.md) · [Arquitectura](../ARCHITECTURE.md) · [Base de datos](../BASE-DE-DATOS.md) · [Contribución](../../CONTRIBUTING.md)
- [ADR 0002 · JDBC sin ORM](0002-jdbc-sin-orm.md) · [ADR 0005 · Pruebas con JUnit 5](0005-pruebas-con-junit.md)
- [ADR 0007 · Reportes tipados y auditoría](0007-servicio-reportes-tipado-y-auditoria.md) · [ADR 0008 · SwingWorker fuera del EDT](0008-swingworker-fuera-del-edt.md)
- [pom.xml](../../pom.xml) · [CI](../../.github/workflows/ci.yml) · `src/test/resources/schema-h2.sql`
- `database/migrations/V1__esquema_inicial.sql` … `V6__auditoria_eventos.sql`
- [Testcontainers · MariaDB](https://java.testcontainers.org/modules/databases/mariadb/)
