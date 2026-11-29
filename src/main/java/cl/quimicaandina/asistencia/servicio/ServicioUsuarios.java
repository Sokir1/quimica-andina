package cl.quimicaandina.asistencia.servicio;

import cl.quimicaandina.asistencia.dao.AreaDao;
import cl.quimicaandina.asistencia.dao.AreaDaoJdbc;
import cl.quimicaandina.asistencia.dao.EmpleadoDao;
import cl.quimicaandina.asistencia.dao.EmpleadoDaoJdbc;
import cl.quimicaandina.asistencia.dao.TurnoDao;
import cl.quimicaandina.asistencia.dao.TurnoDaoJdbc;
import cl.quimicaandina.asistencia.modelo.Area;
import cl.quimicaandina.asistencia.modelo.Empleado;
import cl.quimicaandina.asistencia.modelo.Turno;
import cl.quimicaandina.asistencia.util.PasswordUtil;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Reglas de gestión de usuarios (GU-01 crear, GU-02 modificar, GU-03 eliminar
 * lógico) y autenticación (RF-1).
 *
 * <p>Endurecimiento aplicado (deuda 7): mensaje genérico ante cualquier fallo
 * de credenciales, bloqueo temporal tras cinco intentos fallidos y clave
 * mínima de ocho caracteres en altas y cambios. Los hashes PBKDF2 y los
 * SHA-256 heredados se siguen verificando con {@link PasswordUtil}.</p>
 */
public class ServicioUsuarios {

    /** Mensaje único para no revelar si el correo existe o si la clave falló. */
    public static final String MENSAJE_AUTENTICACION_GENERICO =
            "Correo o clave incorrectos. Verifique sus datos e intente nuevamente.";

    /** Mensaje cuando el correo acumuló demasiados fallos recientes. */
    public static final String MENSAJE_BLOQUEO =
            "Demasiados intentos fallidos. Intente nuevamente en unos minutos.";

    /** Política mínima para claves nuevas o cambiadas. */
    public static final int LARGO_MINIMO_CLAVE = 8;

    private static final Pattern PATRON_CORREO =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final String ACTOR_SISTEMA = "sistema";

    /**
     * Los intentos se comparten entre instancias para que crear otra ventana de
     * login no reinicie el bloqueo. Las pruebas inyectan su propio rastreador
     * con un reloj fijo.
     */
    private static final ControlIntentosLogin INTENTOS_COMPARTIDOS =
            new ControlIntentosLogin(Clock.systemDefaultZone());

    private final EmpleadoDao empleadoDao;
    private final AreaDao areaDao;
    private final TurnoDao turnoDao;
    private final ServicioAuditoria auditoria;
    private final ControlIntentosLogin intentos;

    /** Constructor de producción. */
    public ServicioUsuarios() {
        this(new EmpleadoDaoJdbc(), new AreaDaoJdbc(), new TurnoDaoJdbc(),
                new ServicioAuditoria(), INTENTOS_COMPARTIDOS);
    }

    /**
     * Constructor con dependencias inyectables.
     *
     * <p>La inyección del {@link Clock} permite probar el bloqueo temporal sin
     * esperar quince minutos reales.</p>
     */
    public ServicioUsuarios(EmpleadoDao empleadoDao, AreaDao areaDao, TurnoDao turnoDao,
            ServicioAuditoria auditoria, Clock reloj) {
        this(empleadoDao, areaDao, turnoDao, auditoria,
                new ControlIntentosLogin(Objects.requireNonNull(reloj, "reloj")));
    }

    private ServicioUsuarios(EmpleadoDao empleadoDao, AreaDao areaDao, TurnoDao turnoDao,
            ServicioAuditoria auditoria, ControlIntentosLogin intentos) {
        this.empleadoDao = Objects.requireNonNull(empleadoDao, "empleadoDao");
        this.areaDao = Objects.requireNonNull(areaDao, "areaDao");
        this.turnoDao = Objects.requireNonNull(turnoDao, "turnoDao");
        this.auditoria = Objects.requireNonNull(auditoria, "auditoria");
        this.intentos = Objects.requireNonNull(intentos, "intentos");
    }

