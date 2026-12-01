package cl.quimicaandina.asistencia.dao;

import cl.quimicaandina.asistencia.modelo.Empleado;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Implementacion JDBC de EmpleadoDao.
 *
 * <p>La clave viaja como hash PBKDF2 o como SHA-256 heredado; la verificacion
 * y la migracion de formato son responsabilidad de {@code ServicioUsuarios}
 * con {@code PasswordUtil}. El DAO nunca compara claves en claro.</p>
 */
public class EmpleadoDaoJdbc implements EmpleadoDao {

    private static final String SQL_BASE =
            "SELECT id_empleado, run, nombres, apellidos, correo, clave, telefono, cargo, "
            + "fecha_contratacion, id_turno, id_area, rol, activo FROM empleado";

    private static final String SQL_LISTAR =
            "SELECT e.id_empleado, e.run, e.nombres, e.apellidos, e.correo, e.clave, e.telefono, "
            + "e.cargo, e.fecha_contratacion, e.id_turno, e.id_area, e.rol, e.activo, "
            + "a.nombre_area AS nombre_area, t.nombre_turno AS nombre_turno "
            + "FROM empleado e "
            + "JOIN area a ON a.id_area = e.id_area "
            + "JOIN turno t ON t.id_turno = e.id_turno "
            + "ORDER BY e.apellidos, e.nombres";

