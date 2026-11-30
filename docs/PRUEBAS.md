# Pruebas automatizadas

Este documento describe la suite JUnit 5 del sistema de control de asistencia de
Química Andina: qué cubre cada clase, cómo ejecutarla y qué queda fuera de su
alcance.

La suite usa **JUnit 5**, **Mockito**, **AssertJ** y **H2**. Las pruebas de
servicios reemplazan los DAO por dobles, salvo las de reportes y DAO que ejecutan
el SQL real contra una base H2 en memoria. Las pruebas de integración de los DAO
abren la misma base H2 con el esquema de `schema-h2.sql`. Las pruebas de
componentes Swing corren con `-Djava.awt.headless=true` (configurado en el
`pom.xml`) y pintan los paneles sobre imágenes, sin abrir ventanas reales. La
suite separada `MariaDbAsistenciaIT` usa **Testcontainers** con MariaDB 11.4 y
requiere Docker.

## Resumen

| Clase | Tipo | Métodos de prueba | Qué verifica |
| --- | --- | ---: | --- |
| `ServicioAsistenciaTest` | Unitaria (Mockito) | 19 | Reglas V1–V6, bordes de hora por defecto, camino feliz y parámetros inválidos |
| `ServicioAsistenciaTurnosTest` | Unitaria (Mockito) | 26 | V5/V6 con turnos temprano, estándar y tarde; respaldos y feriados |
| `ServicioUsuariosTest` | Unitaria (Mockito + `Clock`) | 22 | Alta, duplicados, login genérico, bloqueo, política de 8, roles, migración de hash, borrado lógico, reactivación y auditoría |
| `ServicioAuditoriaTest` | Unitaria (Mockito) | 6 | Eventos de login y empleados, recorte de columnas y mejor esfuerzo |
| `ServicioReportesTest` | Unitaria (Mockito) | 11 | SQL de reportes, filtros opcionales, parámetros, mapeo y rango inválido |
| `ServicioReportesH2Test` | H2 en el ciclo corto | 7 | `LEFT JOIN` del resumen, salidas sin marcar, inasistencias y fechas |
| `PasswordUtilTest` | Unitaria (sin mocks) | 7 | PBKDF2 con sal, verificación, hash corrupto y compatibilidad SHA-256 |
| `EmpleadoDaoJdbcTest` | Integración (`@Tag("integration")`) | 5 | `activo` persistido al modificar, reactivación y JOIN de listado |
| `FeriadoDaoJdbcTest` | Integración (`@Tag("integration")`) | 3 | Búsqueda por fecha y listado del calendario V5 |
| `TareasUITest` | Componentes headless | 3 | Tarea fuera del EDT, callbacks en el EDT, concurrencia y restauración de controles |
| `VistaLoginTest` | Componentes headless | 3 | Validación local, estado de carga y login exitoso/rechazado |
| `VistaTrabajadorTest` | Componentes headless | 4 | Estado del día, carga asíncrona y marcaciones exitosas/rechazadas |
| `VistaAdminTest` | Componentes headless | 2 | Panel demo y carga de catálogos/reportes fuera del EDT |
| `BadgeEstadoTest` | Componentes headless | 3 | Texto accesible y colores de los badges por estado |
| `ExportadorCsvTest` | Componentes headless | 3 | Escapado RFC 4180, BOM, orden visible y tabla vacía |
| `PanelMensajeTest` | Componentes headless | 3 | Visibilidad, tipo, escapado HTML y pintado del banner |
| `SchemaMigrationsTest` | Unitaria (H2 + archivos) | 7 | Versiones consecutivas, copias sincronizadas, snapshot y SQL H2 |
| `DocumentacionConsistenciaTest` | Unitaria (archivos) | 2 | Versión del pom en scripts y documentación; conteo de MariaDB alineado |
| `ArchitectureRulesTest` | Unitaria (archivos) | 7 | Reglas de dependencia entre capas y ausencia de salida por consola |
| `PasswordSecurityTest` | Unitaria (sin mocks) | 12 | Contrato PBKDF2, sal e iteraciones, hashes heredados y formatos inválidos |
| `RegistroDaoJdbcTest` | Integración (`@Tag("integration")`) | 10 | Mapeo JDBC real contra H2 en modo MySQL, incluida la consulta parametrizada |
| `TurnoDaoJdbcTest` | Integración (`@Tag("integration")`) | 3 | Turno asignado al empleado mediante JOIN |
| `MariaDbAsistenciaIT` | Integración real (Testcontainers + Failsafe) | 7 | Flyway V1..V6, datos demo, login PBKDF2, DAO y restricciones en MariaDB 11.4 |
| **Total** | | **175** | 147 en el ciclo corto + 21 H2 + 7 MariaDB con `-Pintegration` |

