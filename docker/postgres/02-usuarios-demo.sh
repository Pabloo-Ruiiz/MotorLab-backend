#!/bin/bash
# Los usuarios de ejemplo del esquema tienen la contraseña 'REEMPLAZAR_POR_HASH_BCRYPT'
# (en local la sustituye InicializadorUsuarios con el perfil "local").
# Si se arranca el contenedor con DEMO_PASSWORD, se les asigna esa contraseña con BCrypt.
set -e

if [ -z "${DEMO_PASSWORD:-}" ]; then
  echo "DEMO_PASSWORD vacío: los usuarios de ejemplo no podrán iniciar sesión"
  exit 0
fi

psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v pass="$DEMO_PASSWORD" <<'EOSQL'
CREATE EXTENSION IF NOT EXISTS pgcrypto;
UPDATE usuarios
   SET password_hash = crypt(:'pass', gen_salt('bf', 10))
 WHERE password_hash = 'REEMPLAZAR_POR_HASH_BCRYPT';
EOSQL

echo "Contraseña de los usuarios de ejemplo inicializada"
