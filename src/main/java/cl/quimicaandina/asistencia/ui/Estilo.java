package cl.quimicaandina.asistencia.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import javax.accessibility.AccessibleContext;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPasswordField;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.table.DefaultTableCellRenderer;

/**
 * Sistema de diseño de Química Andina.
 *
 * <p>Concentra la paleta activa, la jerarquía tipográfica y los helpers de
 * componentes. Ninguna ventana debería crear colores, fuentes o bordes a mano:
 * todo sale de aquí para que el tema claro y el oscuro sean consistentes.</p>
 */
public final class Estilo {

    public static final int TAM_TITULO = 20;
    public static final int TAM_SUBTITULO = 15;
    public static final int TAM_CUERPO = 13;
    public static final int TAM_CAPTION = 11;
    public static final int TAM_BOTON_GRANDE = 17;

    private static final String FAMILIA = detectarFamilia();
    private static Paleta paleta = Paleta.clara();
    private static boolean modoOscuro;

    private Estilo() {
    }

    public static void usarPaleta(Paleta nueva, boolean oscuro) {
        paleta = Objects.requireNonNull(nueva, "La paleta no puede ser nula");
        modoOscuro = oscuro;
    }

    public static boolean esModoOscuro() {
        return modoOscuro;
    }

    public static Paleta paleta() {
        return paleta;
    }

    public static Color primario() {
        return paleta.primario();
    }

    public static Color fondo() {
        return paleta.fondo();
    }

    public static Color superficie() {
        return paleta.superficie();
    }

    public static Color texto() {
        return paleta.texto();
    }

    public static Color textoSecundario() {
        return paleta.textoSecundario();
    }

    public static Color borde() {
        return paleta.borde();
    }

    public static Font fuente(int estilo, int tamano) {
        return new Font(FAMILIA, estilo, tamano);
    }

    public static Font titulo() {
        return fuente(Font.BOLD, TAM_TITULO);
    }

    public static Font subtitulo() {
        return fuente(Font.BOLD, TAM_SUBTITULO);
    }

    public static Font cuerpo() {
        return fuente(Font.PLAIN, TAM_CUERPO);
    }

    public static Font cuerpoFuerte() {
        return fuente(Font.BOLD, TAM_CUERPO);
    }

    public static Font caption() {
        return fuente(Font.PLAIN, TAM_CAPTION);
    }

    public static Font captionFuerte() {
        return fuente(Font.BOLD, TAM_CAPTION);
    }

    public static Font numeroGrande() {
        return fuente(Font.BOLD, 30);
    }

    public static JLabel titulo(String texto) {
        return etiqueta(texto, titulo(), paleta.texto());
    }

    public static JLabel subtitulo(String texto) {
        return etiqueta(texto, subtitulo(), paleta.texto());
    }

    public static JLabel cuerpo(String texto) {
        return etiqueta(texto, cuerpo(), paleta.texto());
    }

    public static JLabel caption(String texto) {
        return etiqueta(texto, caption(), paleta.textoSecundario());
    }

    private static JLabel etiqueta(String texto, Font fuente, Color color) {
        JLabel etiqueta = new JLabel(texto);
        etiqueta.setFont(fuente);
        etiqueta.setForeground(color);
        return etiqueta;
    }

    /** Etiqueta de formulario asociada al campo que describe. */
    public static JLabel etiquetaCampo(String texto, JComponent campo) {
        JLabel etiqueta = new JLabel(texto);
        etiqueta.setFont(captionFuerte());
        etiqueta.setForeground(paleta.textoSecundario());
        etiqueta.setLabelFor(campo);
        return etiqueta;
    }

    public static JTextField campoTexto(String placeholder) {
        return campoTexto(placeholder, null);
    }

    public static JTextField campoTexto(String placeholder, Icon icono) {
        JTextField campo = new JTextField(18);
        campo.setFont(cuerpo());
        campo.putClientProperty("JTextField.placeholderText", placeholder);
        campo.putClientProperty("JTextField.showClearButton", Boolean.TRUE);
        if (icono != null) {
            campo.putClientProperty("JTextField.leadingIcon", icono);
        }
        campo.setMinimumSize(new Dimension(150, 36));
        campo.setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
        return campo;
    }

    public static JPasswordField campoClave(String placeholder) {
        JPasswordField campo = new JPasswordField(18);
        campo.setFont(cuerpo());
        campo.putClientProperty("JTextField.placeholderText", placeholder);
        campo.putClientProperty("JTextField.leadingIcon", Icono.candado(16, paleta.textoSecundario()));
        campo.setMinimumSize(new Dimension(150, 36));
        return campo;
    }

