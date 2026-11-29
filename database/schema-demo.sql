-- =====================================================================
-- SNAPSHOT del esquema final · Sistema de asistencia Química Andina
--
-- GENERADO a partir de database/migrations/V1..V6. No editar a mano:
-- los cambios se hacen en una migración nueva y luego se regenera este
-- archivo. Flyway NO usa este snapshot; es solo para importar la base
-- completa en herramientas como DBeaver o HeidiSQL.
--
-- Incluye esquema, vistas y datos ficticios de demostración. Los RUN son
-- inventados y los correos usan example.com. Clave demo: demo12345.
--
-- Uso: importar en una instancia de MariaDB SIN una base sistema_asistencia
-- previa. No elimina bases existentes.
-- =====================================================================

SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS sistema_asistencia
  CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE sistema_asistencia;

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

-- =====================================================================
-- V2 · Longitud de la clave para PBKDF2
--
-- Contenido equivalente a database/migrations/001_password_length.sql
-- (migración histórica que se aplicaba a mano). La aplicación migró de
-- SHA-256 a PBKDF2 y el hash resultante no cabe en VARCHAR(64).
--
-- No lleva USE: Flyway se conecta directamente a la base configurada en
-- DB_URL. Conserva todos los datos y es segura de aplicar una sola vez.
-- =====================================================================

ALTER TABLE empleado MODIFY clave VARCHAR(255) NOT NULL;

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

-- =====================================================================
-- V4 · Datos de demostración
--
-- Solo datos ficticios: 3 áreas, 4 turnos y 25 empleados. No hay personas,
-- RUT, correos ni teléfonos reales. Los RUT usan el bloque 90.000.xxx y
-- llevan dígito verificador calculado con el algoritmo chileno módulo 11,
-- pero no corresponden a RUN emitidos.
--
-- Cuentas de demostración (misma clave para todas: demo12345):
--   admin@example.com       → ADMINISTRADOR
--   empleado01@example.com  → EMPLEADO
--
-- La clave se guarda como SHA-256 histórico; PasswordUtil la reconoce y,
-- al iniciar sesión, la reemplaza por PBKDF2 (por eso V2 amplió la columna).
--
-- No se siembran registros de asistencia: la aplicación debe empezar con
-- los reportes vacíos y las marcas se generan usando el flujo real.
-- =====================================================================

INSERT INTO area (id_area, nombre_area) VALUES
  (1, 'Ventas'),
  (2, 'Bodega'),
  (3, 'Administración');

INSERT INTO turno (id_turno, nombre_turno, hora_entrada, hora_salida) VALUES
  (1, 'Mañana temprano', '07:00:00', '16:00:00'),
  (2, 'Mañana estándar', '08:30:00', '17:30:00'),
  (3, 'Medio día',       '09:00:00', '18:00:00'),
  (4, 'Tarde',           '12:00:00', '20:00:00');

INSERT INTO empleado
  (id_empleado, run, nombres, apellidos, correo, clave, telefono, cargo,
   fecha_contratacion, id_turno, id_area, rol, activo)
VALUES
  (1, '90.000.001-4', 'Andrés', 'Soto', 'admin@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Administrador del Sistema', '2019-04-22', 2, 3, 'ADMINISTRADOR', 1),
  (2, '90.000.002-2', 'Camila', 'Rojas', 'empleado01@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Vendedora', '2020-06-27', 1, 1, 'EMPLEADO', 1),
  (3, '90.000.003-0', 'Mateo', 'González', 'empleado02@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Vendedor', '2021-01-08', 2, 1, 'EMPLEADO', 1),
  (4, '90.000.004-9', 'Valentina', 'Muñoz', 'empleado03@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Supervisora de Ventas', '2022-01-26', 2, 1, 'EMPLEADO', 1),
  (5, '90.000.005-7', 'Benjamín', 'Díaz', 'empleado04@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Vendedor', '2023-06-13', 3, 1, 'EMPLEADO', 1),
  (6, '90.000.006-5', 'Sofía', 'Contreras', 'empleado05@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Vendedora', '2024-05-03', 1, 1, 'EMPLEADO', 1),
  (7, '90.000.007-3', 'Diego', 'Sepúlveda', 'empleado06@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Supervisor de Ventas', '2019-04-19', 2, 1, 'EMPLEADO', 1),
  (8, '90.000.008-1', 'Antonia', 'Fuentes', 'empleado07@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Vendedora', '2020-12-11', 2, 1, 'EMPLEADO', 1),
  (9, '90.000.009-K', 'Lucas', 'Herrera', 'empleado08@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Vendedor', '2021-04-21', 3, 1, 'EMPLEADO', 1),
  (10, '90.000.010-3', 'Martina', 'Cortés', 'empleado09@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Vendedora', '2022-08-13', 1, 1, 'EMPLEADO', 1),
  (11, '90.000.011-1', 'José', 'Rivas', 'empleado10@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Operario de Bodega', '2023-11-15', 1, 2, 'EMPLEADO', 1),
  (12, '90.000.012-K', 'Florencia', 'Vega', 'empleado11@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Operaria de Bodega', '2024-03-09', 2, 2, 'EMPLEADO', 1),
  (13, '90.000.013-8', 'Nicolás', 'Paredes', 'empleado12@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Operario de Bodega', '2019-03-08', 2, 2, 'EMPLEADO', 1),
  (14, '90.000.014-6', 'Javiera', 'Castillo', 'empleado13@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Operaria de Bodega', '2020-12-18', 3, 2, 'EMPLEADO', 1),
  (15, '90.000.015-4', 'Tomás', 'Espinoza', 'empleado14@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Operario de Bodega', '2021-09-09', 1, 2, 'EMPLEADO', 1),
  (16, '90.000.016-2', 'Constanza', 'Silva', 'empleado15@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Jefa de Bodega', '2022-12-19', 2, 2, 'EMPLEADO', 1),
  (17, '90.000.017-0', 'Vicente', 'Morales', 'empleado16@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Jefe de Bodega', '2023-07-19', 2, 2, 'EMPLEADO', 1),
  (18, '90.000.018-9', 'Daniela', 'Navarro', 'empleado17@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Operaria de Bodega', '2024-07-12', 3, 2, 'EMPLEADO', 1),
  (19, '90.000.019-7', 'Sebastián', 'Araya', 'empleado18@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Analista Administrativo', '2019-04-05', 1, 3, 'EMPLEADO', 1),
  (20, '90.000.020-0', 'Isidora', 'Campos', 'empleado19@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Secretaria Administrativa', '2020-09-16', 2, 3, 'EMPLEADO', 1),
  (21, '90.000.021-9', 'Felipe', 'Reyes', 'empleado20@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Asistente de Contabilidad', '2021-02-25', 2, 3, 'EMPLEADO', 1),
  (22, '90.000.022-7', 'Catalina', 'Pizarro', 'empleado21@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Secretaria Administrativa', '2022-01-28', 3, 3, 'EMPLEADO', 1),
  (23, '90.000.023-5', 'Ignacio', 'Salinas', 'empleado22@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Analista Administrativo', '2023-02-05', 1, 3, 'EMPLEADO', 1),
  (24, '90.000.024-3', 'Fernanda', 'Leiva', 'empleado23@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Analista Administrativa', '2024-11-06', 4, 3, 'EMPLEADO', 1),
  (25, '90.000.025-1', 'Cristóbal', 'Sandoval', 'empleado24@example.com',
   '51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039',
   NULL, 'Secretario Administrativo', '2019-11-14', 4, 3, 'EMPLEADO', 1);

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
