package cl.quimicaandina.asistencia.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.JButton;
import javax.swing.border.EmptyBorder;

/**
 * Botón plano con esquinas redondeadas, estados hover/pressed y foco visible.
 *
 * <p>Se pinta con la paleta activa en cada repintado, por lo que el cambio de
 * tema se refleja sin reconstruir cada color. Las variantes cubren acciones
 * primarias, secundarias, destructivas y botones translúcidos sobre la barra
 * superior.</p>
 */
public class BotonColor extends JButton {

    /** Jerarquía visual del botón. */
    public enum Variante {
        PRIMARIO,
        SECUNDARIO,
        PELIGRO,
        EXITO,
        FANTASMA,
        SOBRE_PRIMARIO
    }

    private final Variante variante;
    private int radio = 10;
    private boolean sobre;

    public BotonColor(String texto, Variante variante) {
        super(texto);
        this.variante = variante;
        setFont(Estilo.cuerpoFuerte());
        setContentAreaFilled(false);
        setOpaque(false);
        setFocusPainted(false);
        setRolloverEnabled(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setBorder(new EmptyBorder(9, 18, 9, 18));
        setMinimumSize(new Dimension(96, 36));
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent evento) {
                if (!sobre) {
                    sobre = true;
                    repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent evento) {
                if (sobre) {
                    sobre = false;
                    repaint();
                }
            }
        });
    }

    public void setRadio(int radio) {
        this.radio = Math.max(2, radio);
        repaint();
    }

    public int getRadio() {
        return radio;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Paleta p = Estilo.paleta();
            boolean presionado = getModel().isPressed() && isEnabled();
            boolean encima = (getModel().isRollover() || sobre) && isEnabled();
            Color fondo;
            Color texto;
            Color borde = null;
            switch (variante) {
                case PRIMARIO -> {
                    fondo = presionado ? p.primarioPresionado()
                            : encima ? p.primarioHover() : p.primario();
                    texto = p.textoSobrePrimario();
                }
                case SECUNDARIO -> {
                    fondo = encima ? p.primarioSuave() : p.superficie();
                    texto = p.primario();
                    borde = p.borde();
                }
                case PELIGRO -> {
                    Color solido = p.error().solido();
                    fondo = presionado ? Estilo.mezclar(solido, Color.BLACK, 0.18f)
                            : encima ? Estilo.mezclar(solido, Color.WHITE, 0.12f) : solido;
                    texto = Estilo.contraste(fondo);
                }
                case EXITO -> {
                    Color solido = p.exito().solido();
                    fondo = presionado ? Estilo.mezclar(solido, Color.BLACK, 0.18f)
                            : encima ? Estilo.mezclar(solido, Color.WHITE, 0.12f) : solido;
                    texto = Estilo.contraste(fondo);
                }
                case FANTASMA -> {
                    fondo = presionado ? p.seleccion() : encima ? p.primarioSuave() : new Color(0, 0, 0, 0);
                    texto = p.primario();
                }
                case SOBRE_PRIMARIO -> {
                    fondo = presionado ? new Color(255, 255, 255, 90)
                            : encima ? new Color(255, 255, 255, 48) : new Color(255, 255, 255, 0);
                    texto = Color.WHITE;
                }
                default -> throw new IllegalStateException("Variante desconocida: " + variante);
            }
            if (!isEnabled()) {
                fondo = variante == Variante.SOBRE_PRIMARIO
                        ? new Color(255, 255, 255, 24)
                        : Estilo.mezclar(fondo, p.superficie(), 0.55f);
                texto = p.textoSecundario();
            }
            if (fondo.getAlpha() > 0) {
                g.setColor(fondo);
                g.fillRoundRect(0, 0, Math.max(1, getWidth() - 1), Math.max(1, getHeight() - 1), radio, radio);
            }
            if (borde != null) {
                g.setColor(borde);
                g.drawRoundRect(0, 0, Math.max(1, getWidth() - 1), Math.max(1, getHeight() - 1), radio, radio);
            }
            if (isFocusOwner() && isEnabled()) {
                g.setColor(variante == Variante.SOBRE_PRIMARIO ? Color.WHITE : p.primario());
                g.setStroke(new BasicStroke(2f));
                g.drawRoundRect(2, 2, Math.max(1, getWidth() - 5), Math.max(1, getHeight() - 5),
                        Math.max(2, radio - 2), Math.max(2, radio - 2));
            }
            setForeground(texto);
        } finally {
            g.dispose();
        }
        super.paintComponent(graphics);
    }

}