    public static <T> JComboBox<T> combo() {
        JComboBox<T> combo = new JComboBox<>();
        combo.setFont(cuerpo());
        combo.setForeground(paleta.texto());
        combo.setBackground(paleta.superficie());
        combo.setMinimumSize(new Dimension(120, 36));
        return combo;
    }

    public static JButton botonPrimario(String texto) {
        return boton(texto, BotonColor.Variante.PRIMARIO);
    }

    public static JButton botonSecundario(String texto) {
        return boton(texto, BotonColor.Variante.SECUNDARIO);
    }

    public static JButton botonPeligro(String texto) {
        return boton(texto, BotonColor.Variante.PELIGRO);
    }

    public static JButton botonExito(String texto) {
        return boton(texto, BotonColor.Variante.EXITO);
    }

    public static JButton botonFantasma(String texto) {
        return boton(texto, BotonColor.Variante.FANTASMA);
    }

    public static JButton botonSobrePrimario(String texto) {
        return boton(texto, BotonColor.Variante.SOBRE_PRIMARIO);
    }

    public static JButton botonSobrePrimario(String texto, Icon icono) {
        JButton boton = botonSobrePrimario(texto);
        boton.setIcon(icono);
        boton.setIconTextGap(8);
        return boton;
    }

    public static JButton botonIcono(Icon icono, String tooltip, BotonColor.Variante variante) {
        BotonColor boton = new BotonColor("", variante);
        boton.setIcon(icono);
        boton.setToolTipText(tooltip);
        boton.setBorder(new EmptyBorder(8, 8, 8, 8));
        boton.setPreferredSize(new Dimension(38, 38));
        boton.setMinimumSize(new Dimension(38, 38));
        accesible(boton, tooltip, tooltip);
        return boton;
    }

    private static JButton boton(String texto, BotonColor.Variante variante) {
        BotonColor boton = new BotonColor(texto, variante);
        boton.setMinimumSize(new Dimension(96, 36));
        return boton;
    }

    /** Aplica tipografía, altura de fila, zebra, orden por columna y cabecera. */
    public static void tabla(JTable tabla) {
        tabla.setFont(cuerpo());
        tabla.setForeground(paleta.texto());
        tabla.setBackground(paleta.superficie());
        tabla.setRowHeight(32);
        tabla.setShowGrid(false);
        tabla.setShowHorizontalLines(false);
        tabla.setShowVerticalLines(false);
        tabla.setIntercellSpacing(new Dimension(0, 0));
        tabla.setFillsViewportHeight(true);
        tabla.setSelectionBackground(paleta.seleccion());
        tabla.setSelectionForeground(paleta.seleccionTexto());
        tabla.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        tabla.setAutoCreateRowSorter(true);
        tabla.getTableHeader().setReorderingAllowed(false);
        tabla.getTableHeader().setResizingAllowed(true);
        tabla.getTableHeader().setPreferredSize(new Dimension(0, 36));
        tabla.getTableHeader().setDefaultRenderer(new RendererCabecera());
        RendererTabla renderer = new RendererTabla();
        tabla.setDefaultRenderer(Object.class, renderer);
        tabla.setDefaultRenderer(String.class, renderer);
        tabla.setDefaultRenderer(Number.class, renderer);
        tabla.setDefaultRenderer(Integer.class, renderer);
        tabla.setDefaultRenderer(Long.class, renderer);
        tabla.setDefaultRenderer(Double.class, renderer);
        tabla.setDefaultRenderer(Boolean.class, renderer);
        tabla.getAccessibleContext().setAccessibleName(Textos.t("accesible.tabla.nombre"));
        tabla.getAccessibleContext().setAccessibleDescription(Textos.t("accesible.tabla.descripcion"));
    }

    public static JScrollPane scroll(JTable tabla) {
        JScrollPane scroll = new JScrollPane(tabla);
        // En una ventana real JTable instala la cabecera en addNotify(); al
        // pintar offscreen nunca se llega a ese ciclo, así que la conectamos
        // explícitamente para que las capturas incluyan los encabezados.
        if (tabla.getTableHeader() != null) {
            scroll.setColumnHeaderView(tabla.getTableHeader());
        }
        scroll.setBorder(BorderFactory.createLineBorder(paleta.borde()));
        scroll.setBackground(paleta.superficie());
        scroll.getViewport().setBackground(paleta.superficie());
        scroll.setViewportBorder(new EmptyBorder(0, 0, 0, 0));
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroll.putClientProperty("JScrollPane.smoothScrolling", Boolean.TRUE);
        return scroll;
    }

    public static JLabel badgeEstado(String estado) {
        return new BadgeEstado(estado);
    }

