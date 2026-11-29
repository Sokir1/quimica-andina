package cl.quimicaandina.asistencia.ui;

import cl.quimicaandina.asistencia.dao.RegistroDao;
import cl.quimicaandina.asistencia.dao.RegistroDaoJdbc;
import cl.quimicaandina.asistencia.modelo.Empleado;
import cl.quimicaandina.asistencia.servicio.ServicioAsistencia;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSeparator;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;

/** Portal del trabajador: reloj en vivo, estado del día y marcación. */
final class VistaTrabajador extends JPanel {

    private static final Locale LOCALE_ES = Locale.forLanguageTag("es-CL");
    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter FORMATO_FECHA =
            DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy", LOCALE_ES);
    private static final LocalDateTime MOMENTO_DEMO = LocalDateTime.of(2026, 11, 27, 17, 42, 10);

    private final Empleado empleado;
    private final ServicioAsistencia servicioAsistencia;
    private final transient RegistroDao registroDao;
    private final Runnable alCerrarSesion;
    private final Runnable alAlternarTema;
    private final boolean modoDemo;

    private final JLabel etiquetaReloj = new JLabel(" ", JLabel.CENTER);
    private final JLabel etiquetaFecha = new JLabel(" ", JLabel.CENTER);
    private final JLabel valorEntrada = new JLabel(" ", JLabel.LEFT);
    private final JLabel valorSalida = new JLabel(" ", JLabel.LEFT);
    private final JLabel textoEstado = new JLabel(" ", JLabel.LEFT);
    private final BadgeEstado badgeEntrada = new BadgeEstado(null);
    private final BadgeEstado badgeSalida = new BadgeEstado(null);
    private final PanelMensaje panelMensaje = new PanelMensaje();
    private final JButton botonEntrada;
    private final JButton botonSalida;

    private Timer temporizador;
    private boolean marcando;

    VistaTrabajador(Empleado empleado, Runnable alCerrarSesion, Runnable alAlternarTema,
            boolean modoDemo) {
        this(empleado, alCerrarSesion, alAlternarTema, modoDemo,
                new ServicioAsistencia(), new RegistroDaoJdbc());
    }

    /** Constructor con dependencias inyectables para las pruebas de componentes. */
    VistaTrabajador(Empleado empleado, Runnable alCerrarSesion, Runnable alAlternarTema,
            boolean modoDemo, ServicioAsistencia servicioAsistencia, RegistroDao registroDao) {
        this.empleado = Objects.requireNonNull(empleado, "empleado");
        this.servicioAsistencia = Objects.requireNonNull(servicioAsistencia, "servicioAsistencia");
        this.registroDao = Objects.requireNonNull(registroDao, "registroDao");
        this.alCerrarSesion = alCerrarSesion;
        this.alAlternarTema = alAlternarTema;
        this.modoDemo = modoDemo;

        botonEntrada = crearBotonAccion(Textos.t("trabajador.boton.entrada"),
                Icono.entrada(30, Estilo.contraste(Estilo.paleta().exito().solido())),
                BotonColor.Variante.EXITO);
        botonSalida = crearBotonAccion(Textos.t("trabajador.boton.salida"),
                Icono.salida(30, Estilo.contraste(Estilo.paleta().error().solido())),
                BotonColor.Variante.PELIGRO);
        botonEntrada.addActionListener(evento -> marcar(true));
        botonSalida.addActionListener(evento -> marcar(false));
        botonEntrada.setMnemonic(java.awt.event.KeyEvent.VK_E);
        botonSalida.setMnemonic(java.awt.event.KeyEvent.VK_S);

        setLayout(new BorderLayout());
        setOpaque(true);
        setBackground(Estilo.fondo());
        setPreferredSize(new Dimension(1040, 700));

        add(crearCabecera(), BorderLayout.NORTH);
        JPanel centro = new JPanel(new GridBagLayout());
        centro.setOpaque(false);
        centro.setBorder(new EmptyBorder(28, 32, 32, 32));
        centro.add(crearTarjeta());
        add(centro, BorderLayout.CENTER);

        configurarAccesibilidad();

        if (modoDemo) {
            LocalDateTime momento = MOMENTO_DEMO;
            etiquetaReloj.setText(momento.format(FORMATO_HORA));
            etiquetaFecha.setText(Textos.t("trabajador.fecha.texto",
                    Estilo.capitalizar(momento.format(FORMATO_FECHA))));
            mostrarEstadoDia("08:54:12", "PUNTUAL", "17:41:03", "NORMAL",
                    Textos.t("trabajador.estado.jornadaCompleta"));
        } else {
            actualizarReloj();
            temporizador = new Timer(1000, evento -> actualizarReloj());
            temporizador.start();
            actualizarEstadoDia();
        }
    }

    static JPanel crearDemo() {
        return new VistaTrabajador(DatosDemo.empleado(), () -> {
        }, () -> {
        }, true);
    }

    JButton getBotonEntrada() {
        return botonEntrada;
    }

    JButton getBotonSalida() {
        return botonSalida;
    }

    PanelMensaje getPanelMensaje() {
        return panelMensaje;
    }