    @Override
    public Empleado buscarPorCorreo(String correo) {
        try (Connection conexion = Conexion.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(SQL_BASE + " WHERE correo = ?")) {
            sentencia.setString(1, correo);
            try (ResultSet rs = sentencia.executeQuery()) {
                return rs.next() ? mapearBase(rs) : null;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al buscar empleado por correo: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean existeCorreo(String correo, int idExcluir) {
        return existe("correo", correo, idExcluir);
    }

    @Override
    public boolean existeRun(String run, int idExcluir) {
        return existe("run", run, idExcluir);
    }

    private boolean existe(String columna, String valor, int idExcluir) {
        String sql = "SELECT COUNT(*) FROM empleado WHERE " + columna + " = ? AND id_empleado <> ?";
        try (Connection conexion = Conexion.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setString(1, valor);
            sentencia.setInt(2, idExcluir);
            try (ResultSet rs = sentencia.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al verificar unicidad de " + columna + ": " + e.getMessage(), e);
        }
    }

    @Override
    public void crear(Empleado empleado) {
        String sql = "INSERT INTO empleado (run, nombres, apellidos, correo, clave, telefono, cargo, "
                + "fecha_contratacion, id_turno, id_area, rol, activo) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)";
        try (Connection conexion = Conexion.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            asignarParametrosCreacion(sentencia, empleado);
            sentencia.executeUpdate();
        } catch (SQLException e) {
            if (esViolacionDeIntegridad(e)) {
                // La carrera entre dos altas concurrentes esquiva la validacion
                // previa del servicio; el UNIQUE de correo/RUN sigue siendo una
                // regla de negocio y no una caida de conexion.
                throw new cl.quimicaandina.asistencia.servicio.ExcepcionNegocio(
                        "El correo o RUN ya está registrado por otro trabajador.", e);
            }
            throw new RuntimeException("Error al crear el trabajador: " + e.getMessage(), e);
        }
    }

    @Override
    public void modificar(Empleado empleado) {
        // Deuda #13: activo forma parte del UPDATE para que la casilla del
        // formulario persista y para permitir reactivar sin otro metodo.
        // La clave no se toca: actualizarClave la administra por separado.
        String sql = "UPDATE empleado SET run=?, nombres=?, apellidos=?, correo=?, telefono=?, cargo=?, "
                + "fecha_contratacion=?, id_turno=?, id_area=?, rol=?, activo=? WHERE id_empleado=?";
        try (Connection conexion = Conexion.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            asignarParametrosModificacion(sentencia, empleado);
            sentencia.executeUpdate();
        } catch (SQLException e) {
            if (esViolacionDeIntegridad(e)) {
                throw new cl.quimicaandina.asistencia.servicio.ExcepcionNegocio(
                        "El correo o RUN ya está registrado por otro trabajador.", e);
            }
            throw new RuntimeException("Error al modificar el trabajador: " + e.getMessage(), e);
        }
    }

    @Override
    public void actualizarClave(int idEmpleado, String claveHash) {
        String sql = "UPDATE empleado SET clave=? WHERE id_empleado=?";
        try (Connection conexion = Conexion.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setString(1, claveHash);
            sentencia.setInt(2, idEmpleado);
            sentencia.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error al actualizar la clave: " + e.getMessage(), e);
        }
    }

    @Override
    public void cambiarActivo(int idEmpleado, boolean activo) {
        String sql = "UPDATE empleado SET activo=? WHERE id_empleado=?";
        try (Connection conexion = Conexion.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, activo ? 1 : 0);
            sentencia.setInt(2, idEmpleado);
            sentencia.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error al cambiar el estado del trabajador: " + e.getMessage(), e);
        }
    }

    @Override
    public List<Empleado> listarTodos() {
        List<Empleado> empleados = new ArrayList<>();
        try (Connection conexion = Conexion.getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(SQL_LISTAR);
             ResultSet rs = sentencia.executeQuery()) {

            while (rs.next()) {
                Empleado empleado = mapearBase(rs);
                empleado.setNombreArea(rs.getString("nombre_area"));
                empleado.setNombreTurno(rs.getString("nombre_turno"));
                empleados.add(empleado);
            }
            return empleados;
        } catch (SQLException e) {
            throw new RuntimeException("Error al listar trabajadores: " + e.getMessage(), e);
        }
    }

    private void asignarParametrosCreacion(PreparedStatement sentencia, Empleado empleado)
            throws SQLException {
        sentencia.setString(1, empleado.getRun());
        sentencia.setString(2, empleado.getNombres());
        sentencia.setString(3, empleado.getApellidos());
        sentencia.setString(4, empleado.getCorreo());
        sentencia.setString(5, empleado.getClave());
        sentencia.setString(6, valorVacioACero(empleado.getTelefono()));
        sentencia.setString(7, valorVacioACero(empleado.getCargo()));
        sentencia.setDate(8, fechaContratacion(empleado));
        sentencia.setInt(9, empleado.getIdTurno());
        sentencia.setInt(10, empleado.getIdArea());
        sentencia.setString(11, empleado.getRol());
        sentencia.setInt(12, empleado.isActivo() ? 1 : 0);
    }

    private void asignarParametrosModificacion(PreparedStatement sentencia, Empleado empleado)
            throws SQLException {
        sentencia.setString(1, empleado.getRun());
        sentencia.setString(2, empleado.getNombres());
        sentencia.setString(3, empleado.getApellidos());
        sentencia.setString(4, empleado.getCorreo());
        sentencia.setString(5, valorVacioACero(empleado.getTelefono()));
        sentencia.setString(6, valorVacioACero(empleado.getCargo()));
        sentencia.setDate(7, fechaContratacion(empleado));
        sentencia.setInt(8, empleado.getIdTurno());
        sentencia.setInt(9, empleado.getIdArea());
        sentencia.setString(10, empleado.getRol());
        sentencia.setInt(11, empleado.isActivo() ? 1 : 0);
        sentencia.setInt(12, empleado.getIdEmpleado());
    }

    private java.sql.Date fechaContratacion(Empleado empleado) {
        LocalDate fecha = empleado.getFechaContratacion() != null
                ? empleado.getFechaContratacion()
                : LocalDate.now();
        return java.sql.Date.valueOf(fecha);
    }

    private String valorVacioACero(String texto) {
        return (texto == null || texto.isBlank()) ? "" : texto.trim();
    }

    /**
     * Indica si el error corresponde a una violacion de clave unica (UNIQUE),
     * sin confundirlo con claves foraneas (23506 en H2, 1452 en MariaDB) ni
     * restricciones NOT NULL (1048).
     */
    private static boolean esViolacionDeIntegridad(SQLException e) {
        String estado = e.getSQLState();
        if ("23505".equals(estado)) {
            return true;
        }
        return "23000".equals(estado) && e.getErrorCode() == 1062;
    }

    private Empleado mapearBase(ResultSet rs) throws SQLException {
        Empleado empleado = new Empleado();
        empleado.setIdEmpleado(rs.getInt("id_empleado"));
        empleado.setRun(rs.getString("run"));
        empleado.setNombres(rs.getString("nombres"));
        empleado.setApellidos(rs.getString("apellidos"));
        empleado.setCorreo(rs.getString("correo"));
        empleado.setClave(rs.getString("clave"));
        empleado.setTelefono(rs.getString("telefono"));
        empleado.setCargo(rs.getString("cargo"));
        java.sql.Date fecha = rs.getDate("fecha_contratacion");
        empleado.setFechaContratacion(fecha != null ? fecha.toLocalDate() : null);
        empleado.setIdTurno(rs.getInt("id_turno"));
        empleado.setIdArea(rs.getInt("id_area"));
        empleado.setRol(rs.getString("rol"));
        empleado.setActivo(rs.getBoolean("activo"));
        return empleado;
    }
}
