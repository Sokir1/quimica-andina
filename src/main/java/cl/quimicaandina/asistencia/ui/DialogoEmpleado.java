package cl.quimicaandina.asistencia.ui;

import cl.quimicaandina.asistencia.modelo.Area;
import cl.quimicaandina.asistencia.modelo.Empleado;
import cl.quimicaandina.asistencia.modelo.Turno;
import cl.quimicaandina.asistencia.servicio.ExcepcionNegocio;
import cl.quimicaandina.asistencia.servicio.ServicioUsuarios;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;

/**
 * Formulario modal de alta y edición de trabajadores.
 *
 * <p>Valida cada campo en la UI, muestra el error debajo del campo y deja que
 * el servicio haga la validación definitiva. Los mensajes de
 * {@link ExcepcionNegocio} se muestran limpias y se asocian al campo que
 * corresponde; nunca se enseña la excepción cruda.</p>
 */
final class DialogoEmpleado extends JDialog {

    /** Guarda el empleado; la implementación puede lanzar una regla de negocio. */
    interface AccionGuardar {
        void guardar(Empleado empleado, String clave) throws ExcepcionNegocio;
    }

    private static final long serialVersionUID = 1L;
    private static final Pattern PATRON_CORREO =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final int LARGO_MINIMO_CLAVE = ServicioUsuarios.LARGO_MINIMO_CLAVE;

    private final boolean creacion;
    private final Empleado original;
    private final AccionGuardar accion;
    private final Map<JComponent, JLabel> errores = new LinkedHashMap<>();

    private final JTextField campoRun = Estilo.campoTexto(Textos.t("dialogo.empleado.placeholder.run"));
    private final JTextField campoNombres = Estilo.campoTexto(Textos.t("dialogo.empleado.placeholder.nombres"));
    private final JTextField campoApellidos = Estilo.campoTexto(Textos.t("dialogo.empleado.placeholder.apellidos"));
    private final JTextField campoCorreo = Estilo.campoTexto(
            Textos.t("dialogo.empleado.placeholder.correo"),
            Icono.usuario(16, Estilo.textoSecundario()));
    private final JPasswordField campoClave =
            Estilo.campoClave(Textos.t("dialogo.empleado.placeholder.clave"));
    private final JTextField campoTelefono = Estilo.campoTexto(Textos.t("dialogo.empleado.placeholder.telefono"));
    private final JTextField campoCargo = Estilo.campoTexto(Textos.t("dialogo.empleado.placeholder.cargo"));
    private final JTextField campoFecha =
            Estilo.campoTexto(Textos.t("dialogo.empleado.placeholder.fecha"),
                    Icono.calendario(16, Estilo.textoSecundario()));
    private final JComboBox<Area> comboArea = Estilo.combo();
    private final JComboBox<Turno> comboTurno = Estilo.combo();
    private final JComboBox<String> comboRol = Estilo.combo();
    private final SeccionActivo seccionActivo = new SeccionActivo();
    private final JCheckBox chequeoActivo = seccionActivo.chequeo();
    private final PanelMensaje banner = new PanelMensaje(420);
    private final JButton botonGuardar = Estilo.botonPrimario(Textos.t("comun.guardar"));
    private final JButton botonCancelar = Estilo.botonSecundario(Textos.t("comun.cancelar"));

    private JComponent primerError;
    private boolean guardado;
    private boolean guardando;

    DialogoEmpleado(Window propietario, Empleado original, List<Area> areas, List<Turno> turnos,
            boolean creacion, AccionGuardar accion) {
        super(propietario, ModalityType.APPLICATION_MODAL);
        this.creacion = creacion;
        this.original = original;
        this.accion = accion;
        setTitle(creacion ? Textos.t("dialogo.empleado.titulo.crear")
                : Textos.t("dialogo.empleado.titulo.editar"));
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);