La suite `MariaDbAsistenciaIT` suma 7 pruebas de integración real con
Testcontainers y MariaDB 11.4 (Flyway V1..V6, DAO, vistas y restricciones). El
perfil `integration` la ejecuta en un fork de Failsafe, en una JVM aparte, para
aislar el contenedor y no compartir el pool estático con las pruebas H2;
`Conexion` resuelve `db.*` al crear el pool, no al cargar la clase. Sin Docker
la clase se omite (`@Testcontainers(disabledWithoutDocker = true)`) y el perfil
ejecuta 168 pruebas.

## `ServicioAsistenciaTest`

Prueba `ServicioAsistencia` con un `RegistroDao` falso y un `LocalDateTime`
inyectado, de modo que ningún caso depende del reloj real ni de MariaDB.

| Regla | Caso | Método |
| --- | --- | --- |
| V1 | Segunda entrada del mismo día | `entrada_el_mismo_dia_falla_por_doble_marcacion` |
| V2 | Salida sin entrada | `salida_sin_entrada_falla_por_falta_de_marcacion` |
| V3 | Segunda salida del mismo día | `salida_duplicada_falla_por_doble_marcacion` |
| V4 | Entrada y salida en sábado y domingo | `entrada_un_sabado_falla_por_fin_de_semana`, `entrada_un_domingo_falla_por_fin_de_semana`, `salida_un_sabado_falla_por_fin_de_semana`, `salida_un_domingo_falla_por_fin_de_semana` |
| V5 | 09:30:00 puntual vs. 09:30:01 atrasada | `entrada_a_las_nueve_y_treinta_en_punto_es_puntual`, `entrada_a_las_nueve_y_treinta_y_un_segundo_es_atrasada` |
| V5 | 09:29:59 puntual | `entrada_antes_del_limite_es_puntual` |
| V6 | 17:29:59 anticipada vs. 17:30:00 normal | `salida_antes_del_limite_es_anticipada`, `salida_a_las_diecisiete_y_treinta_en_punto_es_normal` |
| — | Salida anterior o igual a la entrada | `salida_anterior_a_la_entrada_falla`, `salida_a_la_misma_hora_que_la_entrada_falla` |
| — | Camino feliz de entrada y salida | `entrada_habil_se_registra_como_puntual`, `salida_habil_se_registra_como_normal` |
| — | Momento nulo y empleado inexistente | `entrada_con_momento_nulo_falla`, `salida_con_momento_nulo_falla`, `entrada_de_empleado_inexistente_delega_la_validacion_en_el_dao` |

Cada caso de borde captura con `ArgumentCaptor` la hora y el estado que el
servicio entrega al DAO, y verifica que no se inserte ni se actualice nada
cuando la regla se incumple (`verify(..., never())`).

## `ServicioAsistenciaTurnosTest`

Prueba las reglas V5 y V6 cuando el empleado tiene un `Turno` asignado. El
`TurnoDao` y el `FeriadoDao` son dobles de Mockito, de modo que la prueba no
abre conexiones.

| Grupo | Casos |
| --- | --- |
| V5 por turno | Entrada exacta, un segundo antes y un segundo después del límite para los turnos 07:00–16:00, 08:30–17:30 y 12:00–20:00 (9 casos parametrizados) |
| V6 por turno | Salida exacta, un segundo antes y un segundo después del límite para los mismos tres turnos (9 casos parametrizados) |
| Respaldo | Sin turno se usan 09:30:00 y 17:30:00; un turno con horas nulas también; un turno parcial combina su hora propia con el respaldo |
| Feriados | Entrada y salida en un feriado se rechazan con `ExcepcionNegocio` y la descripción; el fin de semana feriado prevalece como V4; un día sin feriado no bloquea |

