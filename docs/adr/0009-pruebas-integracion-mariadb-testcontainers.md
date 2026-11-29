# 0009 · Verificar con pruebas rápidas y con MariaDB real en Testcontainers

- **Estado:** aceptado
- **Fecha:** 2026-11-29
- **Decisores:** equipo de Química Andina
- **Contexto técnico:** Maven, JUnit 5, Mockito, AssertJ, H2, Testcontainers, MariaDB 11.4 y Docker

## Contexto y problema

La suite actual tiene dos velocidades. Las reglas de `ServicioAsistencia`,
`ServicioUsuarios` y `PasswordUtil` se prueban con Mockito y no tocan la base; los
DAO se prueban contra H2 en modo MySQL con `src/test/resources/schema-h2.sql`, bajo
la etiqueta `integration` y el perfil Maven del mismo nombre. La base de partida
de esta ola (main antes de consolidar los cambios) tiene 41 pruebas unitarias y 9
de integración H2; el detalle está en [PRUEBAS.md](../PRUEBAS.md).

H2 es rápido y cómodo, pero no es MariaDB. El esquema real usa `ENUM`, `CHECK`,
vistas con `LEFT JOIN`, `TIMESTAMPDIFF`, `SUM(condición)`, `ON UPDATE CASCADE`,
`utf8mb4` y migraciones Flyway con el módulo `flyway-mysql`. H2 en modo MySQL
acepta una aproximación, no el dialecto completo. La semántica del resumen que
cuenta una salida faltante para un empleado sin registros no estaba cubierta por
la suite; H2 tampoco reproduce la vista real ni el `LEFT JOIN` con la misma
combinación de datos. Una suite que solo usa H2 puede dar una confianza falsa:
compila, pasa, y el defecto aparece con MariaDB.

El `pom.xml` ya declara Testcontainers (`junit-jupiter` y `mariadb`, versión
1.21.4), y el CI ya tiene un job de integración con MariaDB 11.4. Sin embargo, no
hay todavía una clase de prueba que levante un contenedor y aplique Flyway. La
deuda #11 de [ARCHITECTURE.md](../ARCHITECTURE.md#7-deuda-técnica-y-hoja-de-ruta)
pide exactamente eso: pruebas reales contra MariaDB, sin depender de una base
levantada a mano.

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
de iteración de las reglas y de la interfaz.

### Nivel 2: integración H2 (sin Docker)

Se ejecuta con el perfil `integration`:

```powershell
.\mvnw.cmd -B test -Pintegration
```

Las pruebas de DAO contra H2 se mantienen con `@Tag("integration")`. H2 en modo
MySQL sigue siendo útil para verificar mapeos JDBC, tipos, `ResultSet`,
condiciones de actualización y restricciones básicas sin el costo de un
contenedor. Se etiquetan explícitamente y siguen fuera del build por defecto.

H2 no reemplaza MariaDB. Cuando una prueba depende de una función específica de
MariaDB, de una vista creada por las migraciones o de una restricción que H2
interpreta distinto, la prueba debe vivir en el nivel 3, no en H2.

### Nivel 3: MariaDB 11.4 real con Testcontainers

Se ejecuta con el perfil `mariadb`:

```powershell
.\mvnw.cmd -B verify -Pmariadb
```

Este perfil activa las pruebas etiquetadas `mariadb`, que levantan un contenedor
`mariadb:11.4`, aplican Flyway sobre `classpath:db/migration` y ejecutan los DAO,
las vistas y las consultas reales. Requiere Docker en ejecución; no requiere una
base preinstalada ni un servicio de CI configurado a mano.

Las pruebas MariaDB se nombran `*Test` (Surefire las descubre) y llevan
`@Tag("mariadb")` para que el perfil las seleccione. No se introduce Failsafe ni
una convención `*IT` en esta ola: el proyecto ya usa Surefire con etiquetas y
cambiar el ciclo de vida agrega complejidad sin beneficio inmediato.

### Selección por etiquetas y perfiles

El `pom.xml` queda con dos etiquetas de integración:

| Etiqueta | Suite | ¿Docker? | Perfil |
| --- | --- | --- | --- |
| `integration` | DAO contra H2, esquema H2 | No | `integration` |
| `mariadb` | Flyway + JDBC + vistas contra MariaDB 11.4 | Sí | `mariadb` |

