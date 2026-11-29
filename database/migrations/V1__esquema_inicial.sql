-- =====================================================================
-- V1 · Esquema inicial
-- Base de datos: sistema_asistencia (MariaDB 11.4, InnoDB, utf8mb4).
--
-- Normalización (3FN):
--   * area y turno separan catálogos repetitivos.
--   * empleado referencia area/turno por FK (relación N:1).
--   * registro_asistencia guarda UNA fila por empleado y día; la
--     restricción UNIQUE se agrega en V3.
--
-- Las claves foráneas, los índices secundarios y los CHECK se agregan en
-- V3 para que el historial refleje cada decisión de integridad. Flyway
-- ejecuta V1..V4 en orden; no editar una migración ya aplicada.
-- =====================================================================

-- ------------------------- TABLA AREA --------------------------------
CREATE TABLE area (
  id_area     INT AUTO_INCREMENT PRIMARY KEY,
  nombre_area VARCHAR(50) NOT NULL UNIQUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ------------------------- TABLA TURNO -------------------------------
-- Parametrización de horarios: cada empleado tiene su propio turno.
CREATE TABLE turno (
  id_turno     INT AUTO_INCREMENT PRIMARY KEY,
  nombre_turno VARCHAR(40) NOT NULL UNIQUE,
  hora_entrada TIME NOT NULL,
  hora_salida  TIME NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ------------------------ TABLA EMPLEADO -----------------------------
-- 'activo' permite eliminación lógica (GU-03) preservando el historial
-- de asistencia: nunca se borra físicamente un empleado con registros.
--
-- La clave se guarda como hash. En esta versión inicial el esquema solo
-- admitía SHA-256 (64 caracteres hexadecimales); V2 amplía la columna
-- para el formato PBKDF2 que usa la aplicación.
CREATE TABLE empleado (
  id_empleado        INT AUTO_INCREMENT PRIMARY KEY,
  run                VARCHAR(12)  NOT NULL UNIQUE COMMENT 'RUN chileno con dígito verificador',
  nombres            VARCHAR(60)  NOT NULL,
  apellidos          VARCHAR(60)  NOT NULL,
  correo             VARCHAR(100) NOT NULL UNIQUE COMMENT 'correo de login',
  clave              VARCHAR(64)  NOT NULL COMMENT 'SHA-256 hex (histórico); V2 la amplía a PBKDF2',
  telefono           VARCHAR(20)  NULL,
  cargo              VARCHAR(50)  NOT NULL,
  fecha_contratacion DATE         NOT NULL,
  id_turno           INT          NOT NULL,
  id_area            INT          NOT NULL,
  rol                ENUM('ADMINISTRADOR','EMPLEADO') NOT NULL DEFAULT 'EMPLEADO',
  activo             TINYINT(1)   NOT NULL DEFAULT 1
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ------------------- TABLA REGISTRO_ASISTENCIA -----------------------
-- Transaccional: una fila por empleado y día. hora_salida NULL = aún no
-- marca su salida (o la olvidó). El UNIQUE que impide la doble marca
-- diaria se agrega en V3.
CREATE TABLE registro_asistencia (
  id_registro    INT AUTO_INCREMENT PRIMARY KEY,
  id_empleado    INT      NOT NULL,
  fecha          DATE     NOT NULL,
  hora_entrada   TIME     NOT NULL,
  hora_salida    TIME     NULL,
  estado_entrada ENUM('PUNTUAL','ATRASADA')  NOT NULL,
  estado_salida  ENUM('NORMAL','ANTICIPADA') NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ========================= VISTAS (reportes) =========================
-- Reporte de entradas atrasadas (regla fija del caso: después de 09:30).
CREATE VIEW vw_reporte_atrasos AS
SELECT e.id_empleado, e.run, CONCAT(e.nombres, ' ', e.apellidos) AS empleado,
       r.fecha, r.hora_entrada, t.nombre_turno, t.hora_entrada AS hora_turno
FROM registro_asistencia r
JOIN empleado e ON e.id_empleado = r.id_empleado
JOIN turno t    ON t.id_turno    = e.id_turno
WHERE r.estado_entrada = 'ATRASADA' AND e.activo = 1;

-- Reporte de salidas anticipadas (regla fija del caso: antes de 17:30).
CREATE VIEW vw_reporte_salidas_anticipadas AS
SELECT e.id_empleado, e.run, CONCAT(e.nombres, ' ', e.apellidos) AS empleado,
       r.fecha, r.hora_salida, t.nombre_turno, t.hora_salida AS hora_turno
FROM registro_asistencia r
JOIN empleado e ON e.id_empleado = r.id_empleado
JOIN turno t    ON t.id_turno    = e.id_turno
WHERE r.estado_salida = 'ANTICIPADA' AND e.activo = 1;

-- Resumen por trabajador: días registrados, atrasos, anticipadas, olvidos.
CREATE VIEW vw_resumen_asistencia AS
SELECT e.id_empleado, e.run, CONCAT(e.nombres, ' ', e.apellidos) AS empleado,
       a.nombre_area, t.nombre_turno,
       COUNT(r.id_registro)                 AS dias_registrados,
       SUM(r.estado_entrada = 'ATRASADA')   AS entradas_atrasadas,
       SUM(r.estado_salida  = 'ANTICIPADA') AS salidas_anticipadas,
       SUM(r.hora_salida IS NULL)           AS salidas_sin_marcar
FROM empleado e
LEFT JOIN registro_asistencia r ON r.id_empleado = e.id_empleado
LEFT JOIN area  a ON a.id_area  = e.id_area
LEFT JOIN turno t ON t.id_turno = e.id_turno
WHERE e.activo = 1
GROUP BY e.id_empleado, e.run, empleado, a.nombre_area, t.nombre_turno;
