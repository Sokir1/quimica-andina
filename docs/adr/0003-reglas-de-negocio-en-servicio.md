# 0003 · Ubicar las reglas de negocio en la capa de servicio

- **Estado:** aceptado
- **Fecha:** 2026-11-28
- **Decisores:** equipo de Química Andina
- **Contexto técnico:** reglas V1–V6, interfaz Swing y DAO JDBC

## Contexto y problema

Las reglas de marcación no son solo validaciones de formulario: determinan si una operación se acepta y qué estado queda guardado. V1, V2, V3 y V4 bloquean; V5 y V6 clasifican. Si esas reglas se reparten entre la interfaz, el DAO y la base, cada cambio exige tocar varios lugares y aparecen comportamientos distintos según el punto de entrada.

El caso también pide que las reglas sean explicables y verificables. La pregunta es dónde deben vivir para que la interfaz no las duplique y para que se puedan probar sin abrir una ventana ni una conexión.

## Opciones consideradas

1. **Capa de servicio** con las reglas en Java, DAO inyectable y excepciones de negocio.
2. **Triggers y procedimientos** en MariaDB.
3. **Validaciones en la interfaz**, antes de llamar al DAO.
4. **Modelo de dominio rico**, con entidades que encapsulan las transiciones.

## Decisión

Las reglas V1–V6 viven en `ServicioAsistencia`:

- `HORA_LIMITE_ENTRADA` y `HORA_LIMITE_SALIDA` son constantes públicas y documentadas.
- `marcarEntrada` y `marcarSalida` reciben un `LocalDateTime`; las sobrecargas sin fecha usan `LocalDateTime.now()` para producción.
- La validación de fin de semana se ejecuta primero; luego las reglas de existencia y estado.
- Los rechazos de V1–V4 usan `ExcepcionNegocio` con mensajes en español y el código de regla; la salida no posterior a la entrada usa un mensaje sin código.
- El DAO se inyecta por constructor, lo que permite probar el servicio con un doble en memoria o con Mockito.

Para las marcaciones y la gestión de usuarios, la interfaz se limita a invocar el servicio y mostrar el mensaje. No calcula estados ni decide si una marcación es válida. Los reportes de solo lectura son la excepción documentada.

## Consecuencias

### Positivas

- Un único lugar para cambiar un umbral o agregar una validación.
- Las pruebas de reglas no necesitan MariaDB ni una ventana Swing.
- La interfaz puede cambiar sin reimplementar la lógica.
- Los mensajes de error son consistentes entre el portal del trabajador y cualquier otro punto de entrada.
- La inyección del DAO permite simular condiciones difíciles, como una salida ya registrada.

### Negativas y riesgos

- `ServicioAsistencia` concentra varias responsabilidades: validación, cálculo de estado, persistencia y mensajes.
- Las reglas V5 y V6 consultan el turno del empleado (`TurnoDao`), con respaldo
  a 09:30/17:30 cuando no hay turno; la consulta de feriados agrega una
  dependencia más al servicio.
- `VentanaAdmin` evita el servicio para los reportes de solo lectura; esa excepción debilita la regla de capas.
- Los códigos V1–V6 viven en los mensajes y no en un tipo enumerado, lo que dificulta clasificar errores programáticamente.
- La validación de datos de empleados está en `ServicioUsuarios`, no en un validador compartido.

## Alternativas descartadas

- **Triggers y procedimientos:** la base podría bloquear duplicados, pero los mensajes serían opacos para la interfaz y las pruebas exigirían una base real. Además, parte de la lógica quedaría fuera del control de versiones del código Java.
- **Validar en la interfaz:** duplicaría reglas y dejaría desprotegido cualquier otro punto de entrada.
- **Modelo de dominio rico:** sería más expresivo, pero el caso tiene solo dos operaciones y un registro simple; la complejidad de agregados y eventos no se justifica.

## Referencias

- [Arquitectura](../ARCHITECTURE.md)
- [ServicioAsistencia](../../src/main/java/cl/quimicaandina/asistencia/servicio/ServicioAsistencia.java)
- [ADR 0002 · JDBC sin ORM](0002-jdbc-sin-orm.md)
- [ADR 0005 · Pruebas con JUnit 5](0005-pruebas-con-junit.md)
