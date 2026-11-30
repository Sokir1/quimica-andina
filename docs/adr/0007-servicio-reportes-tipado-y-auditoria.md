# 0007 · Reemplazar el SQL de la interfaz por reportes tipados y auditar las operaciones administrativas

- **Estado:** aceptado
- **Fecha:** 2026-11-29
- **Decisores:** equipo de Química Andina
- **Contexto técnico:** Java 21, Swing, JDBC, MariaDB 11.4, vistas SQL y Flyway V6

## Contexto y problema

La pestaña de reportes de `VistaAdmin` contiene las consultas SQL como constantes
(`SQL_ATRASOS`, `SQL_SALIDAS_ANTICIPADAS`, `SQL_INASISTENCIAS`, `SQL_RESUMEN` y
`SQL_REGISTROS`) y las ejecuta con `RegistroDao.consultaTabla(String)`. Ese método
acepta cualquier `SELECT`, devuelve un `ResultadoTabla` con `String[]` de nombres
de columna y `List<Object[]>` de filas, y deja que la interfaz decida qué significa
cada posición. Hoy las consultas son constantes, pero el contrato permite SQL
libre y la vista conoce tablas, columnas y nombres de alias de la base. Es la
deuda #3 de [ARCHITECTURE.md](../ARCHITECTURE.md#7-deuda-técnica-y-hoja-de-ruta).

El diseño actual tiene tres problemas concretos:

- **Semántica del resumen.** `vw_resumen_asistencia` calcula
  `SUM(r.hora_salida IS NULL)` sobre un `LEFT JOIN`. Para un empleado activo sin
  ningún registro, el join produce una fila artificial con todas las columnas de
  `registro_asistencia` en `NULL`; `hora_salida IS NULL` es verdadero y la vista
  informa `salidas_sin_marcar = 1` aunque `dias_registrados = 0`. El reporte
  muestra una salida faltante que nunca existió.
- **Columnas sin contrato.** Un cambio de alias o de orden en el SQL no rompe la
  compilación; rompe la tabla en tiempo de ejecución. La interfaz repite los
  nombres de columna y no hay una prueba que verifique el mapeo. Además,
  `SQL_REGISTROS` se arma con `String.format` para interpolar dos fechas; hoy se
  validan antes, pero el patrón invita a concatenar datos si se agrega un filtro.
- **Lectura sin trazabilidad.** Crear, modificar, desactivar o reactivar un
  empleado, o restablecer una clave, no deja registro de quién lo hizo. La deuda
  #6 del proyecto pide auditoría; sin ella, soporte no puede reconstruir un cambio
  y seguridad no puede investigar una cuenta modificada.

También hay que decidir dónde vive la auditoría. Un trigger de MariaDB no conoce
la identidad de la persona que está usando Swing, y registrar el evento solo en la
interfaz permite saltarlo llamando al servicio o a la base.

## Opciones consideradas

1. **Mantener `consultaTabla` y centralizar las constantes SQL** en una clase de
   la interfaz.
2. **Crear `ServicioReportes`, un `ReporteDao` y records tipados**, y retirar el
   SQL de la interfaz; agregar `ServicioAuditoria` con una tabla de eventos.
3. **Llevar los reportes a JPA o a un ORM** con repositorios y consultas
   derivadas.
4. **Resolver todo con vistas SQL** y hacer que la interfaz solo lea vistas.
5. **Auditar con triggers de MariaDB** o **auditar solo desde `VistaAdmin`**.

## Decisión

Se adopta la opción 2: reportes tipados en la capa de servicio y auditoría de las
operaciones administrativas en el servicio, con una tabla propia.

### Reportes tipados

- Se crea `ServicioReportes` en el paquete `servicio`. Es el único punto de
  entrada para las pestañas de atrasos, salidas anticipadas, inasistencias,
  resumen y registros. La interfaz no contiene SQL ni llama a `consultaTabla`.
- Se crea `ReporteDao` con su implementación `ReporteDaoJdbc`. El DAO usa SQL fijo
  con `PreparedStatement`; los únicos parámetros variables son las fechas de
  `registros(desde, hasta)`, siempre por placeholder, nunca por concatenación ni
  `String.format`. Las demás consultas no reciben datos de la persona usuaria.
