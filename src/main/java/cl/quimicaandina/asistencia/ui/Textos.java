package cl.quimicaandina.asistencia.ui;

import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Punto único de lectura de las cadenas visibles.
 *
 * <p>Las cadenas viven en {@code src/main/resources/textos.properties} y se
 * cargan con {@link ResourceBundle}. Para agregar otro idioma alcanza con
 * crear {@code textos_xx.properties} con las mismas claves; el idioma se elige
 * con el locale de la JVM ({@code -Duser.language=xx -Duser.country=YY}).</p>
 */
public final class Textos {

    private static final Logger LOG = LoggerFactory.getLogger(Textos.class);
    private static final Locale LOCALE_ES = Locale.forLanguageTag("es-CL");
    private static final ResourceBundle PAQUETE = cargar();

    private Textos() {
    }

    private static ResourceBundle cargar() {
        try {
            return ResourceBundle.getBundle("textos", LOCALE_ES);
        } catch (MissingResourceException e) {
            LOG.error("No se encontro textos.properties en el classpath; la interfaz mostrara claves.", e);
            return null;
        }
    }

    /** Texto asociado a la clave; si falta, devuelve la clave para detectarlo. */
    public static String t(String clave) {
        if (PAQUETE == null) {
            return clave;
        }
        try {
            return PAQUETE.getString(clave);
        } catch (MissingResourceException e) {
            LOG.warn("Falta la clave de texto '{}'.", clave);
            return clave;
        }
    }

    /** Texto con formato posicional, por ejemplo {@code "Total: %d"}. */
    public static String t(String clave, Object... argumentos) {
        String patron = t(clave);
        if (argumentos == null || argumentos.length == 0) {
            return patron;
        }
        try {
            return String.format(LOCALE_ES, patron, argumentos);
        } catch (RuntimeException e) {
            LOG.warn("El patron '{}' no acepta los argumentos indicados.", clave, e);
            return patron;
        }
    }
}