    /** Colores de fondo y texto para un estado conocido; null si no aplica badge. */
    public static Color[] coloresEstado(String estado) {
        if (estado == null || estado.isBlank()) {
            return null;
        }
        String valor = estado.trim().toUpperCase(Locale.ROOT);
        Paleta.ColoresEstado colores = switch (valor) {
            case "PUNTUAL", "ACTIVO", "SÍ", "SI", "COMPLETA", "COMPLETADO" -> paleta.exito();
            case "ATRASADA", "ATRASADO", "TARDE" -> paleta.advertencia();
            case "ANTICIPADA", "ANTICIPADO" -> paleta.naranja();
            case "NORMAL", "A TIEMPO" -> paleta.info();
            case "INACTIVO", "NO" -> paleta.neutro();
            case "ERROR", "RECHAZADA", "FALLIDA" -> paleta.error();
            default -> null;
        };
        return colores == null ? null : new Color[] {colores.fondo(), colores.texto()};
    }

    /** Tarjeta blanca con borde redondeado y sombra suave. */
    public static JPanel tarjeta() {
        return tarjeta(24);
    }

    public static JPanel tarjeta(int relleno) {
        JPanel tarjeta = new JPanel() {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int ancho = getWidth();
                    int alto = getHeight();
                    g.setColor(paleta.sombra());
                    g.fillRoundRect(2, 4, ancho - 4, Math.max(1, alto - 6), 18, 18);
                    g.setColor(paleta.superficie());
                    g.fillRoundRect(0, 0, Math.max(1, ancho - 1), Math.max(1, alto - 6), 18, 18);
                    g.setColor(paleta.borde());
                    g.drawRoundRect(0, 0, Math.max(1, ancho - 1), Math.max(1, alto - 6), 18, 18);
                } finally {
                    g.dispose();
                }
            }
        };
        tarjeta.setOpaque(false);
        tarjeta.setBorder(new EmptyBorder(relleno, relleno, relleno + 6, relleno));
        return tarjeta;
    }

    /** Fondo con degradado y círculos tenues para las ventanas principales. */
    public static JPanel panelFondo() {
        return new FondoPanel();
    }

    public static void pintarFondo(Graphics2D g, int ancho, int alto) {
        if (ancho <= 0 || alto <= 0) {
            return;
        }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, paleta.fondo(), ancho, alto, paleta.primarioSuave()));
        g.fillRect(0, 0, ancho, alto);
        Color circulo = new Color(paleta.primario().getRed(), paleta.primario().getGreen(),
                paleta.primario().getBlue(), modoOscuro ? 26 : 18);
        g.setColor(circulo);
        g.fillOval(-160, -140, 460, 460);
        g.fillOval(ancho - 280, alto - 250, 480, 480);
    }

    public static JPanel barraSuperior() {
        JPanel barra = new JPanel(new java.awt.BorderLayout(18, 0)) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setPaint(new GradientPaint(0, 0, paleta.primario(), getWidth(), getHeight(),
                            paleta.primarioPresionado()));
                    g.fillRect(0, 0, getWidth(), getHeight());
                } finally {
                    g.dispose();
                }
            }
        };
        barra.setOpaque(false);
        barra.setBorder(new EmptyBorder(14, 22, 14, 22));
        return barra;
    }

    public static void centrar(Window ventana) {
        ventana.setLocationRelativeTo(null);
    }

    public static void minimo(Window ventana, int ancho, int alto) {
        ventana.setMinimumSize(new Dimension(ancho, alto));
    }

    public static void escape(JDialog dialogo, Runnable accion) {
        dialogo.getRootPane().registerKeyboardAction(
                evento -> accion.run(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    public static void ctrlEnter(JDialog dialogo, Runnable accion) {
        dialogo.getRootPane().registerKeyboardAction(
                evento -> accion.run(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    /** Marca o limpia el borde de error de un campo (FlatLaf {@code outline}). */
    public static void marcarError(JComponent campo, boolean error) {
        campo.putClientProperty("JComponent.outline", error ? "error" : null);
        campo.repaint();
    }

    public static void accesible(Component componente, String nombre, String descripcion) {
        AccessibleContext contexto = componente.getAccessibleContext();
        if (contexto == null) {
            return;
        }
        if (nombre != null) {
            contexto.setAccessibleName(nombre);
        }
        if (descripcion != null) {
            contexto.setAccessibleDescription(descripcion);
        }
    }

    public static String capitalizar(String texto) {
        if (texto == null || texto.isEmpty()) {
            return "";
        }
        return texto.substring(0, 1).toUpperCase(Locale.forLanguageTag("es-CL")) + texto.substring(1);
    }

    public static Color contraste(Color fondo) {
        double luminancia = 0.2126 * fondo.getRed() + 0.7152 * fondo.getGreen() + 0.0722 * fondo.getBlue();
        return luminancia > 150 ? new Color(0x111827) : Color.WHITE;
    }

    public static Color mezclar(Color a, Color b, float factor) {
        float f = Math.max(0f, Math.min(1f, factor));
        return new Color(
                Math.round(a.getRed() + (b.getRed() - a.getRed()) * f),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * f),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * f));
    }

    private static String detectarFamilia() {
        Set<String> disponibles;
        try {
            disponibles = new HashSet<>(Arrays.asList(
                    java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                            .getAvailableFontFamilyNames(Locale.ROOT)));
        } catch (RuntimeException e) {
            return Font.SANS_SERIF;
        }
        for (String preferida : new String[] {"Segoe UI", "Inter", "Roboto", "Noto Sans", "Cantarell"}) {
            if (disponibles.contains(preferida)) {
                return preferida;
            }
        }
        return Font.SANS_SERIF;
    }

    private static final class FondoPanel extends JPanel {

        private FondoPanel() {
            setOpaque(true);
            setBackground(paleta.fondo());
            setLayout(new java.awt.BorderLayout());
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                pintarFondo(g, getWidth(), getHeight());
            } finally {
                g.dispose();
            }
        }
    }

    private static final class RendererCabecera extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable tabla, Object valor,
                boolean seleccionado, boolean enfocado, int fila, int columna) {
            JLabel etiqueta = (JLabel) super.getTableCellRendererComponent(
                    tabla, valor, seleccionado, enfocado, fila, columna);
            etiqueta.setOpaque(true);
            etiqueta.setBackground(paleta.superficieAlterna());
            etiqueta.setForeground(paleta.textoSecundario());
            etiqueta.setFont(captionFuerte());
            etiqueta.setHorizontalAlignment(SwingConstants.LEFT);
            etiqueta.setBorder(new CompoundBorder(
                    new MatteBorder(0, 0, 1, 0, paleta.borde()),
                    new EmptyBorder(0, 10, 0, 10)));
            return etiqueta;
        }
    }

    private static final class RendererTabla extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable tabla, Object valor,
                boolean seleccionado, boolean enfocado, int fila, int columna) {
            String texto = valor == null ? "" : valor.toString();
            Color fondoFila = seleccionado ? paleta.seleccion()
                    : (fila % 2 == 0 ? paleta.superficie() : paleta.superficieAlterna());
            Color colorTexto = seleccionado ? paleta.seleccionTexto() : paleta.texto();
            Color[] badge = seleccionado ? null : coloresEstado(texto);
            int alineacion = valor instanceof Number ? SwingConstants.RIGHT : SwingConstants.LEFT;
            CeldaTabla celda = new CeldaTabla();
            celda.configurar(texto, fondoFila, colorTexto, badge, alineacion);
            celda.setFont(cuerpo());
            return celda;
        }
    }

    private static final class CeldaTabla extends JLabel {

        private Color fondo = Color.WHITE;
        private Color fondoBadge;
        private Color textoBadge;
        private boolean badge;

        private CeldaTabla() {
            setOpaque(false);
            setFont(cuerpo());
        }

        private void configurar(String texto, Color fondo, Color colorTexto,
                Color[] coloresBadge, int alineacion) {
            setText(texto);
            setForeground(colorTexto);
            this.fondo = fondo;
            this.badge = coloresBadge != null;
            if (badge) {
                this.fondoBadge = coloresBadge[0];
                this.textoBadge = coloresBadge[1];
                setBorder(new EmptyBorder(0, 4, 0, 4));
                setHorizontalAlignment(SwingConstants.CENTER);
            } else {
                this.fondoBadge = null;
                this.textoBadge = null;
                setBorder(new EmptyBorder(0, 10, 0, 10));
                setHorizontalAlignment(alineacion);
            }
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setColor(fondo);
                g.fillRect(0, 0, getWidth(), getHeight());
                if (badge) {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setFont(getFont());
                    java.awt.FontMetrics medidas = g.getFontMetrics();
                    int ancho = Math.min(getWidth() - 6, medidas.stringWidth(getText()) + 18);
                    int alto = Math.min(22, Math.max(18, getHeight() - 8));
                    int x = (getWidth() - ancho) / 2;
                    int y = (getHeight() - alto) / 2;
                    g.setColor(fondoBadge);
                    g.fillRoundRect(x, y, ancho, alto, alto, alto);
                    g.setColor(textoBadge);
                    int textoX = x + (ancho - medidas.stringWidth(getText())) / 2;
                    int textoY = y + (alto - medidas.getHeight()) / 2 + medidas.getAscent();
                    g.drawString(getText(), textoX, textoY);
                    return;
                }
            } finally {
                g.dispose();
            }
            super.paintComponent(graphics);
        }
    }
}
