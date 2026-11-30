package cl.quimicaandina.asistencia.servicio;

import cl.quimicaandina.asistencia.dao.AreaDao;
import cl.quimicaandina.asistencia.dao.AreaDaoJdbc;
import cl.quimicaandina.asistencia.dao.EmpleadoDao;
import cl.quimicaandina.asistencia.dao.EmpleadoDaoJdbc;
import cl.quimicaandina.asistencia.dao.Transaccion;
import cl.quimicaandina.asistencia.dao.TransaccionJdbc;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reglas de gestión de usuarios (GU-01 crear, GU-02 modificar, GU-03 eliminar
 * lógico) y autenticación (RF-1).
 *
 * <p>Endurecimiento aplicado (deuda 7): mensaje genérico ante cualquier fallo
 * de credenciales, bloqueo temporal tras cinco intentos fallidos y clave
 * mínima de ocho caracteres en altas y cambios. Los hashes PBKDF2 y los
 * SHA-256 heredados se siguen verificando con {@link PasswordUtil}.</p>
 *
 * <p>Las mutaciones de cuentas respetan dos guardas de administración: nunca
 * se puede dejar al sistema sin administradores activos y un administrador no
 * puede quitarse su propio rol ni desactivar su propia cuenta. Además, un id
 * que no corresponde a ninguna cuenta se rechaza antes de escribir o auditar:
 * modificar, eliminar y reactivar exigen que el trabajador exista.</p>
 *
 * <p>Las operaciones compuestas (modificar la ficha y cambiar la clave, o
 * migrar el hash heredado y registrar el evento) se ejecutan en una única
 * transacción JDBC: si la segunda escritura falla, la primera también se
 * revierte.</p>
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

    /** Rol que administra el sistema; nunca puede quedar sin cuentas activas. */
    public static final String ROL_ADMINISTRADOR = "ADMINISTRADOR";

    /** La operación dejaría al sistema sin administradores activos. */
    public static final String MENSAJE_ULTIMO_ADMINISTRADOR =
            "Esta operación dejaría al sistema sin administradores activos. "
            + "No se puede desactivar ni degradar al último administrador.";

    /** Un administrador no puede desactivar su propia cuenta. */
    public static final String MENSAJE_AUTO_DESACTIVACION =
            "No podés desactivar tu propia cuenta desde esta sesión.";

    /** Un administrador no puede quitarse su propio rol. */
    public static final String MENSAJE_AUTO_DEGRADACION =
            "No podés quitarte el rol de administrador a vos mismo.";

    private static final Pattern PATRON_CORREO =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final String ACTOR_SISTEMA = "sistema";

    private static final Logger LOG = LoggerFactory.getLogger(ServicioUsuarios.class);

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
    private final Transaccion transaccion;

    /** Constructor de producción. */
    public ServicioUsuarios() {
        this(new EmpleadoDaoJdbc(), new AreaDaoJdbc(), new TurnoDaoJdbc(),
                new ServicioAuditoria(), INTENTOS_COMPARTIDOS, new TransaccionJdbc());
    }

    /**
     * Constructor con dependencias inyectables.
     *
     * <p>La inyección del {@link Clock} permite probar el bloqueo temporal sin
     * esperar quince minutos reales. Las operaciones compuestas se ejecutan sin
     * una conexión propia: para probar la atomicidad real se usa el constructor
     * que recibe una {@link Transaccion} JDBC.</p>
     */
    public ServicioUsuarios(EmpleadoDao empleadoDao, AreaDao areaDao, TurnoDao turnoDao,
            ServicioAuditoria auditoria, Clock reloj) {
        this(empleadoDao, areaDao, turnoDao, auditoria,
                new ControlIntentosLogin(Objects.requireNonNull(reloj, "reloj")),
                Transaccion.directa());
    }

    /**
     * Constructor con dependencias inyectables y frontera transaccional.
     *
     * <p>Se usa en las pruebas de integración H2 para ejercitar la misma
     * transacción que en producción sin abrir la interfaz Swing.</p>
     */
    public ServicioUsuarios(EmpleadoDao empleadoDao, AreaDao areaDao, TurnoDao turnoDao,
            ServicioAuditoria auditoria, Clock reloj, Transaccion transaccion) {
        this(empleadoDao, areaDao, turnoDao, auditoria,
                new ControlIntentosLogin(Objects.requireNonNull(reloj, "reloj")),
                transaccion);
    }

    private ServicioUsuarios(EmpleadoDao empleadoDao, AreaDao areaDao, TurnoDao turnoDao,
            ServicioAuditoria auditoria, ControlIntentosLogin intentos,
            Transaccion transaccion) {
        this.empleadoDao = Objects.requireNonNull(empleadoDao, "empleadoDao");
        this.areaDao = Objects.requireNonNull(areaDao, "areaDao");
        this.turnoDao = Objects.requireNonNull(turnoDao, "turnoDao");
        this.auditoria = Objects.requireNonNull(auditoria, "auditoria");
        this.intentos = Objects.requireNonNull(intentos, "intentos");
        this.transaccion = Objects.requireNonNull(transaccion, "transaccion");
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

        boolean hashMigrado = false;
        if (empleado.getClave().matches("[a-fA-F0-9]{64}")) {
            hashMigrado = migrarHashHeredado(empleado, clave, correoNormalizado);
        }
        intentos.registrarExito(correoNormalizado);
        if (!hashMigrado) {
            // En la migración el evento se registró dentro de la transacción,
            // junto con el hash nuevo; acá solo queda el login sin migración.
            auditoria.loginExitoso(correoNormalizado, empleado.getRol());
        }
        return empleado;
    }

    /**
     * Migra un hash SHA-256 heredado a PBKDF2 en una transacción que también
     * inserta el evento de auditoría.
     *
     * <p>Si cualquiera de las dos escrituras falla se revierte la transacción y
     * se conserva el hash heredado: el usuario puede volver a autenticarse y la
     * migración se reintenta en el próximo login. La auditoría sigue siendo de
     * mejor esfuerzo fuera de la transacción, pero acá el hash y su evento no
     * pueden quedar desalineados.</p>
     *
     * @return {@code true} si la migración se confirmó
     */
    private boolean migrarHashHeredado(Empleado empleado, String clave, String correo) {
        String nuevoHash = PasswordUtil.hash(clave);
        try {
            transaccion.ejecutar(() -> {
                empleadoDao.actualizarClave(empleado.getIdEmpleado(), nuevoHash);
                auditoria.loginExitoso(correo, empleado.getRol());
                return null;
            });
            empleado.setClave(nuevoHash);
            return true;
        } catch (RuntimeException e) {
            LOG.warn("No se pudo migrar el hash heredado de '{}'; se conserva el anterior: {}",
                    correo, e.getMessage());
            LOG.debug("Detalle del fallo de migración de hash", e);
            return false;
        }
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
        transaccion.ejecutar(() -> {
            empleadoDao.crear(empleado);
            return null;
        });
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
        List<Empleado> todos = Objects.requireNonNullElse(empleadoDao.listarTodos(), List.of());
        Empleado actual = buscarEmpleado(todos, empleado.getIdEmpleado());
        if (actual == null) {
            throw new ExcepcionNegocio("El trabajador indicado no existe.");
        }
        validarCambioDeRolYEstado(todos, actual, empleado, actor);
        String hashNuevo = claveNuevaOpcional == null || claveNuevaOpcional.isBlank()
                ? null
                : PasswordUtil.hash(claveNuevaOpcional);
        // La ficha y la clave nueva son una sola operación: si falla la
        // segunda escritura, el UPDATE de la ficha también se revierte.
        transaccion.ejecutar(() -> {
            empleadoDao.modificar(empleado);
            if (hashNuevo != null) {
                empleadoDao.actualizarClave(empleado.getIdEmpleado(), hashNuevo);
            }
            return null;
        });
        auditarModificacion(actor(actor), actual, empleado);
    }

    /** GU-03: borrado lógico sin actor explícito (compatibilidad). */
    public void eliminarEmpleado(int idEmpleado) {
        eliminarEmpleado(idEmpleado, ACTOR_SISTEMA);
    }

    /** GU-03: borrado lógico (activo=0); jamás elimina filas físicamente. */
    public void eliminarEmpleado(int idEmpleado, String actor) {
        String actorNormalizado = actor(actor);
        List<Empleado> todos = Objects.requireNonNullElse(empleadoDao.listarTodos(), List.of());
        Empleado actual = buscarEmpleado(todos, idEmpleado);
        if (actual == null) {
            throw new ExcepcionNegocio("El trabajador indicado no existe.");
        }
        validarDesactivacion(todos, actual, actorNormalizado);
        empleadoDao.cambiarActivo(idEmpleado, false);
        auditoria.empleadoDesactivado(actorNormalizado, idEmpleado, actual.getCorreo());
    }

    /**
     * Reactiva una cuenta desactivada sin tocar sus datos ni su historial.
     *
     * <p>La reactivación deja un evento de auditoría. La versión sin actor se
     * conserva por compatibilidad y registra al actor {@code sistema}.</p>
     */
    public void activarEmpleado(int idEmpleado) {
        activarEmpleado(idEmpleado, ACTOR_SISTEMA);
    }

    /** Reactiva una cuenta y audita quién lo hizo. */
    public void activarEmpleado(int idEmpleado, String actor) {
        List<Empleado> todos = Objects.requireNonNullElse(empleadoDao.listarTodos(), List.of());
        Empleado actual = buscarEmpleado(todos, idEmpleado);
        if (actual == null) {
            throw new ExcepcionNegocio("El trabajador indicado no existe.");
        }
        empleadoDao.cambiarActivo(idEmpleado, true);
        auditoria.empleadoReactivado(actor(actor), idEmpleado, actual.getCorreo());
    }

    /** Desactiva una cuenta conservando la fila y el historial (borrado lógico). */
    public void desactivarEmpleado(int idEmpleado) {
        eliminarEmpleado(idEmpleado);
    }

    /** Desactiva una cuenta indicando el actor responsable. */
    public void desactivarEmpleado(int idEmpleado, String actor) {
        eliminarEmpleado(idEmpleado, actor);
    }

    /**
     * Guarda común de la desactivación: ni la propia cuenta ni el último
     * administrador activo pueden quedar desactivados.
     */
    private void validarDesactivacion(List<Empleado> todos, Empleado actual, String actor) {
        if (actual == null) {
            return;
        }
        if (esMismoUsuario(actual.getCorreo(), actor)) {
            throw new ExcepcionNegocio(MENSAJE_AUTO_DESACTIVACION);
        }
        if (esAdministradorActivo(actual) && contarAdministradoresActivos(todos) <= 1) {
            throw new ExcepcionNegocio(MENSAJE_ULTIMO_ADMINISTRADOR);
        }
    }

    /**
     * Valida que una modificación no deje el sistema sin administradores ni
     * permita que un administrador se degrade a sí mismo.
     */
    private void validarCambioDeRolYEstado(List<Empleado> todos, Empleado actual,
            Empleado modificado, String actor) {
        if (actual == null) {
            return;
        }
        boolean seDesactiva = actual.isActivo() && !modificado.isActivo();
        boolean seDegrada = esAdministrador(actual.getRol())
                && !esAdministrador(modificado.getRol());
        if (esMismoUsuario(actual.getCorreo(), actor)) {
            if (seDesactiva) {
                throw new ExcepcionNegocio(MENSAJE_AUTO_DESACTIVACION);
            }
            if (seDegrada) {
                throw new ExcepcionNegocio(MENSAJE_AUTO_DEGRADACION);
            }
        }
        if (esAdministradorActivo(actual) && !esAdministradorActivo(modificado)
                && contarAdministradoresActivos(todos) <= 1) {
            throw new ExcepcionNegocio(MENSAJE_ULTIMO_ADMINISTRADOR);
        }
    }

    /**
     * Mantiene el evento genérico de modificación y agrega el evento específico
     * cuando el formulario cambia el estado activo de la cuenta.
     */
    private void auditarModificacion(String actor, Empleado actual, Empleado modificado) {
        auditoria.empleadoModificado(actor, modificado);
        if (actual == null || actual.isActivo() == modificado.isActivo()) {
            return;
        }
        if (modificado.isActivo()) {
            auditoria.empleadoReactivado(actor, modificado.getIdEmpleado(),
                    modificado.getCorreo());
        } else {
            auditoria.empleadoDesactivado(actor, modificado.getIdEmpleado(),
                    modificado.getCorreo());
        }
    }

    private Empleado buscarEmpleado(List<Empleado> empleados, int idEmpleado) {
        for (Empleado empleado : empleados) {
            if (empleado.getIdEmpleado() == idEmpleado) {
                return empleado;
            }
        }
        return null;
    }

    private static long contarAdministradoresActivos(List<Empleado> empleados) {
        return empleados.stream().filter(ServicioUsuarios::esAdministradorActivo).count();
    }

    private static boolean esAdministradorActivo(Empleado empleado) {
        return empleado != null && empleado.isActivo() && esAdministrador(empleado.getRol());
    }

    private static boolean esAdministrador(String rol) {
        return rol != null && ROL_ADMINISTRADOR.equalsIgnoreCase(rol.trim());
    }

    private static boolean esMismoUsuario(String correo, String actor) {
        return correo != null && !correo.isBlank()
                && normalizarCorreo(correo).equals(normalizarCorreo(actor));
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
