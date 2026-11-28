# 0002 · Acceder a MariaDB con JDBC sin ORM

- **Estado:** aceptado
- **Fecha:** 2026-11-28
- **Decisores:** equipo de Química Andina
- **Contexto técnico:** Java 21, MariaDB 11, cuatro tablas y tres vistas

## Contexto y problema

El modelo es pequeño y estable: áreas, turnos, empleados y registros de asistencia. Las operaciones son consultas y escrituras puntuales, más algunos reportes sobre vistas. No hay relaciones complejas, carga diferida ni un modelo de objetos que justifique un mapeo automático.

El equipo necesita que el SQL sea visible y revisable, especialmente en las reglas de unicidad y en la actualización condicional de la salida. También necesita mantener el build liviano para una aplicación de escritorio.

## Opciones consideradas

1. **JDBC directo** con interfaces DAO e implementaciones por tabla.
2. **JPA/Hibernate** con entidades y repositorios.
3. **MyBatis** con XML o anotaciones.
4. **jOOQ** con SQL tipado generado.

## Decisión

Se usa **JDBC directo** con `PreparedStatement` y un DAO por agregado:

- Interfaces `AreaDao`, `EmpleadoDao`, `TurnoDao` y `RegistroDao`.
- Implementaciones `AreaDaoJdbc`, `EmpleadoDaoJdbc`, `TurnoDaoJdbc` y `RegistroDaoJdbc`.
- `Conexion` centraliza la URL y las credenciales por variables de entorno o propiedades JVM.
- El mapeo de `ResultSet` a modelos se hace a mano en cada implementación.
- Las operaciones de escritura usan SQL explícito; la salida se actualiza con una condición `hora_salida IS NULL AND hora_entrada < ?`.

No se incorpora un ORM. Un pool de conexiones o una capa transaccional pueden agregarse más adelante sin cambiar esta decisión de fondo: el acceso sigue siendo SQL explícito.

## Consecuencias

### Positivas

- El SQL queda a la vista y es fácil de auditar, explicar y ajustar.
- No hay magia de mapeo ni sorpresas de carga diferida.
- El arranque es rápido y el jar no arrastra un proveedor de persistencia completo.
- La actualización condicional de la salida se expresa directamente y evita sobrescrituras.
- Los reportes pueden apoyarse en vistas de la base sin duplicar la lógica en Java.

### Negativas y riesgos

- Hay más código repetitivo: abrir conexión, preparar sentencia, mapear columnas y cerrar recursos.
- Los cambios de esquema requieren actualizar a mano el SQL y los modelos.
- El SQL queda acoplado al dialecto de MariaDB, sobre todo en funciones de fecha y en las vistas.
- Cada operación abre y cierra su propia conexión; no hay una unidad de trabajo para varias escrituras.
- Un error de mapeo o de nombre de columna se detecta en ejecución, no en compilación.

## Alternativas descartadas

- **JPA/Hibernate:** agrega configuración, proxies y un ciclo de vida de entidades que no se necesita para cuatro tablas. Además, ocultaría las consultas que el equipo quiere revisar.
- **MyBatis:** reduce el mapeo manual, pero suma archivos de configuración y un lenguaje intermedio para un beneficio marginal.
- **jOOQ:** el SQL tipado es valioso, pero requiere generación de código a partir del esquema y una dependencia adicional que no se justifica para este tamaño.

## Referencias

- [Arquitectura](../ARCHITECTURE.md)
- [ADR 0003 · Reglas de negocio en el servicio](0003-reglas-de-negocio-en-servicio.md)
- [Esquema de demostración](../../database/schema-demo.sql)
