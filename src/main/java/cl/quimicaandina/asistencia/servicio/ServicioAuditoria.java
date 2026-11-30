package cl.quimicaandina.asistencia.servicio;

import cl.quimicaandina.asistencia.dao.AuditoriaDao;
import cl.quimicaandina.asistencia.dao.AuditoriaDaoJdbc;
import cl.quimicaandina.asistencia.dao.Conexion;
import cl.quimicaandina.asistencia.modelo.Empleado;
import cl.quimicaandina.asistencia.modelo.EventoAuditoria;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Registro de eventos de seguridad y de administración de personas.
 *
 * <p>Fuera de una transacción la auditoría es de mejor esfuerzo: si la tabla no
 * está disponible o la escritura falla, se registra una advertencia en el log y
 * la operación de negocio continúa. Así una migración pendiente no deja a nadie
 * sin poder iniciar sesión ni administrar empleados. El actor se recorta a las
 * columnas de {@code auditoria_evento} para no perder eventos por datos
 * largos.</p>
 *
 * <p>Dentro de una transacción explícita el fallo sí se propaga: quien abrió la
 * transacción revierte la escritura de negocio y el evento no queda huérfano.
 * Ese es el caso de la migración de hash del login, donde el hash nuevo y su
 * evento deben confirmarse juntos.</p>
 */
public class ServicioAuditoria {

    public static final String ACCION_LOGIN_EXITOSO = "LOGIN_EXITOSO";
    public static final String ACCION_LOGIN_FALLIDO = "LOGIN_FALLIDO";
    public static final String ACCION_EMPLEADO_CREADO = "EMPLEADO_CREADO";
    public static final String ACCION_EMPLEADO_MODIFICADO = "EMPLEADO_MODIFICADO";
    public static final String ACCION_EMPLEADO_DESACTIVADO = "EMPLEADO_DESACTIVADO";
    public static final String ACCION_EMPLEADO_REACTIVADO = "EMPLEADO_REACTIVADO";

    private static final int MAX_ACTOR = 120;
    private static final int MAX_ACCION = 60;
    private static final int MAX_DETALLE = 500;
    private static final String ACTOR_DESCONOCIDO = "sistema";

    private static final Logger LOG = LoggerFactory.getLogger(ServicioAuditoria.class);

    private final AuditoriaDao auditoriaDao;

    /** Constructor de producción. */
    public ServicioAuditoria() {
        this(new AuditoriaDaoJdbc());
    }

    /** Constructor para pruebas. */
    public ServicioAuditoria(AuditoriaDao auditoriaDao) {
        this.auditoriaDao = Objects.requireNonNull(auditoriaDao, "auditoriaDao");
    }

    /** Registra un evento; nunca propaga errores fuera de una transacción. */
    public void registrar(String actor, String accion, String detalle) {
        EventoAuditoria evento = new EventoAuditoria(
                recortar(actor, MAX_ACTOR, ACTOR_DESCONOCIDO),
                recortar(accion, MAX_ACCION, "EVENTO"),
                recortar(detalle, MAX_DETALLE, null));
        try {
            auditoriaDao.registrar(evento);
        } catch (RuntimeException e) {
            if (Conexion.transaccionActiva()) {
                // Dentro de una transacción el evento forma parte de la
                // operación: se propaga para que el rollback lo revierta todo.
                throw e;
            }
            LOG.warn("No se pudo registrar el evento de auditoría '{}': {}",
                    evento.accion(), e.getMessage());
            LOG.debug("Detalle del fallo de auditoría", e);
        }
    }

    /** Inicio de sesión correcto; el actor es el correo autenticado. */
    public void loginExitoso(String correo, String rol) {
        registrar(correo, ACCION_LOGIN_EXITOSO, "Rol " + valor(rol));
    }

    /** Intento fallido; el motivo queda solo en la bitácora, no en la UI. */
    public void loginFallido(String correo, String motivo) {
        registrar(correo, ACCION_LOGIN_FALLIDO, motivo);
    }

    /** Alta de un trabajador por parte de un administrador. */
    public void empleadoCreado(String actor, Empleado empleado) {
        registrar(actor, ACCION_EMPLEADO_CREADO, detalleEmpleado(empleado));
    }

    /** Modificación de datos, rol, área o turno de un trabajador. */
    public void empleadoModificado(String actor, Empleado empleado) {
        registrar(actor, ACCION_EMPLEADO_MODIFICADO, detalleEmpleado(empleado));
    }

    /** Borrado lógico de un trabajador. */
    public void empleadoDesactivado(String actor, int idEmpleado, String correo) {
        registrar(actor, ACCION_EMPLEADO_DESACTIVADO, detalleEstado(idEmpleado, correo));
    }

    /** Reactivación de un trabajador previamente desactivado. */
    public void empleadoReactivado(String actor, int idEmpleado, String correo) {
        registrar(actor, ACCION_EMPLEADO_REACTIVADO, detalleEstado(idEmpleado, correo));
    }

    private static String detalleEstado(int idEmpleado, String correo) {
        return "id=" + idEmpleado + "; correo=" + valor(correo);
    }

    private static String detalleEmpleado(Empleado empleado) {
        return "id=" + empleado.getIdEmpleado()
                + "; run=" + valor(empleado.getRun())
                + "; correo=" + valor(empleado.getCorreo())
                + "; rol=" + valor(empleado.getRol())
                + "; area=" + empleado.getIdArea()
                + "; turno=" + empleado.getIdTurno();
    }

    private static String valor(String texto) {
        return texto == null ? "" : texto;
    }

    private static String recortar(String texto, int maximo, String porDefecto) {
        String limpio = texto == null ? "" : texto.trim();
        if (limpio.isEmpty()) {
            return porDefecto;
        }
        return limpio.length() <= maximo ? limpio : limpio.substring(0, maximo);
    }
}