        for (Area area : areas) {
            comboArea.addItem(area);
        }
        for (Turno turno : turnos) {
            comboTurno.addItem(turno);
        }
        comboRol.addItem("EMPLEADO");
        comboRol.addItem("ADMINISTRADOR");
        comboRol.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> lista,
                    Object valor, int indice, boolean seleccionado, boolean enfocado) {
                Object texto = valor;
                if ("EMPLEADO".equals(valor)) {
                    texto = Textos.t("rol.empleado");
                } else if ("ADMINISTRADOR".equals(valor)) {
                    texto = Textos.t("rol.administrador");
                }
                return super.getListCellRendererComponent(lista, texto, indice, seleccionado, enfocado);
            }
        });

        JPanel raiz = Estilo.panelFondo();
        raiz.setBorder(BorderFactory.createEmptyBorder());
        setContentPane(raiz);
        raiz.add(crearCabecera(), BorderLayout.NORTH);
        raiz.add(crearFormularioConScroll(), BorderLayout.CENTER);
        raiz.add(crearPie(), BorderLayout.SOUTH);

        cargarDatos(original);
        configurarAccesibilidad();
        getRootPane().setDefaultButton(botonGuardar);
        Estilo.escape(this, this::cerrarSiNoEstaGuardando);
        Estilo.ctrlEnter(this, this::guardar);
        pack();
        setMinimumSize(new Dimension(640, 620));
        setLocationRelativeTo(propietario);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent evento) {
                campoRun.requestFocusInWindow();
            }

            @Override
            public void windowClosing(WindowEvent evento) {
                cerrarSiNoEstaGuardando();
            }
        });
    }

    private void cerrarSiNoEstaGuardando() {
        if (!guardando) {
            dispose();
        }
    }

    boolean isGuardado() {
        return guardado;
    }

    private JPanel crearCabecera() {
        JPanel cabecera = new JPanel(new BorderLayout(0, 2));
        cabecera.setOpaque(false);
        cabecera.setBorder(new EmptyBorder(22, 26, 12, 26));
        JLabel titulo = new JLabel(creacion
                ? Textos.t("dialogo.empleado.titulo.crear")
                : Textos.t("dialogo.empleado.titulo.editar"));
        titulo.setFont(Estilo.titulo());
        titulo.setForeground(Estilo.texto());
        JLabel subtitulo = new JLabel(creacion
                ? Textos.t("dialogo.empleado.subtitulo.crear")
                : Textos.t("dialogo.empleado.subtitulo.editar"));
        subtitulo.setFont(Estilo.caption());
        subtitulo.setForeground(Estilo.textoSecundario());
        cabecera.add(titulo, BorderLayout.NORTH);
        cabecera.add(subtitulo, BorderLayout.SOUTH);
        return cabecera;
    }

    private JScrollPane crearFormularioConScroll() {
        JPanel formulario = new JPanel(new GridBagLayout());
        formulario.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.WEST;

        int fila = 0;
        fila = agregarCampo(formulario, g, fila, Textos.t("campo.run"), campoRun, null);
        fila = agregarCampo(formulario, g, fila, Textos.t("campo.nombres"), campoNombres, null);
        fila = agregarCampo(formulario, g, fila, Textos.t("campo.apellidos"), campoApellidos, null);
        fila = agregarCampo(formulario, g, fila, Textos.t("campo.correo"), campoCorreo, null);
        fila = agregarCampo(formulario, g, fila, Textos.t("campo.clave"), campoClave,
                creacion ? Textos.t("dialogo.empleado.ayuda.clave") : Textos.t("dialogo.empleado.ayuda.clave.editar"));
        fila = agregarCampo(formulario, g, fila, Textos.t("campo.telefono"), campoTelefono, null);
        fila = agregarCampo(formulario, g, fila, Textos.t("campo.cargo"), campoCargo, null);
        fila = agregarCampo(formulario, g, fila, Textos.t("campo.fecha"), campoFecha,
                Textos.t("dialogo.empleado.ayuda.fecha"));
        fila = agregarCampo(formulario, g, fila, Textos.t("campo.area"), comboArea, null);
        fila = agregarCampo(formulario, g, fila, Textos.t("campo.turno"), comboTurno, null);
        fila = agregarCampo(formulario, g, fila, Textos.t("campo.rol"), comboRol, null);

        g.gridy = fila;
        g.insets = new Insets(2, 0, 6, 0);
        formulario.add(seccionActivo, g);

        JPanel contenedor = new JPanel(new BorderLayout());
        contenedor.setOpaque(false);
        contenedor.setBorder(new EmptyBorder(0, 26, 0, 26));
        JPanel tarjeta = Estilo.tarjeta(22);
        tarjeta.setLayout(new BorderLayout());
        tarjeta.add(formulario, BorderLayout.NORTH);
        contenedor.add(tarjeta, BorderLayout.NORTH);

        JScrollPane scroll = new JScrollPane(contenedor);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.setPreferredSize(new Dimension(620, 430));
        return scroll;
    }

    private int agregarCampo(JPanel formulario, GridBagConstraints g, int fila,
            String etiqueta, JComponent campo, String ayuda) {
        JLabel label = Estilo.etiquetaCampo(etiqueta, campo);
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 2, 0);
        formulario.add(label, g);

        campo.setPreferredSize(new Dimension(430, 38));
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 1, 0);
        formulario.add(campo, g);

        JLabel error = new JLabel(" ");
        error.setFont(Estilo.caption());
        error.setForeground(Estilo.paleta().error().texto());
        error.setPreferredSize(new Dimension(0, 15));
        g.gridy = fila++;
        g.insets = new Insets(0, 0, ayuda == null ? 8 : 2, 0);
        formulario.add(error, g);
        errores.put(campo, error);

        if (ayuda != null) {
            JLabel ayudaLabel = new JLabel(ayuda);
            ayudaLabel.setFont(Estilo.caption());
            ayudaLabel.setForeground(Estilo.textoSecundario());
            g.gridy = fila++;
            g.insets = new Insets(0, 0, 8, 0);
            formulario.add(ayudaLabel, g);
        }
        return fila;
    }

    private JPanel crearPie() {
        JPanel pie = new JPanel(new BorderLayout(0, 10));
        pie.setOpaque(false);
        pie.setBorder(new EmptyBorder(10, 26, 20, 26));
        pie.add(banner, BorderLayout.NORTH);

        JPanel botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        botones.setOpaque(false);
        botonCancelar.setMnemonic(KeyEvent.VK_C);
        botonCancelar.addActionListener(evento -> dispose());
        botonGuardar.setMnemonic(KeyEvent.VK_G);
        botonGuardar.addActionListener(evento -> guardar());
        botones.add(botonCancelar);
        botones.add(botonGuardar);
        pie.add(botones, BorderLayout.SOUTH);
        return pie;
    }

    private void cargarDatos(Empleado original) {
        aplicarModoActivo(seccionActivo, original);
        if (original == null) {
            comboRol.setSelectedItem("EMPLEADO");
            if (comboArea.getItemCount() > 0) {
                comboArea.setSelectedIndex(0);
            }
            if (comboTurno.getItemCount() > 0) {
                comboTurno.setSelectedIndex(0);
            }
            return;
        }
        campoRun.setText(valor(original.getRun()));
        campoNombres.setText(valor(original.getNombres()));
        campoApellidos.setText(valor(original.getApellidos()));
        campoCorreo.setText(valor(original.getCorreo()));
        campoTelefono.setText(valor(original.getTelefono()));
        campoCargo.setText(valor(original.getCargo()));
        campoFecha.setText(original.getFechaContratacion() == null
                ? "" : original.getFechaContratacion().toString());
        seleccionarArea(original.getIdArea());
        seleccionarTurno(original.getIdTurno());
        comboRol.setSelectedItem(original.getRol() == null ? "EMPLEADO" : original.getRol());
        campoClave.setText("");
    }

    /**
     * Aplica el modo de la sección "Activo" desde {@code cargarDatos}: en alta
     * ({@code original == null}) la casilla queda marcada, deshabilitada y con
     * su nota visible y anunciada; en edición respeta el estado guardado.
     */
    static void aplicarModoActivo(SeccionActivo seccion, Empleado original) {
        if (original == null) {
            seccion.chequeo().setSelected(true);
            seccion.configurar(true);
            return;
        }
        seccion.chequeo().setSelected(original.isActivo());
        seccion.configurar(false);
    }

    /** En alta el empleado siempre se guarda activo, aunque el control esté deshabilitado. */
    static boolean activoParaGuardar(boolean creacion, boolean seleccionado) {
        return creacion || seleccionado;
    }

    private void seleccionarArea(int id) {
        for (int i = 0; i < comboArea.getItemCount(); i++) {
            Area area = comboArea.getItemAt(i);
            if (area.getIdArea() == id) {
                comboArea.setSelectedIndex(i);
                return;
            }
        }
    }

    private void seleccionarTurno(int id) {
        for (int i = 0; i < comboTurno.getItemCount(); i++) {
            Turno turno = comboTurno.getItemAt(i);
            if (turno.getIdTurno() == id) {
                comboTurno.setSelectedIndex(i);
                return;
            }
        }
    }

    private void guardar() {
        if (guardando) {
            return;
        }
        limpiarErrores();
        banner.ocultar();
        if (!validar()) {
            banner.mostrar(PanelMensaje.Tipo.ERROR, Textos.t("dialogo.error.titulo"),
                    Textos.t("dialogo.error.revisar"));
            if (primerError != null) {
                primerError.requestFocusInWindow();
            }
            return;
        }
        if (!confirmarDesactivacionSiCorresponde()) {
            return;
        }
        Empleado empleado = construirEmpleado();
        String clave = new String(campoClave.getPassword());
        guardando = true;
        TareasUI.ejecutar(this,
                () -> {
                    accion.guardar(empleado, clave);
                },
                () -> {
                    guardando = false;
                    guardado = true;
                    dispose();
                },
                this::mostrarErrorGuardado,
                botonGuardar, botonCancelar);
    }

    private void mostrarErrorGuardado(Throwable causa) {
        guardando = false;
        String mensaje;
        if (causa instanceof ExcepcionNegocio) {
            mensaje = ErroresUI.limpiarPrefijo(causa.getMessage());
            marcarCampoDelMensaje(causa.getMessage());
        } else {
            mensaje = ErroresUI.mensaje(causa);
        }
        banner.mostrar(PanelMensaje.Tipo.ERROR, Textos.t("dialogo.error.titulo"), mensaje);
    }

    /**
     * Desmarcar "Activo" en una edición es una baja lógica: se pide
     * confirmación explícita y, si se cancela, la casilla vuelve a su estado
     * anterior para no dejar el formulario ambiguo.
     */
    private boolean confirmarDesactivacionSiCorresponde() {
        if (creacion || original == null || !original.isActivo() || chequeoActivo.isSelected()) {
            return true;
        }
        boolean confirmado = Dialogos.confirmar(this,
                Textos.t("dialogo.empleado.confirmarDesactivar.titulo"),
                Textos.t("dialogo.empleado.confirmarDesactivar", original.getNombreCompleto()),
                Textos.t("admin.empleados.desactivar"),
                Textos.t("comun.cancelar"), true);
        if (!confirmado) {
            chequeoActivo.setSelected(true);
        }
        return confirmado;
    }

    private boolean validar() {
        boolean valido = true;
        if (texto(campoRun).isEmpty()) {
            marcarError(campoRun, Textos.t("error.run"));
            valido = false;
        }
        if (texto(campoNombres).isEmpty()) {
            marcarError(campoNombres, Textos.t("error.nombres"));
            valido = false;
        }
        if (texto(campoApellidos).isEmpty()) {
            marcarError(campoApellidos, Textos.t("error.apellidos"));
            valido = false;
        }
        String correo = texto(campoCorreo);
        if (correo.isEmpty() || !PATRON_CORREO.matcher(correo).matches()) {
            marcarError(campoCorreo, Textos.t("error.correo.formato"));
            valido = false;
        }
        String clave = new String(campoClave.getPassword());
        if (creacion && clave.length() < LARGO_MINIMO_CLAVE) {
            marcarError(campoClave, Textos.t("error.clave.crear"));
            valido = false;
        } else if (!creacion && !clave.isBlank() && clave.length() < LARGO_MINIMO_CLAVE) {
            marcarError(campoClave, Textos.t("error.clave.corta"));
            valido = false;
        }
        String fechaTexto = texto(campoFecha);
        if (!fechaTexto.isEmpty()) {
            try {
                LocalDate.parse(fechaTexto);
            } catch (DateTimeParseException e) {
                marcarError(campoFecha, Textos.t("error.fecha"));
                valido = false;
            }
        }
        if (comboArea.getSelectedItem() == null) {
            marcarError(comboArea, Textos.t("error.area"));
            valido = false;
        }
        if (comboTurno.getSelectedItem() == null) {
            marcarError(comboTurno, Textos.t("error.turno"));
            valido = false;
        }
        return valido;
    }

    private Empleado construirEmpleado() {
        Empleado empleado = new Empleado();
        empleado.setIdEmpleado(creacion || original == null ? 0 : original.getIdEmpleado());
        empleado.setRun(texto(campoRun));
        empleado.setNombres(texto(campoNombres));
        empleado.setApellidos(texto(campoApellidos));
        empleado.setCorreo(texto(campoCorreo));
        empleado.setTelefono(texto(campoTelefono));
        empleado.setCargo(texto(campoCargo));
        String fechaTexto = texto(campoFecha);
        empleado.setFechaContratacion(fechaTexto.isEmpty()
                ? LocalDate.now() : LocalDate.parse(fechaTexto));
        Area area = (Area) comboArea.getSelectedItem();
        Turno turno = (Turno) comboTurno.getSelectedItem();
        if (area != null) {
            empleado.setIdArea(area.getIdArea());
        }
        if (turno != null) {
            empleado.setIdTurno(turno.getIdTurno());
        }
        empleado.setRol((String) comboRol.getSelectedItem());
        empleado.setActivo(activoParaGuardar(creacion, chequeoActivo.isSelected()));
        return empleado;
    }

    private void marcarError(JComponent campo, String mensaje) {
        JLabel error = errores.get(campo);
        if (error != null) {
            error.setText(mensaje);
        }
        Estilo.marcarError(campo, true);
        if (campo.getAccessibleContext() != null) {
            campo.getAccessibleContext().setAccessibleDescription(mensaje);
        }
        if (primerError == null) {
            primerError = campo;
        }
        campo.repaint();
    }

    private void limpiarErrores() {
        primerError = null;
        for (Map.Entry<JComponent, JLabel> entrada : errores.entrySet()) {
            entrada.getValue().setText(" ");
            Estilo.marcarError(entrada.getKey(), false);
        }
        configurarAccesibilidad();
    }

    /** Asocia el mensaje del servicio con el campo que lo originó. */
    private void marcarCampoDelMensaje(String mensaje) {
        if (mensaje == null) {
            return;
        }
        String texto = mensaje.toLowerCase(Locale.ROOT);
        JComponent campo = null;
        if (texto.contains("run")) {
            campo = campoRun;
        } else if (texto.contains("nombres")) {
            campo = campoNombres;
        } else if (texto.contains("apellidos")) {
            campo = campoApellidos;
        } else if (texto.contains("correo")) {
            campo = campoCorreo;
        } else if (texto.contains("clave")) {
            campo = campoClave;
        } else if (texto.contains("fecha")) {
            campo = campoFecha;
        } else if (texto.contains("area") || texto.contains("área")) {
            campo = comboArea;
        } else if (texto.contains("turno")) {
            campo = comboTurno;
        }
        if (campo != null) {
            marcarError(campo, Textos.t("dialogo.error.campo"));
        }
    }

    private void configurarAccesibilidad() {
        Estilo.accesible(campoRun, Textos.t("campo.run"), Textos.t("dialogo.accesible.run"));
        Estilo.accesible(campoNombres, Textos.t("campo.nombres"), Textos.t("dialogo.accesible.nombres"));
        Estilo.accesible(campoApellidos, Textos.t("campo.apellidos"), Textos.t("dialogo.accesible.apellidos"));
        Estilo.accesible(campoCorreo, Textos.t("campo.correo"), Textos.t("dialogo.accesible.correo"));
        Estilo.accesible(campoClave, Textos.t("campo.clave"), Textos.t("dialogo.accesible.clave"));
        Estilo.accesible(campoTelefono, Textos.t("campo.telefono"), Textos.t("dialogo.accesible.telefono"));
        Estilo.accesible(campoCargo, Textos.t("campo.cargo"), Textos.t("dialogo.accesible.cargo"));
        Estilo.accesible(campoFecha, Textos.t("campo.fecha"), Textos.t("dialogo.accesible.fecha"));
        Estilo.accesible(comboArea, Textos.t("campo.area"), Textos.t("dialogo.accesible.area"));
        Estilo.accesible(comboTurno, Textos.t("campo.turno"), Textos.t("dialogo.accesible.turno"));
        Estilo.accesible(comboRol, Textos.t("campo.rol"), Textos.t("dialogo.accesible.rol"));
        seccionActivo.actualizarAccesibilidad();
        Estilo.accesible(botonGuardar, Textos.t("comun.guardar"), Textos.t("dialogo.accesible.guardar"));
    }

    private static String texto(JTextField campo) {
        return campo.getText() == null ? "" : campo.getText().trim();
    }

    private static String valor(String texto) {
        return texto == null ? "" : texto;
    }

    /**
     * Sección "Activo" del formulario: la casilla y su nota de contexto.
     *
     * <p>Se agrupa en un panel propio para poder probarla sin abrir el
     * diálogo: la suite corre con {@code -Djava.awt.headless=true} y un
     * {@link JDialog} no se puede instanciar sin pantalla.</p>
     */
    static final class SeccionActivo extends JPanel {

        private static final long serialVersionUID = 1L;

        private final JCheckBox chequeo = new JCheckBox(Textos.t("campo.activo"));
        private final JLabel nota = Estilo.caption(Textos.t("dialogo.empleado.activo.nota"));
        private boolean soloLecturaCreacion;

        SeccionActivo() {
            super(new BorderLayout(0, 2));
            setOpaque(false);
            chequeo.setOpaque(false);
            chequeo.setFont(Estilo.cuerpo());
            chequeo.setForeground(Estilo.texto());
            nota.setLabelFor(chequeo);
            nota.setVisible(false);
            actualizarAccesibilidad();
            add(chequeo, BorderLayout.NORTH);
            add(nota, BorderLayout.SOUTH);
        }

        JCheckBox chequeo() {
            return chequeo;
        }

        JLabel nota() {
            return nota;
        }

        /**
         * En creación la casilla queda bloqueada con la nota visible y
         * anunciada por lectores de pantalla; en edición vuelve a ser editable
         * y la nota se oculta.
         */
        void configurar(boolean creacion) {
            this.soloLecturaCreacion = creacion;
            chequeo.setEnabled(!creacion);
            nota.setVisible(creacion);
            actualizarAccesibilidad();
        }

        void actualizarAccesibilidad() {
            String descripcion = soloLecturaCreacion
                    ? Textos.t("dialogo.accesible.activo") + " " + Textos.t("dialogo.empleado.activo.nota")
                    : Textos.t("dialogo.accesible.activo");
            Estilo.accesible(chequeo, Textos.t("campo.activo"), descripcion);
        }
    }
}
