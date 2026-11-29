package cl.quimicaandina.asistencia.dao;

import cl.quimicaandina.asistencia.modelo.Feriado;
import java.time.LocalDate;
import java.util.List;

/** Acceso a datos del calendario de feriados. */
public interface FeriadoDao {

    /** Feriado registrado para la fecha indicada, o null si es un dia habil. */
    Feriado buscarPorFecha(LocalDate fecha);

    /** Feriados registrados, ordenados por fecha ascendente. */
    List<Feriado> listarTodos();
}
