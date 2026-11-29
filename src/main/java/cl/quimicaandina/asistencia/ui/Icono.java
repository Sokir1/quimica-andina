package cl.quimicaandina.asistencia.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import javax.swing.Icon;

/**
 * Iconos vectoriales dibujados con {@link Graphics2D}.
 *
 * <p>Se generan en el tamaño y color solicitados, sin imágenes ni
 * dependencias nuevas. El lienzo lógico es de 24×24 y se escala al tamaño
 * pedido, de modo que un mismo dibujo sirve para la barra superior, un botón
 * grande o un campo de texto.</p>
 */
public final class Icono {

    private static final double LIENZO = 24.0;

    private Icono() {
    }

    public static Icon logo(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            Path2D hexagono = new Path2D.Double();
            hexagono.moveTo(12, 1.8);
            hexagono.lineTo(20.8, 6.9);
            hexagono.lineTo(20.8, 17.1);
            hexagono.lineTo(12, 22.2);
            hexagono.lineTo(3.2, 17.1);
            hexagono.lineTo(3.2, 6.9);
            hexagono.closePath();
            g.draw(hexagono);
            linea(g, 10, 6.5, 14, 6.5);
            Path2D frasco = new Path2D.Double();
            frasco.moveTo(10, 6.5);
            frasco.lineTo(10, 10.2);
            frasco.lineTo(7.2, 17.2);
            frasco.quadTo(12, 20.0, 16.8, 17.2);
            frasco.lineTo(14, 10.2);
            frasco.lineTo(14, 6.5);
            g.draw(frasco);
            g.fill(new Ellipse2D.Double(10.5, 14.2, 1.4, 1.4));
            g.fill(new Ellipse2D.Double(13.0, 15.6, 1.2, 1.2));
        });
    }

    public static Icon usuario(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            g.draw(new Ellipse2D.Double(8.2, 3.4, 7.6, 7.6));
            Path2D hombros = new Path2D.Double();
            hombros.moveTo(3.8, 21.2);
            hombros.curveTo(4.6, 15.3, 19.4, 15.3, 20.2, 21.2);
            g.draw(hombros);
        });
    }

    public static Icon candado(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            g.drawRoundRect(4, 10, 16, 11, 3, 3);
            g.drawArc(7, 3, 10, 12, 0, 180);
            g.fill(new Ellipse2D.Double(11, 14, 2, 2));
            linea(g, 12, 16, 12, 18);
        });
    }

    public static Icon sol(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            g.draw(new Ellipse2D.Double(7, 7, 10, 10));
            for (int i = 0; i < 8; i++) {
                double angulo = Math.PI * 2 * i / 8.0;
                double x1 = 12 + Math.cos(angulo) * 7.4;
                double y1 = 12 + Math.sin(angulo) * 7.4;
                double x2 = 12 + Math.cos(angulo) * 10.2;
                double y2 = 12 + Math.sin(angulo) * 10.2;
                g.draw(new java.awt.geom.Line2D.Double(x1, y1, x2, y2));
            }
        });
    }

    public static Icon luna(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            Area luna = new Area(new Ellipse2D.Double(3.5, 2.5, 17.5, 17.5));
            luna.subtract(new Area(new Ellipse2D.Double(9.2, 0.2, 16.5, 16.5)));
            g.fill(luna);
        });
    }

    public static Icon tema(boolean oscuro, int tamano, Color color) {
        return oscuro ? sol(tamano, color) : luna(tamano, color);
    }

    public static Icon reloj(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            g.draw(new Ellipse2D.Double(3.5, 3.5, 17, 17));
            linea(g, 12, 7, 12, 12);
            linea(g, 12, 12, 15.8, 14.2);
        });
    }

    public static Icon entrada(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            linea(g, 12, 3.5, 12, 14.5);
            Path2D punta = new Path2D.Double();
            punta.moveTo(7.5, 10.2);
            punta.lineTo(12, 14.7);
            punta.lineTo(16.5, 10.2);
            g.draw(punta);
            Path2D bandeja = new Path2D.Double();
            bandeja.moveTo(4.5, 17.2);
            bandeja.lineTo(4.5, 20.2);
            bandeja.lineTo(19.5, 20.2);
            bandeja.lineTo(19.5, 17.2);
            g.draw(bandeja);
        });
    }

    public static Icon salida(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            linea(g, 12, 20.5, 12, 9.5);
            Path2D punta = new Path2D.Double();
            punta.moveTo(7.5, 13.8);
            punta.lineTo(12, 9.3);
            punta.lineTo(16.5, 13.8);
            g.draw(punta);
            Path2D bandeja = new Path2D.Double();
            bandeja.moveTo(4.5, 3.8);
            bandeja.lineTo(4.5, 6.8);
            bandeja.lineTo(19.5, 6.8);
            bandeja.lineTo(19.5, 3.8);
            g.draw(bandeja);
        });
    }

    public static Icon descargar(int tamano, Color color) {
        return entrada(tamano, color);
    }

    public static Icon refrescar(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            g.drawArc(4, 4, 16, 16, 40, 280);
            Path2D punta = new Path2D.Double();
            punta.moveTo(16.2, 2.6);
            punta.lineTo(20.2, 5.0);
            punta.lineTo(17.2, 8.6);
            g.draw(punta);
        });
    }

    public static Icon agregar(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            linea(g, 12, 4.5, 12, 19.5);
            linea(g, 4.5, 12, 19.5, 12);
        });
    }

    public static Icon editar(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            Path2D lapiz = new Path2D.Double();
            lapiz.moveTo(4.5, 19.5);
            lapiz.lineTo(6.0, 14.5);
            lapiz.lineTo(15.8, 4.7);
            lapiz.lineTo(19.3, 8.2);
            lapiz.lineTo(9.5, 18.0);
            lapiz.closePath();
            g.draw(lapiz);
            linea(g, 14.3, 6.2, 17.8, 9.7);
        });
    }

    public static Icon eliminar(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            linea(g, 4.5, 6.8, 19.5, 6.8);
            linea(g, 9.2, 3.8, 14.8, 3.8);
            Path2D cuerpo = new Path2D.Double();
            cuerpo.moveTo(6.5, 6.8);
            cuerpo.lineTo(7.6, 20.2);
            cuerpo.lineTo(16.4, 20.2);
            cuerpo.lineTo(17.5, 6.8);
            g.draw(cuerpo);
            linea(g, 10.3, 10.2, 10.6, 17.0);
            linea(g, 13.7, 10.2, 13.4, 17.0);
        });
    }

    public static Icon advertencia(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            Path2D triangulo = new Path2D.Double();
            triangulo.moveTo(12, 2.8);
            triangulo.lineTo(22, 20.8);
            triangulo.lineTo(2, 20.8);
            triangulo.closePath();
            g.draw(triangulo);
            linea(g, 12, 9.2, 12, 14.8);
            g.fill(new Ellipse2D.Double(11.1, 17.0, 1.8, 1.8));
        });
    }

    public static Icon info(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            g.draw(new Ellipse2D.Double(3.5, 3.5, 17, 17));
            linea(g, 12, 10.8, 12, 16.8);
            g.fill(new Ellipse2D.Double(11.1, 7.1, 1.8, 1.8));
        });
    }

    public static Icon exito(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            g.draw(new Ellipse2D.Double(3.5, 3.5, 17, 17));
            Path2D tilde = new Path2D.Double();
            tilde.moveTo(7.4, 12.2);
            tilde.lineTo(10.6, 15.4);
            tilde.lineTo(16.8, 8.4);
            g.draw(tilde);
        });
    }

    public static Icon error(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            g.draw(new Ellipse2D.Double(3.5, 3.5, 17, 17));
            linea(g, 8.4, 8.4, 15.6, 15.6);
            linea(g, 15.6, 8.4, 8.4, 15.6);
        });
    }

    public static Icon buscar(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            g.draw(new Ellipse2D.Double(4, 4, 11.5, 11.5));
            linea(g, 14.2, 14.2, 20.0, 20.0);
        });
    }

    public static Icon filtrar(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            Path2D embudo = new Path2D.Double();
            embudo.moveTo(3.2, 4.5);
            embudo.lineTo(20.8, 4.5);
            embudo.lineTo(14.0, 12.2);
            embudo.lineTo(14.0, 19.2);
            embudo.lineTo(10.0, 21.0);
            embudo.lineTo(10.0, 12.2);
            embudo.closePath();
            g.draw(embudo);
        });
    }

    public static Icon calendario(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            g.draw(new java.awt.geom.RoundRectangle2D.Double(4, 5.5, 16, 15, 2, 2));
            linea(g, 4, 10, 20, 10);
            linea(g, 8.2, 3.2, 8.2, 7.2);
            linea(g, 15.8, 3.2, 15.8, 7.2);
            g.fill(new Ellipse2D.Double(7.2, 13.0, 1.5, 1.5));
            g.fill(new Ellipse2D.Double(11.2, 13.0, 1.5, 1.5));
            g.fill(new Ellipse2D.Double(15.2, 13.0, 1.5, 1.5));
            g.fill(new Ellipse2D.Double(7.2, 16.4, 1.5, 1.5));
            g.fill(new Ellipse2D.Double(11.2, 16.4, 1.5, 1.5));
        });
    }

    public static Icon area(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            g.draw(new java.awt.geom.Rectangle2D.Double(4.5, 5.5, 15, 15));
            linea(g, 4.5, 10.5, 19.5, 10.5);
            linea(g, 9.5, 5.5, 9.5, 20.5);
            linea(g, 14.5, 5.5, 14.5, 20.5);
            linea(g, 9.5, 15.5, 14.5, 15.5);
        });
    }

    public static Icon turno(int tamano, Color color) {
        return reloj(tamano, color);
    }

    public static Icon reporte(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            linea(g, 4, 20.5, 20, 20.5);
            g.fill(new java.awt.geom.Rectangle2D.Double(5.5, 12.5, 3.2, 7.2));
            g.fill(new java.awt.geom.Rectangle2D.Double(10.4, 7.5, 3.2, 12.2));
            g.fill(new java.awt.geom.Rectangle2D.Double(15.3, 10.0, 3.2, 9.7));
        });
    }

    public static Icon tabla(int tamano, Color color) {
        return dibujo(tamano, color, g -> {
            g.draw(new java.awt.geom.RoundRectangle2D.Double(3.5, 4.5, 17, 15, 2, 2));
            linea(g, 3.5, 9.5, 20.5, 9.5);
            linea(g, 3.5, 14.5, 20.5, 14.5);
            linea(g, 9.1, 4.5, 9.1, 19.5);
            linea(g, 14.7, 4.5, 14.7, 19.5);
        });
    }

    private static void linea(Graphics2D g, double x1, double y1, double x2, double y2) {
        g.draw(new java.awt.geom.Line2D.Double(x1, y1, x2, y2));
    }

    private static Icon dibujo(int tamano, Color color, Trazo trazo) {
        return new Dibujo(tamano, color, trazo);
    }

    @FunctionalInterface
    private interface Trazo {
        void pintar(Graphics2D g);
    }

    private static final class Dibujo implements Icon {

        private final int tamano;
        private final Color color;
        private final Trazo trazo;

        private Dibujo(int tamano, Color color, Trazo trazo) {
            this.tamano = Math.max(8, tamano);
            this.color = color;
            this.trazo = trazo;
        }

        @Override
        public int getIconWidth() {
            return tamano;
        }

        @Override
        public int getIconHeight() {
            return tamano;
        }

        @Override
        public void paintIcon(Component componente, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                g.translate(x, y);
                double escala = tamano / LIENZO;
                g.scale(escala, escala);
                g.setColor(color);
                g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                trazo.pintar(g);
            } finally {
                g.dispose();
            }
        }
    }
}
