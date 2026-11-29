-- =====================================================================
-- V3 · Índices, claves foráneas y reglas de integridad
--
-- Aporta lo que el código ya asume pero que V1 dejó fuera para que el
-- historial de migraciones muestre cada decisión de integridad:
--   * una sola marca de asistencia por empleado y día (UNIQUE);
--   * índices para los reportes y las relaciones N:1;
--   * claves foráneas con la misma semántica que el esquema histórico;
--   * CHECK de rangos que el servicio y los reportes dan por válidos.
--
-- Antes de aplicar esta migración sobre una base histórica conviene
-- comprobar que no haya datos que violen las reglas nuevas:
--
--   SELECT id_empleado, fecha, COUNT(*) FROM registro_asistencia
--   GROUP BY id_empleado, fecha HAVING COUNT(*) > 1;
--   SELECT * FROM turno WHERE hora_salida <= hora_entrada;
--   SELECT * FROM registro_asistencia
--   WHERE hora_salida IS NOT NULL AND hora_salida <= hora_entrada;
--   SELECT * FROM empleado WHERE activo NOT IN (0, 1);
--
-- Si alguna consulta devuelve filas, hay que corregirlas antes de aplicar
-- V3: Flyway detendrá la migración y dejará la versión marcada como fallida.
-- =====================================================================

-- Índices de apoyo para las relaciones con area/turno.
CREATE INDEX idx_empleado_area  ON empleado (id_area);
CREATE INDEX idx_empleado_turno ON empleado (id_turno);

-- V1: una fila por empleado y fecha. El UNIQUE también sirve como índice
-- para buscar la marca del día; el índice de fecha cubre los reportes que
-- agregan por día.
CREATE UNIQUE INDEX uk_registro_empleado_fecha
    ON registro_asistencia (id_empleado, fecha);
CREATE INDEX idx_registro_fecha ON registro_asistencia (fecha);

-- Claves foráneas (misma semántica que el esquema histórico).
ALTER TABLE empleado
    ADD CONSTRAINT fk_empleado_area
        FOREIGN KEY (id_area) REFERENCES area (id_area),
    ADD CONSTRAINT fk_empleado_turno
        FOREIGN KEY (id_turno) REFERENCES turno (id_turno);

ALTER TABLE registro_asistencia
    ADD CONSTRAINT fk_registro_empleado
        FOREIGN KEY (id_empleado) REFERENCES empleado (id_empleado)
        ON DELETE RESTRICT ON UPDATE CASCADE;

-- CHECK que el código ya asume.
ALTER TABLE turno
    ADD CONSTRAINT chk_turno_horario CHECK (hora_salida > hora_entrada);

ALTER TABLE registro_asistencia
    ADD CONSTRAINT chk_registro_horario
        CHECK (hora_salida IS NULL OR hora_salida > hora_entrada);

ALTER TABLE empleado
    ADD CONSTRAINT chk_empleado_activo CHECK (activo IN (0, 1));

-- La regla V4 (sin marcaciones en fin de semana) queda en la capa de
-- servicio, no en la base: es una política laboral que podría cambiar
-- (por ejemplo, turnos de fin de semana) sin reescribir el historial.