    BadgeEstado getBadgeEntrada() {
        return badgeEntrada;
    }

    BadgeEstado getBadgeSalida() {
        return badgeSalida;
    }

    JLabel getValorEntrada() {
        return valorEntrada;
    }

    JLabel getValorSalida() {
        return valorSalida;
    }

    JLabel getTextoEstado() {
        return textoEstado;
    }

    void enfocarInicial() {
        botonEntrada.requestFocusInWindow();
    }

    private JPanel crearCabecera() {
        JPanel barra = Estilo.barraSuperior();

        JPanel marca = new JPanel(new BorderLayout(12, 0));
        marca.setOpaque(false);
        JLabel logo = new JLabel(Icono.logo(34, Color.WHITE));
        JPanel textos = new JPanel(new GridLayout(2, 1, 0, 1));
        textos.setOpaque(false);
        JLabel titulo = new JLabel(Textos.t("trabajador.titulo"));
        titulo.setFont(Estilo.fuente(Font.BOLD, 18));
        titulo.setForeground(Color.WHITE);
        JLabel subtitulo = new JLabel(Textos.t("trabajador.sesion", empleado.getNombreCompleto()));
        subtitulo.setFont(Estilo.caption());
        subtitulo.setForeground(new Color(0xD7E6F4));
        textos.add(titulo);
        textos.add(subtitulo);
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
        botonSalir.setMnemonic(java.awt.event.KeyEvent.VK_C);
        botonSalir.addActionListener(evento -> alCerrarSesion.run());
        Estilo.accesible(botonSalir, Textos.t("comun.cerrarSesion"),
                Textos.t("accesible.cerrarSesion.descripcion"));
        acciones.add(botonTema);
        acciones.add(botonSalir);
        barra.add(acciones, BorderLayout.EAST);
        return barra;
    }

    private JPanel crearTarjeta() {
        JPanel tarjeta = Estilo.tarjeta(32);
        tarjeta.setLayout(new GridBagLayout());
        tarjeta.setPreferredSize(new Dimension(790, 545));

        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.CENTER;

        int fila = 0;
        JLabel bienvenida = new JLabel(Textos.t("trabajador.bienvenida", empleado.getNombreCompleto()));
        bienvenida.setFont(Estilo.fuente(Font.BOLD, 22));
        bienvenida.setForeground(Estilo.texto());
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 2, 0);
        tarjeta.add(bienvenida, g);

