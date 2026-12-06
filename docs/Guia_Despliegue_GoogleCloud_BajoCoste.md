# Guía de despliegue de MotorLab en Google Cloud (bajo coste)

Esta guía explica, paso a paso y desde cero, cómo desplegar MotorLab en Google Cloud gastando lo mínimo posible. El objetivo es que un presupuesto de **130 €** dure **hasta abril o más**.

Con la configuración de esta guía casi todo entra en la **capa gratuita permanente** de Google Cloud (*Always Free*), así que el gasto previsto es de **0 a 2 € al mes**.

Qué vas a hacer:

1. Entender y construir las **tres imágenes Docker**: base de datos (PostgreSQL con el esquema cargado), backend (Spring Boot) y frontend (Angular + Nginx).
2. Probarlas en tu ordenador con `docker compose`.
3. Preparar Google Cloud con **alertas de gasto**.
4. Subir las imágenes, crear la red privada y desplegar: la base de datos en una **máquina virtual gratuita** y el backend y el frontend en **Cloud Run**.
5. Vigilar el gasto, hacer copias de seguridad y borrarlo todo cuando termines.

Todos los comandos son para **Git Bash en Windows**.

> Los precios y cuotas gratuitas que aparecen aquí son aproximados y pueden cambiar. Compruébalos en <https://cloud.google.com/free> y en la calculadora <https://cloud.google.com/products/calculator> antes de empezar.

---

## 0. Antes de empezar: la cuenta de Google Cloud

### 0.1 Si tu proyecto está suspendido

Si un comando devuelve `CONSUMER_SUSPENDED`, Google ha bloqueado el proyecto y **no podrás desplegar nada en él** hasta que lo reactive.

