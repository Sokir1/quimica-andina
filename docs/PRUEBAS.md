# Pruebas automatizadas

Este documento describe la suite JUnit 5 del sistema de control de asistencia de
Química Andina: qué cubre cada clase, cómo ejecutarla y qué queda fuera de su
alcance.

La suite usa **JUnit 5**, **Mockito**, **AssertJ** y **H2**. Las pruebas de
servicios reemplazan los DAO por dobles; las de reportes ejecutan el SQL real
contra una base H2 en memoria y las de integración del DAO usan el mismo esquema
H2 en modo MySQL.

## Resumen

| Clase | Tipo | Métodos de prueba | Qué verifica |
| --- | --- | ---: | --- |
| `ServicioAsistenciaTest` | Unitaria (Mockito) | 19 | Reglas V1–V6, bordes de hora, camino feliz y parámetros inválidos |
| `ServicioUsuariosTest` | Unitaria (Mockito + `Clock`) | 21 | Alta, duplicados, login genérico, bloqueo, política de 8, roles, migración de hash, borrado lógico y auditoría |
| `ServicioAuditoriaTest` | Unitaria (Mockito) | 6 | Eventos de login y empleados, recorte de columnas y mejor esfuerzo |
| `ServicioReportesTest` | Unitaria (Mockito) | 11 | SQL de reportes, filtros opcionales, parámetros, mapeo y rango inválido |
| `ServicioReportesH2Test` | Integración H2 aislada | 7 | `LEFT JOIN` del resumen, salidas sin marcar, inasistencias y fechas |
| `PasswordUtilTest` | Unitaria (sin mocks) | 7 | PBKDF2 con sal, verificación, hash corrupto y compatibilidad SHA-256 |
| `RegistroDaoJdbcTest` | Integración (`@Tag("integration")`) | 10 | Mapeo JDBC real contra H2 en modo MySQL, incluida la consulta parametrizada |
| **Total** | | **81** | 71 en el ciclo corto + 10 con `-Pintegration` |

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
| Borrado (GU-03) | `eliminarEmpleado` llama a `cambiarActivo(id, false)`, nunca borra filas y audita el actor |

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

## `RegistroDaoJdbcTest` (integración)

Se ejecuta solo con el perfil `integration`. Crea en memoria un esquema H2 con
`src/test/resources/schema-h2.sql`, equivalente al de MariaDB para las tablas
que usan el DAO, los reportes y la auditoría:

| Caso | Qué comprueba |
| --- | --- |
| Conexión | `Conexion.URL` apunta a la base H2 de prueba |
| Inserción y consulta | `insertarEntrada` y `buscarPorEmpleadoYFecha` conservan `LocalDate`, `LocalTime`, estados y `null` de salida |
| Salida | `registrarSalida` completa el registro sin alterar la entrada |
| Búsqueda negativa | Otro empleado u otra fecha devuelven `null` |
| Guarda de hora | Una salida anterior a la entrada es rechazada y no modifica la fila |
| Doble salida | La segunda actualización es rechazada y conserva la primera |
| Unicidad | Dos entradas el mismo día violan el `UNIQUE (id_empleado, fecha)` |
| Reportes | `consultaTabla(String)` devuelve nombres de columna y filas con sus tipos JDBC |
| Parámetros | `consultaTabla(String, List)` liga `LocalDate` y cadenas con `PreparedStatement` |
| Limpieza | `eliminarPorEmpleadoYFecha` borra y devuelve las filas afectadas |

`Conexion` lee `db.url`, `db.user` y `db.password` al inicializarse. La prueba
fija esas propiedades en un bloque estático antes de cargar la clase, de modo
que el DAO real se conecta a H2 sin cambiar `src/main/java`.

## Cómo ejecutar