La propiedad `grupos.excluidos` por defecto excluye `integration` **y** `mariadb`.
El perfil `integration` deja excluida solo `mariadb`, de modo que H2 corre sin
Docker. El perfil `mariadb` vacía la exclusión y corre todo: unitarias, H2 y
Testcontainers. Los comandos canónicos son:

```powershell
.\mvnw.cmd -B test                 # unitarias
.\mvnw.cmd -B test -Pintegration   # unitarias + H2, sin Docker
.\mvnw.cmd -B verify -Pmariadb     # todo, incluye MariaDB real
```

Si se activan ambos perfiles a la vez, la precedencia de propiedades entre
perfiles puede ser confusa. No los combines: el comando canónico para la suite
completa es `-Pmariadb` solo. El CI usa esa forma.

### Configuración de Testcontainers

- Un contenedor estático por JVM, creado una sola vez y reutilizado por las
  clases MariaDB. Se usa `MariaDBContainer<>(DockerImageName.parse("mariadb:11.4"))`
  con base, usuario y clave de prueba, y los mismos `--character-set-server` y
  `--collation-server` que `docker-compose.yml` para que el charset no cambie el
  comportamiento.
- La imagen y la versión están fijadas, no en `latest`. Una actualización de
  MariaDB se prueba como cambio deliberado de la imagen, igual que una migración.
- La espera de arranque tiene un tiempo límite explícito; el contenedor se para
  con el cierre de la JVM. No se depende de un puerto fijo del host: Testcontainers
  publica un puerto efímero.
- Flyway se configura directamente en la prueba con
  `Flyway.configure().dataSource(contenedor.getJdbcUrl(), ...)
  .locations("classpath:db/migration").load()`. No se usa `Migrador` para tests
  porque `Migrador` lee variables de entorno y tiene valores por defecto de
  producción; la prueba debe apuntar al contenedor de forma explícita.
- Antes de cada clase se aplica el historial completo. Para aislar los datos se
  usa una base/esquema efímero por clase o `Flyway.clean()` + `migrate()` en el
  setup de la clase; `clean()` se habilita solo en pruebas y nunca en producción.
  Las pruebas no comparten filas entre clases ni dependen del orden de ejecución.
- No se habilitan pruebas en paralelo sobre el mismo contenedor. Si se habilita
  paralelismo, cada worker debe tener su propia base/esquema o su propio
  contenedor; compartir una base mutable produce fallos intermitentes.

### Separación de la conexión

`Conexion` resuelve hoy `db.url`, `db.user` y `db.password` en constantes
estáticas al cargar la clase. Eso funciona para H2 porque la prueba fija las
propiedades antes de cargar `Conexion`, pero no alcanza para Testcontainers: la
URL y el puerto se conocen recién cuando el contenedor arranca, y una clase H2 y
una MariaDB en la misma JVM pelearían por el mismo estado estático.

La decisión es que los DAO reciban un `DataSource` o una `FuenteConexion`
inyectable. En producción, `Conexion` construye la fuente con `DB_*`; en H2 y en
MariaDB, la prueba pasa el `DataSource` de la base efímera. Si la inyección se
posterga para otra ola, la alternativa de aislamiento es ejecutar la suite
MariaDB en un fork separado de Surefire (`reuseForks=false`), con la URL del
contenedor fijada antes de que se cargue `Conexion`. La inyección es preferible
porque no depende del orden de clases ni obliga a duplicar JVM por cada prueba.

### Pruebas MariaDB mínimas

| Clase propuesta | Qué verifica |
| --- | --- |
| `MigracionesMariaDbTest` | Flyway aplica V1..V6; `flyway_schema_history` queda con `success = 1`; existen tablas, vistas y restricciones; una segunda ejecución no vuelve a aplicar. |
| `RegistroDaoMariaDbTest` | Inserción, búsqueda, salida condicional, `UNIQUE (id_empleado, fecha)` y `CHECK (hora_salida IS NULL OR hora_salida > hora_entrada)` en el motor real. |
| `TurnoDaoMariaDbTest` | `buscarPorEmpleado` con `JOIN empleado`; turno existente, empleado sin turno y tipos `TIME`. |
| `FeriadoDaoMariaDbTest` | Fecha única, búsqueda por fecha y lectura de descripción. |
| `ReporteDaoMariaDbTest` | `TIMESTAMPDIFF`, `SUM(CASE ...)`, vistas y el resumen: empleado sin registros con `salidas_sin_marcar = 0`, entrada sin salida con `1`. |
| `AuditoriaDaoMariaDbTest` | Inserción de eventos, FKs de actor/afectado y consulta por empleado. |

