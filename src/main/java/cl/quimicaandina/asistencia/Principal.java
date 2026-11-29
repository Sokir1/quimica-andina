package cl.quimicaandina.asistencia;

import cl.quimicaandina.asistencia.db.Migrador;
import cl.quimicaandina.asistencia.ui.VentanaLogin;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/** Punto de entrada de la aplicacion: migra la base y abre la ventana de login. */
public class Principal {

    /**
     * Arranque de la aplicacion.
     *
     * <p>Antes de mostrar la interfaz se aplican las migraciones versionadas
     * (Flyway). Es idempotente: si la base ya esta al dia no hace nada. Se puede
     * saltar con {@code -Dmigrar=false} o {@code SKIP_MIGRATIONS=true} cuando la
     * base la administra otra persona.</p>
     */
    public static void main(String[] args) {
        if (debeMigrar() && !migrarBase()) {
            return;
        }
        try {
            UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel");
        } catch (Exception ignorada) {
            // Si Nimbus no esta disponible se usa el LookAndFeel por defecto
        }
        SwingUtilities.invokeLater(() -> new VentanaLogin().setVisible(true));
    }

    private static boolean debeMigrar() {
        String propiedad = System.getProperty("migrar");
        if (propiedad != null) {
            return !"false".equalsIgnoreCase(propiedad);
        }
        return !"true".equalsIgnoreCase(System.getenv().getOrDefault("SKIP_MIGRATIONS", "false"));
    }

    /** @return true si la aplicacion puede continuar; false si hay que detenerse. */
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
            JOptionPane.showMessageDialog(null,
                    "No se pudo preparar la base de datos.\n\n" + mensaje
                            + "\n\nRevisa DB_URL, DB_USER y DB_PASSWORD, o levanta la base con:\n"
                            + "  docker compose up -d db",
                    "Quimica Andina", JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }
}
