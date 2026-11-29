# 0008 · Ejecutar JDBC y servicios fuera del hilo de eventos de Swing

- **Estado:** aceptado
- **Fecha:** 2026-11-29
- **Decisores:** equipo de Química Andina
- **Contexto técnico:** Java 21, Swing, `SwingWorker`, JDBC y MariaDB 11.4

## Contexto y problema

La aplicación es una ventana Swing que habla JDBC directo con MariaDB. Varias
operaciones de la interfaz llaman al servicio o al DAO desde el hilo de eventos
(Event Dispatch Thread, EDT), que es el mismo hilo que pinta la ventana y atiende
clics y teclas. El login ejecuta PBKDF2 con 600.000 iteraciones y una consulta a
`empleado`; el portal del trabajador marca entrada y salida con JDBC; el panel de
administración carga empleados, áreas, turnos, registros y reportes con consultas
que pueden recorrer miles de filas. Si la base está en otro equipo, si una consulta
espera un lock o si el pool/la red demora, el EDT se queda bloqueado y Windows
muestra "No responde". El cursor de espera no se repinta, el botón parece no haber
recibido el clic y la persona vuelve a hacer clic o cierra la aplicación.

`VistaTrabajador` ya tiene un método `bloquear(boolean)` que deshabilita los
botones y cambia el cursor, pero lo hace alrededor de una llamada síncrona: la
ventana se congela igual. No hay un canal uniforme para devolver el resultado al
EDT, mostrar errores técnicos sin una traza cruda ni restaurar el estado si algo
falla.

El problema es elegir un mecanismo de trabajo asíncrono que sea simple para el
equipo, que no obligue a recordar en cada ventana cómo volver al EDT y que deje el
estado de ocupado de forma determinista, incluso si dos operaciones se solapan.

## Opciones consideradas

1. **`SwingWorker` centralizado en una utilidad `TareasUI`**, con callbacks de
   éxito/error y estado de ocupado controlado por la utilidad.
2. **`CompletableFuture` con `SwingUtilities.invokeLater`** en cada llamada.
3. **Un `ExecutorService` propio** con `Future`, temporizadores y un ciclo de vida
   administrado por la aplicación.
4. **Mantener la llamada síncrona** y solo mostrar el cursor de espera.
5. **Hilos `Thread` manuales** con `SwingUtilities.invokeLater` al final.

## Decisión

Se usa la opción 1: `SwingWorker` a través de `TareasUI`.

### Contrato de `TareasUI`

`TareasUI` es una clase final con métodos estáticos en el paquete `ui`. Su
operación principal es:

```java
public static <T> SwingWorker<T, Void> ejecutar(
        Component vista,
        Tarea<T> tarea,
        Consumer<T> alExito,
        Consumer<Throwable> alError,
        Component... componentesBloqueados)
```

- `Tarea<T>` es una interfaz funcional con `T ejecutar() throws Exception`; su
  implementación corre en `doInBackground`, fuera del EDT.
- Antes de `execute()`, en el EDT, la utilidad deshabilita los componentes
  indicados y cambia el cursor de `vista` a `WAIT_CURSOR`. Guarda el estado
  original para restaurarlo exactamente.
- `done()` se ejecuta en el EDT. Obtiene el resultado con `get()`, desenvuelve
  `ExecutionException` para entregar la causa real, conserva el flag de
  interrupción si corresponde y restaura los controles y el cursor en un
  `finally` antes de invocar los callbacks.
- `alExito` recibe el resultado en el EDT. `alError` recibe la causa ya
  desenvuelta en el EDT. Las excepciones de negocio (`ExcepcionNegocio`) se
  entregan a la vista para mostrar su mensaje; no se registran como fallos
  técnicos. Los fallos técnicos se registran con SLF4J/`ErroresUI` y la vista
  muestra un mensaje genérico, sin una traza cruda para la persona usuaria.
- Si un callback lanza una excepción, se registra y no se propaga al EDT: el
  estado de la interfaz ya quedó restaurado y una ventana no debe cerrarse por un
  error de presentación.
- Hay una sobrecarga para tareas sin resultado (`Runnable`) que llama al callback
  de éxito en el EDT. Devuelve el `SwingWorker` para que la vista pueda cancelarlo
  o consultarlo si lo necesita.

### Estado de ocupado determinista

El estado no es un `boolean` global ni una bandera por ventana que se pisa:

- `TAREAS_POR_VISTA` cuenta cuántas tareas usan la misma vista; el cursor se
  cambia al entrar la primera y se restaura al salir la última.
