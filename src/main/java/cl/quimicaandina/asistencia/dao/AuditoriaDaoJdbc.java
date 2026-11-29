package cl.quimicaandina.asistencia.dao;

import cl.quimicaandina.asistencia.modelo.EventoAuditoria;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

/** Implementación JDBC de {@link AuditoriaDao}. */
public class AuditoriaDaoJdbc implements AuditoriaDao {

    private static final String SQL_INSERT =
            "INSERT INTO auditoria_evento (actor, accion, detalle) VALUES (?, ?, ?)";

    @Override
    public void registrar(EventoAuditoria evento) {
        try (Connection conexion = Conexion.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(SQL_INSERT)) {
            sentencia.setString(1, evento.actor());
            sentencia.setString(2, evento.accion());
            sentencia.setString(3, evento.detalle());
            sentencia.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException(
                    "Error al registrar el evento de auditoría: " + e.getMessage(), e);
        }
    }
}
