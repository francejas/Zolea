# 🏖️ Zolea

**Sistema de gestión y reservas para balnearios**  
Proyecto académico · Programación 4 · Universidad Tecnológica Nacional (UTN)

---

## ¿Qué es Zolea?

Zolea es una plataforma completa para la administración de balnearios y la reserva de carpas y sombrillas. Los clientes pueden explorar balnearios, elegir su unidad en un mapa interactivo, pagar online con MercadoPago y acceder al balneario con un código QR. Los administradores cuentan con un panel completo para gestionar reservas, unidades, precios y validar el ingreso de huéspedes.

El backend está hecho en Spring Boot y el frontend en Angular 22, los dos en este repositorio: el
frontend vive en `frontend/`. Las reglas del negocio, los permisos y el cobro están cubiertos por
pruebas automáticas, y el porqué de cada decisión de arquitectura está en
[docs/decisiones.md](docs/decisiones.md).

Para consumir la API desde el frontend, la guía es
[docs/guia-frontend.md](docs/guia-frontend.md).

---

## 🌐 Demo

Zolea no tiene despliegue público: se levanta en la computadora. El backend, como se explica en
«Instalación y desarrollo local», más abajo; el frontend, como dice
[frontend/README.md](frontend/README.md). Con todo corriendo:

| Recurso | URL |
|---|---|
| Frontend | `http://localhost:4200` |
| API Swagger | `http://localhost:8080/swagger-ui/index.html` |

### Cuentas de prueba

La demo se recarga cada vez que arranca el backend. **Todas las cuentas usan la contraseña
`admin123`**. Los estados de reservas se generan relativos al día de carga.

#### Clientes

| Cuenta | Pend. | Hoy | Próx. | Termin. | Cancel. | Reseñas |
|---|---:|---:|---:|---:|---:|---:|
| `santi.rodriguez@gmail.com` | 1 | 1 | 1 | 4 | 1 | 3 |
| `nati.romero@gmail.com` | 1 | 1 | 0 | 1 | 0 | 0 |
| `cami.martinez@gmail.com` | 1 | 1 | 1 | 2 | 0 | 1 |
| `vale.garcia@gmail.com` | 0 | 1 | 1 | 3 | 1 | 1 |
| `matias.fern@gmail.com` | 1 | 0 | 1 | 2 | 2 | 0 |
| `lucho.torres@gmail.com` | 1 | 0 | 0 | 3 | 0 | 0 |
| `nacho.perez@gmail.com` | 2 | 0 | 0 | 1 | 0 | 0 |
| `rocio.villalba@gmail.com` | 1 | 0 | 1 | 2 | 0 | 2 |
| `seba.medina@gmail.com` | 1 | 0 | 1 | 2 | 0 | 0 |
| `sofi.molina@gmail.com` | 2 | 0 | 0 | 1 | 0 | 0 |
| `nico.acosta@gmail.com` | 1 | 1 | 0 | 0 | 0 | 0 |
| `tomi.gut@gmail.com` | 0 | 1 | 0 | 1 | 1 | 1 |
| `mili.jimenez@gmail.com` | 0 | 1 | 0 | 1 | 1 | 0 |
| `flor.diaz@gmail.com` | 0 | 0 | 0 | 1 | 2 | 0 |
| `agus.lopez@gmail.com` | 0 | 0 | 0 | 3 | 0 | 2 |
| `eze.sanchez@gmail.com` | 0 | 1 | 0 | 2 | 0 | 1 |
| `facu.ruiz@gmail.com` | 0 | 1 | 0 | 2 | 0 | 2 |
| `mice.flores@gmail.com` | 0 | 1 | 0 | 2 | 0 | 1 |
| `ramiro.gomez@gmail.com` | 0 | 0 | 0 | 3 | 0 | 0 |
| `mostrador@zolea.com` | 0 | 2 | 0 | 0 | 0 | 0 |

#### Administradores

