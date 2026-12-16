# Biblioteca — Backend

Backend de un sistema de biblioteca construido con **microservicios Spring Boot**. Gestiona libros, autores, lectores y préstamos. Publica eventos en **RabbitMQ** y **Kafka**, y protege todo con **Firebase Authentication** a través de un **API Manager** propio.

Proyecto de la asignatura DSY1107 Desarrollo Cloud Native I (Duoc UC). El frontend Angular está en [front_proyecto_cloud](https://github.com/Francisco-dev-code/front_proyecto_cloud).

## Arquitectura

```text
Navegador
   │  https://….trycloudflare.com  (Cloudflare Tunnel)
   ▼
nginx (frontend Angular) ── /api ──► biblioteca-gateway :8090   ← valida el JWT de Firebase y el rol
                                        ├─ /api/kafka/**   ──► biblioteca-admin-kafka  :8081
                                        ├─ /api/rabbit/**  ──► biblioteca-admin-rabbit :8082
                                        └─ /api/**         ──► biblioteca-api          :8080
                                                                  │
                                         RabbitMQ (2 nodos) ◄─────┤
                                         Kafka (3 brokers + 3 ZooKeeper) ◄──┘
```

- **Firebase Authentication** es el proveedor de identidad (IDaaS). El usuario inicia sesión con Google (OAuth 2.0 / OpenID Connect) o con email y contraseña, y recibe un JWT.
- **biblioteca-gateway** es el único punto de entrada. Rechaza con `401` las peticiones sin token válido y con `403` las que no tienen el rol suficiente. Además enruta cada petición al microservicio que corresponde y limita la cantidad de peticiones.
- Cada microservicio **vuelve a validar el JWT** (defensa en profundidad).

El detalle de las decisiones, los roles y cómo demostrar cada punto de la evaluación está en [docs/seguridad-y-gateway.md](docs/seguridad-y-gateway.md).

## Puesta en marcha

¿Primera vez? Sigue la guía completa: **[docs/instalacion.md](docs/instalacion.md)** (instalar Docker y Git, memoria en PCs de 8 GB, problemas comunes).

**Requisitos:** Docker Desktop y Git. No hace falta tener Java, Maven ni Node instalados: todo se compila dentro de Docker.

```powershell
# 1. Clonar los dos repositorios en la misma carpeta
git clone https://github.com/maxiromeroV05/backend-biblioteca backend
git clone https://github.com/Francisco-dev-code/front_proyecto_cloud frontend

# 2. Levantar todo
cd backend
.\levantar-todo.ps1          # Linux / macOS: ./levantar-todo.sh
```

Si PowerShell no permite ejecutar el script, corre antes `Set-ExecutionPolicy -Scope Process Bypass`.

La primera vez tarda entre 15 y 30 minutos, porque descarga imágenes y compila. Después tarda 1 a 2 minutos. El script:

1. Encuentra la carpeta del frontend junto a esta.
2. Crea el archivo `.env` con claves aleatorias si no existe. Ese archivo nunca se sube a Git.
3. Compila las imágenes de a una, para no saturar equipos con poca memoria.
4. Levanta todo en orden y muestra las direcciones locales:

| Qué | Dirección |
|---|---|
| Aplicación | http://localhost:8088 |
| URL pública | `docker logs biblioteca-tunnel 2>&1 \| findstr trycloudflare` (la última línea es la vigente; cambia cada vez que se reinicia el túnel) |
| API Manager | http://localhost:8090/gateway/health |
| Kafka UI | http://localhost:8085 |
| RabbitMQ | http://localhost:15672 (usuario y clave en `.env`) |

Para detener todo sin perder datos: `.\detener-todo.ps1`.

### Equipos con 8 GB de RAM

Cada contenedor tiene su memoria acotada, pero Docker necesita unos 5 GB. En Windows, crea el archivo `%USERPROFILE%\.wslconfig` con este contenido:

```ini
[wsl2]
memory=5GB
swap=4GB
```

Luego ejecuta `wsl --shutdown`, vuelve a abrir Docker Desktop y cierra otros programas pesados mientras compila.

## Usuarios y roles

La aplicación usa el proyecto de Firebase del equipo (`bliblioteca-cloud`). El rol se asigna según el email, desde las variables `ROLES_ADMIN` y `ROLES_TRABAJADOR` del `.env`.

| Rol | Quién | Puede |
|---|---|---|
| Invitado | Cualquier cuenta nueva ("Crear cuenta") | Ver el catálogo, los préstamos y las notificaciones |
| Trabajador | `trabajador@biblioteca.cl` | Además: crear y editar libros y préstamos, ver lectores, colas y tópicos, publicar mensajes |
| Administrador | `admin@biblioteca.cl` | Además: eliminar registros, administrar colas y tópicos, ver la auditoría |

Sin iniciar sesión solo se puede ver el catálogo. Las claves de las cuentas de prueba no están en el repositorio: pídeselas al equipo.

## Estructura del repositorio

| Carpeta / archivo | Contenido |
|---|---|
| `gateway/` | API Manager: validación de JWT, roles, enrutamiento, CORS y límite de peticiones (8090) |
| `api/` | API principal: catálogo, lectores, préstamos, notificaciones y auditoría; productores y consumidores de mensajería (8080) |
| `admin-kafka/` | Administración de tópicos, consumer groups y métricas de Kafka (8081) |
| `admin-rabbit/` | Administración de colas, exchanges y bindings de RabbitMQ (8082) |
| `common/` | Código compartido: entidades, DTOs, seguridad y configuración |
| `docker-compose.kafka.yml` | Kafka: 3 ZooKeeper y 3 brokers |
| `docker-compose.yml` | RabbitMQ: clúster de 2 nodos |
| `docker-compose.kafka-ui.yml` | Kafka UI |
| `docker-compose.backend.yml` | Los 3 microservicios y el gateway |
| `docker-compose.edge.yml` | Frontend (nginx) y túnel público de Cloudflare |
| `docs/` | Documentación técnica (ver abajo) |

## Mensajería

**RabbitMQ:** 3 colas, cada una con su DLQ. Usa un exchange `direct` (tickets y documentos) y uno `topic` (notificaciones). Los mensajes inválidos terminan en la DLQ. Ver [docs/rabbitmq.md](docs/rabbitmq.md).

**Kafka:**

| Tópico | Uso | Particiones / réplicas |
|---|---|---:|
| `biblioteca.notificaciones` | Avisos al usuario | 3 / 3 |
| `biblioteca.prestamos` | Eventos `PRESTAMO_CREADO` y `PRESTAMO_DEVUELTO` | 3 / 3 |
| `*.DLT` | Mensajes que fallaron | 3 / 3 |

Los contratos de la API de Kafka están en [docs/api-kafka.md](docs/api-kafka.md).

## Configuración

Todas las variables están documentadas en [`.env.example`](.env.example). Las más importantes:

| Variable | Para qué sirve |
|---|---|
| `FIREBASE_PROJECT_ID` | Proyecto de Firebase cuyos tokens se aceptan (no es secreto) |
| `ROLES_ADMIN`, `ROLES_TRABAJADOR` | Emails con rol de administrador o trabajador, separados por coma |
| `RABBITMQ_USER`, `RABBITMQ_PASSWORD`, `RABBITMQ_ERLANG_COOKIE` | Credenciales del clúster de RabbitMQ |
| `SPRING_PROFILES_ACTIVE=cloud` + `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Usar PostgreSQL en vez de H2 en memoria |

Perfiles de Spring:

| Perfil | Base de datos | Seguridad |
|---|---|---|
| Por defecto | H2 en memoria, con un catálogo de ejemplo de 15 libros | JWT obligatorio |
| `cloud` | PostgreSQL | JWT obligatorio |
| `dev` | H2 en memoria | Sin autenticación (solo para pruebas locales) |

## Desarrollo y pruebas

Con la infraestructura levantada (Kafka y RabbitMQ), cada microservicio se puede ejecutar fuera de Docker:

```bash
./mvnw -pl api spring-boot:run                   # Windows: .\mvnw.cmd
./mvnw clean verify                              # pruebas: H2 y Kafka embebido, no requiere Docker
```

Las pruebas cubren la seguridad por rol, los controladores, la mensajería y las reglas de enrutamiento del gateway.
