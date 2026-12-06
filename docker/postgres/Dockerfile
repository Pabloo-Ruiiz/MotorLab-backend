# ---------------------------------------------------------------------
#  MotorLab · PostgreSQL con la base de datos inicializada
#  Construir (desde la raíz del backend):
#      docker build -t motorlab-db -f docker/postgres/Dockerfile .
#
#  Los scripts de /docker-entrypoint-initdb.d solo se ejecutan la PRIMERA vez,
#  cuando el volumen de datos está vacío.
# ---------------------------------------------------------------------
FROM postgres:17

ENV POSTGRES_DB=motorlabdb \
    POSTGRES_USER=motorlab_usr
# POSTGRES_PASSWORD se pasa al arrancar el contenedor (nunca dentro de la imagen)
# DEMO_PASSWORD (opcional): contraseña de los usuarios de ejemplo

# 01: esquema, triggers, vista y datos de ejemplo
COPY docs/motorlab_schema.sql /docker-entrypoint-initdb.d/01-motorlab_schema.sql
# 02: contraseña BCrypt para los usuarios de ejemplo
COPY docker/postgres/02-usuarios-demo.sh /docker-entrypoint-initdb.d/02-usuarios-demo.sh

# Por si el repositorio se clonó en Windows con finales de línea CRLF
RUN sed -i 's/\r$//' /docker-entrypoint-initdb.d/*

EXPOSE 5432
