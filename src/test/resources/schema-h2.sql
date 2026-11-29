-- Esquema minimo equivalente a database/schema-demo.sql para las pruebas de
-- integracion con H2 en modo MySQL. Incluye las tablas que usan los DAO:
-- area, turno, empleado, registro_asistencia y feriado.
--
-- Diferencias deliberadas con el esquema MariaDB, porque H2 no acepta su
-- sintaxis: sin CREATE DATABASE, sin ENGINE=InnoDB, sin COMMENT y con
-- VARCHAR + CHECK en lugar de ENUM. Las restricciones (UNIQUE, FK y CHECK de
-- horas) se conservan para probar el mismo comportamiento.
--
-- Se usa CREATE TABLE IF NOT EXISTS porque las clases de integracion comparten
-- la misma base H2 en memoria y cada una prepara el esquema al arrancar.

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
-- puedan insertar empleados minimos sin repetir todo el modelo.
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
  CONSTRAINT ck_reg_estado_salida CHECK (estado_salida IS NULL OR estado_salida IN ('NORMAL', 'ANTICIPADA'))
);

CREATE TABLE IF NOT EXISTS feriado (
  id          INT AUTO_INCREMENT PRIMARY KEY,
  fecha       DATE         NOT NULL UNIQUE,
  descripcion VARCHAR(120) NOT NULL
);
