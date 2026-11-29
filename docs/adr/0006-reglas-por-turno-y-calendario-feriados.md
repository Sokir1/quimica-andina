# 0006 · Clasificar la asistencia según el turno y rechazar feriados

- **Estado:** aceptado
- **Fecha:** 2026-11-29
- **Decisores:** equipo de Química Andina
- **Contexto técnico:** Java 21, MariaDB 11.4, reglas V4–V6, `TurnoDao`, `FeriadoDao` y Flyway V5

## Contexto y problema

`ServicioAsistencia` clasifica las marcaciones con dos constantes fijas:
`HORA_LIMITE_ENTRADA = 09:30:00` y `HORA_LIMITE_SALIDA = 17:30:00`. Esas
constantes vienen del enunciado académico, pero el esquema ya tiene una tabla
`turno` con `hora_entrada` y `hora_salida`, y cada empleado tiene un turno
asignado (`empleado.id_turno` es obligatorio). Los datos de demostración incluyen
turnos de 07:00 a 16:00, de 08:30 a 17:30, de 09:00 a 18:00 y de 12:00 a 20:00:
con los umbrales fijos, una persona del turno de la tarde que entra a las 12:05
queda `PUNTUAL` aunque llegó cinco minutos tarde, y una del turno temprano que
entra a las 09:00 queda `PUNTUAL` aunque llegó dos horas tarde.

Además, V4 solo rechaza sábados y domingos. La empresa no trabaja los feriados
legales, pero el sistema no los conoce: permite marcar el 18 de septiembre y los
reportes de inasistencias cuentan esos días como faltas. Un calendario de feriados
cambia cada año, tiene fechas que se trasladan y no debería exigir recompilar la
aplicación.

El problema es decidir de dónde salen los umbrales de V5/V6 y cómo incorporar el
calendario de feriados sin repartir reglas entre la interfaz y la base, y sin
romper las pruebas que hoy verifican los umbrales históricos.

## Opciones consideradas

1. **Mantener umbrales globales configurables** por propiedades o archivo, sin
   consultar el turno.
2. **Leer el turno del empleado y el calendario de feriados desde MariaDB**,
   con `TurnoDao.buscarPorEmpleado` y `FeriadoDao.buscarPorFecha`.
3. **Resolver la clasificación y el feriado en la base** con triggers, vistas o
   procedimientos almacenados.
4. **Codificar los feriados en Java** en un `Set<LocalDate>` o un enum.
5. **Agregar columnas de hora de entrada/salida directamente en `empleado`**,
   duplicando la parametrización de `turno`.

## Decisión

Se usa la opción 2: el servicio consulta el turno asignado y el calendario de
feriados, y mantiene las reglas en Java.

### Turno para V5 y V6

- `TurnoDao` incorpora `Turno buscarPorEmpleado(int idEmpleado)`. La
  implementación JDBC hace `JOIN empleado` con `turno` y devuelve el turno del
  empleado, o `null` si el empleado no existe o no tiene turno resoluble.
- `marcarEntrada` compara la hora truncada a segundos con
  `turno.horaEntrada`: si la hora es posterior, el estado es `ATRASADA`; si es
  igual o anterior, es `PUNTUAL` (V5).
- `marcarSalida` compara con `turno.horaSalida`: si la hora es anterior, el
  estado es `ANTICIPADA`; si es igual o posterior, es `NORMAL` (V6).
- Si no hay turno o el turno no informa la hora correspondiente, se conservan
  `HORA_LIMITE_ENTRADA` (09:30:00) y `HORA_LIMITE_SALIDA` (17:30:00) como
  respaldo histórico. Las constantes siguen siendo públicas y documentadas, pero
  dejan de ser la regla principal.
- El portal usa el constructor sin argumentos, que crea los DAO JDBC reales. El
  constructor que solo recibe `RegistroDao` conserva el comportamiento anterior
  (umbrales fijos y sin feriados) para pruebas y llamadas existentes. La
  inyección de `RegistroDao`, `TurnoDao` y `FeriadoDao` permite probar cada caso
  sin MariaDB.

### Calendario de feriados

- La migración `V5__feriados.sql` crea la tabla `feriado`:

  ```sql
  CREATE TABLE feriado (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    fecha       DATE         NOT NULL UNIQUE,
    descripcion VARCHAR(120) NOT NULL
  ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
  ```

  La migración siembra datos de demostración de 2026. En una
  instalación real, esos datos se reemplazan o amplían con el calendario oficial
  de cada año; la aplicación no los inventa ni los deduce por regla de cálculo.
- `FeriadoDao` expone `buscarPorFecha(LocalDate)` y `listarTodos()`;
  `FeriadoDaoJdbc` mapea la fecha y la descripción. El modelo `Feriado` es un
  objeto simple con `id`, `fecha` y `descripcion`.
- Tanto la entrada como la salida validan el feriado **después** de V4 y **antes**
  de las reglas de existencia. El orden queda: fin de semana (V4) → feriado →
  V1/V2/V3 → V5/V6. Un feriado bloquea la marcación con una `ExcepcionNegocio`
  que incluye la fecha y la descripción; no se crea ni se modifica el registro.
- La regla de feriado no tiene un código V propio porque el enunciado solo
  define V1–V6. Se documenta como regla de calendario bloqueante; si en el futuro
  se agrega un catálogo de códigos, debería recibir uno estable.

### Datos y migraciones