- El servicio devuelve records inmutables con nombres de dominio, no arreglos de
  objetos:
  - `AtrasoReporte(run, empleado, fecha, horaEntrada, horaTurno, turno, minutosAtraso)`.
  - `SalidaAnticipadaReporte(run, empleado, fecha, horaSalida, horaTurno, turno, minutosAnticipados)`.
  - `InasistenciaReporte(run, empleado, fechaFaltante)`.
  - `ResumenAsistenciaReporte(idEmpleado, run, empleado, area, turno,
    diasRegistrados, atrasos, salidasAnticipadas, salidasSinMarcar,
    porcentajeAsistencia, minutosAtrasoAcumulados)`.
  - `RegistroAsistenciaReporte(fecha, run, empleado, horaEntrada, horaSalida,
    estadoEntrada, estadoSalida)`.
- `ServicioReportes` valida las fechas de `registros(desde, hasta)`: no nulas y
  `desde <= hasta`, antes de consultar. La interfaz conserva la responsabilidad de
  mostrar el mensaje de error y de armar las columnas visuales a partir de los
  records; no interpreta posiciones de un `Object[]`.
- `ResultadoTabla` y `RegistroDao.consultaTabla(String)` se retiran de la ruta de
  reportes. `DatosDemo` también entrega records tipados para el modo de
  demostración, de modo que la interfaz tenga un solo camino de llenado de tablas.
  Si en el futuro se necesita una consulta genérica para soporte, debe ser una
  herramienta de DBA fuera de la aplicación, no un método abierto en la UI.

La consulta del resumen corrige la semántica de la salida faltante:

```sql
SELECT e.id_empleado, e.run,
       CONCAT(e.nombres, ' ', e.apellidos) AS empleado,
       a.nombre_area, t.nombre_turno,
       COUNT(r.id_registro) AS dias_registrados,
       COALESCE(SUM(CASE WHEN r.estado_entrada = 'ATRASADA' THEN 1 ELSE 0 END), 0) AS atrasos,
       COALESCE(SUM(CASE WHEN r.estado_salida = 'ANTICIPADA' THEN 1 ELSE 0 END), 0) AS anticipadas,
       COALESCE(SUM(CASE
                      WHEN r.id_registro IS NOT NULL AND r.hora_salida IS NULL THEN 1
                      ELSE 0
                    END), 0) AS salidas_sin_marcar
FROM empleado e
LEFT JOIN registro_asistencia r ON r.id_empleado = e.id_empleado
LEFT JOIN area  a ON a.id_area  = e.id_area
LEFT JOIN turno t ON t.id_turno = e.id_turno
WHERE e.activo = 1
GROUP BY e.id_empleado, e.run, e.nombres, e.apellidos, a.nombre_area, t.nombre_turno;
```

`COUNT(r.id_registro)` cuenta cero cuando no hay registros, y la condición
`r.id_registro IS NOT NULL AND r.hora_salida IS NULL` solo suma una salida faltante
cuando existe una fila real. Un empleado sin marcaciones queda con
`dias_registrados = 0` y `salidas_sin_marcar = 0`, que es lo que el reporte debe
mostrar. El fragmento omite el porcentaje y los minutos de atraso acumulados para
no repetir las expresiones actuales; el DAO las conserva. El porcentaje de
asistencia se calcula con el mismo denominador actual (días con algún registro) y
se devuelve como `BigDecimal` nullable; la discusión de días hábiles, contratación
y feriados sigue siendo la deuda #2.

La vista `vw_resumen_asistencia` no se edita: es parte de V1 y una migración
aplicada es inmutable. `ServicioReportes` deja de usarla para el resumen. Si otro
consumidor necesita la vista corregida, una migración posterior puede reemplazarla
con `CREATE OR REPLACE VIEW` y la misma condición; esta ADR no reescribe el
historial de V1.

### Auditoría administrativa

- La migración `V6__auditoria_eventos.sql` crea la tabla `auditoria_evento`:

  ```sql
  CREATE TABLE auditoria_evento (
    id_evento            BIGINT AUTO_INCREMENT PRIMARY KEY,
    fecha_hora           TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    id_actor             INT          NOT NULL,
    accion               VARCHAR(40)  NOT NULL,
    id_empleado_afectado INT          NULL,
    detalle              VARCHAR(500) NULL,
    CONSTRAINT fk_auditoria_actor
      FOREIGN KEY (id_actor) REFERENCES empleado (id_empleado),
    CONSTRAINT fk_auditoria_afectado
      FOREIGN KEY (id_empleado_afectado) REFERENCES empleado (id_empleado)
      ON DELETE SET NULL,
    INDEX idx_auditoria_fecha (fecha_hora),
    INDEX idx_auditoria_actor (id_actor),
    INDEX idx_auditoria_afectado (id_empleado_afectado)
  ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
  ```

  No se siembran eventos. La tabla es aditiva y no toca las tablas existentes.