## `ServicioUsuariosTest`

El servicio recibe `EmpleadoDao`, `AreaDao`, `TurnoDao`, `ServicioAuditoria` y
`Clock` por constructor. Los DAO y la auditoría son mocks de Mockito, y el
reloj es un `Clock` mutable de prueba, así que el bloqueo de quince minutos se
verifica sin esperar.

| Grupo | Casos |
| --- | --- |
| Alta (GU-01) | Alta válida con hash PBKDF2, `activo=true` y evento auditado; correo duplicado; RUN duplicado; clave de 7 y de 8 caracteres; empleado sin área |
| Login (RF-1) | Credenciales válidas y rol; rol `ADMINISTRADOR`; correo desconocido, usuario desactivado y clave incorrecta con el **mismo mensaje genérico**; hash SHA-256 heredado migrado a PBKDF2 |
| Bloqueo | Cinco fallos bloquean incluso la clave correcta; a los quince minutos el acceso se libera; un login correcto limpia los fallos; el bloqueo también aplica a correos inexistentes |
| Política | La clave nueva o cambiada exige al menos 8 caracteres; sin clave nueva se conserva el hash |
| Modificación (GU-02) | Sin clave nueva no se actualiza el hash; con clave nueva se guarda PBKDF2; sin trabajador seleccionado se rechaza |
| Borrado (GU-03) | `eliminarEmpleado` llama a `cambiarActivo(id, false)`, nunca borra filas y audita el actor; `activarEmpleado` llama a `cambiarActivo(id, true)` |

## `ServicioAuditoriaTest`

Verifica que cada evento llegue al `AuditoriaDao` con el actor, la acción y el
detalle esperados: login exitoso y fallido, alta, modificación, desactivación.
También comprueba el reemplazo de un actor vacío por `sistema`, el recorte a las
longitudes de columna (120/60/500) y que un fallo del DAO no interrumpa la
operación de negocio.

## `ServicioReportesTest`

Prueba la capa tipada con un `RegistroDao` mockeado:

| Caso | Qué comprueba |
| --- | --- |
| Atrasos sin rango | SQL sobre la vista sin filtros y mapeo de `java.sql.Date`/`Time` |
| Atrasos con rango | `BETWEEN ? AND ?` y parámetros `LocalDate` en orden |
| Un solo extremo | `>= ?` o `<= ?` según corresponda |
| Salidas, inasistencias y registros | Columnas, alias y conversión a `record` |
| Resumen | Consulta de días con registro, denominador del porcentaje y métricas |
| Resumen sin días | Porcentaje nulo y cero salidas sin marcar inventadas |
| Rango invertido | `ExcepcionNegocio` sin consultar el DAO |
| Reporte vacío | Columnas conservadas y `ResultadoTabla` vacío |

## `ServicioReportesH2Test`

Ejecuta las consultas reales contra H2 con seis empleados (uno inactivo y uno
sin registros) y marcaciones dentro y fuera del período. El caso principal es la
corrección del `LEFT JOIN`:

- un empleado sin registros tiene `dias_registrados = 0` y
  `salidas_sin_marcar = 0`;
- un empleado con entrada sin salida sí cuenta una salida sin marcar;
- el empleado inactivo no aparece;
- un registro fuera del rango no se cuenta si se filtra el período;
- sin días con registros el porcentaje es `NULL`, no `0` inventado;
- atrasos, inasistencias y registros respetan `desde`/`hasta`.

## `PasswordUtilTest`

