package cl.quimicaandina.asistencia.ui;

import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.swing.SwingUtilities;

/**
 * Utilidades compartidas por las pruebas de componentes Swing.
 *
 * <p>La suite corre con {@code -Djava.awt.headless=true}: los paneles se
 * construyen, se disponen y se pintan sobre una imagen, sin abrir ventanas ni
 * depender de una pantalla real. Todo acceso a componentes se hace en el Event
 * Dispatch Thread.</p>
 */
final class UiTestSupport {

    private static final long ESPERA_MS = 5_000L;

    private UiTestSupport() {
    }

    /** Aplica FlatLaf y comprueba que la JVM realmente corre sin pantalla. */
    static void prepararEntorno() {
        System.setProperty("java.awt.headless", "true");
        if (!GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException(
                    "Las pruebas de UI requieren -Djava.awt.headless=true.");
        }
        Tema.aplicar(false);
    }

    /** Ejecuta una acción en el EDT, incluso si ya se está en él. */
    static void enEdt(Runnable accion) throws Exception {
        Objects.requireNonNull(accion, "accion");
        if (SwingUtilities.isEventDispatchThread()) {
            accion.run();
        } else {
            SwingUtilities.invokeAndWait(accion);
        }
    }

    /** Ejecuta y devuelve el resultado de una acción en el EDT. */
    static <T> T obtenerEnEdt(Callable<T> accion) throws Exception {
        Objects.requireNonNull(accion, "accion");
        if (SwingUtilities.isEventDispatchThread()) {
            return accion.call();
        }
        AtomicReference<T> resultado = new AtomicReference<>();
        AtomicReference<Throwable> fallo = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                resultado.set(accion.call());
            } catch (Throwable error) {
                fallo.set(error);
            }
        });
        if (fallo.get() != null) {
            if (fallo.get() instanceof Exception excepcion) {
                throw excepcion;
            }
            if (fallo.get() instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException(fallo.get());
        }
        return resultado.get();
    }

    /** Espera hasta cinco segundos a que la condición se cumpla en el EDT. */
    static void esperarHasta(String descripcion, BooleanSupplier condicion) throws Exception {
        long limite = System.nanoTime() + ESPERA_MS * 1_000_000L;
        while (System.nanoTime() < limite) {
            if (obtenerEnEdt(condicion::getAsBoolean)) {
                return;
            }
            Thread.sleep(25L);
        }
        throw new AssertionError("Tiempo de espera agotado esperando: " + descripcion);
    }

    /** Pinta un componente sobre una imagen, como hacen las capturas headless. */
    static BufferedImage pintar(java.awt.Component componente, int ancho, int alto) throws Exception {
        return obtenerEnEdt(() -> {
            componente.setSize(ancho, alto);
            if (componente instanceof java.awt.Container contenedor) {
                contenedor.doLayout();
            }
            BufferedImage imagen = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = imagen.createGraphics();
            try {
                componente.paint(g);
            } finally {
                g.dispose();
            }
            return imagen;
        });
    }
}
