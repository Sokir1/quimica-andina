-- =====================================================================
-- V6 · Auditoría de eventos de acceso y administración
--
-- Registra quién inició sesión (o lo intentó) y quién creó, modificó o
-- desactivó un trabajador. No guarda contraseñas ni hashes: el detalle es
-- texto descriptivo y la aplicación lo recorta a las longitudes de columna.
--
-- Es una tabla append-only desde la aplicación: no se actualiza ni se borra
-- desde el código. La fecha la asigna la base con CURRENT_TIMESTAMP.
-- =====================================================================

CREATE TABLE auditoria_evento (
  id        BIGINT AUTO_INCREMENT PRIMARY KEY,
  actor     VARCHAR(120) NOT NULL,
  accion    VARCHAR(60)  NOT NULL,
  detalle   VARCHAR(500) NULL,
  creado_en TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
