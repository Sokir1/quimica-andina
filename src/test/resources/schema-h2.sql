-- Esquema minimo equivalente a database/schema-demo.sql para las pruebas de
-- integracion con H2 en modo MySQL. Solo incluye las tablas que usa
-- RegistroDaoJdbc: empleado (destino de la FK) y registro_asistencia.
--
-- Diferencias deliberadas con el esquema MariaDB, porque H2 no acepta su
-- sintaxis: sin CREATE DATABASE, sin ENGINE=InnoDB, sin COMMENT y con
-- VARCHAR + CHECK en lugar de ENUM. Las restricciones (UNIQUE, FK y CHECK de
-- horas) se conservan para probar el mismo comportamiento.

CREATE TABLE empleado (
  id_empleado INT AUTO_INCREMENT PRIMARY KEY,
  run         VARCHAR(12) NOT NULL UNIQUE,
  nombres     VARCHAR(60) NOT NULL,
  apellidos   VARCHAR(60) NOT NULL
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
