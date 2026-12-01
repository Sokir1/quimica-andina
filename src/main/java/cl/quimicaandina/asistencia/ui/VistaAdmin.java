package cl.quimicaandina.asistencia.ui;

import cl.quimicaandina.asistencia.modelo.Area;
import cl.quimicaandina.asistencia.modelo.Empleado;
import cl.quimicaandina.asistencia.modelo.ResultadoTabla;
import cl.quimicaandina.asistencia.modelo.Turno;
import cl.quimicaandina.asistencia.servicio.ExcepcionNegocio;
import cl.quimicaandina.asistencia.servicio.ServicioReportes;
import cl.quimicaandina.asistencia.servicio.ServicioUsuarios;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.RowFilter;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableModel;
import javax.swing.table.TableRowSorter;

/**
 * Panel de administración: empleados, áreas, turnos, registros y reportes.
 *
 * <p>La vista no reemplaza al servicio: valida lo justo para dar feedback
 * inmediato y delega el alta, la modificación y el borrado lógico en
 * {@link ServicioUsuarios}. Los reportes de solo lectura usan las vistas SQL
 * existentes, tal como ya hacía la ventana original.</p>
 */
final class VistaAdmin extends JPanel {

    private static final long serialVersionUID = 1L;

    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private enum Reporte {
        ATRASOS("admin.reportes.atrasos"),
        SALIDAS("admin.reportes.salidas"),
        INASISTENCIAS("admin.reportes.inasistencias"),
        RESUMEN("admin.reportes.resumen");

        private final String clave;

        Reporte(String clave) {
            this.clave = clave;
        }

        @Override
        public String toString() {
            return Textos.t(clave);
        }
    }

    private final Empleado administrador;
    private final Runnable alCerrarSesion;
    private final Runnable alAlternarTema;
    private final boolean modoDemo;
    private final ServicioUsuarios servicioUsuarios;
    private final transient ServicioReportes servicioReportes;

    private final JTabbedPane pestanas = new JTabbedPane();
    private final JTable tablaEmpleados = new JTable();
    private final JTable tablaAreas = new JTable();
    private final JTable tablaTurnos = new JTable();
    private final JTable tablaRegistros = new JTable();
    private final JTable tablaReportes = new JTable();

    private final JTextField busqueda = Estilo.campoTexto(
            Textos.t("admin.empleados.buscar"),
            Icono.buscar(16, Estilo.textoSecundario()));
    private final JTextField fechaDesde = Estilo.campoTexto(
            Textos.t("admin.registros.formato"),
            Icono.calendario(16, Estilo.textoSecundario()));
    private final JTextField fechaHasta = Estilo.campoTexto(
            Textos.t("admin.registros.formato"),
            Icono.calendario(16, Estilo.textoSecundario()));
    /** Período de la pestaña Reportes; un extremo vacío queda abierto. */
    private final JTextField reporteDesde = Estilo.campoTexto(
            Textos.t("admin.registros.formato"),
            Icono.calendario(16, Estilo.textoSecundario()));
    private final JTextField reporteHasta = Estilo.campoTexto(
            Textos.t("admin.registros.formato"),
            Icono.calendario(16, Estilo.textoSecundario()));
    private final JComboBox<Reporte> comboReporte = Estilo.combo();

    private final JLabel valorActivos = new JLabel("0");
    private final JLabel valorAreas = new JLabel("0");
    private final JLabel valorTurnos = new JLabel("0");
    private final JLabel contadorEmpleados = new JLabel(" ");
    private final JLabel contadorRegistros = new JLabel(" ");
    private final JLabel contadorReportes = new JLabel(" ");
    private final JLabel estadoBarra = new JLabel(" ");
    private final JButton botonEditar = Estilo.botonSecundario(Textos.t("admin.empleados.editar"));
    private final JButton botonEliminar = Estilo.botonPeligro(Textos.t("admin.empleados.eliminar"));
    private final JButton botonNuevo = Estilo.botonPrimario(Textos.t("admin.empleados.nuevo"));
    private final JButton botonActualizar = Estilo.botonSecundario(Textos.t("comun.actualizar"));
    private final JButton botonExportar = Estilo.botonSecundario(Textos.t("comun.exportar"));
    private final JButton botonFiltrarRegistros =
            Estilo.botonPrimario(Textos.t("admin.registros.filtrar"));
    private final JButton botonExportarRegistros =
            Estilo.botonSecundario(Textos.t("comun.exportar"));
    private final JButton botonActualizarReporte =
            Estilo.botonSecundario(Textos.t("comun.actualizar"));
    private final JButton botonExportarReporte =
            Estilo.botonSecundario(Textos.t("comun.exportar"));

    private List<Empleado> empleados = List.of();
    private List<Area> areas = List.of();
    private List<Turno> turnos = List.of();

    VistaAdmin(Empleado administrador, Runnable alAlternarTema, Runnable alCerrarSesion,
            boolean modoDemo) {
        this(administrador, alAlternarTema, alCerrarSesion, modoDemo,
                new ServicioUsuarios(), new ServicioReportes());
    }

