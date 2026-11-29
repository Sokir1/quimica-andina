-- =====================================================================
-- V5 · Calendario de feriados
--
-- Deuda #8 (calendario incompleto): incorpora la tabla feriado para que el
-- servicio rechace marcaciones en dias feriados. La regla V4 (fin de semana)
-- sigue viviendo en la capa de servicio.
--
-- La fecha es UNIQUE para impedir feriados duplicados. Las filas son datos
-- ficticios de demostración para el año 2026; en una instalación real se
-- reemplazan o amplían con el calendario oficial de cada año.
--
-- El snapshot manual database/schema-demo.sql se regenera concatenando esta
-- migración después de V1..V4.
-- =====================================================================

CREATE TABLE feriado (
  id          INT AUTO_INCREMENT PRIMARY KEY,
  fecha       DATE         NOT NULL UNIQUE,
  descripcion VARCHAR(120) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO feriado (fecha, descripcion) VALUES
  ('2026-01-01', 'Año Nuevo'),
  ('2026-04-03', 'Viernes Santo'),
  ('2026-04-04', 'Sábado Santo'),
  ('2026-05-01', 'Día Nacional del Trabajo'),
  ('2026-05-21', 'Día de las Glorias Navales'),
  ('2026-06-21', 'Día Nacional de los Pueblos Indígenas'),
  ('2026-06-29', 'San Pedro y San Pablo'),
  ('2026-07-16', 'Día de la Virgen del Carmen'),
  ('2026-08-15', 'Asunción de la Virgen'),
  ('2026-09-18', 'Independencia Nacional'),
  ('2026-09-19', 'Día de las Glorias del Ejército'),
  ('2026-10-12', 'Encuentro de Dos Mundos'),
  ('2026-10-31', 'Día de las Iglesias Evangélicas y Protestantes'),
  ('2026-11-01', 'Todos los Santos'),
  ('2026-12-08', 'Inmaculada Concepción'),
  ('2026-12-25', 'Navidad');