| Caso | Detalle |
| --- | --- |
| Sal aleatoria | Dos `hash("clave-segura")` son distintos y ambos verifican |
| Verificación correcta | `verificar(clave, hash)` devuelve `true` |
| Clave incorrecta | Distinta clave y distinto caso devuelven `false` |
| Hash SHA-256 histórico | Se acepta en minúsculas y mayúsculas; una clave distinta se rechaza |
| Hash corrupto | Diez formatos malformados (vacío, sin `$`, iteraciones no numéricas, Base64 inválido, longitudes incorrectas) devuelven `false` sin lanzar excepción |
| Parámetros nulos | Clave nula o hash nulo devuelven `false` |
| Clave corta | `PasswordUtil` no impone longitud mínima; la política de 8 caracteres vive en `ServicioUsuarios` |

Las iteraciones reales de PBKDF2 son 600 000, por lo que esta clase tarda unos
segundos: es el costo deliberado de un hash lento, no un problema de la prueba.

## Pruebas de componentes Swing (headless)

`UiTestSupport` aplica `Tema.aplicar(false)`, comprueba que la JVM corre sin
pantalla y ejecuta todas las lecturas/escrituras de componentes en el Event
Dispatch Thread. Los paneles se construyen directamente (nunca se instancia un
`JFrame`) y, cuando se prueba el pintado, se disponen sobre un `BufferedImage`.

| Clase | Qué cubre |
| --- | --- |
| `TareasUITest` | La tarea corre fuera del EDT; éxito y error vuelven al EDT; dos tareas concurrentes no restauran el botón ni el cursor antes de tiempo |
| `VistaLoginTest` | Campos vacíos no llaman al servicio; el login válido deshabilita el botón, muestra el progreso y navega; el rechazo muestra el mensaje de negocio y restaura el formulario |
| `VistaTrabajadorTest` | El panel demo muestra entrada/salida y badges; la consulta inicial y las marcaciones corren fuera del EDT; una regla V4 rechazada muestra el banner de error |
| `VistaAdminTest` | El panel demo llena las cinco pestañas; la carga real de empleados, áreas, turnos, registros y reportes usa los dobles fuera del EDT y llena las tablas |
| `BadgeEstadoTest` | Texto, nombre/descripción accesible, colores de éxito/atraso/neutro y pintado del badge |
| `ExportadorCsvTest` | BOM UTF-8, comillas dobles, comas, saltos de línea, filas filtradas y tabla vacía |
| `PanelMensajeTest` | Visibilidad inicial, tipo semántico, escapado de HTML, accesibilidad y color de fondo pintado |

## `SchemaMigrationsTest`

Verifica la deuda #9 sin MariaDB ni Docker:

| Caso | Comprobación |
| --- | --- |
| Versiones | Las migraciones de `database/migrations` son `V1..Vn` consecutivas |
| Copias | `src/main/resources/db/migration` contiene los mismos archivos y el mismo contenido |
| Snapshot | `database/schema-demo.sql` es exactamente la cabecera + migraciones concatenadas con una línea en blanco entre archivos |
| Sentencias | Cada migración tiene sentencias reconocibles, paréntesis y comillas balanceados (respetando literales y comentarios) |
| Evolución | El snapshot incluye V2 (`VARCHAR(255)`), las tres vistas, los índices y los CHECK |
| H2 | `schema-h2.sql` se ejecuta en H2 y rechaza dobles marcas y salidas anteriores a la entrada |

## `DocumentacionConsistenciaTest`

Es una prueba de documentación: no ejecuta la aplicación, lee archivos del
repositorio y falla si la documentación vuelve a desalinearse del código.

| Caso | Comprobación |
| --- | --- |
| Versión | Lee `<version>` de `pom.xml` y exige que cada mención `asistencia-X.Y.Z-jar-with-dependencies.jar` de `scripts/*.ps1`, `README.md`, `README.en.md`, `CONTRIBUTING.md`, `SECURITY.md` y `docs/**/*.md` coincida con esa versión. Las referencias sin versión fija (glob `asistencia-*-...`, `<versión>` o los scripts que resuelven el jar solos) pasan siempre. |
| Conteo MariaDB | Cuenta las anotaciones `@Test` de `MariaDbAsistenciaIT` (sin confundirlas con `@Testcontainers`) y exige que el número documentado en `docs/PRUEBAS.md` y en el README coincida. |

