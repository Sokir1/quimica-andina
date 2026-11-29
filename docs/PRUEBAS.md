# Pruebas automatizadas

Este documento describe la suite JUnit 5 del sistema de control de asistencia de
Química Andina: qué cubre cada clase, cómo ejecutarla y qué queda fuera de su
alcance.

La suite usa **JUnit 5**, **Mockito**, **AssertJ** y **H2**. Las pruebas de
servicios no tocan la base de datos: los DAO se reemplazan por dobles. Las
pruebas de integración de los DAO abren una base H2 en memoria con el mismo SQL
que usa la aplicación. Las pruebas de componentes Swing corren con
`-Djava.awt.headless=true` (configurado en el `pom.xml`) y pintan los paneles
sobre imágenes, sin abrir ventanas reales. La suite separada `MariaDbAsistenciaIT`
usa **Testcontainers** con MariaDB 11.4 y requiere Docker.

## Resumen

| Clase | Tipo | Métodos de prueba | Qué verifica |
| --- | --- | ---: | --- |
| `ServicioAsistenciaTest` | Unitaria (Mockito) | 19 | Reglas V1–V6, bordes de hora por defecto, camino feliz y parámetros inválidos |
| `ServicioAsistenciaTurnosTest` | Unitaria (Mockito) | 26 | V5/V6 con turnos temprano, estándar y tarde; respaldos y feriados |
| `ServicioUsuariosTest` | Unitaria (Mockito) | 16 | Alta, duplicados, login, roles, migración de hash, borrado lógico y reactivación |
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
| `RegistroDaoJdbcTest` | Integración (`@Tag("integration")`) | 9 | Mapeo JDBC real contra H2 en modo MySQL |
| `TurnoDaoJdbcTest` | Integración (`@Tag("integration")`) | 3 | Turno asignado al empleado mediante JOIN |
| **Total** | | **116** | 96 unitarias (incluye UI headless) + 20 de integración |

Fuera de ese total, `MariaDbAsistenciaIT` suma 8 pruebas de integración real con
Testcontainers y MariaDB 11.4 (Flyway V1..V5, DAO, vistas y restricciones). Se
ejecuta con `.\mvnw.cmd verify -Pintegration -Dtest=MariaDbAsistenciaIT` y en el
job de CI dedicado.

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

El servicio instancia sus DAO JDBC en campos privados sin inyección por
constructor. Para no modificar `src/main/java`, la prueba intercepta la
construcción de `EmpleadoDaoJdbc` con `mockConstruction` de Mockito y opera
contra ese doble. Los DAO de área y turno se construyen realmente, pero no
abren conexión mientras no se invocan.

| Grupo | Casos |
| --- | --- |
| Alta (GU-01) | Alta válida con hash PBKDF2 y `activo=true`; correo duplicado; RUN duplicado; clave de 5 caracteres; empleado sin área |
| Login (RF-1) | Credenciales válidas con rol `EMPLEADO`; rol `ADMINISTRADOR`; correo desconocido; usuario desactivado; clave incorrecta; hash SHA-256 heredado migrado a PBKDF2 |
| Modificación (GU-02) | Sin clave nueva no se actualiza el hash; con clave nueva se guarda PBKDF2; sin trabajador seleccionado se rechaza |
| Borrado (GU-03) | `eliminarEmpleado` llama a `cambiarActivo(id, false)`; `activarEmpleado` llama a `cambiarActivo(id, true)`; nunca borra filas |

## `PasswordUtilTest`

| Caso | Detalle |
| --- | --- |
| Sal aleatoria | Dos `hash("clave-segura")` son distintos y ambos verifican |
| Verificación correcta | `verificar(clave, hash)` devuelve `true` |
| Clave incorrecta | Distinta clave y distinto caso devuelven `false` |
| Hash SHA-256 histórico | Se acepta en minúsculas y mayúsculas; una clave distinta se rechaza |
| Hash corrupto | Diez formatos malformados (vacío, sin `$`, iteraciones no numéricas, Base64 inválido, longitudes incorrectas) devuelven `false` sin lanzar excepción |
| Parámetros nulos | Clave nula o hash nulo devuelven `false` |
| Clave corta | `PasswordUtil` no impone longitud mínima; la política de 6 caracteres vive en `ServicioUsuarios` |

Las iteraciones reales de PBKDF2 son 600 000, por lo que esta clase tarda unos
20 segundos: es el costo deliberado de un hash lento, no un problema de la
prueba.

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

## `RegistroDaoJdbcTest` (integración)

Se ejecuta solo con el perfil `integration`. Crea en memoria un esquema H2 con
`src/test/resources/schema-h2.sql`, equivalente al de MariaDB para las tablas
que usan los DAO (`area`, `turno`, `empleado`, `registro_asistencia` y
`feriado`):

