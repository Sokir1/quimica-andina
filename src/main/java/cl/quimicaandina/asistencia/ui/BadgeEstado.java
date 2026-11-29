package cl.quimicaandina.asistencia.ui;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.JLabel;
import javax.swing.border.EmptyBorder;

/** Etiqueta redondeada para mostrar estados (PUNTUAL, ATRASADA, ACTIVO...). */
public final class BadgeEstado extends JLabel {

    private Color fondo = Color.LIGHT_GRAY;
    private Color texto = Color.DARK_GRAY;

    public BadgeEstado(String estado) {
        setOpaque(false);
        setFont(Estilo.captionFuerte());
        setBorder(new EmptyBorder(3, 9, 3, 9));
        setHorizontalAlignment(CENTER);
        configurar(estado);
    }

    public void configurar(String estado) {
        Color[] colores = Estilo.coloresEstado(estado);
        if (colores == null) {
            colores = new Color[] {Estilo.paleta().neutro().fondo(), Estilo.paleta().neutro().texto()};
        }
        fondo = colores[0];
        texto = colores[1];
        String valor = estado == null || estado.isBlank() ? Textos.t("comun.sinDato") : estado;
        setText(valor);
        setForeground(texto);
        Estilo.accesible(this, Textos.t("comun.estado.accesible", valor),
                Textos.t("comun.estado.accesible.descripcion", valor));
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(fondo);
            g.fillRoundRect(0, 0, Math.max(1, getWidth()), Math.max(1, getHeight()), getHeight(), getHeight());
        } finally {
            g.dispose();
        }
        super.paintComponent(graphics);
    }
}
