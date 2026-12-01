package cl.quimicaandina.asistencia;

import cl.quimicaandina.asistencia.db.Migrador;
import cl.quimicaandina.asistencia.ui.Dialogos;
import cl.quimicaandina.asistencia.ui.Tema;
import cl.quimicaandina.asistencia.ui.Textos;
import cl.quimicaandina.asistencia.ui.VentanaLogin;
import java.awt.GraphicsEnvironment;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Punto de entrada de la aplicación: migra la base y abre la ventana de login. */
public class Principal {

    private static final Logger LOG = LoggerFactory.getLogger(Principal.class);

    /**
     * Arranque de la aplicación.
     *
     * <p>Antes de mostrar la interfaz se aplican las migraciones versionadas
     * (Flyway). Es idempotente: si la base ya está al día no hace nada. Se puede
     * saltar con {@code -Dmigrar=false} o {@code SKIP_MIGRATIONS=true} cuando la
     * base la administra otra persona.</p>
     */
    public static void main(String[] args) {
        if (debeMigrar() && !migrarBase()) {
            return;
        }
        Tema.inicializar();
        instalarManejadorExcepciones();
        SwingUtilities.invokeLater(() -> new VentanaLogin().setVisible(true));
    }

    private static boolean debeMigrar() {
        String propiedad = System.getProperty("migrar");
        if (propiedad != null) {
            return !"false".equalsIgnoreCase(propiedad);
        }
        return !"true".equalsIgnoreCase(System.getenv().getOrDefault("SKIP_MIGRATIONS", "false"));
    }

    /** @return true si la aplicación puede continuar; false si hay que detenerse. */
    private static boolean migrarBase() {
        try {
            int aplicadas = Migrador.migrar();
            if (aplicadas > 0) {
                System.out.println("Migraciones aplicadas: " + aplicadas);
            }
            return true;
        } catch (RuntimeException error) {
            String mensaje = error.getMessage() == null ? error.toString() : error.getMessage();
            System.err.println("No se pudo preparar la base de datos: " + mensaje);
            if (!GraphicsEnvironment.isHeadless()) {
                Tema.inicializar();
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null,
                        "No se pudo preparar la base de datos.\n\n" + mensaje
                                + "\n\nRevisa DB_URL, DB_USER y DB_PASSWORD, o levanta la base con:\n"
                                + "  docker compose up -d db",
                        "Quimica Andina", JOptionPane.ERROR_MESSAGE));
            }
            return false;
        }
    }

    /**
     * Evita que una excepción no controlada termine en una traza cruda en la
     * consola: se registra con SLF4J y se muestra un diálogo amable.
     */
    private static void instalarManejadorExcepciones() {
        Thread.setDefaultUncaughtExceptionHandler((hilo, error) -> {
            LOG.error("Excepción no controlada en el hilo '{}'.", hilo.getName(), error);
            if (GraphicsEnvironment.isHeadless()) {
                return;
            }
            SwingUtilities.invokeLater(() -> Dialogos.mensaje(null,
                    Textos.t("error.inesperado.titulo"),
                    Textos.t("error.inesperado.mensaje"),
                    JOptionPane.ERROR_MESSAGE));
        });
    }
}