    /** Constructor con dependencias inyectables para las pruebas de componentes. */
    VistaAdmin(Empleado administrador, Runnable alAlternarTema, Runnable alCerrarSesion,
            boolean modoDemo, ServicioUsuarios servicioUsuarios,
            ServicioReportes servicioReportes) {
        this.administrador = Objects.requireNonNull(administrador, "administrador");
        this.alAlternarTema = alAlternarTema;
        this.alCerrarSesion = alCerrarSesion;
        this.modoDemo = modoDemo;
        this.servicioUsuarios = Objects.requireNonNull(servicioUsuarios, "servicioUsuarios");
        this.servicioReportes = Objects.requireNonNull(servicioReportes, "servicioReportes");

        setLayout(new BorderLayout());
        setOpaque(true);
        setBackground(Estilo.fondo());
        setPreferredSize(new Dimension(1180, 740));

        add(crearCabecera(), BorderLayout.NORTH);

        pestanas.setFont(Estilo.cuerpo());
        pestanas.addTab(Textos.t("admin.pestana.empleados"), crearPestanaEmpleados());
        pestanas.addTab(Textos.t("admin.pestana.areas"), crearPestanaAreas());
        pestanas.addTab(Textos.t("admin.pestana.turnos"), crearPestanaTurnos());
        pestanas.addTab(Textos.t("admin.pestana.registros"), crearPestanaRegistros());
        pestanas.addTab(Textos.t("admin.pestana.reportes"), crearPestanaReportes());
        for (int i = 0; i < pestanas.getTabCount(); i++) {
            pestanas.setMnemonicAt(i, KeyEvent.VK_1 + i);
        }
        pestanas.getAccessibleContext().setAccessibleName(Textos.t("admin.accesible.pestanas"));
        pestanas.getAccessibleContext().setAccessibleDescription(
                Textos.t("admin.accesible.pestanas.descripcion"));
        add(pestanas, BorderLayout.CENTER);
        Estilo.accesible(busqueda, Textos.t("admin.accesible.busqueda"),
                Textos.t("admin.accesible.busqueda.descripcion"));
        Estilo.accesible(fechaDesde, Textos.t("admin.accesible.fechaDesde"),
                Textos.t("admin.accesible.fechaDesde.descripcion"));
        Estilo.accesible(fechaHasta, Textos.t("admin.accesible.fechaHasta"),
                Textos.t("admin.accesible.fechaHasta.descripcion"));
        Estilo.accesible(comboReporte, Textos.t("admin.accesible.reporte"),
                Textos.t("admin.accesible.reporte.descripcion"));
        Estilo.accesible(reporteDesde, Textos.t("admin.accesible.reporteDesde"),
                Textos.t("admin.accesible.reporteDesde.descripcion"));
        Estilo.accesible(reporteHasta, Textos.t("admin.accesible.reporteHasta"),
                Textos.t("admin.accesible.reporteHasta.descripcion"));

        JPanel pie = new JPanel(new BorderLayout());
        pie.setBackground(Estilo.superficie());
        pie.setBorder(new MatteBorder(1, 0, 0, 0, Estilo.borde()));
        estadoBarra.setFont(Estilo.caption());
        estadoBarra.setForeground(Estilo.textoSecundario());
        estadoBarra.setBorder(new EmptyBorder(6, 20, 8, 20));
        pie.add(estadoBarra, BorderLayout.CENTER);
        add(pie, BorderLayout.SOUTH);

        if (modoDemo) {
            cargarDemo();
        } else {
            cargarDatos();
        }
    }

    static JPanel crearDemo(int indicePestana) {
        VistaAdmin vista = new VistaAdmin(DatosDemo.administrador(), () -> {
        }, () -> {
        }, true);
        vista.seleccionarPestana(indicePestana);
        return vista;
    }

    void enfocarInicial() {
        busqueda.requestFocusInWindow();
    }

    JTabbedPane getPestanas() {
        return pestanas;
    }

    JTable getTablaEmpleados() {
        return tablaEmpleados;
    }

    JTable getTablaAreas() {
        return tablaAreas;
    }

    JTable getTablaTurnos() {
        return tablaTurnos;
    }

    JTable getTablaRegistros() {
        return tablaRegistros;
    }

    JTable getTablaReportes() {
        return tablaReportes;
    }

    JComboBox<Reporte> getComboReporte() {
        return comboReporte;
    }

    JTextField getReporteDesde() {
        return reporteDesde;
    }

    JTextField getReporteHasta() {
        return reporteHasta;
    }

    JButton getBotonActualizarReporte() {
        return botonActualizarReporte;
    }

    JButton getBotonExportarReporte() {
        return botonExportarReporte;
    }

    JButton getBotonFiltrarRegistros() {
        return botonFiltrarRegistros;
    }

    JButton getBotonExportarRegistros() {
        return botonExportarRegistros;
    }

    JLabel getValorActivos() {
        return valorActivos;
    }

    JLabel getContadorEmpleados() {
        return contadorEmpleados;
    }

    private JPanel crearCabecera() {
        JPanel barra = Estilo.barraSuperior();

        JPanel marca = new JPanel(new BorderLayout(12, 0));
        marca.setOpaque(false);
        JLabel logo = new JLabel(Icono.logo(34, Color.WHITE));
        JPanel textos = new JPanel(new GridLayout(2, 1, 0, 1));
        textos.setOpaque(false);
        JLabel titulo = new JLabel(Textos.t("admin.titulo"));
        titulo.setFont(Estilo.fuente(Font.BOLD, 18));
        titulo.setForeground(Color.WHITE);
        JLabel sesion = new JLabel(Textos.t("admin.sesion", administrador.getCorreo()));
        sesion.setFont(Estilo.caption());
        sesion.setForeground(new Color(0xD7E6F4));
        textos.add(titulo);
        textos.add(sesion);
        marca.add(logo, BorderLayout.WEST);
        marca.add(textos, BorderLayout.CENTER);
        barra.add(marca, BorderLayout.WEST);

        JPanel acciones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        acciones.setOpaque(false);
        JButton botonTema = Estilo.botonIcono(
                Icono.tema(Tema.esOscuro(), 19, Color.WHITE),
                Textos.t("comun.tema.alternar"),
                BotonColor.Variante.SOBRE_PRIMARIO);
        botonTema.addActionListener(evento -> alAlternarTema.run());
        JButton botonSalir = Estilo.botonSobrePrimario(Textos.t("comun.cerrarSesion"),
                Icono.salida(18, Color.WHITE));
        botonSalir.setMnemonic(KeyEvent.VK_C);
        botonSalir.addActionListener(evento -> alCerrarSesion.run());
        Estilo.accesible(botonSalir, Textos.t("comun.cerrarSesion"),
                Textos.t("accesible.cerrarSesion.descripcion"));
        acciones.add(botonTema);
        acciones.add(botonSalir);
        barra.add(acciones, BorderLayout.EAST);
        return barra;
    }

