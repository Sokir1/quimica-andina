package cl.quimicaandina.asistencia.dao;

import cl.quimicaandina.asistencia.modelo.Feriado;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Implementacion JDBC de FeriadoDao sobre la tabla feriado creada por la migracion V5. */
public class FeriadoDaoJdbc implements FeriadoDao {

    private static final String SQL_BASE = "SELECT id, fecha, descripcion FROM feriado";

    @Override
    public Feriado buscarPorFecha(LocalDate fecha) {
        Objects.requireNonNull(fecha, "La fecha es obligatoria.");
        try (Connection conexion = Conexion.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(
                     SQL_BASE + " WHERE fecha = ?")) {
            sentencia.setDate(1, java.sql.Date.valueOf(fecha));
            try (ResultSet rs = sentencia.executeQuery()) {
                return rs.next() ? mapear(rs) : null;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al buscar el feriado del " + fecha + ": "
                    + e.getMessage(), e);
        }
    }

    @Override
    public List<Feriado> listarTodos() {
        List<Feriado> feriados = new ArrayList<>();
        try (Connection conexion = Conexion.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(
                     SQL_BASE + " ORDER BY fecha");
             ResultSet rs = sentencia.executeQuery()) {

            while (rs.next()) {
                feriados.add(mapear(rs));
            }
            return feriados;
        } catch (SQLException e) {
            throw new RuntimeException("Error al listar los feriados: " + e.getMessage(), e);
        }
    }

    private Feriado mapear(ResultSet rs) throws SQLException {
        Feriado feriado = new Feriado();
        feriado.setId(rs.getInt("id"));
        feriado.setFecha(rs.getDate("fecha").toLocalDate());
        feriado.setDescripcion(rs.getString("descripcion"));
        return feriado;
    }
}