- `ServicioAuditoria` expone una operación de escritura:
  `registrar(int idActor, String accion, Integer idEmpleadoAfectado, String detalle)`.
  `AuditoriaDaoJdbc` inserta una fila con `PreparedStatement`. El servicio valida
  que el actor exista como entero positivo, que la acción no esté vacía y que el
  detalle se recorte a 500 caracteres; no guarda claves, hashes, correos completos
  ni RUN.
- Las acciones iniciales son `CREAR_EMPLEADO`, `MODIFICAR_EMPLEADO`,
  `DESACTIVAR_EMPLEADO`, `REACTIVAR_EMPLEADO` y `RESTABLECER_CLAVE`. Se usa un
  `VARCHAR` y no un `ENUM` para no exigir una migración cada vez que se agrega un
  evento. `CORREGIR_REGISTRO` queda reservado para una corrección administrativa
  de marcaciones.
- `ServicioUsuarios` recibe al administrador autenticado en las operaciones
  administrativas y registra el evento **después** de que la escritura de negocio
  termine bien. La interfaz pasa el `Empleado` que ya tiene en sesión; no se
  acepta un nombre o correo como identidad de auditoría. Las sobrecargas sin actor
  se retiran de la API de producción; si se conservan para pruebas, se marcan como
  `@Deprecated` y no se usan desde la UI.
- La auditoría es de mejor esfuerzo: si la inserción del evento falla, se registra
  el error con SLF4J y la operación de negocio no se revierte, porque hoy cada DAO
  abre su propia conexión y no hay una transacción común. Esta limitación es
  explícita; cuando se incorpore el pool/transacciones de la deuda #4, la
  escritura de negocio y su evento podrán compartir una transacción.
- No se auditan lecturas, reportes ni cada inicio de sesión en esta versión. Los
  eventos de login fallido requieren volumen, retención y cuidado de datos
  personales que no se justifican todavía; la tabla queda acotada a cambios
  administrativos.
- La aplicación solo inserta en `auditoria_evento`; no la actualiza ni la borra.
  La inmutabilidad fuerte (hash encadenado, permisos separados, retención) es una
  decisión de operación/seguridad posterior. La tabla no reemplaza los respaldos
  ni los registros del sistema operativo.

### Migraciones y datos

- `V6__auditoria_eventos.sql` se sincroniza a
  `src/main/resources/db/migration` con `scripts/migrate.ps1` y se refleja en
  `database/schema-demo.sql`; ambas copias se versionan.
- La migración no modifica `vw_resumen_asistencia` ni ninguna tabla existente.
  Corrige la semántica en la consulta del servicio, no en el historial de Flyway.
- La numeración V6 es la siguiente después de V5 (`feriados`); si otra ola ya
  tomó V6, la migración de auditoría se renumerará antes de aplicarla, nunca
  después de estar registrada en `flyway_schema_history`.

## Consecuencias

### Positivas

- La interfaz deja de saber SQL y de interpretar posiciones de columnas; los
  reportes tienen tipos, nombres y pruebas en la capa correcta.
- El resumen distingue "no hay registros" de "hay una entrada sin salida", que
  era el error visible del `LEFT JOIN`.
- Las consultas quedan centralizadas y parametrizadas; no hay una superficie de
  SQL libre en la UI y se elimina el riesgo de concatenar datos de usuario.
- La auditoría responde quién creó, modificó, desactivó o reactivó una cuenta y
  cuándo, sin depender de la memoria de soporte.
- Los reportes se pueden probar con un doble de `ReporteDao` y con H2/MariaDB real,
  sin construir una ventana.
- La tabla de auditoría queda disponible para el runbook de reactivación y para
  una futura pantalla de eventos.

### Negativas y riesgos