    private JPanel crearPestanaEmpleados() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setOpaque(false);
        panel.setBorder(new EmptyBorder(14, 18, 14, 18));
        panel.add(crearResumen(), BorderLayout.NORTH);

        JPanel centro = new JPanel(new BorderLayout(0, 10));
        centro.setOpaque(false);
        centro.add(crearBarraEmpleados(), BorderLayout.NORTH);

        tablaEmpleados.setModel(modeloEmpleados());
        Estilo.tabla(tablaEmpleados);
        tablaEmpleados.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
        int[] anchos = {50, 110, 160, 210, 190, 120, 140, 110, 70};
        for (int i = 0; i < anchos.length && i < tablaEmpleados.getColumnCount(); i++) {
            tablaEmpleados.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        }
        tablaEmpleados.setPreferredScrollableViewportSize(new Dimension(1000, 340));
        tablaEmpleados.getSelectionModel().addListSelectionListener(evento -> {
            if (!evento.getValueIsAdjusting()) {
                actualizarBotonesEmpleado();
            }
        });
        tablaEmpleados.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent evento) {
                if (evento.getClickCount() == 2) {
                    editarEmpleado();
                }
            }
        });
        centro.add(Estilo.scroll(tablaEmpleados), BorderLayout.CENTER);
        contadorEmpleados.setFont(Estilo.caption());
        contadorEmpleados.setForeground(Estilo.textoSecundario());
        contadorEmpleados.setBorder(new EmptyBorder(4, 2, 0, 2));
        centro.add(contadorEmpleados, BorderLayout.SOUTH);
        panel.add(centro, BorderLayout.CENTER);
        return panel;
    }

    private JPanel crearResumen() {
        JPanel resumen = new JPanel(new GridLayout(1, 3, 14, 0));
        resumen.setOpaque(false);
        resumen.add(crearTarjetaResumen(Icono.usuario(22, Estilo.primario()),
                Textos.t("admin.resumen.empleados"), valorActivos));
        resumen.add(crearTarjetaResumen(Icono.area(22, Estilo.primario()),
                Textos.t("admin.resumen.areas"), valorAreas));
        resumen.add(crearTarjetaResumen(Icono.turno(22, Estilo.primario()),
                Textos.t("admin.resumen.turnos"), valorTurnos));
        return resumen;
    }

    private JPanel crearTarjetaResumen(javax.swing.Icon icono, String etiqueta, JLabel valor) {
        JPanel tarjeta = Estilo.tarjeta(16);
        tarjeta.setLayout(new BorderLayout(12, 0));
        JLabel iconoLabel = new JLabel(icono);
        iconoLabel.setVerticalAlignment(JLabel.CENTER);
        JPanel textos = new JPanel(new GridLayout(2, 1, 0, 0));
        textos.setOpaque(false);
        JLabel titulo = new JLabel(etiqueta);
        titulo.setFont(Estilo.caption());
        titulo.setForeground(Estilo.textoSecundario());
        valor.setFont(Estilo.numeroGrande());
        valor.setForeground(Estilo.texto());
        textos.add(titulo);
        textos.add(valor);
        tarjeta.add(iconoLabel, BorderLayout.WEST);
        tarjeta.add(textos, BorderLayout.CENTER);
        return tarjeta;
    }

    private JPanel crearBarraEmpleados() {
        JPanel barra = new JPanel(new BorderLayout(10, 0));
        barra.setOpaque(false);

        JPanel izquierda = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        izquierda.setOpaque(false);
        busqueda.setPreferredSize(new Dimension(330, 38));
        izquierda.add(busqueda);
        busqueda.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent evento) {
                aplicarFiltroEmpleados();
            }

            @Override
            public void removeUpdate(DocumentEvent evento) {
                aplicarFiltroEmpleados();
            }

            @Override
            public void changedUpdate(DocumentEvent evento) {
                aplicarFiltroEmpleados();
            }
        });
        barra.add(izquierda, BorderLayout.WEST);

        JPanel derecha = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        derecha.setOpaque(false);

        botonNuevo.setIcon(Icono.agregar(16, Estilo.contraste(Estilo.primario())));
        botonNuevo.setMnemonic(KeyEvent.VK_N);
        botonNuevo.addActionListener(evento -> nuevoEmpleado());

        botonEditar.setIcon(Icono.editar(16, Estilo.primario()));
        botonEditar.setMnemonic(KeyEvent.VK_E);
        botonEditar.setEnabled(false);
        botonEditar.addActionListener(evento -> editarEmpleado());

        botonEliminar.setIcon(Icono.eliminar(16, Estilo.contraste(Estilo.paleta().error().solido())));
        botonEliminar.setMnemonic(KeyEvent.VK_L);
        botonEliminar.setEnabled(false);
        botonEliminar.addActionListener(evento -> eliminarEmpleado());

        botonActualizar.setIcon(Icono.refrescar(16, Estilo.primario()));
        botonActualizar.setMnemonic(KeyEvent.VK_A);
        botonActualizar.addActionListener(evento -> cargarEmpleados());

        botonExportar.setIcon(Icono.descargar(16, Estilo.primario()));
        botonExportar.setMnemonic(KeyEvent.VK_X);
        botonExportar.addActionListener(evento -> exportarEmpleados());

        for (JButton boton : new JButton[] {botonNuevo, botonEditar, botonEliminar,
                botonActualizar, botonExportar}) {
            describirBoton(boton);
        }
        derecha.add(botonNuevo);
        derecha.add(botonEditar);
        derecha.add(botonEliminar);
        derecha.add(botonActualizar);
        derecha.add(botonExportar);
        barra.add(derecha, BorderLayout.EAST);
        return barra;
    }

    private DefaultTableModel modeloEmpleados() {
        return new DefaultTableModel(new Object[] {
            Columnas.titulo("ID"),
            Columnas.titulo("RUN"),
            Columnas.titulo("Empleado"),
            Columnas.titulo("Correo"),
            Columnas.titulo("Cargo"),
            Columnas.titulo("Area"),
            Columnas.titulo("Turno"),
            Columnas.titulo("Rol"),
            Columnas.titulo("Activo")}, 0) {
            @Override
            public boolean isCellEditable(int fila, int columna) {
                return false;
            }

            @Override
            public Class<?> getColumnClass(int columna) {
                return columna == 0 ? Integer.class : String.class;
            }
        };
    }

    private void cargarEmpleados() {
        if (modoDemo) {
            refrescarTablaEmpleados();
            return;
        }
        TareasUI.ejecutar(this,
                servicioUsuarios::listarEmpleados,
                lista -> {
                    empleados = lista;
                    refrescarTablaEmpleados();
                },
                error -> mostrarEstado(PanelMensaje.Tipo.ERROR, Textos.t("admin.error.carga")),
                botonNuevo, botonEditar, botonEliminar, botonActualizar, botonExportar);
    }

    private void refrescarTablaEmpleados() {
        DefaultTableModel modelo = (DefaultTableModel) tablaEmpleados.getModel();
        modelo.setRowCount(0);
        for (Empleado empleado : empleados) {
            modelo.addRow(new Object[] {
                empleado.getIdEmpleado(),
                empleado.getRun(),
                empleado.getNombreCompleto(),
                empleado.getCorreo(),
                empleado.getCargo(),
                empleado.getNombreArea(),
                empleado.getNombreTurno(),
                rolLegible(empleado.getRol()),
                empleado.isActivo() ? Textos.t("comun.si") : Textos.t("comun.no")});
        }
        contadorEmpleados.setText(Textos.t("admin.empleados.contador", empleados.size()));
        long activos = empleados.stream().filter(Empleado::isActivo).count();
        valorActivos.setText(String.valueOf(activos));
        actualizarBotonesEmpleado();
    }

    private String rolLegible(String rol) {
        return "ADMINISTRADOR".equalsIgnoreCase(rol)
                ? Textos.t("rol.administrador") : Textos.t("rol.empleado");
    }

    private void aplicarFiltroEmpleados() {
        if (tablaEmpleados.getRowSorter() == null) {
            return;
        }
        String texto = busqueda.getText() == null ? "" : busqueda.getText().trim();
        @SuppressWarnings("unchecked")
        TableRowSorter<TableModel> sorter = (TableRowSorter<TableModel>) tablaEmpleados.getRowSorter();
        if (texto.isEmpty()) {
            sorter.setRowFilter(null);
        } else {
            sorter.setRowFilter(RowFilter.regexFilter("(?i)" + Pattern.quote(texto)));
        }
    }

    private void actualizarBotonesEmpleado() {
        boolean haySeleccion = empleadoSeleccionado() != null;
        botonEditar.setEnabled(haySeleccion);
        botonEliminar.setEnabled(haySeleccion);
    }

    private Empleado empleadoSeleccionado() {
        int vista = tablaEmpleados.getSelectedRow();
        if (vista < 0) {
            return null;
        }
        int modelo = tablaEmpleados.convertRowIndexToModel(vista);
        if (modelo < 0 || modelo >= empleados.size()) {
            return null;
        }
        return empleados.get(modelo);
    }

    private void nuevoEmpleado() {
        if (modoDemo) {
            return;
        }
        if (areas.isEmpty() || turnos.isEmpty()) {
            mostrarEstado(PanelMensaje.Tipo.ERROR, Textos.t("admin.error.catalogos"));
            return;
        }
        DialogoEmpleado dialogo = new DialogoEmpleado(
                SwingUtilities.getWindowAncestor(this), null, areas, turnos, true,
                (empleado, clave) -> servicioUsuarios.crearEmpleado(
                        empleado, clave, administrador.getCorreo()));
        dialogo.setVisible(true);
        if (dialogo.isGuardado()) {
            cargarEmpleados();
            mostrarEstado(PanelMensaje.Tipo.EXITO, Textos.t("admin.empleados.creado"));
        }
    }

    private void editarEmpleado() {
        if (modoDemo) {
            return;
        }
        if (areas.isEmpty() || turnos.isEmpty()) {
            mostrarEstado(PanelMensaje.Tipo.ERROR, Textos.t("admin.error.catalogos"));
            return;
        }
        Empleado seleccionado = empleadoSeleccionado();
        if (seleccionado == null) {
            return;
        }
        DialogoEmpleado dialogo = new DialogoEmpleado(
                SwingUtilities.getWindowAncestor(this), seleccionado, areas, turnos, false,
                (empleado, clave) -> servicioUsuarios.modificarEmpleado(
                        empleado, clave, administrador.getCorreo()));
        dialogo.setVisible(true);
        if (dialogo.isGuardado()) {
            cargarEmpleados();
            mostrarEstado(PanelMensaje.Tipo.EXITO, Textos.t("admin.empleados.guardado"));
        }
    }

    private void eliminarEmpleado() {
        if (modoDemo) {
            return;
        }
        Empleado seleccionado = empleadoSeleccionado();
        if (seleccionado == null) {
            return;
        }
        if (seleccionado.getIdEmpleado() == administrador.getIdEmpleado()) {
            mostrarEstado(PanelMensaje.Tipo.ADVERTENCIA,
                    Textos.t("admin.empleados.noAutoDesactivar"));
            return;
        }
        if (esAdministrador(seleccionado) && seleccionado.isActivo()
                && administradoresActivos() <= 1) {
            mostrarEstado(PanelMensaje.Tipo.ADVERTENCIA,
                    Textos.t("admin.empleados.ultimoAdministrador"));
            return;
        }
        boolean confirmado = Dialogos.confirmar(this,
                Textos.t("admin.empleados.eliminar.titulo"),
                Textos.t("admin.empleados.confirmarEliminar", seleccionado.getNombreCompleto()),
                Textos.t("admin.empleados.desactivar"),
                Textos.t("comun.cancelar"), true);
        if (!confirmado) {
            return;
        }
        TareasUI.ejecutar(this,
                () -> servicioUsuarios.eliminarEmpleado(seleccionado.getIdEmpleado(),
                        administrador.getCorreo()),
                () -> {
                    cargarEmpleados();
                    mostrarEstado(PanelMensaje.Tipo.EXITO, Textos.t("admin.empleados.eliminado"));
                },
                error -> mostrarEstado(PanelMensaje.Tipo.ERROR, ErroresUI.mensaje(error)),
                botonEliminar);
    }

    private boolean esAdministrador(Empleado empleado) {
        return empleado != null && empleado.getRol() != null
                && ServicioUsuarios.ROL_ADMINISTRADOR.equalsIgnoreCase(empleado.getRol().trim());
    }

    private long administradoresActivos() {
        return empleados.stream()
                .filter(Empleado::isActivo)
                .filter(this::esAdministrador)
                .count();
    }

    private void exportarEmpleados() {
        Path ruta = ExportadorCsv.exportarConDialogo(this, tablaEmpleados,
                Textos.t("admin.exportar.nombre.empleados"));
        if (ruta != null) {
            mostrarEstado(PanelMensaje.Tipo.EXITO, Textos.t("admin.exportar.exito", ruta.getFileName()));
        }
    }

    private JPanel crearPestanaAreas() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setOpaque(false);
        panel.setBorder(new EmptyBorder(14, 18, 14, 18));

        JPanel barra = new JPanel(new BorderLayout(10, 0));
        barra.setOpaque(false);
        barra.add(Estilo.caption(Textos.t("admin.areas.info")), BorderLayout.WEST);

        JPanel acciones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        acciones.setOpaque(false);
        JButton actualizar = Estilo.botonSecundario(Textos.t("comun.actualizar"));
        actualizar.setIcon(Icono.refrescar(16, Estilo.primario()));
        actualizar.addActionListener(evento -> cargarAreas());
        JButton exportar = Estilo.botonSecundario(Textos.t("comun.exportar"));
        exportar.setIcon(Icono.descargar(16, Estilo.primario()));
        exportar.addActionListener(evento -> exportarTabla(tablaAreas,
                Textos.t("admin.exportar.nombre.areas")));
        describirBoton(actualizar);
        describirBoton(exportar);
        acciones.add(actualizar);
        acciones.add(exportar);
        barra.add(acciones, BorderLayout.EAST);
        panel.add(barra, BorderLayout.NORTH);

        tablaAreas.setModel(modeloAreas());
        Estilo.tabla(tablaAreas);
        tablaAreas.getColumnModel().getColumn(0).setPreferredWidth(80);
        tablaAreas.getColumnModel().getColumn(1).setPreferredWidth(320);
        tablaAreas.setPreferredScrollableViewportSize(new Dimension(700, 420));
        panel.add(Estilo.scroll(tablaAreas), BorderLayout.CENTER);
        return panel;
    }

    private DefaultTableModel modeloAreas() {
        return new DefaultTableModel(new Object[] {
            Columnas.titulo("ID"), Columnas.titulo("Area")}, 0) {
            @Override
            public boolean isCellEditable(int fila, int columna) {
                return false;
            }

            @Override
            public Class<?> getColumnClass(int columna) {
                return columna == 0 ? Integer.class : String.class;
            }
        };
    }

    private void cargarAreas() {
        if (modoDemo) {
            aplicarAreas();
            return;
        }
        TareasUI.ejecutar(this,
                servicioUsuarios::listarAreas,
                lista -> {
                    areas = lista;
                    aplicarAreas();
                },
                error -> mostrarEstado(PanelMensaje.Tipo.ERROR, Textos.t("admin.error.carga")));
    }

    private void aplicarAreas() {
        DefaultTableModel modelo = (DefaultTableModel) tablaAreas.getModel();
        modelo.setRowCount(0);
        for (Area area : areas) {
            modelo.addRow(new Object[] {area.getIdArea(), area.getNombreArea()});
        }
        valorAreas.setText(String.valueOf(areas.size()));
    }

    private JPanel crearPestanaTurnos() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setOpaque(false);
        panel.setBorder(new EmptyBorder(14, 18, 14, 18));

        JPanel barra = new JPanel(new BorderLayout(10, 0));
        barra.setOpaque(false);
        barra.add(Estilo.caption(Textos.t("admin.turnos.info")), BorderLayout.WEST);

        JPanel acciones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        acciones.setOpaque(false);
        JButton actualizar = Estilo.botonSecundario(Textos.t("comun.actualizar"));
        actualizar.setIcon(Icono.refrescar(16, Estilo.primario()));
        actualizar.addActionListener(evento -> cargarTurnos());
        JButton exportar = Estilo.botonSecundario(Textos.t("comun.exportar"));
        exportar.setIcon(Icono.descargar(16, Estilo.primario()));
        exportar.addActionListener(evento -> exportarTabla(tablaTurnos,
                Textos.t("admin.exportar.nombre.turnos")));
        describirBoton(actualizar);
        describirBoton(exportar);
        acciones.add(actualizar);
        acciones.add(exportar);
        barra.add(acciones, BorderLayout.EAST);
        panel.add(barra, BorderLayout.NORTH);

        tablaTurnos.setModel(modeloTurnos());
        Estilo.tabla(tablaTurnos);
        tablaTurnos.getColumnModel().getColumn(0).setPreferredWidth(80);
        tablaTurnos.getColumnModel().getColumn(1).setPreferredWidth(220);
        tablaTurnos.getColumnModel().getColumn(2).setPreferredWidth(150);
        tablaTurnos.getColumnModel().getColumn(3).setPreferredWidth(150);
        tablaTurnos.setPreferredScrollableViewportSize(new Dimension(700, 420));
        panel.add(Estilo.scroll(tablaTurnos), BorderLayout.CENTER);
        return panel;
    }

    private DefaultTableModel modeloTurnos() {
        return new DefaultTableModel(new Object[] {
            Columnas.titulo("ID"), Columnas.titulo("Turno"),
            Columnas.titulo("Hora_entrada"), Columnas.titulo("Hora_salida")}, 0) {
            @Override
            public boolean isCellEditable(int fila, int columna) {
                return false;
            }

            @Override
            public Class<?> getColumnClass(int columna) {
                return columna == 0 ? Integer.class : String.class;
            }
        };
    }

    private void cargarTurnos() {
        if (modoDemo) {
            aplicarTurnos();
            return;
        }
        TareasUI.ejecutar(this,
                servicioUsuarios::listarTurnos,
                lista -> {
                    turnos = lista;
                    aplicarTurnos();
                },
                error -> mostrarEstado(PanelMensaje.Tipo.ERROR, Textos.t("admin.error.carga")));
    }

    private void aplicarTurnos() {
        DefaultTableModel modelo = (DefaultTableModel) tablaTurnos.getModel();
        modelo.setRowCount(0);
        for (Turno turno : turnos) {
            modelo.addRow(new Object[] {
                turno.getIdTurno(),
                turno.getNombreTurno(),
                formatearHora(turno.getHoraEntrada()),
                formatearHora(turno.getHoraSalida())});
        }
        valorTurnos.setText(String.valueOf(turnos.size()));
    }

    private JPanel crearPestanaRegistros() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setOpaque(false);
        panel.setBorder(new EmptyBorder(14, 18, 14, 18));

        JPanel barra = new JPanel(new BorderLayout(10, 0));
        barra.setOpaque(false);
        JPanel filtros = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filtros.setOpaque(false);
        filtros.add(Estilo.etiquetaCampo(Textos.t("admin.registros.desde"), fechaDesde));
        fechaDesde.setPreferredSize(new Dimension(130, 36));
        filtros.add(fechaDesde);
        filtros.add(Estilo.etiquetaCampo(Textos.t("admin.registros.hasta"), fechaHasta));
        fechaHasta.setPreferredSize(new Dimension(130, 36));
        filtros.add(fechaHasta);
        botonFiltrarRegistros.setIcon(
                Icono.filtrar(16, Estilo.contraste(Estilo.primario())));
        botonFiltrarRegistros.setMnemonic(KeyEvent.VK_F);
        botonFiltrarRegistros.addActionListener(evento -> cargarRegistros());
        describirBoton(botonFiltrarRegistros);
        filtros.add(botonFiltrarRegistros);
        barra.add(filtros, BorderLayout.WEST);

        JPanel acciones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        acciones.setOpaque(false);
        botonExportarRegistros.setIcon(Icono.descargar(16, Estilo.primario()));
        botonExportarRegistros.addActionListener(evento -> exportarTabla(tablaRegistros,
                Textos.t("admin.exportar.nombre.registros")));
        describirBoton(botonExportarRegistros);
        acciones.add(botonExportarRegistros);
        barra.add(acciones, BorderLayout.EAST);
        panel.add(barra, BorderLayout.NORTH);

        tablaRegistros.setModel(modeloRegistros());
        Estilo.tabla(tablaRegistros);
        tablaRegistros.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
        ajustarAnchos(tablaRegistros);
        tablaRegistros.setPreferredScrollableViewportSize(new Dimension(1000, 400));
        panel.add(Estilo.scroll(tablaRegistros), BorderLayout.CENTER);

        contadorRegistros.setFont(Estilo.caption());
        contadorRegistros.setForeground(Estilo.textoSecundario());
        contadorRegistros.setBorder(new EmptyBorder(4, 2, 0, 2));
        panel.add(contadorRegistros, BorderLayout.SOUTH);
        return panel;
    }

    private DefaultTableModel modeloRegistros() {
        return new DefaultTableModel(new Object[] {
            Columnas.titulo("Fecha"), Columnas.titulo("RUN"), Columnas.titulo("Empleado"),
            Columnas.titulo("Entrada"), Columnas.titulo("Salida"),
            Columnas.titulo("Estado_entrada"), Columnas.titulo("Estado_salida")}, 0) {
            @Override
            public boolean isCellEditable(int fila, int columna) {
                return false;
            }
        };
    }

    private void cargarRegistros() {
        LocalDate desde = leerFecha(fechaDesde, Textos.t("admin.registros.desde"));
        LocalDate hasta = leerFecha(fechaHasta, Textos.t("admin.registros.hasta"));
        if (desde == null || hasta == null) {
            return;
        }
        if (desde.isAfter(hasta)) {
            mostrarEstado(PanelMensaje.Tipo.ERROR, Textos.t("admin.registros.rangoInvalido"));
            marcarError(fechaDesde);
            marcarError(fechaHasta);
            return;
        }
        limpiarError(fechaDesde);
        limpiarError(fechaHasta);
        if (modoDemo) {
            llenarTabla(tablaRegistros, DatosDemo.registros());
            contadorRegistros.setText(Textos.t("admin.registros.contador", tablaRegistros.getRowCount()));
            return;
        }
        TareasUI.ejecutar(this,
                () -> servicioReportes.registros(desde, hasta),
                resultado -> {
                    llenarTabla(tablaRegistros, resultado.aResultadoTabla());
                    contadorRegistros.setText(Textos.t("admin.registros.contador",
                            resultado.filas().size()));
                },
                error -> mostrarEstado(PanelMensaje.Tipo.ERROR, Textos.t("admin.registros.error")),
                fechaDesde, fechaHasta, botonFiltrarRegistros, botonExportarRegistros);
    }

    private LocalDate leerFecha(JTextField campo, String nombre) {
        String texto = campo.getText() == null ? "" : campo.getText().trim();
        if (texto.isEmpty()) {
            marcarError(campo);
            mostrarEstado(PanelMensaje.Tipo.ERROR,
                    Textos.t("admin.registros.fechaVacia", nombre));
            return null;
        }
        try {
            return LocalDate.parse(texto);
        } catch (DateTimeParseException e) {
            marcarError(campo);
            mostrarEstado(PanelMensaje.Tipo.ERROR, Textos.t("error.fecha"));
            return null;
        }
    }

    private JPanel crearPestanaReportes() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setOpaque(false);
        panel.setBorder(new EmptyBorder(14, 18, 14, 18));

        JPanel barra = new JPanel(new BorderLayout(10, 0));
        barra.setOpaque(false);
        JPanel izquierda = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        izquierda.setOpaque(false);
        izquierda.add(Estilo.etiquetaCampo(Textos.t("admin.reportes.tipo"), comboReporte));
        for (Reporte reporte : Reporte.values()) {
            comboReporte.addItem(reporte);
        }
        comboReporte.setPreferredSize(new Dimension(280, 36));
        comboReporte.addActionListener(evento -> cargarReporte());
        izquierda.add(comboReporte);
        izquierda.add(Estilo.etiquetaCampo(Textos.t("admin.registros.desde"), reporteDesde));
        reporteDesde.setPreferredSize(new Dimension(130, 36));
        izquierda.add(reporteDesde);
        izquierda.add(Estilo.etiquetaCampo(Textos.t("admin.registros.hasta"), reporteHasta));
        reporteHasta.setPreferredSize(new Dimension(130, 36));
        izquierda.add(reporteHasta);
        barra.add(izquierda, BorderLayout.WEST);

        JPanel acciones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        acciones.setOpaque(false);
        botonActualizarReporte.setIcon(Icono.refrescar(16, Estilo.primario()));
        botonActualizarReporte.addActionListener(evento -> cargarReporte());
        botonExportarReporte.setIcon(Icono.descargar(16, Estilo.primario()));
        botonExportarReporte.addActionListener(evento -> exportarTabla(tablaReportes,
                Textos.t("admin.exportar.nombre.reporte")));
        describirBoton(botonActualizarReporte);
        describirBoton(botonExportarReporte);
        acciones.add(botonActualizarReporte);
        acciones.add(botonExportarReporte);
        barra.add(acciones, BorderLayout.EAST);
        panel.add(barra, BorderLayout.NORTH);

        tablaReportes.setModel(modeloRegistros());
        Estilo.tabla(tablaReportes);
        tablaReportes.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
        ajustarAnchos(tablaReportes);
        tablaReportes.setPreferredScrollableViewportSize(new Dimension(1000, 420));
        panel.add(Estilo.scroll(tablaReportes), BorderLayout.CENTER);

        contadorReportes.setFont(Estilo.caption());
        contadorReportes.setForeground(Estilo.textoSecundario());
        contadorReportes.setBorder(new EmptyBorder(4, 2, 0, 2));
        panel.add(contadorReportes, BorderLayout.SOUTH);
        return panel;
    }

    private void cargarReporte() {
        Reporte reporte = (Reporte) comboReporte.getSelectedItem();
        if (reporte == null) {
            return;
        }
        RangoReporte rango = leerRangoReporte();
        if (rango == null) {
            return;
        }
        if (modoDemo) {
            llenarTabla(tablaReportes, datosDemoReporte(reporte));
            contadorReportes.setText(textoContadorReporte(tablaReportes.getRowCount(), rango));
            return;
        }
        TareasUI.ejecutar(this,
                () -> switch (reporte) {
                    case ATRASOS -> servicioReportes
                            .atrasos(rango.desde(), rango.hasta()).aResultadoTabla();
                    case SALIDAS -> servicioReportes
                            .salidasAnticipadas(rango.desde(), rango.hasta()).aResultadoTabla();
                    case INASISTENCIAS -> servicioReportes
                            .inasistencias(rango.desde(), rango.hasta()).aResultadoTabla();
                    case RESUMEN -> servicioReportes
                            .resumen(rango.desde(), rango.hasta()).aResultadoTabla();
                },
                resultado -> {
                    llenarTabla(tablaReportes, resultado);
                    contadorReportes.setText(textoContadorReporte(
                            resultado.getFilas().size(), rango));
                },
                error -> mostrarEstado(PanelMensaje.Tipo.ERROR,
                        error instanceof ExcepcionNegocio
                                ? error.getMessage()
                                : Textos.t("admin.reportes.error")),
                comboReporte, reporteDesde, reporteHasta,
                botonActualizarReporte, botonExportarReporte);
    }

    /** Contador del reporte con el período pedido; un extremo vacío se nombra. */
    private String textoContadorReporte(int filas, RangoReporte rango) {
        return Textos.t("admin.reportes.contadorPeriodo", filas,
                textoFechaReporte(rango.desde()), textoFechaReporte(rango.hasta()));
    }

    private String textoFechaReporte(LocalDate fecha) {
        return fecha == null
                ? Textos.t("admin.reportes.periodoAbierto")
                : fecha.format(FORMATO_FECHA);
    }

    /**
     * Lee el período de la pestaña Reportes. Un extremo vacío queda abierto y
     * el servicio lo acota a 366 días; sin ningún extremo, o con un texto que
     * no es una fecha, se informa y se devuelve {@code null}.
     */
    private RangoReporte leerRangoReporte() {
        LocalDate desde = null;
        LocalDate hasta = null;
        String textoDesde = textoCampo(reporteDesde);
        if (!textoDesde.isEmpty()) {
            try {
                desde = LocalDate.parse(textoDesde);
                limpiarError(reporteDesde);
            } catch (DateTimeParseException e) {
                marcarError(reporteDesde);
                mostrarEstado(PanelMensaje.Tipo.ERROR, Textos.t("error.fecha"));
                return null;
            }
        } else {
            limpiarError(reporteDesde);
        }
        String textoHasta = textoCampo(reporteHasta);
        if (!textoHasta.isEmpty()) {
            try {
                hasta = LocalDate.parse(textoHasta);
                limpiarError(reporteHasta);
            } catch (DateTimeParseException e) {
                marcarError(reporteHasta);
                mostrarEstado(PanelMensaje.Tipo.ERROR, Textos.t("error.fecha"));
                return null;
            }
        } else {
            limpiarError(reporteHasta);
        }
        if (desde == null && hasta == null) {
            marcarError(reporteDesde);
            marcarError(reporteHasta);
            mostrarEstado(PanelMensaje.Tipo.ERROR, Textos.t("admin.reportes.sinRango"));
            return null;
        }
        return new RangoReporte(desde, hasta);
    }

    private static String textoCampo(JTextField campo) {
        return campo.getText() == null ? "" : campo.getText().trim();
    }

    /** Período de Reportes; un extremo {@code null} queda abierto. */
    private record RangoReporte(LocalDate desde, LocalDate hasta) {
    }

    private ResultadoTabla datosDemoReporte(Reporte reporte) {
        return switch (reporte) {
            case ATRASOS -> DatosDemo.reporteAtrasos();
            case SALIDAS -> DatosDemo.reporteSalidas();
            case INASISTENCIAS -> DatosDemo.reporteInasistencias();
            case RESUMEN -> DatosDemo.reporteResumen();
        };
    }

    private void llenarTabla(JTable tabla, ResultadoTabla resultado) {
        DefaultTableModel modelo = new DefaultTableModel(
                Columnas.titulos(resultado.getColumnas()), 0) {
            @Override
            public boolean isCellEditable(int fila, int columna) {
                return false;
            }
        };
        for (Object[] fila : resultado.getFilas()) {
            modelo.addRow(fila);
        }
        tabla.setModel(modelo);
        ajustarAnchos(tabla);
    }

    private void ajustarAnchos(JTable tabla) {
        for (int i = 0; i < tabla.getColumnCount(); i++) {
            String nombre = tabla.getColumnName(i).toLowerCase(Locale.ROOT);
            int ancho;
            if (nombre.contains("fecha")) {
                ancho = 110;
            } else if (nombre.equals("run")) {
                ancho = 110;
            } else if (nombre.contains("empleado")) {
                ancho = 190;
            } else if (nombre.equals("entrada") || nombre.equals("salida")) {
                ancho = 100;
            } else if (nombre.contains("estado")) {
                ancho = 135;
            } else if (nombre.contains("hora")) {
                ancho = 125;
            } else if (nombre.contains("minutos")) {
                ancho = 120;
            } else {
                ancho = 140;
            }
            tabla.getColumnModel().getColumn(i).setPreferredWidth(ancho);
        }
    }

    private void exportarTabla(JTable tabla, String nombre) {
        Path ruta = ExportadorCsv.exportarConDialogo(this, tabla, nombre);
        if (ruta != null) {
            mostrarEstado(PanelMensaje.Tipo.EXITO, Textos.t("admin.exportar.exito", ruta.getFileName()));
        }
    }

    private void cargarDatos() {
        cargarAreas();
        cargarTurnos();
        cargarEmpleados();
        LocalDate hoy = LocalDate.now();
        fechaDesde.setText(hoy.minusDays(30).format(FORMATO_FECHA));
        fechaHasta.setText(hoy.format(FORMATO_FECHA));
        reporteDesde.setText(hoy.minusDays(30).format(FORMATO_FECHA));
        reporteHasta.setText(hoy.format(FORMATO_FECHA));
        cargarRegistros();
        cargarReporte();
    }

    private void cargarDemo() {
        empleados = DatosDemo.empleados();
        areas = DatosDemo.areas();
        turnos = DatosDemo.turnos();
        refrescarTablaEmpleados();
        cargarAreas();
        cargarTurnos();
        fechaDesde.setText("2026-11-01");
        fechaHasta.setText("2026-11-30");
        reporteDesde.setText("2026-11-01");
        reporteHasta.setText("2026-11-30");
        llenarTabla(tablaRegistros, DatosDemo.registros());
        contadorRegistros.setText(Textos.t("admin.registros.contador", tablaRegistros.getRowCount()));
        cargarReporte();
    }

    private void seleccionarPestana(int indice) {
        if (indice >= 0 && indice < pestanas.getTabCount()) {
            pestanas.setSelectedIndex(indice);
        }
    }

    private void describirBoton(JButton boton) {
        Estilo.accesible(boton, boton.getText(),
                Textos.t("accesible.boton.accion", boton.getText()));
    }

    private void mostrarEstado(PanelMensaje.Tipo tipo, String mensaje) {
        estadoBarra.setText(mensaje);
        Color color = switch (tipo) {
            case EXITO -> Estilo.paleta().exito().texto();
            case ADVERTENCIA -> Estilo.paleta().advertencia().texto();
            case ERROR -> Estilo.paleta().error().texto();
            case INFO -> Estilo.paleta().info().texto();
        };
        estadoBarra.setForeground(color);
        estadoBarra.setIcon(switch (tipo) {
            case EXITO -> Icono.exito(14, color);
            case ADVERTENCIA -> Icono.advertencia(14, color);
            case ERROR -> Icono.error(14, color);
            case INFO -> Icono.info(14, color);
        });
        estadoBarra.setIconTextGap(6);
        Estilo.accesible(estadoBarra, mensaje, mensaje);
    }

    private void marcarError(JComponent campo) {
        Estilo.marcarError(campo, true);
    }

    private void limpiarError(JComponent campo) {
        Estilo.marcarError(campo, false);
    }

    private String formatearHora(LocalTime hora) {
        return hora == null ? Textos.t("comun.sinDato") : hora.format(FORMATO_HORA);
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
