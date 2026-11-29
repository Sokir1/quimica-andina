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