- `BLOQUEOS_POR_COMPONENTE` cuenta cuántas tareas deshabilitaron el mismo botón;
  un botón se vuelve a habilitar solo cuando termina la última tarea que lo
  bloqueó. Se guarda el estado original (habilitado/deshabilitado) para no
  habilitar un control que ya estaba deshabilitado por otra razón.
- Los mapas usan claves débiles (`WeakHashMap`) y acceso sincronizado para no
  retener ventanas cerradas ni perder actualizaciones entre tareas.
- Los contadores evitan el error clásico de dos cargas simultáneas: la primera en
  terminar restaura el cursor mientras la segunda sigue trabajando, o vuelve a
  habilitar un botón que la segunda todavía estaba usando.
- La restauración ocurre en `finally`, tanto en éxito como en error, cancelación
  o interrupción.

### Dónde se usa

- `VistaLogin`: autenticación y cálculo de PBKDF2.
- `VistaAdmin`: carga inicial de empleados, áreas, turnos, registros y reportes;
  alta/modificación/baja de empleados; consultas de reportes con el servicio
  tipado de [ADR 0007](0007-servicio-reportes-tipado-y-auditoria.md).
- `VistaTrabajador`: marcación de entrada/salida y recarga del registro del día.
- `DialogoEmpleado`: guardado de datos, con los botones del diálogo deshabilitados
  mientras la operación está en curso.

La regla práctica es: si la operación hace JDBC, cálculo de hash o cualquier cosa
que pueda tardar más que un repintado, va por `TareasUI`. Las actualizaciones de
modelos de tabla, habilitación de botones y apertura de diálogos se hacen en los
callbacks del EDT, nunca en `doInBackground`.

### Errores y concurrencia

- El trabajo no toca componentes Swing. Si una tarea necesita un dato de la
  interfaz, la vista lo captura antes de llamar a `TareasUI` (por ejemplo, la
  fecha escrita en un campo).
- No se llama a `get()` de forma bloqueante en el EDT; `done()` lo usa solo
  cuando la tarea ya terminó. Tampoco se muestra un `JOptionPane` desde el hilo de
  trabajo.
- `TareasUI` no cancela automáticamente una tarea anterior cuando se lanza una
  nueva. La vista puede guardar el `SwingWorker` devuelto y cancelarlo, o
  deshabilitar el filtro/botón que dispararía una segunda carga. Para reportes
  con filtros, la vista debe evitar resultados fuera de orden (por ejemplo,
  deshabilitando el filtro mientras carga o usando un identificador de solicitud
  en la propia vista); el estado de ocupado evita el doble clic, no resuelve por
  sí solo la semántica de "la última respuesta gana".
- La cancelación de un `SwingWorker` no interrumpe necesariamente un `Socket` o
  un `Statement` JDBC en curso. Si una consulta tiene que abortarse de verdad, la
  vista debe conservar el `Statement` y llamar a `cancel()` desde otro hilo; es una
  evolución pendiente, no parte de esta decisión.

### Pruebas

La utilidad se prueba sin pantalla real, con `-Djava.awt.headless=true` y
`SwingUtilities.invokeAndWait`:

- la tarea corre en un hilo distinto del EDT y el callback de éxito vuelve al EDT;
- el botón queda deshabilitado y el cursor en espera mientras la tarea corre, y
  se restauran al terminar;
- dos tareas sobre la misma vista/control no restauran el estado antes de tiempo;
- un fallo restaura los controles y entrega la causa en el EDT;
- una excepción de negocio se entrega sin registrarse como fallo técnico.

`UiTestSupport` centraliza el entorno headless, la ejecución en el EDT y las
esperas con tiempo límite. Las pruebas de componentes (`VistaLoginTest`,
`VistaAdminTest`, `VistaTrabajadorTest`, `TareasUITest`) usan ese soporte.

## Consecuencias

### Positivas

- El EDT deja de esperar JDBC, hashes o reportes; la ventana responde a clics,
  repinta y puede mostrar un mensaje de "procesando" sin congelarse.
- El login ya no parece colgado durante las 600.000 iteraciones de PBKDF2, y un
  reporte lento no bloquea el cierre ni la navegación.
- El estado de ocupado es único y consistente: botones deshabilitados, cursor de
  espera y restauración garantizada incluso ante errores y tareas solapadas.