    /**
     * RF-1: autentica con mensaje genérico y bloqueo temporal por intentos.
     *
     * <p>El mismo mensaje se usa para correo inexistente, usuario desactivado y
     * clave incorrecta. El bloqueo se evalúa antes de consultar la base y
     * también aplica a correos inexistentes, de modo que la respuesta no
     * permite enumerar cuentas.</p>
     */
    public Empleado autenticar(String correo, String clave) {
        String correoNormalizado = normalizarCorreo(correo);
        if (intentos.estaBloqueado(correoNormalizado)) {
            auditoria.loginFallido(correoNormalizado, "Bloqueo temporal activo");
            throw new ExcepcionNegocio(MENSAJE_BLOQUEO);
        }

        Empleado empleado = empleadoDao.buscarPorCorreo(correoNormalizado);
        if (empleado == null) {
            registrarFallo(correoNormalizado, "Credenciales invalidas");
            throw new ExcepcionNegocio(MENSAJE_AUTENTICACION_GENERICO);
        }
        if (!empleado.isActivo()) {
            registrarFallo(correoNormalizado, "Usuario desactivado");
            throw new ExcepcionNegocio(MENSAJE_AUTENTICACION_GENERICO);
        }
        if (!PasswordUtil.verificar(clave, empleado.getClave())) {
            registrarFallo(correoNormalizado, "Clave incorrecta");
            throw new ExcepcionNegocio(MENSAJE_AUTENTICACION_GENERICO);
        }

        if (empleado.getClave().matches("[a-fA-F0-9]{64}")) {
            String nuevoHash = PasswordUtil.hash(clave);
            empleadoDao.actualizarClave(empleado.getIdEmpleado(), nuevoHash);
            empleado.setClave(nuevoHash);
        }
        intentos.registrarExito(correoNormalizado);
        auditoria.loginExitoso(correoNormalizado, empleado.getRol());
        return empleado;
    }

    /** GU-01: alta sin actor explícito (compatibilidad). */
    public void crearEmpleado(Empleado empleado, String clavePlano) {
        crearEmpleado(empleado, clavePlano, ACTOR_SISTEMA);
    }

    /** GU-01: crea un trabajador y audita quién lo hizo. */
    public void crearEmpleado(Empleado empleado, String clavePlano, String actor) {
        validarDatos(empleado, clavePlano, true);
        empleado.setClave(PasswordUtil.hash(clavePlano));
        empleado.setActivo(true);
        empleadoDao.crear(empleado);
        auditoria.empleadoCreado(actor(actor), empleado);
    }

    /** GU-02: modificación sin actor explícito (compatibilidad). */
    public void modificarEmpleado(Empleado empleado, String claveNuevaOpcional) {
        modificarEmpleado(empleado, claveNuevaOpcional, ACTOR_SISTEMA);
    }

    /**
     * GU-02: modifica un trabajador; la clave vacía conserva la actual.
     *
     * <p>El detalle auditado incluye el turno y el área asignados, de modo que
     * un cambio de turno queda registrado aunque no exista un CRUD separado de
     * turnos.</p>
     */
    public void modificarEmpleado(Empleado empleado, String claveNuevaOpcional, String actor) {
        if (empleado.getIdEmpleado() <= 0) {
            throw new ExcepcionNegocio("Debe seleccionar un trabajador de la tabla para modificar.");
        }
        validarDatos(empleado, claveNuevaOpcional, false);
        empleadoDao.modificar(empleado);
        if (claveNuevaOpcional != null && !claveNuevaOpcional.isBlank()) {
            empleadoDao.actualizarClave(empleado.getIdEmpleado(),
                    PasswordUtil.hash(claveNuevaOpcional));
        }
        auditoria.empleadoModificado(actor(actor), empleado);
    }

