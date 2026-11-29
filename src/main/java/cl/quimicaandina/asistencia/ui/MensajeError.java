package cl.quimicaandina.asistencia.ui;

import java.awt.Dimension;
import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.JLabel;
import javax.swing.border.EmptyBorder;

/**
 * Mensaje de error de formulario con rol accesible {@code ALERT}.
 *
 * <p>Reserva una altura fija para que el formulario no salte al mostrar u
 * ocultar el mensaje, y anuncia el texto a los lectores de pantalla.</p>
 */
public final class MensajeError extends JLabel {

    public MensajeError() {
        setFont(Estilo.caption());
        setForeground(Estilo.paleta().error().texto());
        setBorder(new EmptyBorder(1, 2, 1, 2));
        setPreferredSize(new Dimension(0, 18));
        setText(" ");
        Estilo.accesible(this, Textos.t("accesible.mensajeError"),
                Textos.t("accesible.mensajeError.descripcion"));
    }

    public void mostrar(String mensaje) {
        setText(mensaje == null || mensaje.isBlank() ? " " : mensaje);
        setForeground(Estilo.paleta().error().texto());
        repaint();
    }

    public void limpiar() {
        setText(" ");
        repaint();
    }

    public boolean tieneMensaje() {
        return getText() != null && !getText().isBlank();
    }

    @Override
    public AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJLabel() {
                @Override
                public AccessibleRole getAccessibleRole() {
                    return AccessibleRole.ALERT;
                }
            };
        }
        return accessibleContext;
    }
}