- `V5__feriados.sql` es aditiva: no modifica `empleado`, `turno` ni
  `registro_asistencia`, y no reescribe datos existentes.
- La copia de `src/main/resources/db/migration/V5__feriados.sql` se sincroniza
  desde `database/migrations` con `scripts/migrate.ps1`; se versionan ambas y no
  se edita la copia a mano.
- `database/schema-demo.sql` se regenera para incluir la tabla y los datos de la
  migración nueva.
- La migración no cambia el `CHECK (hora_salida > hora_entrada)` de `turno`: los
  turnos nocturnos que cruzan medianoche siguen fuera de alcance. Si se
  necesitan, será una decisión aparte sobre representación de horarios.

## Consecuencias

### Positivas

- V5 y V6 clasifican contra la jornada real de cada persona; un cambio de turno
  en `empleado` se refleja en la siguiente marcación sin tocar código.
- El calendario de feriados es dato, no código: se actualiza con SQL o una
  migración, sin recompilar ni redistribuir el jar por cada feriado nuevo.
- La regla sigue en `ServicioAsistencia` y se puede probar con dobles de
  `RegistroDao`, `TurnoDao` y `FeriadoDao`, sin abrir una ventana ni una conexión.
- Las constantes históricas quedan como respaldo explícito, así que las pruebas
  existentes y los datos sin turno no cambian de comportamiento de forma
  sorpresiva.
- La tabla `feriado` queda disponible para que los reportes de inasistencias y
  resumen la usen más adelante, en lugar de duplicar una lista en SQL.

### Negativas y riesgos

- Cada marcación suma hasta dos consultas adicionales (turno y feriado) a las
  consultas de registro. Con la implementación actual, que abre una conexión por
  operación, una entrada puede abrir hasta cuatro conexiones: feriado, registro
  existente, turno e inserción. El impacto es pequeño con una base local, pero es
  un motivo más para el pool y las transacciones de la deuda #4.
- Si un empleado no tiene turno o el turno tiene una hora nula, el respaldo
  09:30/17:30 puede ocultar una inconsistencia de datos. `empleado.id_turno` es
  `NOT NULL`, pero un cambio manual en la base o un turno incompleto no se
  detecta; conviene validar el turno al crear o modificar usuarios.
- La regla de feriado no tiene código V y su clasificación es distinta a la de
  V1–V4; un cliente que interprete códigos desde el mensaje no podrá distinguir
  "feriado" de otros bloqueos sin cambiar el contrato.
- La tabla solo guarda fechas completas. No modela feriados regionales, días
  parciales, permisos, vacaciones ni ausencias justificadas; esos casos quedan
  para una evolución del calendario laboral.
- Los datos demo de 2026 no sirven para años posteriores. Si operaciones no
  actualiza la tabla, el sistema aceptará marcaciones en feriados reales sin
  avisar; hay que incluir la revisión anual en el runbook.
- El estado se calcula al marcar y queda persistido. Si luego se corrige el
  turno del empleado, las marcaciones antiguas conservan su clasificación; es
  correcto para auditoría, pero los reportes pueden no coincidir con el turno
  actual.
- El constructor de conveniencia que omite `FeriadoDao` desactiva la validación
  de feriados. Es útil para pruebas y compatibilidad, pero no debe usarse en
  producción; el constructor por defecto es el correcto para el portal.

## Alternativas descartadas

- **Umbrales globales configurables:** un solo par de horas sigue sin representar
  turnos distintos. Configurar por archivo además agrega una fuente de verdad
  fuera de la base y obliga a reiniciar la aplicación para cada cambio.
- **Triggers o procedimientos almacenados:** la base podría rechazar feriados y
  calcular estados, pero los mensajes serían opacos para Swing, las pruebas
  exigirían MariaDB y la regla quedaría fuera del código versionado. Contradice
  [ADR 0003](0003-reglas-de-negocio-en-servicio.md).
- **Feriados codificados en Java:** cada año habría que recompilar y distribuir el
  jar; además, los reportes SQL no podrían reutilizar la lista sin duplicarla.
- **Horas de entrada/salida en `empleado`:** duplica `turno`, impide reutilizar
  un mismo horario entre varias personas y agrega columnas que se desincronizan.
- **Calcular el estado solo en los reportes:** no impide una marcación inválida y
  deja la clasificación para después; el estado debe quedar registrado al marcar.

## Referencias

- [Arquitectura](../ARCHITECTURE.md) · [Base de datos](../BASE-DE-DATOS.md) · [Pruebas](../PRUEBAS.md)
- [ADR 0002 · JDBC sin ORM](0002-jdbc-sin-orm.md) · [ADR 0003 · Reglas de negocio en el servicio](0003-reglas-de-negocio-en-servicio.md)
- [ADR 0009 · Pruebas con MariaDB real](0009-pruebas-integracion-mariadb-testcontainers.md)
- [ServicioAsistencia](../../src/main/java/cl/quimicaandina/asistencia/servicio/ServicioAsistencia.java) · [TurnoDao](../../src/main/java/cl/quimicaandina/asistencia/dao/TurnoDao.java)
- `src/main/java/cl/quimicaandina/asistencia/dao/FeriadoDao.java` · `src/main/java/cl/quimicaandina/asistencia/dao/FeriadoDaoJdbc.java`
- `database/migrations/V5__feriados.sql` · [Política de cambios de esquema](../BASE-DE-DATOS.md#8-política-de-cambios-de-esquema)
