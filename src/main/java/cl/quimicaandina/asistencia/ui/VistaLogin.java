package cl.quimicaandina.asistencia.ui;

import cl.quimicaandina.asistencia.modelo.Empleado;
import cl.quimicaandina.asistencia.servicio.ServicioUsuarios;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.KeyEvent;
import java.util.concurrent.ExecutionException;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JProgressBar;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/** Vista de inicio de sesión: tarjeta centrada, validación en línea y carga. */
final class VistaLogin extends JPanel {

    /** Notifica la autenticación exitosa para que la ventana navegue. */
    interface AlIngresar {
        void ingresar(Empleado empleado);
    }

    private final ServicioUsuarios servicioUsuarios = new ServicioUsuarios();
    private final AlIngresar alIngresar;
    private final Runnable alAlternarTema;
    private final JTextField campoCorreo = Estilo.campoTexto(
            Textos.t("login.placeholder.correo"), Icono.usuario(16, Estilo.textoSecundario()));
    private final JPasswordField campoClave = Estilo.campoClave(Textos.t("login.placeholder.clave"));
    private final JButton botonEntrar = Estilo.botonPrimario(Textos.t("login.boton.entrar"));
    private final MensajeError mensajeError = new MensajeError();
    private final JProgressBar progreso = new JProgressBar();

    private boolean cargando;

    VistaLogin(AlIngresar alIngresar, Runnable alAlternarTema) {
        this.alIngresar = alIngresar;
        this.alAlternarTema = alAlternarTema;

        setLayout(new BorderLayout());
        setOpaque(true);
        setBackground(Estilo.fondo());
        setPreferredSize(new Dimension(1000, 700));

        add(crearBarraTema(), BorderLayout.NORTH);

        JPanel centro = new JPanel(new GridBagLayout());
        centro.setOpaque(false);
        centro.add(crearTarjeta());
        add(centro, BorderLayout.CENTER);
        add(crearPie(), BorderLayout.SOUTH);

        configurarAccesibilidad();
        configurarEventos();
        SwingUtilities.invokeLater(campoCorreo::requestFocusInWindow);
    }

    JButton getBotonEntrar() {
        return botonEntrar;
    }

    void enfocarInicial() {
        campoCorreo.requestFocusInWindow();
    }

    private JPanel crearBarraTema() {
        JPanel barra = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        barra.setOpaque(false);
        barra.setBorder(new EmptyBorder(16, 24, 0, 24));
        JButton botonTema = Estilo.botonIcono(
                Icono.tema(Tema.esOscuro(), 20, Estilo.textoSecundario()),
                Textos.t("comun.tema.alternar"),
                BotonColor.Variante.FANTASMA);
        botonTema.addActionListener(evento -> alAlternarTema.run());
        Estilo.accesible(botonTema, Textos.t("comun.tema.alternar"),
                Textos.t("comun.tema.alternar.descripcion"));
        barra.add(botonTema);
        return barra;
    }

    private JPanel crearTarjeta() {
        JPanel tarjeta = Estilo.tarjeta(32);
        tarjeta.setLayout(new GridBagLayout());
        tarjeta.setPreferredSize(new Dimension(440, 470));

        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.CENTER;

        int fila = 0;
        JLabel logo = new JLabel(Icono.logo(46, Estilo.primario()));
        logo.setHorizontalAlignment(JLabel.CENTER);
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 10, 0);
        tarjeta.add(logo, g);