```powershell
# Ciclo corto: pruebas unitarias + integración H2 de reportes (71 tests)
.\mvnw.cmd -B test

# Todas las pruebas, incluida la integración de RegistroDaoJdbc (81 tests)
.\mvnw.cmd -B test -Pintegration

# Una clase o un método concreto
.\mvnw.cmd -B test -Dtest=ServicioAsistenciaTest
.\mvnw.cmd -B test -Dtest=PasswordUtilTest#verificar_rechaza_la_clave_incorrecta
```

La salida esperada del ciclo corto termina así:

```text
[INFO] Tests run: 71, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

Con `-Pintegration` el conteo sube a 81. `.\mvnw.cmd -B verify` agrega el
informe de cobertura JaCoCo en `target/site/jacoco/index.html` y el análisis de
SpotBugs.

## Qué NO está cubierto y por qué

- **Interfaz Swing** (`VentanaLogin`, `VentanaAdmin`, `VentanaTrabajador`,
  `Estilo`, `BotonColor`): no hay pruebas de UI. El proyecto no incluye AssertJ
  Swing ni un entorno de pantalla virtual, y las ventanas mezclan construcción
  de componentes con lógica. Se verifica a mano con `docs/GUIA-USUARIO.md`.
- **Punto de entrada `Principal`**: solo configura el Look and Feel y abre el
  login; no contiene reglas de negocio.
- **`AuditoriaDaoJdbc`**: su SQL se valida de forma indirecta con el esquema H2,
  pero no hay una prueba de integración que inserte y consulte eventos reales.
- **DAO de empleados, áreas y turnos**: el alcance de esta tarea es
  `RegistroDaoJdbc`; los CRUD de `EmpleadoDaoJdbc`, `AreaDaoJdbc` y
  `TurnoDaoJdbc` quedan para una futura prueba de integración.
- **`Pruebas.java`**: el `main` histórico con `System.out` sigue en
  `src/test/java` porque el build lo compila sin problema, pero Surefire no lo
  ejecuta (su nombre no coincide con los patrones `*Test`/`Test*`).
- **Migraciones Flyway y MariaDB real**: H2 no garantiza el comportamiento
  exacto de MariaDB; las pruebas con Testcontainers quedan para el perfil de
  integración con contenedor.

## Discrepancias encontradas en la lógica

1. **La longitud mínima de contraseña no está en `PasswordUtil`.** La utilidad
   acepta cualquier longitud; la regla de 8 caracteres se aplica en
   `ServicioUsuarios.validarDatos` y en el diálogo de la UI, que reutiliza la
   constante del servicio. La prueba unitaria documenta que `PasswordUtil`
   hashea claves cortas.
2. **Un momento nulo produce `NullPointerException`.** `marcarEntrada` y
   `marcarSalida` llaman a `momento.toLocalDate()` sin validar; no hay
   `ExcepcionNegocio` con mensaje amigable. Se probó el comportamiento real y no
   se cambió porque `ServicioAsistencia` pertenece a otro cambio.
3. **El servicio no valida que el empleado exista.** Si el DAO no encuentra
   registro, el servicio inserta la entrada y la FK de la base es la última
   barrera. Se documenta con una prueba de caracterización; no se cambió el
   código.
4. **El límite de salida es inclusivo en 17:30:00.** El código usa
   `hora.isBefore(HORA_LIMITE_SALIDA)`, así que 17:29:59 es `ANTICIPADA` y
   17:30:00 es `NORMAL`. Coincide con el enunciado («antes de 17:30»). Lo mismo
   ocurre con V5: 09:30:00 es `PUNTUAL` y 09:30:01 es `ATRASADA`.
5. **Salida igual a la entrada rechazada.** La condición
   `!hora.isAfter(registro.getHoraEntrada())` también rechaza el empate, no solo
   una salida anterior. Es más estricto que el texto «salida anterior a la
   entrada»; se documenta con una prueba propia.
6. **El bloqueo de login es local al proceso.** No hay un almacén compartido ni
   rate limiting centralizado; reiniciar la aplicación libera los bloqueos. Está
   documentado en `SECURITY.md` como limitación conocida.
