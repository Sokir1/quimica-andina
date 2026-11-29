package cl.quimicaandina.asistencia.dao;

import cl.quimicaandina.asistencia.modelo.EventoAuditoria;

/** Persistencia de la bitácora de auditoría. */
public interface AuditoriaDao {

    /** Inserta un evento; la fecha de creación la completa la base de datos. */
    void registrar(EventoAuditoria evento);
}