- Hay más clases y mapeo manual: records, DAO, servicio y adaptadores de tabla.
  Cada reporte nuevo exige tocar Java y volver a desplegar; antes bastaba cambiar
  un `String` en la UI.
- Los records duplican los nombres de columna del esquema. Si una migración
  cambia `vw_resumen_asistencia` o una tabla, hay que actualizar el DAO y el
  record; la compilación no detecta un alias SQL incorrecto.
- La auditoría no es atómica con la operación de negocio. Un fallo del insert de
  auditoría deja el cambio hecho sin evento; el log es la única evidencia. Es una
  brecha conocida hasta que exista una transacción compartida.
- Un DBA con permisos sobre la base puede borrar o alterar eventos. No hay cadena
  de hashes ni almacenamiento externo; la tabla es evidencia operativa, no prueba
  forense.
- Los eventos anteriores a V6 no existen y no se pueden reconstruir. La primera
  versión solo cubre altas, modificaciones, activaciones, desactivaciones y
  restablecimientos de clave.
- La tabla crece con cada cambio administrativo; sin política de retención ni
  archivado, a largo plazo suma volumen y datos personales. Hay que definir
  retención y acceso en operación.
- `ServicioUsuarios` suma una dependencia y una escritura extra; un fallo de la
  tabla de auditoría no debe bloquear la atención de RRHH, pero tampoco debe pasar
  silencioso: hay que monitorear el log.
- La vista `vw_resumen_asistencia` sigue con la semántica anterior para cualquier
  consumidor externo que la use directamente; la corrección de esta ADR es la
  consulta de `ServicioReportes`.
- El porcentaje y las inasistencias mantienen limitaciones de calendario y fecha
  de contratación; el reporte tipado no las resuelve por sí solo.

## Alternativas descartadas

- **Mantener `consultaTabla` y ordenar las constantes:** reduce el desorden, pero
  no elimina el SQL libre, el mapeo por posición ni la dependencia de la UI con el
  esquema. El error del `LEFT JOIN` seguiría oculto.
- **JPA u ORM con repositorios:** contradice [ADR 0002](0002-jdbc-sin-orm.md),
  agrega un proveedor y no mejora un conjunto de reportes de solo lectura que se
  entiende mejor en SQL explícito.
- **Solo vistas SQL:** las vistas no reciben parámetros de fecha y cada cambio de
  reporte exige una migración. La vista del resumen además ya está en V1 y no se
  puede editar sin una migración nueva; el servicio igual necesita tipos.
- **Triggers para auditoría:** el trigger no conoce al administrador autenticado
  en Swing, no distingue una operación de la aplicación de un `UPDATE` manual y
  produce mensajes/errores difíciles de probar. Además, un trigger sobre
  `empleado` no captura el detalle de qué cambió sin comparar filas.
- **Auditoría solo en `VistaAdmin`:** cualquier llamada al servicio o a la base
  evade el registro, y la UI tendría que conocer la tabla. La auditoría debe vivir
  en el servicio, junto a la operación que describe.
- **Guardar eventos solo en el log:** el log rota, no se consulta por empleado y
  no es un registro estable; puede complementar, pero no reemplazar la tabla.

## Referencias

- [Arquitectura](../ARCHITECTURE.md) · [Base de datos](../BASE-DE-DATOS.md) · [Pruebas](../PRUEBAS.md)
- [ADR 0002 · JDBC sin ORM](0002-jdbc-sin-orm.md) · [ADR 0003 · Reglas de negocio en el servicio](0003-reglas-de-negocio-en-servicio.md)
- [ADR 0008 · SwingWorker fuera del EDT](0008-swingworker-fuera-del-edt.md) · [ADR 0009 · Pruebas con MariaDB real](0009-pruebas-integracion-mariadb-testcontainers.md)
- [VistaAdmin](../../src/main/java/cl/quimicaandina/asistencia/ui/VistaAdmin.java) · [RegistroDao](../../src/main/java/cl/quimicaandina/asistencia/dao/RegistroDao.java) · [ResultadoTabla](../../src/main/java/cl/quimicaandina/asistencia/modelo/ResultadoTabla.java)
- `src/main/java/cl/quimicaandina/asistencia/servicio/ServicioReportes.java` · `src/main/java/cl/quimicaandina/asistencia/servicio/ServicioAuditoria.java` · `database/migrations/V6__auditoria_eventos.sql`
