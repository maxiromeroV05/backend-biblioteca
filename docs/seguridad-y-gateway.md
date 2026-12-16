# Cambio de IDaaS y API Manager: Firebase + gateway propio

Fecha: 15-12-2026 · Asignatura: DSY1107 Desarrollo Cloud Native I · EFT

## 1. Qué cambió y por qué

| Antes | Ahora | Razón |
|---|---|---|
| Microsoft Entra ID (tenant de Azure) | **Firebase Authentication** | El equipo perdió el acceso de administración al tenant de Entra: no se podían crear usuarios ni registrar la URL de producción como redirect URI. Firebase cumple el mismo rol (IDaaS) y el docente autorizó el cambio. |
| Amazon API Gateway (solo tenía `/api/libros`, sin autorizador JWT) | **`biblioteca-gateway`**: microservicio Spring Boot propio (puerto 8090) | El docente autorizó implementar con un controlador las funciones del API Manager. Así la configuración queda versionada en el repositorio, se levanta con Docker Compose y no depende de una consola externa. |
| Frontend sin despliegue público | **nginx + Cloudflare Tunnel** | Entrega una URL HTTPS pública sin abrir puertos. Funciona igual en una EC2 o en un PC con Docker. |

Lo demás no cambia: microservicios, PostgreSQL, RabbitMQ (2 nodos, 3 colas + DLQ, direct/topic), Kafka (3 ZooKeeper + 3 brokers, tópicos 3/3) y Kafka UI.

## 2. Arquitectura

```text
Navegador ──HTTPS──> Cloudflare Tunnel ──> nginx (biblioteca-front:80)
                                             ├─ /            -> Angular (SPA)
                                             └─ /api/**, /gateway/** -> biblioteca-gateway:8090
                                                                           │ 1) valida JWT de Firebase (401 si falta o es inválido)
                                                                           │ 2) límite de peticiones (429)
                                                                           │ 3) enruta por prefijo:
                                                                           ├─ /api/kafka/**  -> biblioteca-admin-kafka:8081
                                                                           ├─ /api/rabbit/** -> biblioteca-admin-rabbit:8082
                                                                           └─ /api/**        -> biblioteca-api:8080
Angular ──OAuth 2.0 / OIDC (Google) o email+clave──> Firebase Authentication ──> ID token (JWT RS256)
```

Hay dos capas de seguridad. El gateway valida el JWT antes de que la petición llegue a un microservicio. Cada microservicio lo vuelve a validar con las mismas reglas (defensa en profundidad).

## 3. Cómo cumple cada indicador de la pauta

| Indicador (peso) | Evidencia con la nueva solución |
|---|---|
| Instancia del API Manager (7%) | Contenedor `biblioteca-gateway` activo: `docker ps` y `GET /gateway/health` → `UP` |
| Configuración hacia todos los endpoints (9%) | `GET /gateway/info` (con token) lista las rutas y destinos; código en `GatewayConfig.java` y `application.yml` |
| Front consume los endpoints vía API Manager (9%) | En DevTools → Network, todas las llamadas van a `/api/...` del mismo origen y la respuesta trae `X-Gateway-Route`; logs: `docker logs biblioteca-gateway` |
| API Manager valida JWT (10%) | Sin token → 401, token alterado → 401, token válido → 200 (sección 6). El 401 sale del gateway: no aparece en los logs del backend |
| Tenant con usuarios (6%) | Proyecto Firebase → Authentication → Users con 2 o más usuarios |
| Login OAuth 2.0 / OIDC con JWT (11%) | Botón "Continuar con Google" (OAuth 2.0 + OpenID Connect) y token visible en jwt.io (`iss`, `aud`, `exp`, `email`) |
| Front y back desplegados e integrados (9%) | URL `https://….trycloudflare.com` funcionando: login + CRUD + Kafka + Rabbit |

## 3.1 Roles (autorización)

La pauta no los exige, pero la solución distingue **qué** puede hacer cada usuario, además de **quién** es. El rol se asigna por email desde el `.env` (`ROLES_ADMIN`, `ROLES_TRABAJADOR`). Cualquier otro usuario autenticado es **INVITADO**. Los roles son acumulativos: ADMIN > TRABAJADOR > INVITADO.

| Acción | Invitado | Trabajador | Admin |
|---|:-:|:-:|:-:|
| Ver catálogo (libros, autores, categorías) | ✅ (también sin sesión) | ✅ | ✅ |
| Ver préstamos y notificaciones | ✅ | ✅ | ✅ |
| Crear o editar catálogo y préstamos, devolver, notificar | ❌ 403 | ✅ | ✅ |
| Ver usuarios, tópicos, colas y exchanges | ❌ | ✅ | ✅ |
| Publicar en Kafka o RabbitMQ | ❌ | ✅ | ✅ |
| Crear o editar usuarios, tópicos, colas, exchanges y bindings | ❌ | ❌ | ✅ |
| Eliminar cualquier recurso (DELETE) | ❌ | ❌ | ✅ |
| Auditoría y `/gateway/info` | ❌ | ❌ | ✅ |

