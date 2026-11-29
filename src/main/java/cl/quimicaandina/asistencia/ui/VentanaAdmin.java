package cl.quimicaandina.asistencia.ui;

import cl.quimicaandina.asistencia.modelo.Empleado;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.JFrame;
import javax.swing.JPanel;

/**
 * RF-4: panel del administrador con pestañas de empleados, áreas, turnos,
 * registros y reportes.
 */
public class VentanaAdmin extends JFrame {

    private static final long serialVersionUID = 1L;

    private final Empleado administrador;
    private final VistaAdmin vista;

    public VentanaAdmin(Empleado administrador) {
        super(Textos.t("admin.titulo.ventana"));
        this.administrador = administrador;
        vista = new VistaAdmin(administrador, this::alternarTema, this::cerrarSesion, false);
        setContentPane(vista);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1040, 680));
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

    /** Panel de demostración para la captura de Empleados (sin base de datos). */
    public static JPanel crearPanelDemo() {
        return VistaAdmin.crearDemo(0);
    }

    /** Panel de demostración para la captura de Registros (sin base de datos). */
    public static JPanel crearPanelDemoRegistros() {
        return VistaAdmin.crearDemo(3);
    }

    private void alternarTema() {
        Tema.alternar(this, () -> new VentanaAdmin(administrador));
    }

    private void cerrarSesion() {
        dispose();
        new VentanaLogin().setVisible(true);
    }
}