`CHANGELOG.md` queda fuera del escaneo de versión porque es un registro
histórico de releases y puede citar artefactos de versiones anteriores.

## `RegistroDaoJdbcTest` (integración)

Se ejecuta solo con el perfil `integration`. Crea en memoria un esquema H2 con
`src/test/resources/schema-h2.sql`, equivalente al de MariaDB para las tablas
que usan el DAO, los reportes y la auditoría (`area`, `turno`, `empleado`,
`registro_asistencia`, `feriado` y `auditoria_evento`, más las tres vistas):

| Caso | Qué comprueba |
| --- | --- |
| Conexión | La URL efectiva de `Conexion` apunta a la base H2 de prueba |
| Inserción y consulta | `insertarEntrada` y `buscarPorEmpleadoYFecha` conservan `LocalDate`, `LocalTime`, estados y `null` de salida |
| Salida | `registrarSalida` completa el registro sin alterar la entrada |
| Búsqueda negativa | Otro empleado u otra fecha devuelven `null` |
| Guarda de hora | Una salida anterior a la entrada es rechazada y no modifica la fila |
| Doble salida | La segunda actualización es rechazada y conserva la primera |
| Unicidad | Dos entradas el mismo día violan el `UNIQUE (id_empleado, fecha)` |
| Reportes | `consultaTabla(String)` devuelve nombres de columna y filas con sus tipos JDBC |
| Parámetros | `consultaTabla(String, List)` liga `LocalDate` y cadenas con `PreparedStatement` |
| Limpieza | `eliminarPorEmpleadoYFecha` borra y devuelve las filas afectadas |

`Conexion` lee `db.url`, `db.user` y `db.password` al inicializarse. `H2TestDb`
fija esas propiedades en un bloque estático antes de cargar `Conexion` y todas
las clases de integración comparten la misma base, de modo que el DAO real se
conecta a H2 sin cambiar `src/main/java`.

## `EmpleadoDaoJdbcTest` (integración)

Cubre la deuda #13 sobre una base H2 real. La prueba siembra un área, dos turnos
y un empleado, y verifica que:

- `modificar` persiste `activo=false` y conserva la fila del empleado.
- `modificar` persiste `activo=true` para reactivar una cuenta desactivada.
- `cambiarActivo` guarda ambos estados del borrado lógico.
- `modificar` actualiza los datos editables (nombres, teléfono, cargo, fecha,
  turno, área y rol) además de `activo`.
- `listarTodos` resuelve `nombre_area` y `nombre_turno` con los JOIN.

## `FeriadoDaoJdbcTest` y `TurnoDaoJdbcTest` (integración)

`FeriadoDaoJdbcTest` siembra dos feriados y comprueba `buscarPorFecha`,
la fecha ausente y el orden de `listarTodos`.

`TurnoDaoJdbcTest` siembra dos turnos y un empleado, y comprueba que
`buscarPorEmpleado` devuelve el turno asignado con sus horas, que un empleado
inexistente devuelve `null` y que `listarTodos` respeta el orden.

## Cómo ejecutar

```powershell
# Ciclo corto: pruebas unitarias, H2 y de componentes headless (147 tests)
.\mvnw.cmd -B test

# Todas las pruebas: 175 (147 del ciclo corto + 21 H2 + 7 MariaDB 11.4)
.\mvnw.cmd -B test -Pintegration

# Una clase o un método concreto
.\mvnw.cmd -B test -Dtest=ServicioAsistenciaTest
.\mvnw.cmd -B test -Dtest=VistaLoginTest#login_valido_corre_fuera_del_edt_y_entrega_el_empleado
```

La salida esperada del ciclo corto termina así:

