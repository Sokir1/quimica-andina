-- Esquema mínimo equivalente a database/schema-demo.sql para las pruebas con
-- H2 en modo MySQL. Incluye las tablas y vistas que usan los DAO y los
-- servicios de reportes y auditoría:
--   * area y turno, necesarias para los reportes por trabajador;
--   * empleado con los datos que leen los reportes (activo, área y turno);
--   * registro_asistencia con sus restricciones;
--   * feriado (migración V5) y auditoria_evento (migración V6);
--   * las tres vistas de reportes de solo lectura.
--
-- Diferencias deliberadas con el esquema MariaDB, porque H2 no acepta su
-- sintaxis: sin CREATE DATABASE, sin ENGINE=InnoDB, sin COMMENT y con
-- VARCHAR + CHECK en lugar de ENUM. Las restricciones (UNIQUE, FK y CHECK de
-- horas) se conservan para probar el mismo comportamiento.
--
-- Se usa CREATE TABLE IF NOT EXISTS porque las clases de integración comparten
-- la misma base H2 en memoria y cada una prepara el esquema al arrancar; las
-- vistas se recrean con DROP VIEW IF EXISTS por el mismo motivo.

CREATE TABLE IF NOT EXISTS area (
  id_area     INT AUTO_INCREMENT PRIMARY KEY,
  nombre_area VARCHAR(50) NOT NULL UNIQUE
);

CREATE TABLE IF NOT EXISTS turno (
  id_turno     INT AUTO_INCREMENT PRIMARY KEY,
  nombre_turno VARCHAR(40) NOT NULL UNIQUE,
  hora_entrada TIME NOT NULL,
  hora_salida  TIME NOT NULL,
  CONSTRAINT ck_turno_horario CHECK (hora_salida > hora_entrada)
);

-- Las columnas que no usa RegistroDaoJdbc admiten NULL para que sus pruebas
-- puedan insertar empleados mínimos sin repetir todo el modelo.
CREATE TABLE IF NOT EXISTS empleado (
  id_empleado        INT AUTO_INCREMENT PRIMARY KEY,
  run                VARCHAR(12)  NOT NULL UNIQUE,
  nombres            VARCHAR(60)  NOT NULL,
  apellidos          VARCHAR(60)  NOT NULL,
  correo             VARCHAR(100) NULL UNIQUE,
  clave              VARCHAR(255) NULL,
  telefono           VARCHAR(20)  NULL,
  cargo              VARCHAR(50)  NULL,
  fecha_contratacion DATE         NULL,
  id_turno           INT          NULL,
  id_area            INT          NULL,
  rol                VARCHAR(15)  NOT NULL DEFAULT 'EMPLEADO',
  activo             TINYINT      NOT NULL DEFAULT 1,
  CONSTRAINT fk_empleado_area FOREIGN KEY (id_area) REFERENCES area (id_area),
  CONSTRAINT fk_empleado_turno FOREIGN KEY (id_turno) REFERENCES turno (id_turno),
  CONSTRAINT ck_empleado_activo CHECK (activo IN (0, 1))
);

CREATE TABLE IF NOT EXISTS registro_asistencia (
  id_registro    INT AUTO_INCREMENT PRIMARY KEY,
  id_empleado    INT         NOT NULL,
  fecha          DATE        NOT NULL,
  hora_entrada   TIME        NOT NULL,
  hora_salida    TIME        NULL,
  estado_entrada VARCHAR(15) NOT NULL,
  estado_salida  VARCHAR(15) NULL,
  CONSTRAINT uk_reg_emp_fecha UNIQUE (id_empleado, fecha),
  CONSTRAINT fk_reg_emp FOREIGN KEY (id_empleado) REFERENCES empleado (id_empleado),
  CONSTRAINT ck_reg_horas CHECK (hora_salida IS NULL OR hora_salida > hora_entrada),
  CONSTRAINT ck_reg_estado_entrada CHECK (estado_entrada IN ('PUNTUAL', 'ATRASADA')),
  CONSTRAINT ck_reg_estado_salida
    CHECK (estado_salida IS NULL OR estado_salida IN ('NORMAL', 'ANTICIPADA'))
);

CREATE TABLE IF NOT EXISTS feriado (
  id          INT AUTO_INCREMENT PRIMARY KEY,
  fecha       DATE         NOT NULL UNIQUE,
  descripcion VARCHAR(120) NOT NULL
);

CREATE TABLE IF NOT EXISTS auditoria_evento (
  id        BIGINT AUTO_INCREMENT PRIMARY KEY,
  actor     VARCHAR(120) NOT NULL,
  accion    VARCHAR(60)  NOT NULL,
  detalle   VARCHAR(500) NULL,
  creado_en TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
);

DROP VIEW IF EXISTS vw_reporte_atrasos;
CREATE VIEW vw_reporte_atrasos AS
SELECT e.id_empleado, e.run,
       CONCAT(CONCAT(e.nombres, ' '), e.apellidos) AS empleado,
       r.fecha, r.hora_entrada, t.nombre_turno, t.hora_entrada AS hora_turno
FROM registro_asistencia r
JOIN empleado e ON e.id_empleado = r.id_empleado
JOIN turno t    ON t.id_turno    = e.id_turno
WHERE r.estado_entrada = 'ATRASADA' AND e.activo = 1;

DROP VIEW IF EXISTS vw_reporte_salidas_anticipadas;
CREATE VIEW vw_reporte_salidas_anticipadas AS
SELECT e.id_empleado, e.run,
       CONCAT(CONCAT(e.nombres, ' '), e.apellidos) AS empleado,
       r.fecha, r.hora_salida, t.nombre_turno, t.hora_salida AS hora_turno
FROM registro_asistencia r
JOIN empleado e ON e.id_empleado = r.id_empleado
JOIN turno t    ON t.id_turno    = e.id_turno
WHERE r.estado_salida = 'ANTICIPADA' AND e.activo = 1;

DROP VIEW IF EXISTS vw_resumen_asistencia;
CREATE VIEW vw_resumen_asistencia AS
SELECT e.id_empleado, e.run,
       CONCAT(CONCAT(e.nombres, ' '), e.apellidos) AS empleado,
       a.nombre_area, t.nombre_turno,
       COUNT(r.id_registro) AS dias_registrados,
       SUM(CASE WHEN r.estado_entrada = 'ATRASADA' THEN 1 ELSE 0 END) AS entradas_atrasadas,
       SUM(CASE WHEN r.estado_salida = 'ANTICIPADA' THEN 1 ELSE 0 END) AS salidas_anticipadas,
       SUM(CASE WHEN r.hora_salida IS NULL THEN 1 ELSE 0 END) AS salidas_sin_marcar
FROM empleado e
LEFT JOIN registro_asistencia r ON r.id_empleado = e.id_empleado
LEFT JOIN area  a ON a.id_area  = e.id_area
LEFT JOIN turno t ON t.id_turno = e.id_turno
WHERE e.activo = 1
GROUP BY e.id_empleado, e.run, CONCAT(CONCAT(e.nombres, ' '), e.apellidos),
         a.nombre_area, t.nombre_turno;
