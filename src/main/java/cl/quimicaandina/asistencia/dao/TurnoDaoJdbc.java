package cl.quimicaandina.asistencia.dao;

import cl.quimicaandina.asistencia.modelo.Turno;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** Implementacion JDBC de TurnoDao: evidencia la parametrizacion de horarios en BD. */
public class TurnoDaoJdbc implements TurnoDao {

    private static final String SQL_BASE =
            "SELECT t.id_turno, t.nombre_turno, t.hora_entrada, t.hora_salida FROM turno t";

    private static final String SQL_LISTAR = SQL_BASE + " ORDER BY t.id_turno";

    private static final String SQL_BUSCAR_POR_EMPLEADO =
            SQL_BASE + " JOIN empleado e ON e.id_turno = t.id_turno WHERE e.id_empleado = ?";

    @Override
    public List<Turno> listarTodos() {
        List<Turno> turnos = new ArrayList<>();
        try (Connection conexion = Conexion.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(SQL_LISTAR);
             ResultSet rs = sentencia.executeQuery()) {

            while (rs.next()) {
                turnos.add(mapear(rs));
            }
            return turnos;
        } catch (SQLException e) {
            throw new RuntimeException("Error al listar turnos: " + e.getMessage(), e);
        }
    }

    @Override
    public Turno buscarPorEmpleado(int idEmpleado) {
        try (Connection conexion = Conexion.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(SQL_BUSCAR_POR_EMPLEADO)) {
            sentencia.setInt(1, idEmpleado);
            try (ResultSet rs = sentencia.executeQuery()) {
                return rs.next() ? mapear(rs) : null;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al buscar el turno del empleado " + idEmpleado
                    + ": " + e.getMessage(), e);
        }
    }

    private Turno mapear(ResultSet rs) throws SQLException {
        Turno turno = new Turno();
        turno.setIdTurno(rs.getInt("id_turno"));
        turno.setNombreTurno(rs.getString("nombre_turno"));
        turno.setHoraEntrada(rs.getObject("hora_entrada", LocalTime.class));
        turno.setHoraSalida(rs.getObject("hora_salida", LocalTime.class));
        return turno;
    }
}
