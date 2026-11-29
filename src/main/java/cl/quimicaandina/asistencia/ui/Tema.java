package cl.quimicaandina.asistencia.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
import java.awt.Insets;
import java.awt.Window;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.function.Supplier;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Arranque visual y preferencia de tema.
 *
 * <p>Aplica FlatLaf (claro u oscuro), publica la paleta activa en
 * {@link Estilo} y guarda la preferencia en {@code ~/.quimicaandina/ui.properties}.
 * El tema se puede cambiar en caliente: se vuelve a aplicar el Look and Feel y
 * la ventana actual se reconstruye para que todos los componentes adopten la
 * nueva paleta.</p>
 */
public final class Tema {

    private static final Logger LOG = LoggerFactory.getLogger(Tema.class);

    private static final String DIRECTORIO = ".quimicaandina";
    private static final String ARCHIVO = "ui.properties";
    private static final String CLAVE_TEMA = "tema";
    private static final String VALOR_OSCURO = "oscuro";
    private static final String VALOR_CLARO = "claro";

    private static final Object CANDADO = new Object();

    private static volatile boolean oscuro;
    private static boolean inicializado;

    private Tema() {
    }

    /**
     * Lee la preferencia guardada, configura HiDPI si se pidió por entorno y
     * aplica el Look and Feel. Se llama una sola vez desde {@code Principal}.
     */
    public static void inicializar() {
        synchronized (CANDADO) {
            if (inicializado) {
                return;
            }
            String escala = System.getProperty("qa.uiScale");
            if (escala == null || escala.isBlank()) {
                escala = System.getenv("QA_UI_SCALE");
            }
            if (escala != null && !escala.isBlank()) {
                // Solo se fuerza si la persona lo pide; FlatLaf ya detecta HiDPI.
                System.setProperty("sun.java2d.uiScale", escala.trim());
            }
            oscuro = VALOR_OSCURO.equalsIgnoreCase(leerPreferencia());
            aplicar(oscuro);
            inicializado = true;
        }
    }

    public static boolean esOscuro() {
        return oscuro;
    }

    /** Aplica el tema indicado sin guardarlo (también lo usa la generación de capturas). */
    public static void aplicar(boolean modoOscuro) {
        oscuro = modoOscuro;
        try {
            if (oscuro) {
                FlatDarkLaf.setup();
            } else {
                FlatLightLaf.setup();
            }
        } catch (RuntimeException e) {
            LOG.error("No se pudo aplicar FlatLaf; se usa el Look and Feel por defecto.", e);
        }
        Estilo.usarPaleta(oscuro ? Paleta.oscura() : Paleta.clara(), oscuro);
        aplicarValoresPorDefecto();
    }

    /**
     * Alterna el tema, persiste la preferencia y reconstruye la ventana actual.
     *
     * @param ventana  ventana que se cierra; puede ser {@code null}
     * @param reabrir  fábrica de la ventana equivalente en el tema nuevo
     */
    public static void alternar(Window ventana, Supplier<JFrame> reabrir) {
        boolean nuevoOscuro = !oscuro;
        guardarPreferencia(nuevoOscuro);
        aplicar(nuevoOscuro);
        if (ventana != null) {
            ventana.dispose();
        }
        if (reabrir != null) {
            SwingUtilities.invokeLater(() -> reabrir.get().setVisible(true));
        }
    }