```text
[INFO] Tests run: 147, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

Con `-Pintegration` el conteo sube a 175: 168 con Surefire y 7 con Failsafe. Si
no hay Docker, las 7 de MariaDB se omiten y quedan 168. `.\mvnw.cmd -B verify`
agrega el informe de cobertura JaCoCo en `target/site/jacoco/index.html` y el
análisis de SpotBugs.

## Qué NO está cubierto y por qué

- **Ventanas `JFrame` y diálogos modales** (`VentanaLogin`, `VentanaAdmin`,
  `VentanaTrabajador`, `DialogoEmpleado`): la construcción de un `JFrame` lanza
  `HeadlessException`, y un `JDialog` modal necesita un ciclo de ventana real.
  La lógica de los paneles se prueba directamente y el armado de las ventanas se
  verifica con las capturas headless de `Capturas`.
- **Look and Feel y detalles visuales** (`Estilo`, `BotonColor`, `Icono`,
  `Tema`): los colores y el pintado del badge/banner están cubiertos; no se
  compara pixel a pixel una ventana completa ni se prueba el cambio de tema.
- **Punto de entrada `Principal`**: solo configura el Look and Feel y abre el
  login; no contiene reglas de negocio.
- **`AuditoriaDaoJdbc`**: no hay una prueba de integración que inserte y
  consulte eventos reales; `ServicioAuditoriaTest` usa un doble y el esquema H2
  cubre la tabla `auditoria_evento`.
- **`AreaDaoJdbc`**: `EmpleadoDaoJdbc`, `FeriadoDaoJdbc`, `TurnoDaoJdbc`,
  `RegistroDaoJdbc` y `ServicioReportes` tienen pruebas contra H2 o dobles;
  queda fuera `AreaDaoJdbc`.
- **`Pruebas.java`**: el `main` histórico con `System.out` sigue en
  `src/test/java` porque el build lo compila sin problema, pero Surefire no lo
  ejecuta (su nombre no coincide con los patrones `*Test`/`Test*`).
- **Vistas SQL y migraciones Flyway**: el esquema H2 replica las tablas, las tres
  vistas y las restricciones, pero no aplica las migraciones MariaDB;
  `MariaDbAsistenciaIT` es quien ejecuta Flyway real.
- **MariaDB real y Testcontainers**: `MariaDbAsistenciaIT` se ejecuta dentro de
  `verify -Pintegration` mediante Failsafe (JVM aparte) y también en el job
  dedicado `integration-mariadb`; aplica Flyway V1..V6 y valida los DAO, las
  vistas y las restricciones contra MariaDB 11.4 real. Requiere Docker; sin él la
  clase se omite.

## Discrepancias encontradas en la lógica

1. **La longitud mínima de contraseña no está en `PasswordUtil`.** La utilidad
   acepta cualquier longitud; la regla de 8 caracteres se aplica en
   `ServicioUsuarios.validarDatos` y en el diálogo de la UI, que reutiliza la
   constante del servicio. La prueba unitaria documenta que `PasswordUtil`
   hashea claves cortas.
2. **Un momento nulo produce `NullPointerException`.** `marcarEntrada` y
   `marcarSalida` validan el argumento con `Objects.requireNonNull`, de modo que
   el fallo es inmediato y explícito; se mantiene como `NullPointerException`
   porque el contrato del servicio recibe un `LocalDateTime` obligatorio.
3. **El servicio no valida que el empleado exista.** Si el DAO no encuentra
   registro, el servicio inserta la entrada y la FK de la base es la última
   barrera. Se documenta con una prueba de caracterización; no se cambió el
   código.
4. **Los límites de V5 y V6 dependen del turno.** El servicio usa
   `turno.hora_entrada` y `turno.hora_salida`, y cae en 09:30:00/17:30:00 cuando
   el empleado no tiene turno. La comparación conserva los bordes inclusivos: la
   hora exacta del turno es puntual/normal y un segundo antes de la salida es
   anticipada.
5. **Salida igual a la entrada rechazada.** La condición
   `!hora.isAfter(registro.getHoraEntrada())` también rechaza el empate, no solo
   una salida anterior. Es más estricto que el texto «salida anterior a la
   entrada»; se documenta con una prueba propia.
6. **El bloqueo de login es local al proceso.** No hay un almacén compartido ni
   rate limiting centralizado; reiniciar la aplicación libera los bloqueos. Está
   documentado en `SECURITY.md` como limitación conocida.
