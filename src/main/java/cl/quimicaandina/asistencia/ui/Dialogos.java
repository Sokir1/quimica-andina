package cl.quimicaandina.asistencia.ui;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import javax.swing.JDialog;
import javax.swing.JOptionPane;

/**
 * Diálogos modales accesibles y consistentes.
 *
 * <p>Todos cierran con {@code ESC} y confirman con {@code Ctrl+Enter}. Los
 * mensajes se envuelven a un ancho legible y se escapan para que un texto del
 * dominio nunca se interprete como HTML.</p>
 */
public final class Dialogos {

    private static final int ANCHO_TEXTO = 420;

    private Dialogos() {
    }

    public static void mensaje(Component padre, String titulo, String mensaje, int tipo) {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        JOptionPane panel = new JOptionPane(html(mensaje), tipo, JOptionPane.DEFAULT_OPTION);
        JDialog dialogo = panel.createDialog(padre, titulo);
        dialogo.setMinimumSize(new Dimension(360, 0));
        Estilo.escape(dialogo, dialogo::dispose);
        Estilo.ctrlEnter(dialogo, dialogo::dispose);
        dialogo.setVisible(true);
        dialogo.dispose();
    }

    public static boolean confirmar(Component padre, String titulo, String mensaje,
            String textoAceptar, String textoCancelar, boolean peligro) {
        if (GraphicsEnvironment.isHeadless()) {
            return false;
        }
        String aceptar = textoAceptar == null ? Textos.t("comun.aceptar") : textoAceptar;
        String cancelar = textoCancelar == null ? Textos.t("comun.cancelar") : textoCancelar;
        Object[] opciones = {aceptar, cancelar};
        JOptionPane panel = new JOptionPane(html(mensaje),
                peligro ? JOptionPane.WARNING_MESSAGE : JOptionPane.QUESTION_MESSAGE,
                JOptionPane.YES_NO_OPTION, null, opciones, cancelar);
        JDialog dialogo = panel.createDialog(padre, titulo);
        dialogo.setMinimumSize(new Dimension(400, 0));
        Estilo.escape(dialogo, dialogo::dispose);
        Estilo.ctrlEnter(dialogo, () -> {
            panel.setValue(aceptar);
            dialogo.dispose();
        });
        dialogo.setVisible(true);
        Object seleccion = panel.getValue();
        dialogo.dispose();
        return aceptar.equals(seleccion);
    }

    private static String html(String mensaje) {
        String texto = mensaje == null ? "" : mensaje;
        String escapado = texto.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\n", "<br>");
        return "<html><body style='width:" + ANCHO_TEXTO + "px'>" + escapado + "</body></html>";
    }
}
