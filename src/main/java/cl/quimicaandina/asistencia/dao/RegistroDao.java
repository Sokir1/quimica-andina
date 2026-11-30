package cl.quimicaandina.asistencia.dao;

import cl.quimicaandina.asistencia.modelo.RegistroAsistencia;
import cl.quimicaandina.asistencia.modelo.ResultadoTabla;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Acceso a datos de registros de asistencia y reportes. */
public interface RegistroDao {

    /** Registro del empleado para la fecha indicada, o null si no existe. */
    RegistroAsistencia buscarPorEmpleadoYFecha(int idEmpleado, LocalDate fecha);

    /** Inserta la marcacion de entrada (hora_salida queda NULL). */
    void insertarEntrada(int idEmpleado, LocalDate fecha, LocalTime horaEntrada, String estadoEntrada);

    /** Actualiza hora y estado de salida del registro del dia. */
    void registrarSalida(int idEmpleado, LocalDate fecha, LocalTime horaSalida, String estadoSalida);

    /**
     * Ejecuta una consulta SELECT de reportes y devuelve columnas + filas.
     *
     * <p>Se conserva para las pruebas históricas del DAO; el código nuevo usa
     * {@link #consultaTabla(String, List)} a través de los métodos tipados de
     * {@code ServicioReportes}.</p>
     */
    ResultadoTabla consultaTabla(String sql);

    /**
     * Ejecuta una consulta SELECT con parámetros posicionales ({@code ?}).
     *
     * <p>El método tiene una implementación por defecto para no romper dobles de
     * prueba que solo implementan la consulta sin parámetros; las
     * implementaciones reales deben sobrescribirlo.</p>
     */
    default ResultadoTabla consultaTabla(String sql, List<Object> parametros) {
        throw new UnsupportedOperationException(
                "Esta implementación de RegistroDao no admite consultas parametrizadas.");
    }

    /** Eliminación física restringida, usada por las pruebas de integración. */
    int eliminarPorEmpleadoYFecha(int idEmpleado, LocalDate fecha);
}
