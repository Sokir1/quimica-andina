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
