package cl.quimicaandina.asistencia.ui;

import cl.quimicaandina.asistencia.servicio.ExcepcionNegocio;
import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.sql.SQLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Traduce excepciones técnicas a mensajes aptos para la persona usuaria.
 *
 * <p>La regla es simple: {@link ExcepcionNegocio} ya trae un texto legible, se
 * le quita el prefijo de regla (V1, V4...) y se muestra; cualquier otra
 * excepción se registra completa con SLF4J y al usuario solo se le informa un
 * problema de conexión o un error genérico.</p>
 */
public final class ErroresUI {

    private static final Logger LOG = LoggerFactory.getLogger(ErroresUI.class);

    private ErroresUI() {
    }

    public static String mensaje(Throwable error) {
        if (error == null) {
            return Textos.t("comun.error.generico");
        }
        if (error instanceof ExcepcionNegocio excepcion) {
            return limpiarPrefijo(excepcion.getMessage());
        }
        if (esProblemaDeConexion(error)) {
            return Textos.t("comun.error.conexion");
        }
        return Textos.t("comun.error.generico");
    }

    public static String limpiarPrefijo(String mensaje) {
        if (mensaje == null || mensaje.isBlank()) {
            return Textos.t("comun.error.generico");
        }
        return mensaje.replaceFirst("(?i)^(V\\d+|RF-?\\d+):\\s*", "").trim();
    }

    public static void registrar(Throwable error) {
        if (error != null) {
            LOG.error("Error no controlado en la interfaz: {}", error.getMessage(), error);
        }
    }

    public static void mostrar(Component padre, Throwable error, String titulo) {
        registrar(error);
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        Dialogos.mensaje(padre, titulo, mensaje(error), javax.swing.JOptionPane.ERROR_MESSAGE);
    }

    private static boolean esProblemaDeConexion(Throwable error) {
        Throwable actual = error;
        int profundidad = 0;
        while (actual != null && profundidad < 12) {
            if (actual instanceof SQLException) {
                return true;
            }
            String texto = actual.getMessage();
            if (texto != null) {
                String minusculas = texto.toLowerCase(java.util.Locale.ROOT);
                if (minusculas.contains("jdbc")
                        || minusculas.contains("no se pudo conectar")
                        || minusculas.contains("connection refused")
                        || minusculas.contains("access denied")
                        || minusculas.contains("communications link failure")) {
                    return true;
                }
            }
            actual = actual.getCause();
            profundidad++;
        }
        return false;
    }
}