    /** GU-03: borrado lógico sin actor explícito (compatibilidad). */
    public void eliminarEmpleado(int idEmpleado) {
        eliminarEmpleado(idEmpleado, ACTOR_SISTEMA);
    }

    /** GU-03: borrado lógico (activo=0); jamás elimina filas físicamente. */
    public void eliminarEmpleado(int idEmpleado, String actor) {
        empleadoDao.cambiarActivo(idEmpleado, false);
        auditoria.empleadoDesactivado(actor(actor), idEmpleado, null);
    }

    /** Reactiva una cuenta desactivada sin tocar sus datos ni su historial. */
    public void activarEmpleado(int idEmpleado) {
        empleadoDao.cambiarActivo(idEmpleado, true);
    }

    /** Desactiva una cuenta conservando la fila y el historial (borrado lógico). */
    public void desactivarEmpleado(int idEmpleado) {
        eliminarEmpleado(idEmpleado);
    }

    private void registrarFallo(String correo, String motivo) {
        intentos.registrarFallo(correo);
        auditoria.loginFallido(correo, motivo);
    }

    private void validarDatos(Empleado empleado, String clavePlano, boolean esCreacion) {
        if (textoVacio(empleado.getRun())) {
            throw new ExcepcionNegocio("El RUN es obligatorio.");
        }
        if (textoVacio(empleado.getNombres())) {
            throw new ExcepcionNegocio("Los nombres son obligatorios.");
        }
        if (textoVacio(empleado.getApellidos())) {
            throw new ExcepcionNegocio("Los apellidos son obligatorios.");
        }
        String correo = textoPlano(empleado.getCorreo());
        empleado.setCorreo(correo);
        if (!PATRON_CORREO.matcher(correo).matches()) {
            throw new ExcepcionNegocio("El formato del correo no es valido (ejemplo: nombre@empresa.cl).");
        }
        if (empleadoDao.existeCorreo(correo, empleado.getIdEmpleado())) {
            throw new ExcepcionNegocio("El correo ya esta registrado por otro trabajador.");
        }
        if (empleadoDao.existeRun(textoPlano(empleado.getRun()), empleado.getIdEmpleado())) {
            throw new ExcepcionNegocio("El RUN ya esta registrado por otro trabajador.");
        }
        if (esCreacion) {
            if (clavePlano == null || clavePlano.length() < LARGO_MINIMO_CLAVE) {
                throw new ExcepcionNegocio(
                        "La clave debe tener al menos " + LARGO_MINIMO_CLAVE + " caracteres.");
            }
        } else if (clavePlano != null && !clavePlano.isBlank()
                && clavePlano.length() < LARGO_MINIMO_CLAVE) {
            throw new ExcepcionNegocio("La nueva clave debe tener al menos "
                    + LARGO_MINIMO_CLAVE + " caracteres.");
        }
        if (empleado.getIdArea() <= 0) {
            throw new ExcepcionNegocio("Debe seleccionar un area.");
        }
        if (empleado.getIdTurno() <= 0) {
            throw new ExcepcionNegocio("Debe seleccionar un turno.");
        }
    }

    public List<Empleado> listarEmpleados() {
        return empleadoDao.listarTodos();
    }

    public List<Area> listarAreas() {
        return areaDao.listarTodos();
    }

    public List<Turno> listarTurnos() {
        return turnoDao.listarTodos();
    }

    private static String normalizarCorreo(String correo) {
        return correo == null ? "" : correo.trim().toLowerCase(Locale.ROOT);
    }

    private static String actor(String actor) {
        return actor == null || actor.isBlank() ? ACTOR_SISTEMA : actor.trim();
    }

    private boolean textoVacio(String texto) {
        return texto == null || texto.isBlank();
    }

    private String textoPlano(String texto) {
        return texto == null ? "" : texto.trim();
    }
}