| Caso | Qué comprueba |
| --- | --- |
| Conexión | `Conexion.URL` apunta a la base H2 de prueba |
| Inserción y consulta | `insertarEntrada` y `buscarPorEmpleadoYFecha` conservan `LocalDate`, `LocalTime`, estados y `null` de salida |
| Salida | `registrarSalida` completa el registro sin alterar la entrada |
| Búsqueda negativa | Otro empleado u otra fecha devuelven `null` |
| Guarda de hora | Una salida anterior a la entrada es rechazada y no modifica la fila |
| Doble salida | La segunda actualización es rechazada y conserva la primera |
| Unicidad | Dos entradas el mismo día violan el `UNIQUE (id_empleado, fecha)` |
| Reportes | `consultaTabla` devuelve nombres de columna y filas con sus tipos JDBC |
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
# Ciclo corto: pruebas unitarias y de componentes headless (96 tests)
.\mvnw.cmd -B test

# Todas las pruebas, incluidas las de integración H2 (116 tests)
.\mvnw.cmd -B test -Pintegration

# Una clase o un método concreto
.\mvnw.cmd -B test -Dtest=ServicioAsistenciaTest
.\mvnw.cmd -B test -Dtest=VistaLoginTest#login_valido_corre_fuera_del_edt_y_entrega_el_empleado
```

La salida esperada termina así:

```text
[INFO] Tests run: 96, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

Con `-Pintegration` el conteo sube a 116. `.\mvnw.cmd -B verify` agrega el
informe de cobertura JaCoCo en `target/site/jacoco/index.html` y el análisis de
SpotBugs.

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
- **`PruebaHumo`**: requiere una base MariaDB real, la variable
  `ALLOW_DEMO_DB_TEST=true` y modifica datos. Es una prueba de humo manual, no
  parte de Maven.
- **`AreaDaoJdbc` y reportes SQL**: `EmpleadoDaoJdbc`, `FeriadoDaoJdbc`,
  `TurnoDaoJdbc` y `RegistroDaoJdbc` ya tienen pruebas de integración; quedan
  fuera `AreaDaoJdbc` y las consultas embebidas de reportes.
- **`Pruebas.java`**: el `main` histórico con `System.out` sigue en
  `src/test/java` porque el build lo compila sin problema, pero Surefire no lo
  ejecuta (su nombre no coincide con los patrones `*Test`/`Test*`).
- **Vistas SQL y migraciones Flyway**: el esquema H2 replica `feriado` y las
  tablas de los DAO, pero no ejecuta las migraciones MariaDB ni valida las
  vistas de reporte.
- **MariaDB real y Testcontainers**: la suite rápida y las pruebas de DAO usan
  H2. `MariaDbAsistenciaIT`, etiquetada aparte y ejecutada por el job
  `integration-mariadb`, aplica Flyway V1..V5 y valida los DAO, las vistas y las
  restricciones contra MariaDB 11.4 real; requiere Docker y no forma parte de
  `mvn test -Pintegration`.

## Discrepancias encontradas en la lógica

1. **`ServicioUsuarios` no permite inyectar DAO.** Sus tres DAO son campos
   `private final` inicializados con `new ...Jdbc()`. Se probó con
   `mockConstruction` para no tocar `src/main/java`; lo recomendable sería un
   constructor que reciba `EmpleadoDao`, `AreaDao` y `TurnoDao`.
2. **La longitud mínima de contraseña no está en `PasswordUtil`.** El enunciado
   la ubicaba en `PasswordUtilTest`, pero la utilidad acepta cualquier longitud;
   la regla de 6 caracteres se aplica en `ServicioUsuarios.validarDatos`. La
   prueba unitaria documenta que la utilidad hashea claves cortas y
   `ServicioUsuariosTest` cubre el rechazo real.
3. **Un momento nulo produce `NullPointerException`.** `marcarEntrada` y
   `marcarSalida` validan el argumento con `Objects.requireNonNull`, de modo que
   el fallo es inmediato y explícito; se mantiene como `NullPointerException`
   porque el contrato del servicio recibe un `LocalDateTime` obligatorio.
4. **El servicio no valida que el empleado exista.** Si el DAO no encuentra
   registro, el servicio inserta la entrada y la FK de la base es la última
   barrera. Se documenta con una prueba de caracterización; no se cambió el
   código.
5. **Los límites de V5 y V6 dependen del turno.** El servicio usa
   `turno.hora_entrada` y `turno.hora_salida`, y cae en 09:30:00/17:30:00
   cuando el empleado no tiene turno. La comparación conserva los bordes
   inclusivos: la hora exacta del turno es puntual/normal y un segundo antes de
   la salida es anticipada.
6. **Salida igual a la entrada rechazada.** La condición
   `!hora.isAfter(registro.getHoraEntrada())` también rechaza el empate, no solo
   una salida anterior. Es más estricto que el texto «salida anterior a la
   entrada»; se documenta con una prueba propia.
7. **El Javadoc de `Empleado` sigue diciendo SHA-256.** La implementación ya usa
   PBKDF2 con migración automática de hashes históricos. Es un desajuste de
   documentación en `src/main/java`, no de comportamiento; no se modificó por
   las reglas de la tarea.
