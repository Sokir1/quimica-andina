package cl.quimicaandina.asistencia.dao;

import cl.quimicaandina.asistencia.modelo.Turno;
import java.util.List;

/** Acceso a datos de turnos laborales (parametrizacion de horarios). */
public interface TurnoDao {

    List<Turno> listarTodos();

    /**
     * Turno asignado al empleado, o null si el empleado no existe o no tiene
     * turno. El servicio de asistencia usa este turno para calcular V5 y V6.
     */
    Turno buscarPorEmpleado(int idEmpleado);
}