- Los errores técnicos se registran y se muestran de forma uniforme; ya no se
  escapan trazas crudas a la persona usuaria ni al EDT.
- La lógica de "volver al EDT" vive en una clase probada, no repetida en cada
  ventana.
- La utilidad devuelve el `SwingWorker`, así que una vista puede cancelar o
  inspeccionar una tarea sin que la utilidad imponga una política rígida.

### Negativas y riesgos

- La interfaz se vuelve asíncrona: un resultado puede llegar después de que la
  persona cambió de pestaña, de filtro o cerró el diálogo. `TareasUI` no resuelve
  la semántica de resultados obsoletos; hay que cuidarla en cada vista.
- Deshabilitar controles durante la tarea cambia el foco y la apariencia; una
  operación muy larga deja la ventana "viva pero inutilizable". Hay que acompañar
  con un mensaje de estado y, si hace falta, cancelación.
- El pool por defecto de `SwingWorker` no está dimensionado para la aplicación y
  no hay límite propio de concurrencia. Varias tareas simultáneas pueden abrir
  varias conexiones y competir con el pool de la deuda #4. La disciplina de
  deshabilitar controles reduce el riesgo, pero no lo elimina.
- Los errores en callbacks se registran pero no se muestran; un fallo de
  presentación puede pasar desapercibido si nadie revisa el log.
- Las pruebas asíncronas necesitan latches, esperas con tiempo límite y limpieza
  del EDT; son más frágiles que una prueba síncrona y pueden fallar por una
  máquina lenta si los tiempos son demasiado ajustados.
- `SwingWorker` no cancela una consulta JDBC en curso de forma confiable. Una
  operación que ya salió a la red puede seguir consumiendo una conexión después
  de que la ventana se cerró.
- La utilidad no implementa progreso (`publish`/`process`) ni prioridades; si se
  necesita una barra de avance, será una extensión aparte.
- La interfaz sigue sin pruebas de accesibilidad reales; el modo headless valida
  estado y callbacks, no la experiencia en un lector de pantalla.

## Alternativas descartadas

- **`CompletableFuture` con `invokeLater` en cada llamada:** es viable, pero
  repite en cada ventana el salto al EDT, el manejo de excepciones y la
  restauración del estado, y es fácil olvidar uno de los tres. `SwingWorker` ya
  trae el ciclo `doInBackground`/`done` que Swing necesita.
- **`ExecutorService` propio:** da control de pool, nombres y cancelación, pero
  obliga a administrar el ciclo de vida, el apagado y el paso al EDT en cada
  tarea. Para el tamaño de esta aplicación, el costo supera el beneficio.
- **Llamada síncrona con cursor de espera:** es exactamente el problema actual. El
  cursor ni siquiera se repinta si el EDT está bloqueado. [ADR 0001](0001-java-swing-para-escritorio.md)
  ya identificó este riesgo al elegir Swing.
- **Hilos `Thread` manuales:** no tienen un canal de resultado/excepción ni una
  garantía de ejecución en el EDT; es fácil actualizar componentes desde el hilo
  equivocado y provocar fallos intermitentes.
- **Virtual threads de Java 21 para todo:** son una buena opción para I/O, pero
  igual hay que volver al EDT, restaurar controles y manejar errores. Podrían
  sustituir el executor interno de `TareasUI` en el futuro sin cambiar el contrato
  de las vistas; no se adoptan ahora para no mezclar dos cambios.

## Referencias

- [Arquitectura](../ARCHITECTURE.md) · [Pruebas](../PRUEBAS.md)
- [ADR 0001 · Java Swing para la interfaz de escritorio](0001-java-swing-para-escritorio.md)
- [ADR 0003 · Reglas de negocio en el servicio](0003-reglas-de-negocio-en-servicio.md)
- [ADR 0007 · Reportes tipados y auditoría](0007-servicio-reportes-tipado-y-auditoria.md) · [ADR 0009 · Pruebas con MariaDB real](0009-pruebas-integracion-mariadb-testcontainers.md)
- [VistaLogin](../../src/main/java/cl/quimicaandina/asistencia/ui/VistaLogin.java) · [VistaAdmin](../../src/main/java/cl/quimicaandina/asistencia/ui/VistaAdmin.java) · [VistaTrabajador](../../src/main/java/cl/quimicaandina/asistencia/ui/VistaTrabajador.java)
- `src/main/java/cl/quimicaandina/asistencia/ui/TareasUI.java` · `src/test/java/cl/quimicaandina/asistencia/ui/TareasUITest.java`