Además, la prueba de integración de `ServicioReportes` puede usar los DAO reales
contra el contenedor para verificar el contrato completo, no solo el SQL aislado.
Las pruebas de servicio con Mockito siguen cubriendo la validación de parámetros
y el mapeo sin base.

### CI

- El job de build por matriz (Java 21 y 25) sigue ejecutando `clean verify` sin
  Docker: unitarias y, si el perfil no está activo, ninguna integración.
- Un job de integración H2 ejecuta `verify -Pintegration` en pull requests y en
  `main`; no necesita el servicio `mariadb` de GitHub Actions.
- Un job de MariaDB real ejecuta `verify -Pmariadb` en `main` y, opcionalmente, en
  una programación nocturna. Usa el Docker del runner de GitHub; no necesita el
  bloque `services: mariadb` actual. Si se conserva ese servicio, debe ser para
  una prueba de humo explícita, no para Testcontainers.
- El job MariaDB publica los informes de Surefire/JaCoCo como artefactos y tiene
  un tiempo límite mayor que el build rápido (contenedor + imagen + migraciones).

## Consecuencias

### Positivas

- Las reglas y la interfaz siguen teniendo un ciclo rápido sin Docker; el
  desarrollador no espera un contenedor para probar un umbral o un mensaje.
- MariaDB real valida lo que H2 no puede: migraciones Flyway, `ENUM`, `CHECK`,
  vistas, `TIMESTAMPDIFF`, `SUM(condición)`, charset y comportamiento del driver.
- Las pruebas son reproducibles en la máquina local y en CI; no dependen de una
  base levantada a mano ni de un puerto fijo.
- La suite MariaDB es explícita (`-Pmariadb`), así que su costo y su requisito de
  Docker son visibles, no una sorpresa en cada build.
- Los defectos de esquema y de SQL se detectan antes del despliegue; el resumen
  de salidas faltantes tiene una prueba que fija la semántica correcta.
- La separación por etiquetas permite ejecutar una clase o un método concreto sin
  levantar toda la infraestructura.

### Negativas y riesgos

- La verificación completa requiere Docker. Un equipo sin Docker Desktop, con
  WSL mal configurado o con recursos insuficientes no puede correr la suite
  MariaDB, y el CI depende de que el runner tenga Docker.
- El arranque del contenedor y la descarga de la imagen suman entre decenas de
  segundos y varios minutos la primera vez; el build completo es más lento y
  consume más minutos de CI.
- Testcontainers puede fallar por problemas del daemon, límites de memoria,
  imágenes no cacheadas o puertos, y esos fallos se confunden con fallos de la
  aplicación si no se distingue infraestructura de aserción.
- Mantener dos esquemas de prueba (H2 y MariaDB) duplica el mantenimiento. Si H2
  se queda atrás, da una falsa sensación de cobertura; hay que revisar qué prueba
  pertenece a cada nivel.
- La inyección de `DataSource`/`FuenteConexion` es un cambio transversal en los
  DAO y en `Conexion`; si no se hace, el aislamiento por fork agrega tiempo de JVM
  y depende del orden de carga de clases.
- Las pruebas que comparten un contenedor necesitan limpieza cuidadosa; una fuga
  de datos entre clases produce fallos intermitentes y difíciles de reproducir.
- La cobertura agregada de JaCoCo mezcla ejecuciones de H2 y MariaDB; hay que
  revisar que los perfiles no oculten líneas no cubiertas.
- El CI actual tiene un job de integración con un servicio MariaDB; migrarlo a
  Testcontainers exige cambiar el workflow y validar que el runner permita Docker
  (en GitHub Actions, sí; en otros entornos, puede no estar disponible).
- Testcontainers no prueba la interfaz Swing real ni la latencia de una red
  corporativa; sigue siendo una prueba de base de datos y JDBC, no de extremo a
  extremo.

## Alternativas descartadas

- **Solo H2:** es el estado actual y ya mostró que no detecta diferencias de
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
