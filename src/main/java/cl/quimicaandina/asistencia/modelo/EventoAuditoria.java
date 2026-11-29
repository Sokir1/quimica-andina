package cl.quimicaandina.asistencia.modelo;

/**
 * Evento inmutable de la bitácora de auditoría.
 *
 * <p>La fecha de creación la asigna la base de datos con
 * {@code CURRENT_TIMESTAMP}; la aplicación solo envía actor, acción y detalle.
 * Nunca se guardan contraseñas ni hashes en el detalle.</p>
 */
public record EventoAuditoria(String actor, String accion, String detalle) {
}