        JLabel detalle = new JLabel(Textos.t("trabajador.bienvenida.detalle"));
        detalle.setFont(Estilo.cuerpo());
        detalle.setForeground(Estilo.textoSecundario());
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 20, 0);
        tarjeta.add(detalle, g);

        etiquetaReloj.setFont(Estilo.fuente(Font.BOLD, 48));
        etiquetaReloj.setForeground(Estilo.primario());
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 2, 0);
        tarjeta.add(etiquetaReloj, g);

        etiquetaFecha.setFont(Estilo.cuerpo());
        etiquetaFecha.setForeground(Estilo.textoSecundario());
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 20, 0);
        tarjeta.add(etiquetaFecha, g);

        JSeparator separador = new JSeparator();
        separador.setForeground(Estilo.borde());
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 18, 0);
        tarjeta.add(separador, g);

        JLabel tituloEstado = new JLabel(Textos.t("trabajador.estado.titulo"));
        tituloEstado.setFont(Estilo.subtitulo());
        tituloEstado.setForeground(Estilo.texto());
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 10, 0);
        tarjeta.add(tituloEstado, g);

        JPanel estados = new JPanel(new GridLayout(1, 2, 14, 0));
        estados.setOpaque(false);
        estados.add(crearItemEstado(Textos.t("trabajador.estado.entrada"), valorEntrada, badgeEntrada));
        estados.add(crearItemEstado(Textos.t("trabajador.estado.salida"), valorSalida, badgeSalida));
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 8, 0);
        tarjeta.add(estados, g);

        textoEstado.setFont(Estilo.caption());
        textoEstado.setForeground(Estilo.textoSecundario());
        g.gridy = fila++;
        g.insets = new Insets(0, 0, 22, 0);
        tarjeta.add(textoEstado, g);

        JPanel acciones = new JPanel(new GridLayout(1, 2, 18, 0));
        acciones.setOpaque(false);
        acciones.setPreferredSize(new Dimension(554, 96));
        acciones.add(botonEntrada);
        acciones.add(botonSalida);
        g.gridy = fila++;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.CENTER;
        g.insets = new Insets(0, 0, 0, 0);
        tarjeta.add(acciones, g);

        g.gridy = fila;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.insets = new Insets(18, 0, 0, 0);
        tarjeta.add(panelMensaje, g);
        return tarjeta;
    }

    private JPanel crearItemEstado(String titulo, JLabel valor, BadgeEstado badge) {
        JPanel item = Estilo.tarjeta(14);
        item.setLayout(new BorderLayout(0, 4));
        JLabel etiqueta = new JLabel(titulo);
        etiqueta.setFont(Estilo.captionFuerte());
        etiqueta.setForeground(Estilo.textoSecundario());
        item.add(etiqueta, BorderLayout.NORTH);
        valor.setFont(Estilo.fuente(Font.BOLD, 18));
        valor.setForeground(Estilo.texto());
        valor.setText(Textos.t("comun.sinDato"));
        item.add(valor, BorderLayout.CENTER);
        JPanel pie = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        pie.setOpaque(false);
        pie.add(badge);
        item.add(pie, BorderLayout.SOUTH);
        return item;
    }

    private JButton crearBotonAccion(String texto, javax.swing.Icon icono, BotonColor.Variante variante) {
        BotonColor boton = new BotonColor(texto, variante);
        boton.setFont(Estilo.fuente(Font.BOLD, Estilo.TAM_BOTON_GRANDE));
        boton.setIcon(icono);
        boton.setHorizontalTextPosition(SwingConstants.CENTER);
        boton.setVerticalTextPosition(SwingConstants.BOTTOM);
        boton.setIconTextGap(10);
        boton.setPreferredSize(new Dimension(250, 96));
        boton.setMinimumSize(new Dimension(220, 88));
        boton.setBorder(new EmptyBorder(12, 20, 12, 20));
        boton.setRadio(16);
        return boton;
    }

    private void configurarAccesibilidad() {
        Estilo.accesible(etiquetaReloj, Textos.t("trabajador.accesible.reloj"),
                Textos.t("trabajador.accesible.reloj.descripcion"));
        Estilo.accesible(botonEntrada, Textos.t("trabajador.accesible.entrada"),
                Textos.t("trabajador.accesible.entrada.descripcion"));
        Estilo.accesible(botonSalida, Textos.t("trabajador.accesible.salida"),
                Textos.t("trabajador.accesible.salida.descripcion"));
        Estilo.accesible(textoEstado, Textos.t("trabajador.accesible.estado"),
                Textos.t("trabajador.accesible.estado.descripcion"));
    }

    private void actualizarReloj() {
        LocalDateTime ahora = LocalDateTime.now();
        etiquetaReloj.setText(ahora.format(FORMATO_HORA));
        etiquetaFecha.setText(Textos.t("trabajador.fecha.texto",
                Estilo.capitalizar(ahora.format(FORMATO_FECHA))));
    }

    private void actualizarEstadoDia() {
        TareasUI.ejecutar(this,
                () -> registroDao.buscarPorEmpleadoYFecha(
                        empleado.getIdEmpleado(), LocalDate.now()),
                registro -> {
                    if (registro == null) {
                        mostrarEstadoDia(null, null, null, null,
                                Textos.t("trabajador.estado.sinRegistro"));
                        return;
                    }
                    String horaEntrada = formatear(registro.getHoraEntrada());
                    String horaSalida = formatear(registro.getHoraSalida());
                    String texto = registro.getHoraSalida() == null
                            ? Textos.t("trabajador.estado.faltaSalida")
                            : Textos.t("trabajador.estado.jornadaCompleta");
                    mostrarEstadoDia(horaEntrada, registro.getEstadoEntrada(),
                            horaSalida, registro.getEstadoSalida(), texto);
                },
                error -> mostrarEstadoDia(null, null, null, null,
                        Textos.t("trabajador.estado.noDisponible")));
    }

    private void mostrarEstadoDia(String horaEntrada, String estadoEntrada,
            String horaSalida, String estadoSalida, String texto) {
        valorEntrada.setText(horaEntrada == null ? Textos.t("comun.sinDato") : horaEntrada);
        valorSalida.setText(horaSalida == null ? Textos.t("comun.sinDato") : horaSalida);
        badgeEntrada.configurar(estadoEntrada);
        badgeSalida.configurar(estadoSalida);
        textoEstado.setText(texto);
    }

    private String formatear(LocalTime hora) {
        return hora == null ? null : hora.format(FORMATO_HORA);
    }

    private void marcar(boolean entrada) {
        if (marcando) {
            return;
        }
        marcando = true;
        panelMensaje.mostrar(PanelMensaje.Tipo.INFO, Textos.t("trabajador.marcando.titulo"),
                Textos.t("trabajador.marcando.detalle"));
        TareasUI.ejecutar(this,
                () -> entrada
                        ? servicioAsistencia.marcarEntrada(empleado.getIdEmpleado())
                        : servicioAsistencia.marcarSalida(empleado.getIdEmpleado()),
                mensaje -> {
                    marcando = false;
                    panelMensaje.mostrar(PanelMensaje.Tipo.EXITO,
                            Textos.t("trabajador.confirmacion.titulo"),
                            ErroresUI.limpiarPrefijo(mensaje));
                    if (!modoDemo) {
                        actualizarEstadoDia();
                    }
                },
                error -> {
                    marcando = false;
                    panelMensaje.mostrar(PanelMensaje.Tipo.ERROR,
                            Textos.t("trabajador.error.titulo"), ErroresUI.mensaje(error));
                },
                botonEntrada, botonSalida);
    }

    @Override
    public void removeNotify() {
        if (temporizador != null) {
            temporizador.stop();
        }
        super.removeNotify();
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