        JLabel marca = new JLabel(Textos.t("app.nombre"), JLabel.CENTER);
        marca.setFont(Estilo.fuente(Font.BOLD, 22));
        marca.setForeground(Estilo.primario());
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 2, 0);
        tarjeta.add(marca, g);

        JLabel subtitulo = new JLabel(Textos.t("app.subtitulo"), JLabel.CENTER);
        subtitulo.setFont(Estilo.cuerpo());
        subtitulo.setForeground(Estilo.textoSecundario());
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 24, 0);
        tarjeta.add(subtitulo, g);

        JLabel tituloLogin = new JLabel(Textos.t("login.titulo"), JLabel.LEFT);
        tituloLogin.setFont(Estilo.subtitulo());
        tituloLogin.setForeground(Estilo.texto());
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 4, 0);
        tarjeta.add(tituloLogin, g);

        JLabel instruccion = new JLabel(Textos.t("login.instruccion"), JLabel.LEFT);
        instruccion.setFont(Estilo.caption());
        instruccion.setForeground(Estilo.textoSecundario());
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 18, 0);
        tarjeta.add(instruccion, g);

        g.insets = new Insets(0, 0, 12, 0);
        g.gridy = fila++;
        tarjeta.add(bloqueCampo(Textos.t("login.campo.correo"), campoCorreo, KeyEvent.VK_C), g);

        g.gridy = fila++;
        tarjeta.add(bloqueCampo(Textos.t("login.campo.clave"), campoClave, KeyEvent.VK_S), g);

        g.gridy = fila++;
        g.insets = new Insets(0, 0, 6, 0);
        tarjeta.add(mensajeError, g);

        botonEntrar.setPreferredSize(new Dimension(0, 44));
        botonEntrar.setMnemonic(KeyEvent.VK_I);
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 8, 0);
        tarjeta.add(botonEntrar, g);

        progreso.setIndeterminate(true);
        progreso.setBorderPainted(false);
        progreso.setVisible(false);
        progreso.setPreferredSize(new Dimension(0, 4));
        g.gridy = fila;
        g.insets = new Insets(0, 0, 0, 0);
        tarjeta.add(progreso, g);
        return tarjeta;
    }

    private JPanel bloqueCampo(String etiqueta, JComponent campo, int mnemonic) {
        JPanel bloque = new JPanel(new BorderLayout(0, 5));
        bloque.setOpaque(false);
        JLabel label = Estilo.etiquetaCampo(etiqueta, campo);
        label.setDisplayedMnemonic(mnemonic);
        bloque.add(label, BorderLayout.NORTH);
        campo.setPreferredSize(new Dimension(340, 38));
        bloque.add(campo, BorderLayout.CENTER);
        return bloque;
    }

    private JPanel crearPie() {
        JPanel pie = new JPanel(new BorderLayout());
        pie.setOpaque(false);
        pie.setBorder(new EmptyBorder(0, 24, 18, 24));
        JLabel texto = new JLabel(Textos.t("login.pie"), JLabel.CENTER);
        texto.setFont(Estilo.caption());
        texto.setForeground(Estilo.textoSecundario());
        pie.add(texto, BorderLayout.CENTER);
        return pie;
    }

    private void configurarAccesibilidad() {
        Estilo.accesible(campoCorreo, Textos.t("login.accesible.correo"),
                Textos.t("login.accesible.correo.descripcion"));
        Estilo.accesible(campoClave, Textos.t("login.accesible.clave"),
                Textos.t("login.accesible.clave.descripcion"));
        Estilo.accesible(botonEntrar, Textos.t("login.accesible.entrar"),
                Textos.t("login.accesible.entrar.descripcion"));
    }

    private void configurarEventos() {
        botonEntrar.addActionListener(evento -> ingresar());
        campoClave.addActionListener(evento -> ingresar());
        DocumentListener limpiador = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent evento) {
                limpiarError((JComponent) evento.getDocument().getProperty("componente"));
            }

            @Override
            public void removeUpdate(DocumentEvent evento) {
                limpiarError((JComponent) evento.getDocument().getProperty("componente"));
            }

            @Override
            public void changedUpdate(DocumentEvent evento) {
                limpiarError((JComponent) evento.getDocument().getProperty("componente"));
            }
        };
        campoCorreo.getDocument().putProperty("componente", campoCorreo);
        campoClave.getDocument().putProperty("componente", campoClave);
        campoCorreo.getDocument().addDocumentListener(limpiador);
        campoClave.getDocument().addDocumentListener(limpiador);
    }

    private void ingresar() {
        if (cargando || !validar()) {
            return;
        }
        String correo = campoCorreo.getText().trim();
        String clave = new String(campoClave.getPassword());
        cargando = true;
        actualizarEstadoCarga(true);
        mensajeError.limpiar();
        SwingWorker<Empleado, Void> trabajador = new SwingWorker<>() {
            @Override
            protected Empleado doInBackground() {
                return servicioUsuarios.autenticar(correo, clave);
            }

            @Override
            protected void done() {
                try {
                    Empleado empleado = get();
                    alIngresar.ingresar(empleado);
                } catch (ExecutionException e) {
                    Throwable causa = e.getCause() == null ? e : e.getCause();
                    ErroresUI.registrar(causa);
                    mensajeError.mostrar(ErroresUI.mensaje(causa));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    mensajeError.mostrar(Textos.t("comun.error.generico"));
                } finally {
                    cargando = false;
                    actualizarEstadoCarga(false);
                }
            }
        };
        trabajador.execute();
    }

    private boolean validar() {
        JComponent primerError = null;
        String mensaje = null;
        if (campoCorreo.getText().isBlank()) {
            marcarError(campoCorreo);
            primerError = campoCorreo;
            mensaje = Textos.t("login.error.correo.vacio");
        }
        if (new String(campoClave.getPassword()).isBlank()) {
            marcarError(campoClave);
            if (primerError == null) {
                primerError = campoClave;
                mensaje = Textos.t("login.error.clave.vacia");
            }
        }
        if (primerError != null) {
            mensajeError.mostrar(mensaje);
            primerError.requestFocusInWindow();
            return false;
        }
        mensajeError.limpiar();
        return true;
    }

    private void marcarError(JComponent campo) {
        Estilo.marcarError(campo, true);
    }

    private void limpiarError(JComponent campo) {
        if (campo == null) {
            return;
        }
        Estilo.marcarError(campo, false);
        if (!campoCorreo.getText().isBlank() && !new String(campoClave.getPassword()).isBlank()) {
            mensajeError.limpiar();
        }
    }

    private void actualizarEstadoCarga(boolean activo) {
        botonEntrar.setEnabled(!activo);
        campoCorreo.setEnabled(!activo);
        campoClave.setEnabled(!activo);
        botonEntrar.setText(activo ? Textos.t("login.boton.ingresando") : Textos.t("login.boton.entrar"));
        progreso.setVisible(activo);
        setCursor(activo ? Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR)
                : Cursor.getDefaultCursor());
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            Estilo.pintarFondo(g, getWidth(), getHeight());
        } finally {
            g.dispose();
        }
    }
}
