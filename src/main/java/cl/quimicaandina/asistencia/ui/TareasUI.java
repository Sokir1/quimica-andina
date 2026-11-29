package cl.quimicaandina.asistencia.ui;

import cl.quimicaandina.asistencia.servicio.ExcepcionNegocio;
import java.awt.Component;
import java.awt.Cursor;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.SwingWorker;

/**
 * Ejecuta operaciones lentas fuera del hilo de eventos de Swing.
 *
 * <p>Es el punto único para llamar servicios o DAO desde la interfaz: la tarea
 * corre en un hilo de {@link SwingWorker}, mientras la vista muestra el cursor
 * de espera y los controles indicados quedan deshabilitados. El resultado se
 * entrega de vuelta en el Event Dispatch Thread, así que los callbacks pueden
 * tocar componentes Swing sin sincronización adicional.</p>
 *
 * <p>Los errores técnicos se registran con SLF4J y se entregan al callback
 * {@code alError} ya desempaquetados de {@link ExecutionException}; las reglas
 * de negocio ({@link ExcepcionNegocio}) no se registran como fallos técnicos.
 * La vista decide cómo mostrar el mensaje. La interfaz se restaura siempre,
 * incluso si el callback falla.</p>
 */
public final class TareasUI {

    @FunctionalInterface
    public interface Tarea<T> {

        /**
         * Trabajo que se ejecuta fuera del EDT.
         *
         * @return resultado que recibirá el callback de éxito
         * @throws Exception si la operación falla
         */
        T ejecutar() throws Exception;
    }

    private TareasUI() {
    }

    // Varias tareas pueden compartir la misma vista o el mismo botón (por
    // ejemplo, la carga inicial del panel de administración). Los contadores
    // evitan que la primera tarea en terminar restituya el cursor o el estado
    // habilitado mientras las demás siguen en curso.
    private static final Map<Component, Integer> TAREAS_POR_VISTA =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Component, Cursor> CURSOR_ORIGINAL =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Component, Integer> BLOQUEOS_POR_COMPONENTE =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Component, Boolean> HABILITADO_ORIGINAL =
            Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Ejecuta una tarea y devuelve el trabajador creado.
     *
     * @param vista             componente que muestra el cursor de espera
     * @param tarea             operación que corre fuera del EDT
     * @param alExito           callback en el EDT con el resultado
     * @param alError           callback en el EDT con la causa del fallo
     * @param componentesBloqueados controles que se deshabilitan durante la tarea
     * @param <T>               tipo de resultado
     * @return el {@link SwingWorker} que ejecuta la tarea
     */
    public static <T> SwingWorker<T, Void> ejecutar(Component vista, Tarea<T> tarea,
            Consumer<T> alExito, Consumer<Throwable> alError, Component... componentesBloqueados) {
        Objects.requireNonNull(vista, "vista");
        Objects.requireNonNull(tarea, "tarea");
        Objects.requireNonNull(alExito, "alExito");
        Objects.requireNonNull(alError, "alError");

        Component[] bloqueados = componentesBloqueados == null
                ? new Component[0] : componentesBloqueados.clone();
        for (Component componente : bloqueados) {
            bloquear(componente);
        }
        ocuparVista(vista);

        SwingWorker<T, Void> trabajador = new SwingWorker<>() {
            @Override
            protected T doInBackground() throws Exception {
                return tarea.ejecutar();
            }

            @Override
            protected void done() {
                T resultado = null;
                Throwable fallo = null;
                try {
                    resultado = get();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    fallo = e;
                } catch (CancellationException e) {
                    fallo = e;
                } catch (ExecutionException e) {
                    fallo = e.getCause() == null ? e : e.getCause();
                } finally {
                    for (Component componente : bloqueados) {
                        desbloquear(componente);
                    }
                    liberarVista(vista);
                }

                if (fallo == null) {
                    try {
                        alExito.accept(resultado);
                    } catch (RuntimeException e) {
                        ErroresUI.registrar(e);
                    }
                } else {
                    if (!(fallo instanceof ExcepcionNegocio)) {
                        ErroresUI.registrar(fallo);
                    }
                    try {
                        alError.accept(fallo);
                    } catch (RuntimeException e) {
                        ErroresUI.registrar(e);
                    }
                }
            }
        };
        trabajador.execute();
        return trabajador;
    }

    /**
     * Variante para tareas sin resultado. El callback exitoso también se
     * ejecuta en el Event Dispatch Thread.
     */
    public static SwingWorker<Void, Void> ejecutar(Component vista, Runnable tarea,
            Runnable alExito, Consumer<Throwable> alError, Component... componentesBloqueados) {
        Objects.requireNonNull(tarea, "tarea");
        Objects.requireNonNull(alExito, "alExito");
        return ejecutar(vista, () -> {
            tarea.run();
            return null;
        }, ignorado -> alExito.run(), alError, componentesBloqueados);
    }

    private static void bloquear(Component componente) {
        if (componente == null) {
            return;
        }
        synchronized (BLOQUEOS_POR_COMPONENTE) {
            int bloqueos = BLOQUEOS_POR_COMPONENTE.getOrDefault(componente, 0);
            if (bloqueos == 0) {
                HABILITADO_ORIGINAL.put(componente, componente.isEnabled());
                componente.setEnabled(false);
            }
            BLOQUEOS_POR_COMPONENTE.put(componente, bloqueos + 1);
        }
    }

    private static void desbloquear(Component componente) {
        if (componente == null) {
            return;
        }
        synchronized (BLOQUEOS_POR_COMPONENTE) {
            int bloqueos = BLOQUEOS_POR_COMPONENTE.getOrDefault(componente, 1) - 1;
            if (bloqueos <= 0) {
                BLOQUEOS_POR_COMPONENTE.remove(componente);
                Boolean original = HABILITADO_ORIGINAL.remove(componente);
                if (original != null) {
                    componente.setEnabled(original);
                }
            } else {
                BLOQUEOS_POR_COMPONENTE.put(componente, bloqueos);
            }
        }
    }

    private static void ocuparVista(Component vista) {
        synchronized (TAREAS_POR_VISTA) {
            int tareas = TAREAS_POR_VISTA.getOrDefault(vista, 0);
            if (tareas == 0) {
                CURSOR_ORIGINAL.put(vista, vista.getCursor());
                vista.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
            }
            TAREAS_POR_VISTA.put(vista, tareas + 1);
        }
    }

    private static void liberarVista(Component vista) {
        synchronized (TAREAS_POR_VISTA) {
            int tareas = TAREAS_POR_VISTA.getOrDefault(vista, 1) - 1;
            if (tareas <= 0) {
                TAREAS_POR_VISTA.remove(vista);
                vista.setCursor(CURSOR_ORIGINAL.remove(vista));
            } else {
                TAREAS_POR_VISTA.put(vista, tareas);
            }
        }
    }
}
