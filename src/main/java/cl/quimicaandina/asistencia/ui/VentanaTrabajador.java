package cl.quimicaandina.asistencia.ui;

import cl.quimicaandina.asistencia.modelo.Empleado;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.JFrame;
import javax.swing.JPanel;

/** RF-2: portal del trabajador con reloj en vivo y marcación de entrada/salida. */
public class VentanaTrabajador extends JFrame {

    private static final long serialVersionUID = 1L;

    private final Empleado empleado;
    private final VistaTrabajador vista;

    public VentanaTrabajador(Empleado empleado) {
        super(Textos.t("trabajador.titulo.ventana"));
        this.empleado = empleado;
        vista = new VistaTrabajador(empleado, this::cerrarSesion, this::alternarTema, false);
        setContentPane(vista);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(900, 620));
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
        return VistaTrabajador.crearDemo();
    }

    private void alternarTema() {
        Tema.alternar(this, () -> new VentanaTrabajador(empleado));
    }

    private void cerrarSesion() {
        dispose();
        new VentanaLogin().setVisible(true);
    }
}