| Cuenta | Balneario | Unidades activas | Reservas | Pend. | Confirm. | Cancel. |
|---|---|---:|---:|---:|---:|---:|
| `admin.mdp@zolea.com` | Zolea Club de Playa | 36 | 40 | 3 | 32 | 5 |
| `admin.pinamar@zolea.com` | Ocean View Resort | 19 | 12 | 2 | 9 | 1 |
| `admin.gesell@zolea.com` | Arena Dorada | 19 | 8 | 2 | 5 | 1 |
| `admin.miramar@zolea.com` | Costa Sur | 19 | 7 | 2 | 4 | 1 |
| `admin.necochea@zolea.com` | Mar del Sur | 15 | 7 | 3 | 4 | 0 |
| `zolea@zolea.com` | Sin balneario | — | 0 | 0 | 0 | 0 |

`admin.mdp@zolea.com` es la cuenta más completa para probar el panel. `zolea@zolea.com` sirve
para el catálogo de servicios y el alta de balnearios.

---

## ✨ Características

### Para clientes
- Exploración de balnearios con filtros por ciudad y nombre
- **Mapa interactivo** de carpas y sombrillas con selección visual (estilo selector de asientos)
- Reserva online con pago integrado vía **MercadoPago Sandbox**
- Ingreso al balneario con **código QR** generado automáticamente por huésped
- Panel personal con reservas activas, próximas e historial completo
- Visualización del estado de cada reserva (pendiente, confirmada, cancelada)
- **Resumen de las reseñas** en la ficha («Lo que dicen los clientes») y **búsqueda con una frase** en la portada, con la IA de Gemini (ver [IA con Gemini](#6-opcional-ia-con-gemini))

### Para administradores
- **Dashboard** con métricas en tiempo real: reservas del día, unidades libres, ingresos del mes
- Gestión de unidades: crear, bloquear, dar de baja, actualizar precios individualmente
- **Reservas presenciales (walk-in)** con confirmación y QR instantáneo
- Validación de ingreso por **código QR** o **DNI**
- Historial completo de todas las reservas del balneario

---

## 🛠️ Stack tecnológico

### Backend
| Tecnología | Versión | Rol |
|---|---|---|
| Java | 21 | Lenguaje |
| Spring Boot | 4.0.6 | Framework principal |
| Spring Security + JWT | JJWT 0.12.7 | Autenticación stateless |
| Spring Data JPA / Hibernate | — | ORM y persistencia |
| MySQL | 8.0 | Base de datos relacional |
| MercadoPago SDK | 2.1.23 | Procesamiento de pagos |
| springdoc-openapi | 2.8.6 | Documentación Swagger / OpenAPI 3 |
| Lombok | — | Reducción de boilerplate |
| Docker + Docker Compose | — | Contenerización |

### Frontend
| Tecnología | Versión | Rol |
|---|---|---|
| Angular | 22 | Framework de la interfaz |
| TypeScript | — | Tipado estático |
| SCSS | — | Estilos |

### Entorno de ejecución

El entorno verificado del proyecto es local: Angular corre en el puerto 4200, Spring Boot en el
8080 y MySQL en el 3307, todos con Docker Compose salvo el frontend cuando se ejecuta con Angular
CLI. Para probar pagos de MercadoPago en local se puede agregar un túnel HTTPS temporal con ngrok.

---

## 🏗️ Arquitectura

### Desarrollo local
```
┌─────────────────────────────┐
│   Angular (Puerto 4200)      │
│   Frontend                   │
└──────────────┬──────────────┘
               │ REST + JWT
               ▼
┌─────────────────────────────┐
│  Spring Boot (Puerto 8080)   │
│  Backend                     │
└──────────┬──────────────────┘
           │
    ┌──────┴──────┐
    ▼             ▼
 MySQL 8.0    MercadoPago API
 (Puerto 3307)
```

### Pagos locales con ngrok
```
MercadoPago API
      │ callbacks HTTPS
      ▼
    ngrok ─────► Spring Boot local:8080
```

---

## 💳 Flujo de reserva

```
Cliente selecciona balneario
        ↓
Elige unidad en el mapa interactivo
        ↓
Completa datos (fechas + huéspedes)
        ↓
POST /api/bookings → reserva PENDING + paymentUrl de MercadoPago
        ↓
Redirige a MercadoPago Sandbox → el cliente paga
        ↓
        ├─── MercadoPago avisa por su cuenta ────┐
        │    POST /api/bookings/notifications    │   ← no depende del navegador
        │                                        │
        └─── El navegador del cliente vuelve ────┤
             GET /api/bookings/success           │
                                                 ↓
            Se consulta el pago contra MercadoPago:
            ¿existe? ¿aprobado? ¿es de esta reserva?
                                                 ↓
            Se registra el cobro (número único) y se
            confirma la reserva → un QR por huésped
                                                 ↓
Redirige a <FRONTEND_URL>/payment/success?bookingId=X
        ↓
En el balneario: Admin escanea QR o valida por DNI
POST /api/guests/validate/{token}
        ↓
Ingreso validado ✓
```

**Hay dos caminos de confirmación y con cualquiera alcanza.** El aviso automático no depende
de que el cliente vuelva del sitio de MercadoPago; el retorno funciona aunque el aviso se
pierda. Ninguno de los dos confirma por lo que diga la URL: los dos consultan el pago contra
MercadoPago primero. El detalle completo está en [docs/flujo-de-pago.md](docs/flujo-de-pago.md).

---

## 📡 Endpoints de la API

Con el backend corriendo, la documentación interactiva está en:
```
http://localhost:8080/swagger-ui/index.html
```
(La dirección pública de ngrok sirve la misma documentación cuando el túnel está levantado.)

### Referencia rápida

| Método | Ruta | Auth | Descripción |
|---|---|---|---|
| `POST` | `/api/auth/login` | — | Obtener JWT |
| `POST` | `/api/clients` | — | Registrar cliente |
| `GET` | `/api/clients` | ADMIN | Los clientes de su balneario, con su historial ahí |
| `GET` | `/api/clients/{id}` | DUEÑO | Perfil del cliente (un admin, solo el suyo) |
| `PUT` | `/api/clients/{id}` | DUEÑO | Actualizar perfil (un admin, solo el suyo) |
| `GET` | `/api/resorts` | — | Listar balnearios; con filtros, los que tienen lugar (`q`, `from`, `to`, `type`, `maxPrice`, `amenityIds`) |
| `GET` | `/api/resorts/{id}` | — | Detalle + unidades del balneario |
| `GET` | `/api/resorts/{id}/occupied-units` | — | Unidades ocupadas entre `from` y `to` |
| `POST` | `/api/resorts/search/interpret` | — | Los filtros de `GET /api/resorts` que salen de una frase, con la IA. `503` si la IA no está disponible |
| `GET` | `/api/resorts/my` | ADMIN | Mi balneario |
| `PUT` | `/api/resorts/my` | ADMIN | Actualizar datos del balneario |
| `PUT` | `/api/resorts/my/plan` | ADMIN | Guardar el plano: la casilla de cada unidad en la grilla |
| `POST` | `/api/resorts/my/photos` | ADMIN | Subir fotos (multipart, jpg, png o webp de hasta 5 MB, hasta 10 por balneario) |
| `PUT` | `/api/resorts/my/photos/order` | ADMIN | Ordenar las fotos; la primera es la portada |
| `DELETE` | `/api/resorts/my/photos/{photoId}` | ADMIN | Borrar una foto |
| `GET` | `/api/resorts/{id}/photos/{photoId}` | — | Ver una foto |
| `POST` | `/api/resorts` | Cuenta de Zolea | Dar de alta un balneario. El administrador de un balneario recibe `403` |
| `PUT` | `/api/resorts/{id}` | ADMIN del balneario | Actualizar balneario por ID |
| `PUT` | `/api/resorts/{id}/inactive` | ADMIN del balneario | Desactivar balneario |
| `PUT` | `/api/resorts/{id}/active` | ADMIN del balneario | Activar balneario |
| `POST` | `/api/bookings` | CLIENTE | Crear reserva a su nombre (flujo MercadoPago); un admin usa el mostrador |
| `POST` | `/api/bookings/{id}/pay` | DUEÑO o ADMIN | Reintentar pago (reserva PENDING) |
| `POST` | `/api/bookings/walkin` | ADMIN del balneario | Reserva presencial instantánea, en una unidad de su balneario |
| `GET` | `/api/bookings` | ADMIN | Reservas del balneario del admin |
| `GET` | `/api/bookings/{id}` | DUEÑO o ADMIN | Detalle de reserva |
| `GET` | `/api/bookings/client/{id}` | DUEÑO | Reservas de un cliente (el admin ve a sus clientes en `GET /api/clients`) |
| `PATCH` | `/api/bookings/{id}/cancel` | DUEÑO o ADMIN | Cancelar reserva |
| `GET` | `/api/bookings/success` | — | Retorno de pago exitoso (MercadoPago) |
| `GET` | `/api/bookings/pending` | — | Retorno de pago pendiente (MercadoPago) |
| `GET` | `/api/bookings/failure` | — | Retorno de pago fallido (MercadoPago) |
| `POST` | `/api/bookings/notifications` | — | Aviso automático de MercadoPago (webhook) |
| `GET` | `/api/rental-units` | AUTH | Listar unidades (el admin ve las de su balneario) |
| `POST` | `/api/rental-units` | ADMIN | Crear unidad |
| `PATCH` | `/api/rental-units/{id}/price` | ADMIN | Actualizar precio |
| `PATCH` | `/api/rental-units/{id}/block` | ADMIN | Bloquear / desbloquear |
| `PATCH` | `/api/rental-units/{id}/retire` | ADMIN | Dar de baja (definitiva; sin reservas por delante) |
| `POST` | `/api/guests/validate/{token}` | — | Validar QR |
| `POST` | `/api/guests/validate/dni/{dni}` | — | Validar por DNI |
| `GET` | `/api/amenities`, `/api/amenities/{id}` | — | Servicios del balneario |
| `POST`, `PUT`, `DELETE` | `/api/amenities` | Cuenta de Zolea | Administrar el catálogo de servicios. El administrador de un balneario recibe `403`: elige los suyos en `PUT /api/resorts/my` |

**DUEÑO o ADMIN** quiere decir que el recurso solo lo ve quien es su titular, o el administrador
del balneario de la reserva; el de otro balneario recibe `404`, igual que si no existiera (RNF03). **DUEÑO** es solo el
titular, también cuando quien pide es un administrador. La matriz de accesos cruzados
(`CrossAccessMatrixTest`) prueba cada una de estas operaciones sin token, con un cliente ajeno, con
el administrador de otro balneario y con quien sí puede. Los endpoints de MercadoPago son públicos porque quien los
llama no tiene el token de la aplicación — y por eso no le creen a lo que les llega.

### Autenticación

```http
Authorization: Bearer <JWT>
```

El JWT se obtiene con `POST /api/auth/login`, dura **una hora** y lleva el email y el rol.

El rol que decide los permisos se lee **de la base en cada pedido**, no del token: si a alguien
se le quita el rol de administrador, el cambio tiene efecto en el pedido siguiente en lugar de
esperar a que venza su token.

---

## 🚀 Instalación y desarrollo local

### Prerrequisitos

- [Docker](https://www.docker.com/) y Docker Compose
- [Node.js 24+](https://nodejs.org/)
- [Java 21](https://adoptium.net/) + Maven (opcional, solo sin Docker)

### 1. Clonar el repositorio

```bash
git clone https://github.com/francejas/Zolea.git
cd Zolea
```

### 2. Configurar variables de entorno

Creá un `.env` en la raíz del proyecto:

```env
# MercadoPago (modo sandbox)
MP_ACCESS_TOKEN=TEST-xxxxxxxxxxxxxxxxxxxx

# URL pública del backend — usá ngrok para desarrollo local
NGROK_BASE_URL=https://xxxx.ngrok-free.app

# URL del frontend — 4200 es el puerto de Angular
FRONTEND_URL=http://localhost:4200

# JWT — usá una clave larga y aleatoria en producción
JWT_SECRET=tu_clave_secreta_muy_larga_aqui

# Gemini (opcional) — sin clave, la app anda igual, sin el resumen ni la búsqueda con una frase
GEMINI_API_KEY=

# Emails de la reserva (opcional) — sin MAIL_HOST no se manda ninguno y la app anda igual.
# En dev y en Docker van por defecto a Mailpit (http://localhost:8025): dejalos comentados.
# MAIL_HOST=smtp.ejemplo.com
# MAIL_PORT=587
# MAIL_USERNAME=
# MAIL_PASSWORD=
# MAIL_FROM=no-responder@zolea.com
# SUPPORT_EMAIL=soporte@zolea.com
```

Los emails de la reserva (confirmación con los QR, cancelación, recordatorio y vencida) salen por
SMTP. En local, con el perfil `dev` y con Docker Compose, van a **Mailpit**, que los recibe todos
sin reenviarlos y los muestra en `http://localhost:8025`: los datos de demostración tienen emails
reales. Para correr el backend fuera de Docker, levantalo junto con la base:
`docker compose up -d db mailpit`. Las variables `MAIL_*` y `SUPPORT_EMAIL` del `.env` le llegan
también al contenedor del backend (`docker-compose.yml`).

### 3. Levantar el backend con Docker

```bash
docker compose up --build
```

Levanta:
- **MySQL 8.0** en `localhost:3307` (con datos de prueba cargados automáticamente)
- **Backend Spring Boot** en `http://localhost:8080`
- **Mailpit** en `http://localhost:8025`, la casilla donde llegan los emails de prueba

Para recargar datos de seed sin reconstruir la imagen:

```bash
docker compose up --build -d backend
```

### 4. Correr las pruebas

```bash
docker compose up -d db     # las pruebas necesitan la base levantada
./mvnw test
```

Las pruebas de integración levantan la aplicación entera contra el MySQL de `docker-compose` sobre
un schema aparte (`zolea_test`), creado y destruido en cada corrida.
Los datos de demostración no se tocan.

Si el contenedor está apagado, fallan con `Communications link failure`: no es una regresión,
falta la base.

Para medir además la cobertura:

```bash
./mvnw verify                          # el informe queda en target/site/jacoco/index.html
```

`verify` falla si la cobertura de instrucciones baja del 70 % (RNF11), así que el CI la controla en
cada envío.

Todo esto corre solo en cada push a `main` o `develop` y en cada pull request, salvo que el cambio
sea solo del frontend: ver [.github/workflows/ci.yml](.github/workflows/ci.yml). El frontend tiene
el suyo, [.github/workflows/frontend.yml](.github/workflows/frontend.yml).

### 5. (Opcional) Habilitar pagos con MercadoPago en local

MercadoPago necesita una URL pública HTTPS para los callbacks. Usá [ngrok](https://ngrok.com):

```bash
ngrok http 8080
# Copiá la URL HTTPS generada → pegála en NGROK_BASE_URL del .env
# Reiniciá el backend: docker-compose restart backend
```

### 6. (Opcional) IA con Gemini

El resumen de las reseñas de la ficha («Lo que dicen los clientes») y la búsqueda con una frase de
la portada («Contanos qué buscás») usan la API de Gemini, en su nivel gratuito. Sin clave, la
aplicación anda igual: la ficha no muestra el resumen y la portada avisa y sigue con los filtros.

1. Entrá a [Google AI Studio](https://aistudio.google.com/apikey) con una cuenta de Google y
   aceptá los términos.
2. Tocá **Create API key** (Crear clave de API). Si te pide un proyecto, creá uno nuevo o elegí uno
   tuyo. No hace falta cargar una tarjeta: el nivel gratuito alcanza.
3. Copiá la clave y pegala en el `.env` de la raíz: `GEMINI_API_KEY=la-clave`. La clave no se
   commitea ni se comparte.
4. Reiniciá el backend. En el log ya no aparece «La IA está apagada». También anda con Docker:
   `docker-compose.yml` le pasa `GEMINI_API_KEY` al contenedor desde el `.env`.

Para comprobar las dos funciones:

- **Búsqueda con una frase:** en la portada, escribí en «Contanos qué buscás» algo como «carpa en
  Mar del Plata el finde que viene, con pileta» y tocá «Armar la búsqueda». Los filtros se completan
  solos (fechas, tipo, servicios) y quedan a la vista para corregirlos. También se puede probar en
  Swagger con `POST /api/resorts/search/interpret`.
- **Resumen de las reseñas:** con un cliente, calificá una estadía terminada (o editá una reseña) y
  abrí la ficha de ese balneario: arriba de las reseñas aparece «Lo que dicen los clientes». Se genera
  aparte, así que puede tardar unos segundos en aparecer; recargá la ficha.

Lo que hay que saber:

- **Solo datos públicos.** En el nivel gratuito Google usa lo que se le manda para mejorar sus
  productos y puede leerlo una persona. Por eso a Gemini van solo el texto y el puntaje de cada
  reseña, la frase de la búsqueda, la fecha de hoy y el catálogo de servicios; nunca un nombre ni
  datos de una cuenta. Cada pedido además le pide que no lo guarde (`store: false`).
- **Límites.** Google no los publica: rondan los 15 pedidos por minuto y los 500 por día. Si se
  acaban, la búsqueda con una frase responde `503` y el resumen queda como estaba; el cupo del día
  vuelve a las 05:00 de Argentina.
- **Apagarla** (por ejemplo, en una demo): `zolea.ai.enabled=false` en el `.env`, o la variable de
  entorno `ZOLEA_AI_ENABLED=false`.
- **El modelo** es `gemini-3.5-flash-lite` (`zolea.ai.model`). Los modelos cambian de nombre cada
  pocos meses: si Google lo da de baja, se cambia esa propiedad. La versión de la API es
  `zolea.ai.api-version` (`v1`); si el modelo o la salida con esquema dejaran de andar ahí, se pasa a
  `v1beta`.

---

## 📁 Estructura del proyecto

```
Zolea/
├── src/main/java/com/zolea/backend/
│   ├── config/               # OpenApiConfig (portada de Swagger), TimeConfig (Clock)
│   ├── controllers/          # AuthController, BookingController, ClientController,
│   │                         # ResortController, RentalUnitController,
│   │                         # GuestController, AmenityController
│   ├── dtos/                 # Request / Response por agregado (records)
│   ├── exceptions/           # GlobalExceptionHandler + excepciones tipadas
│   ├── mail/                 # Mailer (puerto), SmtpMailer y los QR como imagen
│   ├── models/               # Entidades JPA (Client, Resort, RentalUnit, Booking,
│   │                         # Guest, Amenity, Payment) + enums Status y UnitType
│   ├── payments/             # PaymentGateway (puerto) y MercadoPagoGateway
│   ├── repositories/         # Spring Data JPA
│   ├── security/             # JwtUtil, JwtAuthenticationFilter, SecurityConfig,
│   │                         # UserPrincipal y las políticas de acceso
│   ├── services/             # Lógica de negocio
│   └── validation/           # @HolderRequired y su validador
│
├── src/main/resources/
│   ├── application.properties            # común + perfil por defecto (dev)
│   ├── application-dev.properties
│   ├── application-demo.properties
│   └── data-demo.sql         # Seed de dev y demo: 5 balnearios, 26 clientes,
│                             # 114 unidades, 74 reservas
│
├── src/test/                 # Pruebas + IntegrationTest (base y fixtures)
├── docs/                     # Modelo de datos, decisiones, flujo de pago y guía de frontend
├── .github/workflows/        # ci.yml (backend) y frontend.yml: compilan y prueban
│
├── frontend/                 # Interfaz completa en Angular 22
│
├── docker-compose.yml        # MySQL 8 (3307) + backend (8080, perfil demo) + Mailpit (8025)
├── Dockerfile                # Multi-stage build (Maven → JRE)
└── .env                      # Variables de entorno (no se commitea)
```

---

## 🔐 Roles y permisos

| Rol | Acceso |
|---|---|
| Sin autenticar | Landing, explorar balnearios, registro |
| `USER` | Dashboard, crear reservas, ver mis reservas, perfil |
| `ADMIN` | Panel completo: gestión del balneario, unidades, todas las reservas, walk-in, validar QR/DNI |

Un admin solo puede gestionar **su propio balneario** (el asignado en la base de datos).

El catálogo de servicios (WiFi, Estacionamiento, Pileta…) es uno solo para todos los balnearios y
lo administra **la cuenta de Zolea**: un `ADMIN` sin balneario asignado. Esa cuenta carga el
catálogo de servicios y da de alta balnearios (solo por la API), y nada más: no ve reservas,
clientes ni balnearios. Cada balneario elige cuáles servicios ofrece en Mi balneario.

## ⚙️ Variables de entorno — referencia

| Variable | Descripción |
|---|---|
| `MP_ACCESS_TOKEN` | Token de MercadoPago (prefijo `TEST-` para sandbox) |
| `NGROK_BASE_URL` | URL HTTPS pública del backend (callbacks de MercadoPago) |
| `FRONTEND_URL` | URL del frontend, adonde vuelve el cliente después de pagar. Por defecto `http://localhost:4200`, el puerto de Angular |
| `JWT_SECRET` | Clave para firmar JWT (mín. 32 caracteres) |
| `GEMINI_API_KEY` | Clave de la API de Gemini, de Google AI Studio. Opcional: sin ella no hay resumen de reseñas ni búsqueda con una frase |
| `zolea.ai.enabled` | `false` apaga la IA aunque haya clave. Por defecto `true` (también `ZOLEA_AI_ENABLED`) |
| `zolea.ai.model` | El modelo de Gemini. Por defecto `gemini-3.5-flash-lite` |
| `zolea.ai.api-version` | La versión de la API de Gemini. Por defecto `v1` |
| `MAIL_HOST` | Servidor SMTP de los emails de la reserva. Sin valor no se manda nada. En `dev`, por defecto `localhost` (Mailpit); en Docker, `mailpit` |
| `MAIL_PORT` | Puerto SMTP. Por defecto `587`; `1025` (Mailpit) en `dev` y en Docker |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | Usuario y contraseña del SMTP. Con usuario, se autentica con STARTTLS. Por defecto vacíos |
| `MAIL_FROM` | La casilla del remitente «Zolea». Por defecto `no-responder@zolea.com` |
| `SUPPORT_EMAIL` | El email que va al pie, «por un problema con Zolea». Por defecto `soporte@zolea.com` |

---

## 📚 Documentación técnica

| Documento | Qué contiene |
|---|---|
| [docs/modelo-de-datos.md](docs/modelo-de-datos.md) | Diagrama de clases, DER y las restricciones de unicidad de la base |
| [docs/decisiones.md](docs/decisiones.md) | Las dieciocho decisiones de arquitectura, con el problema que resolvían y lo que se paga por cada una |
| [docs/flujo-de-pago.md](docs/flujo-de-pago.md) | El cobro paso a paso y por qué hay dos caminos de confirmación |
| [docs/guia-frontend.md](docs/guia-frontend.md) | Para el equipo de frontend: sesión, errores, permisos y tipos escritos contra Swagger |

---

## 👥 Equipo

| Integrante | GitHub |
|---|---|
| Francisco Cejas | [@francejas](https://github.com/francejas) |
| Juan Pablo Bercovsky | [@Berkovv](https://github.com/Berkovv) |
| Facundo Gauthier | [@FacuGauthier](https://github.com/FacuGauthier) |

---

Proyecto académico · Programación 4 · UTN 🎓
