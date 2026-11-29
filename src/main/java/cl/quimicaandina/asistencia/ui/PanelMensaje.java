package cl.quimicaandina.asistencia.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;

/**
 * Banner de retroalimentación con icono, título y detalle.
 *
 * <p>Se usa para confirmar una marcación o explicar un error de negocio sin
 * mostrar trazas ni mensajes técnicos. El color y el icono cambian según el
 * tipo, y el detalle se anuncia por accesibilidad.</p>
 */
public final class PanelMensaje extends JPanel {

    /** Tipo semántico del mensaje. */
    public enum Tipo {
        INFO,
        EXITO,
        ADVERTENCIA,
        ERROR
    }

    private final JLabel icono = new JLabel();
    private final JLabel titulo = new JLabel();
    private final JLabel detalle = new JLabel();
    private final int anchoTexto;
    private Tipo tipo = Tipo.INFO;

    public PanelMensaje() {
        this(520);
    }

    public PanelMensaje(int anchoTexto) {
        super(new BorderLayout(12, 0));
        this.anchoTexto = Math.max(220, anchoTexto);
        setOpaque(false);
        setBorder(new EmptyBorder(12, 14, 12, 14));
        setVisible(false);

        icono.setVerticalAlignment(JLabel.TOP);
        titulo.setFont(Estilo.cuerpoFuerte());
        detalle.setFont(Estilo.cuerpo());

        JPanel textos = new JPanel();
        textos.setOpaque(false);
        textos.setLayout(new BoxLayout(textos, BoxLayout.Y_AXIS));
        titulo.setAlignmentX(LEFT_ALIGNMENT);
        detalle.setAlignmentX(LEFT_ALIGNMENT);
        textos.add(titulo);
        textos.add(javax.swing.Box.createVerticalStrut(2));
        textos.add(detalle);

        add(icono, BorderLayout.WEST);
        add(textos, BorderLayout.CENTER);
    }

    public void mostrar(Tipo tipo, String titulo, String detalle) {
        this.tipo = tipo;
        this.titulo.setText(titulo);
        this.detalle.setText("<html><body style='width:" + anchoTexto + "px'>"
                + escaparHtml(detalle) + "</body></html>");
        Color[] colores = colores(tipo);
        this.titulo.setForeground(colores[1]);
        this.detalle.setForeground(colores[1]);
        this.icono.setIcon(icono(tipo, colores[1]));
        Estilo.accesible(this, titulo, detalle);
        setVisible(true);
        revalidate();
        repaint();
    }

    public void ocultar() {
        setVisible(false);
        revalidate();
        repaint();
    }

    /** Texto del título; visible para las pruebas de componentes headless. */
    String tituloMostrado() {
        return titulo.getText();
    }

    /** Detalle con el HTML escapado; visible para las pruebas de componentes headless. */
    String detalleMostrado() {
        return detalle.getText();
    }

    /** Tipo semántico del último mensaje; visible para las pruebas de componentes. */
    Tipo tipoActual() {
        return tipo;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color[] colores = colores(tipo);
            g.setColor(colores[0]);
            g.fillRoundRect(0, 0, Math.max(1, getWidth()), Math.max(1, getHeight()), 12, 12);
            g.setColor(Estilo.mezclar(colores[1], colores[0], 0.75f));
            g.drawRoundRect(0, 0, Math.max(1, getWidth() - 1), Math.max(1, getHeight() - 1), 12, 12);
        } finally {
            g.dispose();
        }
    }

    private Color[] colores(Tipo valor) {
        Paleta p = Estilo.paleta();
        return switch (valor) {
            case EXITO -> new Color[] {p.exito().fondo(), p.exito().texto()};
            case ADVERTENCIA -> new Color[] {p.advertencia().fondo(), p.advertencia().texto()};
            case ERROR -> new Color[] {p.error().fondo(), p.error().texto()};
            case INFO -> new Color[] {p.info().fondo(), p.info().texto()};
        };
    }

    private Icon icono(Tipo valor, Color color) {
        return switch (valor) {
            case EXITO -> Icono.exito(22, color);
            case ADVERTENCIA -> Icono.advertencia(22, color);
            case ERROR -> Icono.error(22, color);
            case INFO -> Icono.info(22, color);
        };
    }

    private static String escaparHtml(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\n", "<br>");
    }
}
