-- Recuperación de contraseña: enlace de un solo uso que se envía por correo y caduca en 30 minutos.
-- Ejecutar una sola vez en cada base de datos ya creada (motorlabdb y motorlab_testdb).
-- Es seguro repetirlo: no hace nada si las columnas y la restricción ya existen.

BEGIN;

ALTER TABLE usuarios
  ADD COLUMN IF NOT EXISTS token_recuperacion_hash   VARCHAR(64),   -- SHA-256, nunca el token
  ADD COLUMN IF NOT EXISTS token_recuperacion_expira TIMESTAMP;

ALTER TABLE usuarios DROP CONSTRAINT IF EXISTS uq_usuarios_token_recuperacion;
ALTER TABLE usuarios ADD CONSTRAINT uq_usuarios_token_recuperacion UNIQUE (token_recuperacion_hash);

COMMIT;