    private static void aplicarValoresPorDefecto() {
        Paleta p = Estilo.paleta();
        UIManager.put("defaultFont", Estilo.cuerpo());
        UIManager.put("Component.arc", 8);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.innerFocusWidth", 1);
        UIManager.put("Component.focusColor", p.primario());
        UIManager.put("Component.borderColor", p.borde());
        UIManager.put("Component.disabledBorderColor", p.borde());
        UIManager.put("Component.focusedBorderColor", p.primario());

        UIManager.put("Button.arc", 8);
        UIManager.put("Button.margin", new Insets(8, 16, 8, 16));
        UIManager.put("Button.default.background", p.primario());
        UIManager.put("Button.default.foreground", p.textoSobrePrimario());
        UIManager.put("Button.default.hoverBackground", p.primarioHover());
        UIManager.put("Button.default.pressedBackground", p.primarioPresionado());
        UIManager.put("Button.default.focusedBackground", p.primarioHover());

        UIManager.put("TextComponent.arc", 8);
        UIManager.put("TextField.background", p.superficie());
        UIManager.put("TextField.foreground", p.texto());
        UIManager.put("TextField.placeholderForeground", p.textoSecundario());
        UIManager.put("PasswordField.background", p.superficie());
        UIManager.put("PasswordField.foreground", p.texto());
        UIManager.put("FormattedTextField.background", p.superficie());
        UIManager.put("TextComponent.selectionBackground", p.seleccion());
        UIManager.put("TextComponent.selectionForeground", p.seleccionTexto());
        UIManager.put("TextComponent.caretForeground", p.texto());

        UIManager.put("ComboBox.background", p.superficie());
        UIManager.put("ComboBox.foreground", p.texto());
        UIManager.put("ComboBox.buttonBackground", p.superficie());
        UIManager.put("ComboBox.selectionBackground", p.seleccion());
        UIManager.put("ComboBox.selectionForeground", p.seleccionTexto());

        UIManager.put("Panel.background", p.fondo());
        UIManager.put("Viewport.background", p.superficie());
        UIManager.put("ScrollPane.background", p.superficie());
        UIManager.put("ScrollBar.width", 12);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));

        UIManager.put("Table.background", p.superficie());
        UIManager.put("Table.foreground", p.texto());
        UIManager.put("Table.selectionBackground", p.seleccion());
        UIManager.put("Table.selectionForeground", p.seleccionTexto());
        UIManager.put("Table.gridColor", p.borde());
        UIManager.put("Table.rowHeight", 32);
        UIManager.put("TableHeader.background", p.superficieAlterna());
        UIManager.put("TableHeader.foreground", p.textoSecundario());
        UIManager.put("TableHeader.separatorColor", p.borde());

        UIManager.put("TabbedPane.background", p.fondo());
        UIManager.put("TabbedPane.foreground", p.texto());
        UIManager.put("TabbedPane.selectedBackground", p.superficie());
        UIManager.put("TabbedPane.hoverColor", p.primarioSuave());
        UIManager.put("TabbedPane.underlineColor", p.primario());
        UIManager.put("TabbedPane.focusColor", p.primario());
        UIManager.put("TabbedPane.tabHeight", 40);
        UIManager.put("TabbedPane.tabInsets", new Insets(8, 14, 8, 14));

        UIManager.put("OptionPane.background", p.superficie());
        UIManager.put("OptionPane.messageForeground", p.texto());
        UIManager.put("OptionPane.messageFont", Estilo.cuerpo());
        UIManager.put("OptionPane.buttonFont", Estilo.cuerpo());

        UIManager.put("ToolTip.background", p.superficie());
        UIManager.put("ToolTip.foreground", p.texto());
        UIManager.put("ToolTip.border", javax.swing.BorderFactory.createLineBorder(p.borde()));

        UIManager.put("ProgressBar.background", p.superficieAlterna());
        UIManager.put("ProgressBar.foreground", p.primario());
        UIManager.put("Separator.foreground", p.borde());
        UIManager.put("Label.foreground", p.texto());
        UIManager.put("CheckBox.background", p.superficie());
        UIManager.put("CheckBox.foreground", p.texto());
        UIManager.put("CheckBox.font", Estilo.cuerpo());
        UIManager.put("CheckBox.icon.style", "filled");
        UIManager.put("CheckBox.arc", 4);
        UIManager.put("CheckBox.background", p.superficie());
        UIManager.put("RadioButton.background", p.superficie());
        UIManager.put("RadioButton.foreground", p.texto());

        UIManager.put("MenuBar.background", p.superficie());
        UIManager.put("Menu.background", p.superficie());
        UIManager.put("MenuItem.background", p.superficie());
        UIManager.put("MenuItem.foreground", p.texto());
        UIManager.put("Menu.foreground", p.texto());

        UIManager.put("FileChooser.readOnly", Boolean.FALSE);
        UIManager.put("FileChooser.border", javax.swing.BorderFactory.createEmptyBorder());
        UIManager.put("FileChooser.background", p.superficie());
        UIManager.put("FileChooser.listFont", Estilo.cuerpo());
    }

    private static Path rutaPreferencias() {
        String hogar = System.getProperty("user.home");
        if (hogar == null || hogar.isBlank()) {
            hogar = ".";
        }
        return Path.of(hogar, DIRECTORIO, ARCHIVO);
    }

    private static String leerPreferencia() {
        Path ruta = rutaPreferencias();
        if (!Files.isRegularFile(ruta)) {
            return VALOR_CLARO;
        }
        Properties propiedades = new Properties();
        try (Reader lector = Files.newBufferedReader(ruta, StandardCharsets.UTF_8)) {
            propiedades.load(lector);
            String valor = propiedades.getProperty(CLAVE_TEMA, VALOR_CLARO);
            return VALOR_OSCURO.equalsIgnoreCase(valor) ? VALOR_OSCURO : VALOR_CLARO;
        } catch (IOException e) {
            LOG.warn("No se pudo leer la preferencia de tema en {}; se usa el tema claro.", ruta, e);
            return VALOR_CLARO;
        }
    }

    private static void guardarPreferencia(boolean modoOscuro) {
        Path ruta = rutaPreferencias();
        Properties propiedades = new Properties();
        propiedades.setProperty(CLAVE_TEMA, modoOscuro ? VALOR_OSCURO : VALOR_CLARO);
        try {
            Path directorio = ruta.getParent();
            if (directorio != null) {
                Files.createDirectories(directorio);
            }
            try (Writer escritor = Files.newBufferedWriter(ruta, StandardCharsets.UTF_8)) {
                propiedades.store(escritor, "Preferencias de la interfaz de Quimica Andina");
            }
        } catch (IOException e) {
            LOG.warn("No se pudo guardar la preferencia de tema en {}.", ruta, e);
        }
    }

}