1. Busca en tu correo, también en spam, un mensaje de Google Cloud sobre la suspensión: indica el motivo y cómo recurrir.
2. Recurre desde el aviso de la consola (<https://console.cloud.google.com>) o con el formulario <https://support.google.com/cloud/contact/cloud_platform_suspensions>, indicando el ID del proyecto.
3. Pregunta a tu profesor si el centro tiene créditos de **Google Cloud for Education**: es una vía legítima para tener un proyecto sin estos problemas.

**No crees cuentas nuevas para saltarte una suspensión** ni para conseguir otra prueba gratuita con la misma tarjeta o la misma identidad. La prueba gratuita es de una por persona, y saltarse una suspensión va contra las condiciones de Google: puede acabar en el bloqueo de todas las cuentas relacionadas.

Esta guía usa **un solo proyecto**, así que no necesitas crear más (las cuentas nuevas tienen un límite muy bajo de proyectos).

### 0.2 Buenas prácticas para no tener problemas con la cuenta

- Usa una tarjeta **a tu nombre** y con los datos de facturación reales (mismo país, misma dirección).
- No uses VPN al crear la cuenta o la facturación.
- No crees y borres proyectos repetidamente.
- No dejes servicios abiertos que otros puedan usar para otra cosa (un proxy abierto, una base de datos expuesta a internet). Esta guía no lo hace: la base de datos no tiene IP pública y Nginx solo reenvía `/api/` a tu backend.

### 0.3 ¿Tus 130 € son dinero o créditos?

En la consola, ve a **Facturación → Créditos**:

- Si son **créditos de la prueba gratuita** o de un programa educativo, mira la **fecha de caducidad**. Los créditos de la prueba gratuita caducan a los **90 días** de activarla. Si caducan antes de abril, no pasa nada con esta guía, porque está pensada para gastar casi 0 € gracias a la capa gratuita. Cuando acabe la prueba, tendrás que **activar la cuenta completa** (*Upgrade*) para que los servicios sigan funcionando. La capa gratuita sigue aplicándose después.
- Si es **tu dinero**, se cobrará en la tarjeta. Por eso en el apartado 6.5 creamos alertas de gasto.

---

## 1. Cómo se consigue un coste casi cero

### 1.1 Decisiones que ahorran dinero

| Decisión | Por qué ahorra |
|---|---|
| Todo en la región **`us-central1`** (Iowa, EE. UU.) | La máquina virtual gratuita (`e2-micro`) solo existe en `us-central1`, `us-east1` y `us-west1`. Cloud Run tiene que estar en la **misma región** que la red para llegar a la base de datos. La web irá un poco más lenta desde España (unos 0,1 s más por petición), suficiente para un proyecto de clase |
| Base de datos en **una VM `e2-micro`** con disco **estándar de 20 GB** | Entra en la capa gratuita (una `e2-micro` y hasta 30 GB de disco estándar al mes). Cloud SQL costaría unos 10 € al mes como mínimo |
| VM **sin IP pública** y **sin Cloud NAT** | Una IP pública cuesta unos 3 € al mes y Cloud NAT, alrededor de 1 €. La VM descarga las imágenes por *Private Google Access*, que es gratis |
| Cloud Run con **`--min-instances=0`** | Si nadie usa la web, no hay ninguna instancia encendida y no se paga nada. Con `--min-instances=1` pagarías por tenerla encendida todo el mes |
| Cloud Run con **`--cpu-throttling`** (facturación por petición) | Solo se cobra mientras se atiende una petición |
| **`--max-instances=1`** | Aunque alguien te mande mucho tráfico, nunca habrá más de una instancia de cada servicio |
| **Direct VPC egress** (no *Serverless VPC Access connector*) | El conector cuesta unos 7 € al mes. Direct VPC egress no tiene coste propio |
| Construir las imágenes **en tu ordenador** | Cloud Build también tiene cuota gratuita, pero así no dependes de ella |
| Guardar **solo una versión** de cada imagen | Artifact Registry regala 0,5 GB. Las tres imágenes ocupan unos 0,39 GB comprimidas |
| Logs del backend en nivel `INFO` | Menos líneas de log (los primeros 50 GB al mes son gratis, pero mejor no acercarse) |
| **Alertas de presupuesto** | Te avisan por correo si algo empieza a costar dinero |

### 1.2 Coste previsto

| Servicio | Cuota gratuita al mes (aprox.) | Uso previsto | Coste estimado |
|---|---|---|---|
| Cloud Run (backend + frontend) | 180.000 vCPU·s, 360.000 GiB·s, 2 millones de peticiones | Unos pocos miles de peticiones | 0 € |
| Compute Engine `e2-micro` | 1 VM en `us-central1`/`us-east1`/`us-west1` | 1 VM las 24 h | 0 € |
| Disco estándar | 30 GB | 20 GB | 0 € |
| Artifact Registry | 0,5 GB | ~0,39 GB | 0 € (≈0,03 € si guardas dos versiones) |
| Secret Manager | 6 versiones de secreto, 10.000 accesos | 2 secretos | 0 € |
| Cloud Logging | 50 GB | Pocos MB | 0 € |
| Tráfico de salida a internet | 1 GB desde Norteamérica (VM y Cloud Run) | Cada visita descarga ~0,5 MB | 0 a 0,5 € |
| **Total** | | | **0 a 2 € al mes** |

Con 130 € tienes margen de sobra aunque algo se desvíe. Lo importante es **no cambiar** la región, el tipo de máquina, el tipo de disco ni `--min-instances` sin mirar antes el precio.

---

## 2. Arquitectura

```
                         Internet (HTTPS)
                 ┌──────────────┴───────────────┐
                 ▼                              ▼
  ┌──────────────────────────┐   ┌──────────────────────────┐
  │ Cloud Run (us-central1)  │   │ Cloud Run (us-central1)  │
  │ motorlab-frontend        │──▶│ motorlab-backend         │◀── Stripe (webhook)
  │ Nginx: Angular + /api/ → │   │ Spring Boot :8080        │
  └──────────────────────────┘   └────────────┬─────────────┘
                                              │ Direct VPC egress
                       VPC motorlab-vpc       │ (IP de la subred)
                 ┌────────────────────────────┼─────────────────┐
                 │ subred motorlab-subnet 10.10.0.0/24          │
                 │ (us-central1, Private Google Access)         │
                 │                            ▼                 │
                 │   ┌──────────────────────────────────────┐   │
                 │   │ VM e2-micro (gratis) motorlab-db     │   │
                 │   │ IP interna fija 10.10.0.10, SIN IP   │   │
                 │   │ pública · contenedor PostgreSQL 5432 │   │
                 │   └──────────────────────────────────────┘   │
                 │ Firewall: 5432 solo desde 10.10.0.0/24       │
                 │           22 solo desde IAP (35.235.240.0/20)│
                 └──────────────────────────────────────────────┘
```

| Desde → Hasta | Cómo |
|---|---|
| Navegador → frontend | URL pública de Cloud Run (`https://motorlab-frontend-….run.app`) |
| Navegador → API | El frontend llama a `/api/v1` en su propio dominio; Nginx lo reenvía al backend |
| Internet / Stripe → backend | URL pública de Cloud Run del backend |
| Backend → PostgreSQL | *Direct VPC egress*: el backend sale por la subred privada hasta `10.10.0.10:5432` |
| VM → Artifact Registry | *Private Google Access* (la VM no tiene IP pública) |
| Tú → VM (SSH) | Túnel IAP (`gcloud compute ssh --tunnel-through-iap`) |

**¿Por qué la base de datos no va en Cloud Run?** Cloud Run es *sin estado*: su disco se borra cada vez que se apaga una instancia (y con `--min-instances=0` se apagan a menudo). Además, solo acepta tráfico HTTP, no conexiones al puerto 5432 de PostgreSQL.

---

## 3. Preparar tu ordenador

### 3.1 Programas necesarios

| Programa | Para qué | Dónde conseguirlo |
|---|---|---|
| **Docker Desktop** | Construir y probar las imágenes | <https://www.docker.com/products/docker-desktop/> |
| **Git Bash** | La terminal de todos los comandos (viene con Git para Windows) | <https://git-scm.com/download/win> |
| **Google Cloud CLI** (`gcloud`) | Crear y gestionar los recursos de Google Cloud | <https://cloud.google.com/sdk/docs/install> (instalador de Windows; marca la opción de añadirlo al PATH) |

Después de instalar `gcloud`, cierra y vuelve a abrir Git Bash y comprueba que todo responde:

**Dónde:** Git Bash, en cualquier carpeta

```bash
docker --version
gcloud --version
```

### 3.2 Dónde se ejecuta cada comando

Antes de cada bloque de comandos aparece una etiqueta **Dónde** que indica en qué terminal y en qué carpeta ejecutarlo:

| Etiqueta | Qué significa |
|---|---|
| Git Bash, en la carpeta `MotorLab-backend` | Comandos que usan archivos del proyecto (Docker, copias de seguridad). Desde ahí también se construye el frontend (`../MotorLab-frontend`) |
| Git Bash, en cualquier carpeta | Comandos `gcloud` y `curl` que no leen archivos locales. Usa **la misma terminal** donde definiste las variables del apartado 6.2: se pierden al cerrarla |
| Dentro de la VM | Comandos que se escriben en la sesión SSH de la máquina virtual (ventana de PuTTY), no en tu ordenador |
| Navegador | Comprobaciones visuales |

Lo más cómodo es abrir **una sola terminal de Git Bash** y situarte en `MotorLab-backend` desde el principio:

**Dónde:** Git Bash, recién abierto (en cualquier carpeta)

```bash
cd "/d/2n GS/Entorn Servidor/MotorLab-backend"
pwd    # debe mostrar /d/2n GS/Entorn Servidor/MotorLab-backend
```

Estructura de carpetas que se espera (las dos carpetas, una al lado de la otra):

```
Entorn Servidor/
├── MotorLab-backend/          ← aquí se ejecutan los comandos de Docker
│   ├── Dockerfile             ← imagen del backend
│   ├── .dockerignore
│   ├── docker-compose.yml     ← prueba local de las tres imágenes
│   ├── docker/postgres/
│   │   ├── Dockerfile         ← imagen de la base de datos
│   │   └── 02-usuarios-demo.sh
│   ├── docker/firebase/firebase.json   ← dirección .web.app (opcional, 12.3)
│   └── docs/motorlab_schema.sql
└── MotorLab-frontend/
    ├── Dockerfile             ← imagen del frontend
    ├── .dockerignore
    └── nginx/default.conf.template
```

---

## 4. Las imágenes Docker: ¿hace falta un Dockerfile?

**Sí: cada imagen necesita su Dockerfile.** Un Dockerfile es la receta que le dice a Docker cómo construir la imagen: de qué imagen base parte, qué archivos copia, qué comandos ejecuta y cómo arranca el contenedor.

Los tres Dockerfiles **ya están creados y probados** en los repositorios. Este apartado explica qué hace cada uno, por si tienes que modificarlos o explicarlos.

Las tres imágenes usan **construcción en varias etapas** (*multi-stage build*): una etapa con todas las herramientas de compilación (Maven, Node) y otra final, más pequeña, con solo lo necesario para ejecutar. Así las imágenes ocupan menos, cuesta menos guardarlas y Cloud Run las arranca antes.

### 4.1 Backend: `MotorLab-backend/Dockerfile`

```dockerfile
# 1) Compilación: Maven descarga dependencias y genera el .jar
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# Primero solo el pom: así Docker reutiliza la capa de dependencias
# mientras no cambie el pom.xml
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
# Los tests necesitan una base de datos: se ejecutan fuera de la imagen
RUN mvn -B -q package -DskipTests

# 2) Ejecución: solo el JRE y el .jar
FROM eclipse-temurin:21-jre
WORKDIR /app

# Usuario sin privilegios
RUN useradd --system --uid 1001 motorlab
USER motorlab

COPY --from=build /app/target/motorlab-backend-*.jar app.jar

# Cloud Run envía la variable PORT (8080 por defecto)
ENV PORT=8080
EXPOSE 8080

# Ajusta la memoria de la JVM al límite del contenedor
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
```

Qué hace cada parte:

- **`FROM maven:3.9-eclipse-temurin-21 AS build`**: la primera etapa parte de una imagen con Maven y Java 21 y se llama `build`.
- **`COPY pom.xml .` + `dependency:go-offline`**: descarga las dependencias antes de copiar el código. Docker guarda cada paso en una *capa*: si solo cambias código Java, no vuelve a descargar las dependencias y la reconstrucción tarda segundos.
- **`package -DskipTests`**: genera el `.jar`. Los tests no se ejecutan aquí porque necesitan una base de datos real.
- **`FROM eclipse-temurin:21-jre`**: la segunda etapa solo lleva el entorno de ejecución de Java (sin compilador ni Maven).
- **`useradd` + `USER motorlab`**: la aplicación no se ejecuta como `root`, que es más seguro.
- **`COPY --from=build`**: copia solo el `.jar` de la primera etapa. Todo lo demás de esa etapa se descarta.
- **`-XX:MaxRAMPercentage=75`**: Java usará como máximo el 75 % de la memoria del contenedor, así no se pasa del límite de Cloud Run.

`MotorLab-backend/.dockerignore` indica qué **no** se envía a Docker al construir. Así la construcción es más rápida y no se cuelan secretos:

```text
target/
.git/
.github/
.vscode/
.idea/
.env
docs/*.docx
docs/*.pdf
docs/*.png
# El frontend tiene su propia imagen
src/main/resources/static/
# Configuración local con secretos
src/main/resources/application-local.properties
```

### 4.2 Base de datos: `MotorLab-backend/docker/postgres/Dockerfile`

```dockerfile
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
```

- **`FROM postgres:17`**: parte de la imagen oficial de PostgreSQL 17.
- **`POSTGRES_DB` y `POSTGRES_USER`**: al arrancar por primera vez, la imagen oficial crea la base de datos `motorlabdb` y el usuario `motorlab_usr`.
- **`/docker-entrypoint-initdb.d/`**: la imagen oficial ejecuta, en orden alfabético, los `.sql` y `.sh` de esta carpeta. **Solo la primera vez**, cuando el volumen de datos está vacío. Por eso se llaman `01-…` y `02-…`.
- **`01-motorlab_schema.sql`**: es `docs/motorlab_schema.sql`, que ya incluye todas las migraciones: tablas, triggers, vista y datos de ejemplo.
- **`02-usuarios-demo.sh`**: los usuarios de ejemplo del esquema tienen una contraseña de marcador (`REEMPLAZAR_POR_HASH_BCRYPT`). Si arrancas el contenedor con `DEMO_PASSWORD`, este script les pone esa contraseña cifrada con BCrypt, el mismo formato que usa Spring Security.
- **`sed -i 's/\r$//'`**: quita los finales de línea de Windows (CRLF), que harían fallar el script en Linux.
- **La contraseña de la base de datos no está en la imagen**: se pasa al arrancar con `POSTGRES_PASSWORD`. Así la imagen se puede subir a un registro sin exponer secretos.

`docker/postgres/02-usuarios-demo.sh`:

```sh
#!/bin/bash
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
```

No se ejecuta a mano: lo lanza PostgreSQL al inicializar la base de datos.

### 4.3 Frontend: `MotorLab-frontend/Dockerfile`

```dockerfile
# 1) Compilación
FROM node:24-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build:prod

# 2) Servidor web
FROM nginx:1.27-alpine
# La imagen oficial sustituye ${VARIABLES} de /etc/nginx/templates al arrancar
COPY nginx/default.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist/motorlab/browser /usr/share/nginx/html

# Cloud Run envía PORT; BACKEND_URL es la URL del backend (sin barra final)
# DNS_RESOLVER: 8.8.8.8 en Cloud Run, 127.0.0.11 (DNS interno de Docker) en docker compose
ENV PORT=8080 \
    BACKEND_URL=http://backend:8080 \
    DNS_RESOLVER=8.8.8.8
EXPOSE 8080
```

- **Etapa 1 (`node:24-alpine`)**: `npm ci` instala exactamente las versiones de `package-lock.json` y `npm run build:prod` compila Angular a archivos estáticos (`dist/motorlab/browser`).
- **Etapa 2 (`nginx:1.27-alpine`)**: un servidor web muy ligero; la imagen final ocupa unos 22 MB comprimida. Node no viaja a la imagen final.
- **`/etc/nginx/templates/`**: al arrancar, la imagen oficial de Nginx sustituye `${PORT}`, `${BACKEND_URL}` y `${DNS_RESOLVER}` por los valores de las variables de entorno. Así **la misma imagen** sirve en local y en Cloud Run.

`MotorLab-frontend/nginx/default.conf.template`:

```nginx
server {
    listen ${PORT};
    server_name _;

    root  /usr/share/nginx/html;
    index index.html;

    gzip on;
    gzip_types text/css application/javascript application/json image/svg+xml;

    # DNS para resolver BACKEND_URL en cada petición (las IPs de Cloud Run cambian)
    resolver ${DNS_RESOLVER} valid=300s ipv6=off;

    # API: se reenvía al backend tal cual (/api/v1/...)
    location ^~ /api/ {
        set $backend "${BACKEND_URL}";
        proxy_pass $backend;
        proxy_ssl_server_name on;
        proxy_set_header X-Forwarded-For   $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_read_timeout 60s;
    }

    # Archivos con hash en el nombre: se pueden cachear mucho tiempo
    location ~* \.(js|css|woff2?|svg|ico|png)$ {
        expires 30d;
        add_header Cache-Control "public, immutable";
        try_files $uri =404;
    }

    # Rutas de Angular (/cliente/..., /taller/..., /login...): siempre index.html
    location / {
        add_header Cache-Control "no-cache";
        try_files $uri $uri/ /index.html;
    }
}
```

- **`location ^~ /api/`**: todo lo que empieza por `/api/` se reenvía al backend. Angular usa la ruta relativa `/api/v1`, así que no hay que cambiar el código del frontend.
- **`resolver` + `set $backend`**: Nginx vuelve a consultar la IP del backend cada 5 minutos, porque las de Cloud Run cambian.
- **`proxy_ssl_server_name on`**: necesario para conectar por HTTPS con Cloud Run.
- **`gzip` y `expires 30d`**: comprimen y cachean los archivos. Cada visita descarga menos datos y el tráfico de salida cuesta menos.
- **`try_files … /index.html`**: si recargas la página en `/taller/solicitudes`, Nginx devuelve `index.html` y Angular muestra la pantalla correcta.

`MotorLab-frontend/.dockerignore` evita enviar a Docker `node_modules/`, `dist/`, `.angular/`, `.git/`, `.github/`, `.vscode/` y `coverage/`. Esas carpetas son pesadas y se generan dentro de la imagen.

### 4.4 Cambios en el backend para funcionar en contenedores

El backend lee su configuración de **variables de entorno**. Así la misma imagen sirve en local y en la nube, y los secretos no están en el código. Los valores por defecto siguen funcionando para desarrollo local:

| Propiedad | Variable | Por defecto | Para qué |
|---|---|---|---|
| `spring.datasource.url` | `DB_URL` | `jdbc:postgresql://localhost:5432/motorlabdb` | Dirección de la base de datos |
| `server.port` | `PORT` | `8080` | Puerto (Cloud Run lo envía) |
| `app.cors.origenes` | `CORS_ORIGINS` | `http://localhost:4200` | Dominios autorizados a llamar a la API (la URL del frontend) |
| `app.async.enabled` | `APP_ASYNC_ENABLED` | `true` | Envío del correo de verificación en segundo plano. **En Cloud Run se pone a `false`** (ver 11.1) |
| `management.health.mail.enabled` | — | `false` | Que `/actuator/health` no dé `DOWN` si el correo no está configurado |

Variables de cada contenedor:

| Contenedor | Obligatorias | Opcionales |
|---|---|---|
| db | `POSTGRES_PASSWORD` | `DEMO_PASSWORD` (contraseña de `admin@taller.example`, `javi@taller.example` y `laura@cliente.example`) |
| backend | `DB_URL`, `DB_USER`, `DB_PASS`, `JWT_SECRET` (≥ 32 caracteres), `FRONTEND_URL`, `CORS_ORIGINS` | `APP_ASYNC_ENABLED`, `MAIL_*`, `GMAIL_*`, `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `TALLER_*`, `LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_WEB` |
| frontend | `BACKEND_URL` (sin barra final) | `DNS_RESOLVER` |

---

## 5. Construir y probar en local (gratis)

Probar primero en tu ordenador no cuesta nada y evita gastar en la nube buscando errores.

### 5.1 Construir y arrancar

Abre **Docker Desktop** y espera a que indique que el motor está en marcha.

**Dónde:** Git Bash, en la carpeta `MotorLab-backend`

```bash
docker compose up -d --build
docker compose ps
```

La primera vez tarda varios minutos, porque descarga Maven, Node y todas las dependencias. Los tres servicios (`db`, `backend` y `frontend`) deben aparecer como `Up`, y `db` además como `healthy`.

El archivo `docker-compose.yml` levanta las tres imágenes con valores de prueba:

| Servicio | Puerto en tu ordenador | Variables de prueba |
|---|---|---|
| `db` | (ninguno: solo lo ve el backend) | `POSTGRES_PASSWORD=motorlab_local`, `DEMO_PASSWORD=Demo1234!` |
| `backend` | 8090 (dentro del contenedor, 8080) | `DB_URL=jdbc:postgresql://db:5432/motorlabdb`, `CORS_ORIGINS=http://localhost:8081` |
| `frontend` | 8081 | `BACKEND_URL=http://backend:8080`, `DNS_RESOLVER=127.0.0.11` |

Si algo falla, mira los logs del servicio (`backend`, `db` o `frontend`):

**Dónde:** Git Bash, en la carpeta `MotorLab-backend`

```bash
docker compose logs -f backend    # salir con Ctrl+C
```

### 5.2 Pruebas

**Dónde:** Git Bash, en cualquier carpeta

```bash
# 1. Backend vivo: debe responder {"status":"UP"}
curl -s http://localhost:8090/actuator/health; echo

# 2. El frontend responde (200) y las rutas de Angular devuelven index.html (200)
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8081/
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8081/taller/solicitudes

# 3. Login a través de Nginx (/api/ -> backend): debe devolver un JSON con "token"
curl -s -X POST http://localhost:8081/api/v1/auth/login \
  -H "Content-Type: application/json" -H "Origin: http://localhost:8081" \
  -d '{"email":"admin@taller.example","password":"Demo1234!"}'; echo
```

**Dónde:** navegador

- Abre <http://localhost:8081> y entra con `admin@taller.example` / `Demo1234!`. Debe abrirse la pantalla *Solicitudes* del taller.

Comprueba que la base de datos tiene el esquema y los datos de ejemplo:

**Dónde:** Git Bash, en la carpeta `MotorLab-backend`

```bash
docker compose exec db psql -U motorlab_usr -d motorlabdb -c "SELECT id, email, rol FROM usuarios;"
```

Deben salir los 3 usuarios de ejemplo.

### 5.3 Ver las imágenes y parar

**Dónde:** Git Bash, en la carpeta `MotorLab-backend`

```bash
docker images --filter "reference=motorlab-*"   # las tres imágenes y su tamaño
docker compose down       # para los contenedores y conserva los datos
docker compose down -v    # además borra los datos (el esquema se recarga al volver a arrancar)
```

---

## 6. Preparar Google Cloud

### 6.1 Iniciar sesión

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud auth login
gcloud projects list
```

`gcloud auth login` abre el navegador para que elijas tu cuenta. `gcloud projects list` muestra tus proyectos: copia el valor de la columna `PROJECT_ID` (no el nombre).

### 6.2 Variables

Estas variables se usan en todos los comandos siguientes. **Vuelve a ejecutar este bloque cada vez que abras una terminal nueva.** Cambia `PROJECT_ID` por el tuyo:

**Dónde:** Git Bash, en la carpeta `MotorLab-backend` (usa esta misma terminal para el resto de la guía)

```bash
PROJECT_ID="tu-project-id"
REGION="us-central1"
ZONE="us-central1-a"
REPO="$REGION-docker.pkg.dev/$PROJECT_ID/motorlab"
gcloud config set project "$PROJECT_ID"
PROJECT_NUMBER=$(gcloud projects describe "$PROJECT_ID" --format="value(projectNumber)")
SA="$PROJECT_NUMBER-compute@developer.gserviceaccount.com"
BILLING_ACCOUNT=$(gcloud billing projects describe "$PROJECT_ID" --format="value(billingAccountName)" | sed 's#billingAccounts/##')
echo "Proyecto: $PROJECT_ID ($PROJECT_NUMBER) · Facturación: $BILLING_ACCOUNT"
```

- `REGION` y `ZONE`: **no las cambies**. Fuera de `us-central1`, `us-east1` o `us-west1` la VM deja de ser gratis.
- `SA`: la cuenta de servicio por defecto, la que usarán Cloud Run y la VM.
- Si `BILLING_ACCOUNT` sale vacío, el proyecto no tiene facturación. Vincúlala en la consola, en **Facturación → Gestionar cuentas de facturación**.

### 6.3 Activar las APIs

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud services enable run.googleapis.com artifactregistry.googleapis.com \
  compute.googleapis.com secretmanager.googleapis.com iap.googleapis.com \
  billingbudgets.googleapis.com
```

Activar una API no cuesta nada: solo se paga lo que se usa.

### 6.4 Permisos de la cuenta de servicio

La VM y Cloud Run necesitan poder descargar imágenes de Artifact Registry y leer los secretos:

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud projects add-iam-policy-binding "$PROJECT_ID" \
  --member="serviceAccount:$SA" --role="roles/artifactregistry.reader"

gcloud projects add-iam-policy-binding "$PROJECT_ID" \
  --member="serviceAccount:$SA" --role="roles/secretmanager.secretAccessor"
```

### 6.5 Alertas de presupuesto (muy importante)

Una alerta de presupuesto te envía un **correo** cuando el gasto del mes llega a un porcentaje del importe que fijes. Como esperamos gastar casi 0 €, fijamos **5 € al mes**: cualquier aviso significa que algo no está como debería.

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud billing budgets create --billing-account="$BILLING_ACCOUNT" \
  --display-name="MotorLab" --budget-amount=5EUR \
  --filter-projects="projects/$PROJECT_NUMBER" \
  --threshold-rule=percent=0.5 --threshold-rule=percent=0.9 \
  --threshold-rule=percent=1.0
```

- La moneda tiene que ser la de tu cuenta de facturación. Si da error de moneda, usa `--budget-amount=5USD`.
- También puedes crearla en la consola, en **Facturación → Presupuestos y alertas → Crear presupuesto**.

> **Atención:** una alerta **solo avisa, no apaga nada**. Si te llega un correo, sigue el apartado 14 para ver qué está costando dinero.

---

## 7. Subir las imágenes a Artifact Registry

Artifact Registry es el "almacén" de imágenes Docker de Google. Cloud Run y la VM descargan las imágenes de ahí.

### 7.1 Crear el repositorio y conectar Docker

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud artifacts repositories create motorlab \
  --repository-format=docker --location="$REGION" --description="Imagenes de MotorLab"

gcloud auth configure-docker "$REGION-docker.pkg.dev"
```

El segundo comando permite que `docker push` se autentique con tu cuenta de Google.

### 7.2 Construir con el nombre del repositorio y subir

Una imagen se sube al registro que indica su nombre, así que se construyen con el prefijo `$REPO`. `--platform linux/amd64` garantiza que la imagen funciona en los servidores de Google:

**Dónde:** Git Bash, en la carpeta `MotorLab-backend` (y con las variables del apartado 6.2 definidas)

```bash
docker build --platform linux/amd64 -t "$REPO/motorlab-db:1.0" -f docker/postgres/Dockerfile .
docker build --platform linux/amd64 -t "$REPO/motorlab-backend:1.0" .
docker build --platform linux/amd64 -t "$REPO/motorlab-frontend:1.0" ../MotorLab-frontend
```

Si ya las construiste en el apartado 5, Docker reutiliza la caché y tarda poco.

**Dónde:** Git Bash, en cualquier carpeta

```bash
docker push "$REPO/motorlab-db:1.0"
docker push "$REPO/motorlab-backend:1.0"
docker push "$REPO/motorlab-frontend:1.0"
gcloud artifacts docker images list "$REPO" --include-tags
```

Las tres juntas ocupan unos 0,39 GB, dentro de los 0,5 GB gratuitos. **Borra las versiones antiguas** cuando subas una nueva (apartado 16).

---

## 8. Red privada: VPC, subred y firewall

La red privada permite que el backend hable con la base de datos **sin que la base de datos sea accesible desde internet**. Crear la red, la subred y las reglas de firewall no cuesta nada.

### 8.1 VPC y subred

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud compute networks create motorlab-vpc --subnet-mode=custom

gcloud compute networks subnets create motorlab-subnet \
  --network=motorlab-vpc --region="$REGION" --range=10.10.0.0/24 \
  --enable-private-ip-google-access
```

- **`--subnet-mode=custom`**: la red solo tiene las subredes que creamos.
- **`10.10.0.0/24`**: direcciones privadas de `10.10.0.1` a `10.10.0.254`. Las usan la VM y las instancias del backend.
- **`--enable-private-ip-google-access`**: permite que la VM, sin IP pública, descargue imágenes de Artifact Registry. Es gratis y evita pagar una IP pública o Cloud NAT.

### 8.2 IP interna fija para la base de datos

Así la dirección de la base de datos (`10.10.0.10`) no cambia aunque se recree la VM. Una IP **interna** reservada no tiene coste:

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud compute addresses create motorlab-db-ip \
  --region="$REGION" --subnet=motorlab-subnet --addresses=10.10.0.10
```

### 8.3 Reglas de firewall

Una VPC nueva **bloquea todo el tráfico entrante**. Abrimos solo dos puertos y solo para la VM con la etiqueta `motorlab-db`:

**Dónde:** Git Bash, en cualquier carpeta

```bash
# PostgreSQL, solo desde la subred (de ahí salen las conexiones del backend)
gcloud compute firewall-rules create motorlab-allow-postgres \
  --network=motorlab-vpc --direction=INGRESS --action=ALLOW \
  --rules=tcp:5432 --source-ranges=10.10.0.0/24 --target-tags=motorlab-db

# SSH, solo desde el servicio IAP de Google (para administrar la VM sin IP pública)
gcloud compute firewall-rules create motorlab-allow-ssh-iap \
  --network=motorlab-vpc --direction=INGRESS --action=ALLOW \
  --rules=tcp:22 --source-ranges=35.235.240.0/20 --target-tags=motorlab-db
```

> El puerto 5432 **no** queda abierto a internet: la VM no tiene IP pública y la regla solo admite direcciones de `10.10.0.0/24`.

---

## 9. Secretos (Secret Manager)

Las contraseñas no deben ir en las imágenes ni en el código. Secret Manager las guarda cifradas y Cloud Run las entrega al backend como variables de entorno. Con 2 secretos entras de sobra en la cuota gratuita.

Generamos contraseñas aleatorias con `openssl` (viene con Git Bash). La de la base de datos se genera en hexadecimal (solo `0-9` y `a-f`): la tendrás que pegar en la VM, y así no hay letras que se confundan (`I`/`l`/`1`, `O`/`0`). Se envían con `printf '%s'` para que no lleven un salto de línea al final, que haría que la contraseña no coincidiera:

**Dónde:** Git Bash, en cualquier carpeta

```bash
DB_PASS=$(openssl rand -hex 16)
JWT_SECRET=$(openssl rand -base64 48 | tr -d '+/=\n')

printf '%s' "$DB_PASS"    | gcloud secrets create motorlab-db-pass    --data-file=-
printf '%s' "$JWT_SECRET" | gcloud secrets create motorlab-jwt-secret --data-file=-
```

Para volver a ver la contraseña de la base de datos (la necesitarás en el apartado 10.2):

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud secrets versions access latest --secret=motorlab-db-pass; echo
```

---

## 10. Base de datos en una VM gratuita

### 10.1 Crear la VM

Usamos *Container-Optimized OS* (COS), un sistema de Google pensado para ejecutar contenedores que ya trae Docker instalado.

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud compute instances create motorlab-db --zone="$ZONE" \
  --machine-type=e2-micro \
  --image-family=cos-stable --image-project=cos-cloud \
  --boot-disk-size=20GB --boot-disk-type=pd-standard \
  --network=motorlab-vpc --subnet=motorlab-subnet \
  --private-network-ip=10.10.0.10 --no-address --tags=motorlab-db \
  --service-account="$SA" --scopes=cloud-platform
```

Cada opción, y por qué es la más barata:

| Opción | Qué hace |
|---|---|
| `--machine-type=e2-micro` | 2 vCPU compartidas y 1 GB de RAM. En la prueba local, PostgreSQL con MotorLab usaba unos 70 MB, así que va sobrado. **Gratis** una al mes en `us-central1` |
| `--boot-disk-type=pd-standard` | Disco estándar: es el único incluido en la capa gratuita (hasta 30 GB). El tipo por defecto (`pd-balanced`) **se paga** |
| `--boot-disk-size=20GB` | Espacio para el sistema, Docker y los datos, por debajo de los 30 GB gratuitos |
| `--private-network-ip=10.10.0.10` | Usa la IP reservada en 8.2 |
| `--no-address` | Sin IP pública: más seguro y te ahorras unos 3 € al mes |
| `--tags=motorlab-db` | Le aplica las reglas de firewall del apartado 8.3 |
| `--service-account` + `--scopes` | Permite que la VM descargue imágenes de Artifact Registry |

Si `gcloud` avisa de que un disco pequeño tiene poco rendimiento, ignóralo. Si dice que no hay `e2-micro` disponible en la zona, cambia `ZONE` a `us-central1-b` o `us-central1-c` y repite: sigue siendo gratis mientras la zona sea de `us-central1`.

### 10.2 Arrancar el contenedor de PostgreSQL

Primero copia la contraseña de la base de datos (comando del apartado 9) y elige una contraseña para los usuarios de ejemplo. Después entra por SSH a través de IAP. En Windows se abre una ventana de **PuTTY**; la primera vez `gcloud` genera tu clave SSH y tarda un poco más.

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud compute ssh motorlab-db --zone="$ZONE" --tunnel-through-iap
```

La primera vez, tu usuario de la VM no tiene permiso para usar Docker (el error sería `permission denied while trying to connect to the Docker daemon socket`). Dáselo y sal:

**Dónde:** dentro de la VM (sesión SSH abierta con `gcloud compute ssh`)

```bash
sudo usermod -aG docker $USER
exit
```

> **Ojo:** Container-Optimized OS borra este permiso cada vez que la VM se reinicia. Si más adelante vuelve a salir `permission denied`, repite estos dos comandos y vuelve a entrar, o escribe `sudo` delante de cada `docker` (por ejemplo `sudo docker ps`).

Vuelve a entrar para que el permiso se aplique, y comprueba que `docker ps` ya no da error (debe mostrar una lista vacía):

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud compute ssh motorlab-db --zone="$ZONE" --tunnel-through-iap
```

**Dónde:** dentro de la VM (sesión SSH abierta con `gcloud compute ssh`)

```bash
docker ps
```

Ahora, en la ventana de PuTTY, sustituye `PROYECTO`, `CONTRASEÑA_BD` y `CONTRASEÑA_DEMO` y ejecuta:

- **`PROYECTO`**: tu `PROJECT_ID`.
- **`CONTRASEÑA_BD`**: **exactamente** la del secreto `motorlab-db-pass` (comando del apartado 9). Si no coincide, el backend no podrá conectarse.
- **`CONTRASEÑA_DEMO`**: la eliges tú (mínimo 8 caracteres y sin comillas simples). Es la que usarás para entrar con los usuarios de ejemplo.

En PuTTY se pega con **clic derecho** (`Ctrl+V` no funciona).

**Dónde:** dentro de la VM (sesión SSH abierta con `gcloud compute ssh`)

```bash
docker-credential-gcr configure-docker --registries=us-central1-docker.pkg.dev

docker run -d --name motorlab-db --restart=always \
  -p 5432:5432 \
  -e POSTGRES_PASSWORD='CONTRASEÑA_BD' \
  -e DEMO_PASSWORD='CONTRASEÑA_DEMO' \
  -v motorlab-pgdata:/var/lib/postgresql/data \
  --log-opt max-size=10m --log-opt max-file=3 \
  us-central1-docker.pkg.dev/PROYECTO/motorlab/motorlab-db:1.0

docker logs -f motorlab-db
```

- **`docker-credential-gcr configure-docker`**: permite que Docker, dentro de la VM, descargue imágenes de tu Artifact Registry.
- **`--restart=always`**: el contenedor vuelve a arrancar solo si se reinicia la VM.
- **`-v motorlab-pgdata:…`**: los datos se guardan en un volumen del disco de la VM y sobreviven a reinicios.
- **`--log-opt max-size=10m --log-opt max-file=3`**: limita los logs a 30 MB para que no llenen el disco.
- **`DEMO_PASSWORD`** es opcional. Sin él, los usuarios de ejemplo no pueden entrar.

Espera a ver `Contraseña de los usuarios de ejemplo inicializada` y `database system is ready to accept connections`, y sal de los logs con `Ctrl+C`. Después comprueba los datos y sal de la VM:

**Dónde:** dentro de la VM (sesión SSH abierta con `gcloud compute ssh`)

```bash
docker exec -it motorlab-db psql -U motorlab_usr -d motorlabdb -c "SELECT id, email, rol FROM usuarios;"
exit
```

---

## 11. Backend en Cloud Run

### 11.1 Desplegar

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud run deploy motorlab-backend \
  --image="$REPO/motorlab-backend:1.0" --region="$REGION" \
  --no-invoker-iam-check --port=8080 \
  --memory=1Gi --cpu=1 --cpu-boost --cpu-throttling \
  --min-instances=0 --max-instances=1 \
  --network=motorlab-vpc --subnet=motorlab-subnet --vpc-egress=private-ranges-only \
  --set-env-vars="DB_URL=jdbc:postgresql://10.10.0.10:5432/motorlabdb,DB_USER=motorlab_usr,APP_ASYNC_ENABLED=false,LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_WEB=INFO" \
  --set-secrets="DB_PASS=motorlab-db-pass:latest,JWT_SECRET=motorlab-jwt-secret:latest"
```

| Opción | Qué hace |
|---|---|
| `--no-invoker-iam-check` | El backend es público en internet (lo necesitan el frontend y Stripe). Se usa en lugar de `--allow-unauthenticated` porque las organizaciones nuevas de Google Cloud bloquean dar permisos a `allUsers` (ver apartado 17) |
| `--memory=1Gi --cpu=1` | Recursos de cada instancia. En la prueba local el backend usaba unos 250 MB; con 1 GB va holgado y sigue dentro de la cuota gratuita |
| `--cpu-boost` | Más CPU mientras arranca: el primer acceso tras un rato sin uso tarda menos |
| `--cpu-throttling` | **Facturación por petición**: solo se cobra mientras se atiende una petición |
| `--min-instances=0` | Sin tráfico no hay ninguna instancia encendida (coste 0) |
| `--max-instances=1` | Como máximo una instancia: limita el gasto aunque haya muchas visitas |
| `--network` / `--subnet` | **Direct VPC egress**: el backend toma una IP de `10.10.0.0/24` y puede llegar a la VM |
| `--vpc-egress=private-ranges-only` | Solo el tráfico hacia IP privadas (la base de datos) pasa por la VPC. El resto (Gmail, Stripe) sale directamente a internet |
| `APP_ASYNC_ENABLED=false` | Con facturación por petición, la CPU se frena al enviar la respuesta. El correo de verificación se envía dentro de la petición para que no se quede a medias |
| `LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_WEB=INFO` | Menos logs que en desarrollo (donde está en `DEBUG`) |
| `--set-secrets` | Cloud Run lee los secretos y se los pasa al backend como variables de entorno |

**Arranque en frío.** Con `--min-instances=0`, la primera petición después de un rato sin uso tiene que arrancar Spring Boot: tarda unos **15-25 segundos**. Las siguientes van rápido. Es el precio de no pagar nada mientras la web no se usa.

### 11.2 Guardar la URL y comprobar

**Dónde:** Git Bash, en cualquier carpeta

```bash
BACKEND_URL=$(gcloud run services describe motorlab-backend --region="$REGION" --format="value(status.url)")
echo "$BACKEND_URL"

# Debe responder {"status":"UP"} (la primera vez puede tardar unos segundos)
curl -s "$BACKEND_URL/actuator/health"; echo
```

La base de datos no es accesible desde internet. Para comprobar que el backend sí llega a ella, prueba un login con la `CONTRASEÑA_DEMO` del apartado 10.2. Debe devolver un JSON con `"token"`:

**Dónde:** Git Bash, en cualquier carpeta

```bash
curl -s -X POST "$BACKEND_URL/api/v1/auth/login" -H "Content-Type: application/json" \
  -d '{"email":"admin@taller.example","password":"CONTRASEÑA_DEMO"}'; echo
```

---

## 12. Frontend en Cloud Run

### 12.1 Desplegar

El frontend no necesita la red privada: habla con el backend por su URL pública.

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud run deploy motorlab-frontend \
  --image="$REPO/motorlab-frontend:1.0" --region="$REGION" \
  --no-invoker-iam-check --port=8080 \
  --memory=256Mi --cpu=1 --cpu-throttling \
  --min-instances=0 --max-instances=1 \
  --set-env-vars="BACKEND_URL=$BACKEND_URL"

FRONTEND_URL=$(gcloud run services describe motorlab-frontend --region="$REGION" --format="value(status.url)")
echo "$FRONTEND_URL"
```

Nginx arranca en menos de un segundo, así que el frontend casi no tiene arranque en frío.

### 12.2 Decirle al backend cuál es el frontend

- **`CORS_ORIGINS` es obligatorio**: Nginx reenvía la cabecera `Origin` del frontend y, sin esta variable, Spring rechaza el login con un **403**.
- **`FRONTEND_URL`** se usa en el enlace del correo de verificación y en las páginas de vuelta de Stripe.

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud run services update motorlab-backend --region="$REGION" \
  --update-env-vars="FRONTEND_URL=$FRONTEND_URL,CORS_ORIGINS=$FRONTEND_URL"
```

### 12.3 (Opcional) Dirección propia gratis: `motorlab-taller.web.app`

La dirección de Cloud Run (`https://motorlab-frontend-xxxxxxxxxx-uc.a.run.app`) no se puede elegir. **Firebase Hosting**, que también es de Google, da gratis una dirección `NOMBRE.web.app` con el nombre que tú quieras (si nadie lo ha cogido antes). Firebase recibe las visitas y las reenvía al frontend de Cloud Run: no se cambia nada de lo que ya funciona y la dirección `run.app` sigue funcionando.

```
Navegador ──> https://motorlab-taller.web.app  (Firebase Hosting, gratis)
                     │  reenvía todo
                     v
              motorlab-frontend (Cloud Run, Nginx) ──/api/──> motorlab-backend
```

- **Coste:** 0 €. La capa gratuita de Firebase Hosting incluye 10 GB de almacenamiento y unos 10 GB de tráfico al mes; aquí no se sube ningún archivo y el tráfico de una web de clase es mucho menor.
- Una dirección con dominio propio (por ejemplo `motorlab-taller.com`) **no** es gratis: hay que comprar el dominio (unos 10-15 € al año). Ver 12.3.6.

En los comandos, cambia `motorlab-taller` por el nombre que quieras: solo minúsculas, números y guiones.

#### 12.3.1 Añadir Firebase a tu proyecto (una sola vez)

**Dónde:** navegador

1. Abre <https://console.firebase.google.com> con la misma cuenta de Google Cloud.
2. Pulsa **Crear un proyecto** (o **Añadir proyecto**) y, en el primer paso, elige **"Añadir Firebase a un proyecto de Google Cloud"** (abajo del todo). **No** crees un proyecto nuevo.
3. Elige tu proyecto (el mismo `PROJECT_ID` del apartado 6.2), acepta las condiciones de Firebase y continúa.
4. Cuando pregunte por **Google Analytics**, desactívalo (no hace falta) y pulsa **Añadir Firebase**.

Si te pide confirmar el plan **Blaze**, es porque tu proyecto ya tiene facturación: el plan Blaze mantiene la misma capa gratuita, y tus alertas de gasto del apartado 6.5 siguen activas.

#### 12.3.2 Instalar la herramienta de Firebase e iniciar sesión (una sola vez)

**Dónde:** Git Bash, en cualquier carpeta

```bash
npm install -g firebase-tools
firebase --version
firebase login
```

`firebase login` abre el navegador: elige la misma cuenta y acepta los permisos. Si pregunta si quieres enviar estadísticas de uso (*Allow Firebase to collect CLI usage…*), puedes responder `n`.

#### 12.3.3 Reservar el nombre `motorlab-taller.web.app`

**Dónde:** Git Bash, en la carpeta `MotorLab-backend` (con las variables del apartado 6.2)

```bash
firebase hosting:sites:create motorlab-taller --project "$PROJECT_ID"
```

Si responde que el nombre ya está cogido (*already exists* o *invalid*), elige otro (por ejemplo `motorlab-taller-2026`) y **cámbialo también** en `docker/firebase/firebase.json` (línea `"site"`).

#### 12.3.4 Publicar

El archivo `docker/firebase/firebase.json` (ya incluido en el proyecto) dice a Firebase que reenvíe **todas** las rutas (`**`) al servicio `motorlab-frontend` de Cloud Run:

```json
{
  "hosting": {
    "site": "motorlab-taller",
    "public": "public",
    "ignore": ["firebase.json", "**/.*"],
    "rewrites": [
      { "source": "**", "run": { "serviceId": "motorlab-frontend", "region": "us-central1" } }
    ]
  }
}
```

La carpeta `public` está vacía a propósito (solo tiene un `LEEME.txt`): Firebase no sirve ningún archivo propio.

**Dónde:** Git Bash, en la carpeta `MotorLab-backend` (con las variables del apartado 6.2)

```bash
cd docker/firebase
firebase deploy --only hosting --project "$PROJECT_ID"
cd ../..
```

Al terminar muestra `Hosting URL: https://motorlab-taller.web.app`.

#### 12.3.5 Decirle al backend la nueva dirección

Igual que en el 12.2, el backend tiene que aceptar la nueva dirección o el login dará **403**. Se dejan las dos direcciones (la de Firebase y la de `run.app`) en `CORS_ORIGINS`. Como el valor lleva una coma, se usa `^@^` al principio para que `gcloud` separe las variables con `@` en lugar de con comas.

**Dónde:** Git Bash, en cualquier carpeta (con las variables del apartado 6.2)

```bash
WEB_URL="https://motorlab-taller.web.app"
FRONTEND_URL=$(gcloud run services describe motorlab-frontend --region="$REGION" --format="value(status.url)")

gcloud run services update motorlab-backend --region="$REGION" \
  --update-env-vars="^@^FRONTEND_URL=$WEB_URL@CORS_ORIGINS=$WEB_URL,$FRONTEND_URL"
```

`FRONTEND_URL` pasa a ser la nueva dirección: es la que aparecerá en el enlace del correo de verificación y a la que volverá Stripe después de pagar.

Comprueba:

**Dónde:** Git Bash, en cualquier carpeta

```bash
# Debe responder 200
curl -s -o /dev/null -w "%{http_code}\n" "$WEB_URL/"

# Login a través de Firebase: JSON con "token"
curl -s -X POST "$WEB_URL/api/v1/auth/login" -H "Content-Type: application/json" \
  -H "Origin: $WEB_URL" -d '{"email":"admin@taller.example","password":"CONTRASEÑA_DEMO"}'; echo
```

Y en el navegador, abre `https://motorlab-taller.web.app` y entra con un usuario de ejemplo.

- El webhook de Stripe **no** cambia: Stripe sigue llamando directamente a la URL del backend.
- Si actualizas el frontend (apartado 16), Firebase sigue apuntando al servicio `motorlab-frontend`: no hay que volver a hacer `firebase deploy`.

#### 12.3.6 Si más adelante compras un dominio propio

Si compras un dominio (por ejemplo `motorlab-taller.com`, en Cloudflare, Namecheap, DonDominio…):

1. En la consola de Firebase → **Hosting** → sitio `motorlab-taller` → **Añadir dominio personalizado**.
2. Escribe el dominio y copia los registros DNS (`TXT` y `A`) que te muestra en el panel de tu registrador.
3. Espera a que Firebase lo verifique y genere el certificado HTTPS (de minutos a 24 h).
4. Repite el 12.3.5 con `WEB_URL="https://motorlab-taller.com"` (y añade también `https://motorlab-taller.web.app` a `CORS_ORIGINS` si quieres que siga funcionando).

---

## 13. Pruebas finales en la nube

**Dónde:** Git Bash, en cualquier carpeta

```bash
# 1. Backend vivo
curl -s "$BACKEND_URL/actuator/health"; echo

# 2. Frontend (200) y una ruta de Angular (200)
curl -s -o /dev/null -w "%{http_code}\n" "$FRONTEND_URL/"
curl -s -o /dev/null -w "%{http_code}\n" "$FRONTEND_URL/taller/solicitudes"

# 3. Login a través de Nginx: JSON con "token"
curl -s -X POST "$FRONTEND_URL/api/v1/auth/login" -H "Content-Type: application/json" \
  -H "Origin: $FRONTEND_URL" -d '{"email":"admin@taller.example","password":"CONTRASEÑA_DEMO"}'; echo
```

**Dónde:** navegador

- Abre la URL que mostró `echo "$FRONTEND_URL"` y entra con `admin@taller.example` y tu `CONTRASEÑA_DEMO`.

**Consejo para el día de la presentación.** Abre la web uno o dos minutos antes, para que el backend ya esté arrancado. Si quieres evitar del todo el arranque en frío durante la presentación, deja una instancia encendida solo ese rato (cuesta unos céntimos por hora) y **vuelve a ponerla a 0 al terminar**:

**Dónde:** Git Bash, en cualquier carpeta

```bash
# Antes de presentar
gcloud run services update motorlab-backend --region="$REGION" --min-instances=1

# Al terminar (¡no lo olvides!)
gcloud run services update motorlab-backend --region="$REGION" --min-instances=0
```

---

## 14. Controlar el gasto

### 14.1 Dónde mirar

- **Consola → Facturación → Informes**: el gasto por servicio y por día. Filtra por tu proyecto. Los datos tardan hasta un día en aparecer.
- **Consola → Facturación → Créditos**: cuánto crédito te queda y cuándo caduca.
- Los **correos de alerta** del apartado 6.5.

### 14.2 Revisión rápida (una vez a la semana)

**Dónde:** Git Bash, en cualquier carpeta

```bash
# Servicios de Cloud Run: deben ser solo 2
gcloud run services list --region="$REGION"

# Debe haber 0 instancias mínimas en los dos servicios
gcloud run services describe motorlab-backend  --region="$REGION" --format="value(spec.template.metadata.annotations)" | tr ';' '\n' | grep -i minScale
gcloud run services describe motorlab-frontend --region="$REGION" --format="value(spec.template.metadata.annotations)" | tr ';' '\n' | grep -i minScale

# Solo 1 VM, de tipo e2-micro, en us-central1
gcloud compute instances list --format="table(name,zone.basename(),machineType.basename(),status)"

# Discos: solo 1, pd-standard, 20 GB
gcloud compute disks list --format="table(name,zone.basename(),type.basename(),sizeGb)"

# IP públicas reservadas: no debe haber ninguna (EXTERNAL)
gcloud compute addresses list --format="table(name,addressType,address)"

# Imágenes guardadas: una versión de cada
gcloud artifacts docker images list "$REPO" --include-tags
```

Si los comandos de `minScale` no muestran nada o muestran `0`, está bien. Si alguno muestra `1` o más, ponlo a 0 con el comando del apartado 13.

### 14.3 Qué hacer si llega una alerta

1. Mira en **Facturación → Informes** qué servicio está gastando.
2. Las causas más probables, y cómo arreglarlas:

| Causa | Solución |
|---|---|
| `--min-instances` se quedó en 1 | `gcloud run services update … --min-instances=0` |
| La VM no es `e2-micro`, el disco no es `pd-standard` o está fuera de `us-central1` | Borra la VM y créala de nuevo con el comando del apartado 10.1 (antes, haz una copia de seguridad, apartado 15) |
| Hay una IP pública o un Cloud NAT creados | Bórralos (`gcloud compute addresses delete …`) |
| Muchas versiones de imágenes | Borra las antiguas (apartado 16) |
| Mucho tráfico | Revisa los logs de Cloud Run; `--max-instances=1` ya limita el gasto |

3. Si no sabes qué es y quieres parar el gasto ya, apaga la VM (los datos se conservan) y deja los servicios de Cloud Run sin instancias:

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud compute instances stop motorlab-db --zone="$ZONE"
```

Cloud Run sin peticiones ya no cuesta nada. Vuelve a encender la VM con `gcloud compute instances start motorlab-db --zone="$ZONE"`.

---

## 15. Copias de seguridad (gratis)

Las instantáneas de disco de Google cuestan dinero. Es más barato (gratis) guardar una copia de la base de datos en tu ordenador con `pg_dump`.

**1. Generar la copia dentro de la VM.** Entra por SSH (`gcloud compute ssh motorlab-db --zone="$ZONE" --tunnel-through-iap`) y ejecuta:

**Dónde:** dentro de la VM (sesión SSH abierta con `gcloud compute ssh`)

```bash
sudo docker exec motorlab-db pg_dump -U motorlab_usr -d motorlabdb -Fc -f /tmp/motorlab.dump
sudo docker cp motorlab-db:/tmp/motorlab.dump ~/motorlab.dump
sudo chown $USER ~/motorlab.dump
exit
```

**2. Descargarla a tu ordenador:**

**Dónde:** Git Bash, en la carpeta `MotorLab-backend`

```bash
mkdir -p ../copias-motorlab
gcloud compute scp motorlab-db:motorlab.dump "../copias-motorlab/motorlab-$(date +%F).dump" \
  --zone="$ZONE" --tunnel-through-iap
```

La copia se guarda **fuera del repositorio** (`../copias-motorlab`): contiene datos personales y **no debe subirse a Git**.

**Para restaurar** una copia: súbela con `gcloud compute scp` en sentido contrario (`"../copias-motorlab/ARCHIVO.dump" motorlab-db:motorlab.dump`) y, dentro de la VM:

**Dónde:** dentro de la VM (sesión SSH abierta con `gcloud compute ssh`)

```bash
sudo docker cp ~/motorlab.dump motorlab-db:/tmp/motorlab.dump
sudo docker exec motorlab-db pg_restore -U motorlab_usr -d motorlabdb --clean --if-exists /tmp/motorlab.dump
```

---

## 16. Actualizar una versión

Cada vez que cambies el código: construye con una etiqueta nueva, súbela, despliégala y **borra la anterior** para no pagar almacenamiento.

**Backend** (para el frontend es igual, cambiando `motorlab-backend` por `motorlab-frontend` y `.` por `../MotorLab-frontend`):

**Dónde:** Git Bash, en la carpeta `MotorLab-backend`

```bash
docker build --platform linux/amd64 -t "$REPO/motorlab-backend:1.1" .
docker push "$REPO/motorlab-backend:1.1"
gcloud run deploy motorlab-backend --image="$REPO/motorlab-backend:1.1" --region="$REGION"

# Cuando compruebes que la nueva funciona, borra la anterior
gcloud artifacts docker images delete "$REPO/motorlab-backend:1.0" --delete-tags --quiet
```

`gcloud run deploy` conserva las variables, los secretos y la configuración de red del despliegue anterior.

**Cambios en la base de datos.** Si modificas el esquema, crea un script de migración (como los `docs/migracion_*.sql`) y aplícalo sin borrar datos. Primero cópialo a la VM:

**Dónde:** Git Bash, en la carpeta `MotorLab-backend`

```bash
gcloud compute scp docs/migracion_ejemplo.sql motorlab-db: --zone="$ZONE" --tunnel-through-iap
```

Después aplícalo dentro de la VM:

**Dónde:** dentro de la VM (sesión SSH abierta con `gcloud compute ssh`)

```bash
sudo docker exec -i motorlab-db psql -U motorlab_usr -d motorlabdb < ~/migracion_ejemplo.sql
```

Para **empezar la base de datos de cero** (se pierden todos los datos), borra el contenedor y el volumen y repite el `docker run` del apartado 10.2:

**Dónde:** dentro de la VM (sesión SSH abierta con `gcloud compute ssh`)

```bash
sudo docker rm -f motorlab-db && sudo docker volume rm motorlab-pgdata
```

---

## 17. Problemas frecuentes

| Síntoma | Causa probable | Solución |
|---|---|---|
| `CONSUMER_SUSPENDED` | Google ha suspendido el proyecto | Apartado 0.1: recurre; no crees cuentas nuevas para saltártelo |
| `exceeded your allotted project quota` | La cuenta no puede crear más proyectos | Usa el proyecto que ya tienes; si necesitas más, pide cuota en <https://support.google.com/code/contact/project_quota_increase> |
| `docker compose up`: `ports are not available … 8090` o `8081` | Otro programa (otro backend, otro contenedor) ya usa ese puerto en tu ordenador | Páralo, o cambia el primer número de `ports:` en `docker-compose.yml` (por ejemplo `"8092:8080"`). Para ver quién lo usa, ejecuta `netstat -ano` y busca la línea con `:8090` en estado `LISTENING` |
| Variables vacías (`$REGION`, `$REPO`…) | Has abierto una terminal nueva | Repite el bloque del apartado 6.2 |
| Error con rutas (`C:/Program Files/Git/...` aparece en un argumento) | Git Bash convierte en rutas de Windows los argumentos que empiezan por `/` | Pon `MSYS_NO_PATHCONV=1` delante del comando |
| `ZONE_RESOURCE_POOL_EXHAUSTED` al crear la VM | No quedan `e2-micro` libres en esa zona | Usa `ZONE="us-central1-b"` o `us-central1-c` |
| La primera visita tarda 15-25 s | Arranque en frío del backend con `--min-instances=0` | Es normal; ver el consejo del apartado 13 |
| Backend no arranca: `Connection refused` o timeout a `10.10.0.10` | Falta `--network`/`--subnet`, una regla de firewall o el contenedor de la VM está parado | Revisa 8.3 y 11.1; en la VM, `docker ps` y `docker logs motorlab-db` |
| `password authentication failed for user "motorlab_usr"` (o `Unable to determine Dialect without JDBC metadata`) | La base de datos se creó con una contraseña distinta de la del secreto `motorlab-db-pass` (por ejemplo, una letra mal copiada) | Copia la del secreto (apartado 9) y, dentro de la VM, cámbiala sin perder datos: `docker exec motorlab-db psql -U motorlab_usr -d motorlabdb -c "ALTER USER motorlab_usr PASSWORD 'LA_DEL_SECRETO';"`. Después repite el `gcloud run deploy` |
| `El secreto JWT debe tener al menos 32 caracteres` | `JWT_SECRET` corto o vacío | Revisa el secreto `motorlab-jwt-secret` |
| Login devuelve **403** desde el frontend | `CORS_ORIGINS` no coincide con la URL del frontend | Repite el apartado 12.2 |
| `motorlab-taller.web.app` muestra *Site Not Found* | Falta el `firebase deploy` o el nombre de `"site"` en `firebase.json` no coincide con el sitio creado | Repite 12.3.3 y 12.3.4 |
| Login con **403** solo desde `.web.app` | Falta la dirección de Firebase en `CORS_ORIGINS` | Repite el 12.3.5 |
| Frontend devuelve **502** en `/api/` | `BACKEND_URL` mal escrita o con `/` al final | `gcloud run services update motorlab-frontend --region="$REGION" --update-env-vars=BACKEND_URL=...` |
| La VM no descarga la imagen (`denied` o timeout) | Falta *Private Google Access* o el rol `artifactregistry.reader` | Revisa 6.4 y 8.1; repite `docker-credential-gcr configure-docker` en la VM |
| `Setting IAM policy failed` o `do not belong to a permitted customer, perhaps due to an organization policy` | Tu proyecto pertenece a una organización con la política *Domain restricted sharing*, que impide dar permisos a `allUsers` (lo que hace `--allow-unauthenticated`) | Despliega con `--no-invoker-iam-check`, como en los apartados 11.1 y 12.1. Hace el servicio público sin tocar la política |
| Los usuarios de ejemplo no pueden entrar | El contenedor se arrancó sin `DEMO_PASSWORD` | Empieza de cero con la variable, o registra usuarios nuevos |
| No llega el correo de verificación | El correo no está configurado | Sin `MAIL_*` ni `GMAIL_*`, el enlace solo se escribe en los logs del backend |

Logs del backend en la nube:

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud run services logs read motorlab-backend --region="$REGION" --limit=50
```

---

## 18. Variables opcionales del backend

Correo con la API de Gmail. Guarda antes los secretos en Secret Manager, como en el apartado 9:

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud run services update motorlab-backend --region="$REGION" \
  --update-env-vars="GMAIL_CLIENT_ID=...,MAIL_FROM=taller@ejemplo.com" \
  --update-secrets="GMAIL_CLIENT_SECRET=motorlab-gmail-secret:latest,GMAIL_REFRESH_TOKEN=motorlab-gmail-refresh:latest"
```

Stripe (solo claves de prueba `sk_test_…`). En el panel de Stripe, en *Developers → Webhooks*, el endpoint es `https://<URL-del-backend>/api/v1/pagos/stripe/webhook`.

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud run services update motorlab-backend --region="$REGION" \
  --update-secrets="STRIPE_SECRET_KEY=motorlab-stripe-key:latest,STRIPE_WEBHOOK_SECRET=motorlab-stripe-webhook:latest"
```

Cada secreto nuevo es una versión más en Secret Manager. Hasta 6 versiones activas son gratis; con Gmail y Stripe tendrías 6 en total.

Datos del taller en el PDF del presupuesto: `TALLER_NOMBRE`, `TALLER_DIRECCION`, `TALLER_TELEFONO`, `TALLER_EMAIL` y `TALLER_CIF`, con `--update-env-vars`.

---

## 19. Pausar o borrar el proyecto

Hay dos opciones:

| | Opción A: pausar | Opción B: borrar todo |
|---|---|---|
| Para qué | Dejar de usar la web unas semanas y volver a arrancarla igual | El proyecto ha terminado y no lo vas a usar más |
| Datos de la base de datos | Se conservan | Se pierden (salvo la copia del apartado 15) |
| Volver a arrancar | Dos comandos (19.A.3) | Repetir la guía desde el apartado 6 |
| Gasto mientras tanto | 0 € o unos céntimos al mes (ver 19.A.2) | 0 € |

### 19.A Pausar sin borrar nada

#### 19.A.1 Pausar

Antes, haz una copia de seguridad (apartado 15) por si acaso.

**Dónde:** Git Bash, en cualquier carpeta (con las variables del apartado 6.2)

```bash
# 1. Desactivar los dos servicios de Cloud Run: dejan de atender peticiones
gcloud run services update motorlab-frontend --region="$REGION" --scaling=0
gcloud run services update motorlab-backend --region="$REGION" --scaling=0

# 2. Apagar la VM (el disco y los datos se conservan)
gcloud compute instances stop motorlab-db --zone="$ZONE"

# 3. Comprobar: la VM debe estar TERMINATED
gcloud compute instances list --format="table(name,status)"
```

- **`--scaling=0`** desactiva el servicio: nadie puede arrancarlo desde internet (devuelve *Service unavailable*), así que no hay ningún gasto aunque alguien visite la URL. Se conservan la URL, la imagen, las variables y los secretos.
- **`instances stop`** apaga la VM. `TERMINATED` significa "apagada", no borrada.

#### 19.A.2 Qué se conserva y si cuesta algo

| Recurso | Se conserva | Coste en pausa |
|---|---|---|
| Servicios de Cloud Run (URL, variables, secretos) | Sí | 0 € (no hay instancias) |
| VM apagada | Sí | 0 € (las VM apagadas no cobran CPU ni memoria) |
| Disco de la VM, con la base de datos (20 GB `pd-standard`) | Sí | 0 € (dentro de los 30 GB gratis de `us-central1`) |
| IP interna `10.10.0.10`, red, subred y firewall | Sí | 0 € |
| Imágenes de Artifact Registry | Sí | 0 € si ocupan menos de 0,5 GB; si no, unos céntimos al mes |
| Secretos de Secret Manager | Sí | 0 € hasta 6 versiones activas; unos céntimos por cada versión de más |
| Presupuesto y alertas | Sí | 0 € |

Para no pasar de 6 versiones de secretos, destruye las versiones viejas que ya no uses (por ejemplo, las contraseñas antiguas de la base de datos):

**Dónde:** Git Bash, en cualquier carpeta

```bash
# Ver las versiones de un secreto
gcloud secrets versions list motorlab-db-pass

# Destruir una versión vieja (cambia 1 por su número; nunca la última)
gcloud secrets versions destroy 1 --secret=motorlab-db-pass --quiet
```

#### 19.A.3 Volver a arrancar

**Dónde:** Git Bash, en cualquier carpeta (con las variables del apartado 6.2)

```bash
# 1. Encender la VM. El contenedor de PostgreSQL arranca solo (--restart=always)
gcloud compute instances start motorlab-db --zone="$ZONE"

# 2. Reactivar los dos servicios (escalado automático, como antes)
gcloud run services update motorlab-backend --region="$REGION" --scaling=auto
gcloud run services update motorlab-frontend --region="$REGION" --scaling=auto
```

Espera **1-2 minutos** a que la VM y PostgreSQL arranquen, y comprueba:

**Dónde:** Git Bash, en cualquier carpeta

```bash
BACKEND_URL=$(gcloud run services describe motorlab-backend --region="$REGION" --format="value(status.url)")
FRONTEND_URL=$(gcloud run services describe motorlab-frontend --region="$REGION" --format="value(status.url)")

# Debe responder {"status":"UP"} (la primera vez tarda unos segundos)
curl -s "$BACKEND_URL/actuator/health"; echo

# Debe responder 200
curl -s -o /dev/null -w "%{http_code}\n" "$FRONTEND_URL/"
```

Repite también la **revisión rápida del apartado 14.2** para confirmar que las instancias mínimas siguen en 0.

- Las URL no cambian: la web queda exactamente igual que antes de pausarla, con los mismos datos.
- Al reiniciarse la VM, se pierde el permiso de Docker de tu usuario (apartado 10.2). Si entras por SSH, usa `sudo docker ...` o repite `sudo usermod -aG docker $USER`.
- Si el backend da errores de conexión justo después de arrancar, es que PostgreSQL aún no estaba listo: espera un minuto y vuelve a probar.

### 19.B Borrar todo

Cuando ya no necesites la web, haz una copia de seguridad (apartado 15) y borra todos los recursos, así no se cobra nada más.

**Dónde:** Git Bash, en cualquier carpeta

```bash
gcloud run services delete motorlab-frontend --region="$REGION" --quiet
gcloud run services delete motorlab-backend --region="$REGION" --quiet
gcloud compute instances delete motorlab-db --zone="$ZONE" --quiet
gcloud compute addresses delete motorlab-db-ip --region="$REGION" --quiet
gcloud compute firewall-rules delete motorlab-allow-postgres motorlab-allow-ssh-iap --quiet
gcloud compute networks subnets delete motorlab-subnet --region="$REGION" --quiet
gcloud compute networks delete motorlab-vpc --quiet
gcloud artifacts repositories delete motorlab --location="$REGION" --quiet
gcloud secrets delete motorlab-db-pass --quiet
gcloud secrets delete motorlab-jwt-secret --quiet

# Solo si hiciste el 12.3 (dirección .web.app)
firebase hosting:disable --site motorlab-taller --project "$PROJECT_ID" --force

# Solo si los creaste (apartado 18)
gcloud secrets delete motorlab-mail-pass --quiet
gcloud secrets delete motorlab-stripe-key --quiet
gcloud secrets delete motorlab-stripe-webhook --quiet
```

Comprueba en **Facturación → Informes**, uno o dos días después, que el gasto diario es 0 €.
