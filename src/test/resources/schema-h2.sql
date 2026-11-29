-- Esquema mínimo equivalente a database/schema-demo.sql para las pruebas con
-- H2 en modo MySQL. Incluye las tablas y vistas que usan RegistroDaoJdbc,
-- ServicioReportes y la auditoría:
--   * area y turno, necesarias para los reportes por trabajador;
--   * empleado con los datos que leen los reportes (activo, área y turno);
--   * registro_asistencia con sus restricciones;
--   * las dos vistas de reportes de solo lectura;
--   * auditoria_evento (migración V6).
--
-- Diferencias deliberadas con el esquema MariaDB, porque H2 no acepta su
-- sintaxis: sin CREATE DATABASE, sin ENGINE=InnoDB, sin COMMENT y con
-- VARCHAR + CHECK en lugar de ENUM. Las restricciones (UNIQUE, FK y CHECK de
-- horas) se conservan para probar el mismo comportamiento.

CREATE TABLE area (
  id_area     INT AUTO_INCREMENT PRIMARY KEY,
  nombre_area VARCHAR(50) NOT NULL UNIQUE
);

CREATE TABLE turno (
  id_turno     INT AUTO_INCREMENT PRIMARY KEY,
  nombre_turno VARCHAR(40) NOT NULL UNIQUE,
  hora_entrada TIME NOT NULL,
  hora_salida  TIME NOT NULL,
  CONSTRAINT ck_turno_horario CHECK (hora_salida > hora_entrada)
);

CREATE TABLE empleado (
  id_empleado        INT AUTO_INCREMENT PRIMARY KEY,
  run                VARCHAR(12) NOT NULL UNIQUE,
  nombres            VARCHAR(60) NOT NULL,
  apellidos          VARCHAR(60) NOT NULL,
  correo             VARCHAR(100) NULL,
  clave              VARCHAR(255) NULL,
  telefono           VARCHAR(20)  NULL,
  cargo              VARCHAR(50)  NULL,
  fecha_contratacion DATE         NULL,
  id_turno           INT          NULL,
  id_area            INT          NULL,
  rol                VARCHAR(20)  DEFAULT 'EMPLEADO',
  activo             TINYINT      DEFAULT 1
);

CREATE TABLE registro_asistencia (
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
  CONSTRAINT ck_reg_estado_salida CHECK (estado_salida IS NULL OR estado_salida IN ('NORMAL', 'ANTICIPADA'))
);

CREATE TABLE auditoria_evento (
  id        BIGINT AUTO_INCREMENT PRIMARY KEY,
  actor     VARCHAR(120) NOT NULL,
  accion    VARCHAR(60)  NOT NULL,
  detalle   VARCHAR(500) NULL,
  creado_en TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
);

CREATE VIEW vw_reporte_atrasos AS
SELECT e.id_empleado, e.run,
       CONCAT(CONCAT(e.nombres, ' '), e.apellidos) AS empleado,
       r.fecha, r.hora_entrada, t.nombre_turno, t.hora_entrada AS hora_turno
FROM registro_asistencia r
JOIN empleado e ON e.id_empleado = r.id_empleado
JOIN turno t    ON t.id_turno    = e.id_turno
WHERE r.estado_entrada = 'ATRASADA' AND e.activo = 1;

CREATE VIEW vw_reporte_salidas_anticipadas AS
SELECT e.id_empleado, e.run,
       CONCAT(CONCAT(e.nombres, ' '), e.apellidos) AS empleado,
       r.fecha, r.hora_salida, t.nombre_turno, t.hora_salida AS hora_turno
FROM registro_asistencia r
JOIN empleado e ON e.id_empleado = r.id_empleado
JOIN turno t    ON t.id_turno    = e.id_turno
WHERE r.estado_salida = 'ANTICIPADA' AND e.activo = 1;
