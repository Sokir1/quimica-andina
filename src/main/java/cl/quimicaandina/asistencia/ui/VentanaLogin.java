package cl.quimicaandina.asistencia.ui;

import cl.quimicaandina.asistencia.modelo.Empleado;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/** RF-1: ventana de inicio de sesión con validación contra la base de datos. */
public class VentanaLogin extends JFrame {

    private static final long serialVersionUID = 1L;

    private final VistaLogin vista;

    public VentanaLogin() {
        super(Textos.t("login.titulo.ventana"));
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        vista = new VistaLogin(this::abrirSesion, this::alternarTema);
        setContentPane(vista);
        getRootPane().setDefaultButton(vista.getBotonEntrar());
        setMinimumSize(new Dimension(900, 640));
        pack();
        Estilo.centrar(this);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent evento) {
                vista.enfocarInicial();
            }
        });
    }

    /** Panel de contenido, extraído para poder pintarlo en las capturas. */
    public JPanel crearPanel() {
        return vista;
    }

    /** Panel de demostración para la captura del README (sin base de datos). */
    public static JPanel crearPanelDemo() {
        return new VistaLogin(empleado -> {
        }, () -> {
        });
    }

    private void abrirSesion(Empleado empleado) {
        dispose();
        SwingUtilities.invokeLater(() -> {
            if ("ADMINISTRADOR".equals(empleado.getRol())) {
                new VentanaAdmin(empleado).setVisible(true);
            } else {
                new VentanaTrabajador(empleado).setVisible(true);
            }
        });
    }

    private void alternarTema() {
        Tema.alternar(this, () -> new VentanaLogin());
    }
}