- Las reglas se aplican en el **gateway** (primera barrera) y en **cada microservicio** (`SecurityConfig`), con el mismo orden.
- `GET /api/me` devuelve el email y el rol del usuario; el front lo muestra junto al correo.
- **Diferencia entre 401 y 403:** 401 significa "no sé quién eres" (falta el token o es inválido); 403 significa "sé quién eres, pero tu rol no alcanza".
- **Por qué por email y no con "custom claims" de Firebase:** los custom claims solo se asignan con el Admin SDK y una credencial de servicio, que sería otro secreto que proteger. Con el email del token, que viene firmado por Google, basta y la asignación queda visible en la configuración.

## 4. Configurar Firebase (unos 10 minutos)

1. Entra a https://console.firebase.google.com → **Crear proyecto** (Analytics no es necesario).
2. **Build → Authentication → Comenzar**.
3. En **Sign-in method**, habilita **Correo electrónico/contraseña** y **Google** (indica el correo de asistencia).
4. En **Users → Agregar usuario**, crea `admin@biblioteca.cl`, `trabajador@biblioteca.cl` e `invitado@biblioteca.cl`.
5. En **Configuración del proyecto (⚙) → General → Tus apps → Web (`</>`)**, registra la app y copia `apiKey`, `authDomain`, `projectId` y `appId`.
6. Pega esos valores en `src/environments/environment.ts` del frontend (bloque `firebase`). La configuración web de Firebase es pública y se puede versionar.
7. En el `.env` del backend agrega `FIREBASE_PROJECT_ID=<projectId>`, `ROLES_ADMIN=admin@biblioteca.cl` y `ROLES_TRABAJADOR=trabajador@biblioteca.cl`.
8. Cuando el túnel entregue su URL, agrégala en **Authentication → Settings → Authorized domains** (sin `https://`). Solo la necesita el login con Google.

## 5. Levantar todo

```powershell
# En la carpeta del backend
.\levantar-todo.ps1          # Windows
./levantar-todo.sh           # Linux / EC2
```

El script detecta el frontend en la carpeta vecina (`frontend`, `front_proyecto_cloud` o `front_proyecto_cloud-main`) y crea `.env` si no existe. Primero compila las imágenes de a una y después levanta, en orden: Kafka → RabbitMQ → Kafka UI → microservicios + gateway → front + túnel. Para ver la URL pública: `docker logs biblioteca-tunnel 2>&1 | findstr trycloudflare` (la última línea es la vigente). Para detener todo: `.\detener-todo.ps1`.

## 6. Demostrar la validación JWT en el gateway

```powershell
$GW = "http://localhost:8090"
$KEY = "<apiKey de Firebase>"

# 1) Sin token -> 401 (lo rechaza el gateway)
curl.exe -i "$GW/api/prestamos"

# 2) Token inválido -> 401
curl.exe -i -H "Authorization: Bearer token.falso.123" "$GW/api/prestamos"

# 3) Obtener un token válido con un usuario del proyecto (API REST oficial de Firebase Auth)
$body = '{"email":"trabajador@biblioteca.cl","password":"<clave>","returnSecureToken":true}'
$TOKEN = (Invoke-RestMethod -Method Post -ContentType "application/json" -Body $body `
  "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=$KEY").idToken

# 4) Token válido -> 200, y se ve a qué microservicio enrutó
curl.exe -i -H "Authorization: Bearer $TOKEN" "$GW/api/prestamos"
curl.exe -i -H "Authorization: Bearer $TOKEN" "$GW/api/kafka/topics"
curl.exe -i -H "Authorization: Bearer $TOKEN" "$GW/api/rabbit/queues"
curl.exe -s -H "Authorization: Bearer $TOKEN" "$GW/gateway/info"

# 5) Roles: el invitado consulta pero no modifica (403), el admin sí
#    (obtén $TOKEN_INV y $TOKEN_ADMIN igual que en el paso 3, con cada usuario)
curl.exe -s -H "Authorization: Bearer $TOKEN_INV" "$GW/api/me"
curl.exe -i -H "Authorization: Bearer $TOKEN_INV" "$GW/api/prestamos"                  # 200
curl.exe -i -X DELETE -H "Authorization: Bearer $TOKEN_INV" "$GW/api/libros/1"          # 403
curl.exe -i -H "Authorization: Bearer $TOKEN_INV" "$GW/api/auditoria"                   # 403
curl.exe -i -H "Authorization: Bearer $TOKEN_ADMIN" "$GW/api/auditoria"                 # 200

# 6) Registro del gateway (método, ruta, destino, estado, ms, usuario)
docker logs --tail 20 biblioteca-gateway
```

No pegues tokens completos en informes ni en el repositorio: duran 1 hora, pero igual son credenciales.

## 7. Decisiones técnicas

- **Gateway sin Spring Cloud Gateway.** No había una versión verificada compatible con Spring Boot 4.1. El proxy usa `java.net.http.HttpClient` del JDK y no agrega dependencias.
- **Mismo origen para front y API.** nginx reenvía `/api` al gateway. Se evita CORS en producción y el front no conoce los puertos internos.
- **No se reenvía `Origin` al backend.** El CORS lo resuelve el gateway; el backend solo recibe llamadas servidor a servidor.
- **Límite de peticiones en memoria** (300/min por IP, configurable). Basta con una instancia; si hubiera varias réplicas habría que moverlo a Redis.
- **Quick tunnel de Cloudflare.** No requiere cuenta ni credenciales en el repo. La desventaja es que la URL cambia en cada arranque; con un túnel con nombre (cuenta Cloudflare) quedaría fija.
