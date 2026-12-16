# Plan de cierre — Evaluación Final Transversal DSY1107

## 1. Objetivo

Cerrar la solución distribuida con frontend, microservicios, PostgreSQL cloud, Entra ID, API Manager, RabbitMQ y Kafka, dejando evidencia verificable para cada indicador de la pauta EFT.

## 2. Supuesto de plataforma

Se mantiene la plataforma que ya usa el proyecto:

| Componente | Plataforma propuesta | Motivo |
|---|---|---|
| Frontend | Angular en S3 + CloudFront | Despliegue estático simple y URL pública estable |
| Backend | 3 microservicios Spring Boot en EC2 con Docker Compose | Ya existen imágenes y compose funcional |
| API Manager | Amazon API Gateway | El frontend ya apunta a un `execute-api` de AWS |
| IDaaS | Microsoft Entra ID | El backend y el frontend ya validan ese tenant |
| Base de datos | PostgreSQL cloud | El perfil `cloud` ya está implementado |
| RabbitMQ | 2 nodos en EC2 con Docker Compose | Cumple nodos, clúster, colas, DLQ y exchanges |
| Kafka | 3 brokers + 3 ZooKeeper en EC2 con Docker Compose | Cumple la topología exigida |
| Kafka UI | Contenedor en EC2 | Cumple la administración visual |

Si el docente exige Azure API Management en lugar de AWS API Gateway, se cambia solo la fase 2. El resto del plan se mantiene.

## 3. Estado actual contra la pauta

Verificado el 2 de diciembre de 2026.

| Indicador | Peso | Estado actual | Brecha principal | Acción |
|---|---:|---|---|---|
| Instancia de API Manager en la nube | 7% | Existe un API Gateway AWS en `https://0merzvv7vb.execute-api.us-east-1.amazonaws.com` | No se ha demostrado la instancia ni su configuración | Abrir la consola, documentar API, stage, integraciones y autorizador |
| API Manager configurado para todos los endpoints | 9% | Solo `/api/libros` responde (401 sin token). `/api/public/health`, `/api/kafka/*`, `/api/rabbit/*`, `/api/autores`, `/api/usuarios`, `/api/prestamos`, `/api/notificaciones` y `/api/auditoria` devuelven 404 | Faltan rutas e integraciones para 8080, 8081 y 8082 | Crear rutas por prefijo y integraciones HTTP hacia los tres microservicios |
| Frontend consume el backend por el API Manager | 9% | El frontend Angular ya usa MSAL y apunta al API Gateway | El gateway no expone las rutas que usa el frontend; el `redirectUri` de producción sigue en localhost | Completar rutas, CORS y URL de producción; probar cada módulo desde el dominio cloud |
| API Manager valida JWT | 10% | `/api/libros` devuelve 401 sin token, pero no está demostrado si valida el Gateway o el backend | Falta un autorizador JWT explícito en el API Manager y prueba con token inválido/válido | Configurar JWT authorizer OIDC contra Entra ID y probar 401/200 |
| Tenant IDaaS con usuarios | 6% | Existe tenant y aplicaciones de Entra ID; no se ha verificado el listado de usuarios | Falta evidencia de usuarios registrados y del tenant correcto | Crear o verificar al menos 2 usuarios de prueba y mostrar el tenant |
| Login OAuth 2.0 / OpenID Connect en frontend | 11% | MSAL está implementado con Authorization Code + PKCE | El redirect URI cloud no está registrado; falta demostrar login desde el frontend desplegado | Registrar la URL de CloudFront y probar login, token y llamada al gateway |
| Backend y frontend desplegados en la nube | 9% | Backend local completo; frontend compila; despliegue cloud no verificado | Falta confirmar EC2, S3/CloudFront y base cloud activos e integrados | Desplegar, conectar y mostrar health, login y CRUD desde la URL pública |
| Dos nodos RabbitMQ activos | 2% | Clúster local de 2 nodos funcionando | No está desplegado en la nube | Levantar RabbitMQ en EC2 y mostrar los dos nodos |
| Clúster RabbitMQ de dos nodos | 5% | Clúster local verificado, sin particiones | Falta clúster cloud y evidencia | Desplegar el compose y ejecutar `rabbitmqctl cluster_status` |
| Tres colas de mensajes | 6% | Colas `notificaciones.queue`, `tickets.queue`, `documentos.queue` funcionando en local | Falta evidencia cloud y de negocio | Producir y consumir un mensaje por cada cola en el entorno cloud |
| DLQ por cada cola | 6% | DLQ configuradas y consumidor de DLQ activo | Falta forzar y mostrar la redirección en cloud | Publicar un mensaje inválido por cola y mostrar la DLQ con el mensaje |
| Exchanges direct y topic | 5% | `biblioteca.direct` y `biblioteca.topic` configurados en local | Falta evidencia cloud | Mostrar exchanges, bindings y routing keys en el panel |
| Dos tópicos Kafka de 3 particiones y 3 réplicas | 9% | Implementado y verificado en local | Falta evidencia en Kafka UI cloud o entorno aceptado | Mostrar los dos tópicos con 3/3 en Kafka UI |
| Kafka UI con Docker Compose | 6% | Compose local existe y funciona | Falta desplegarlo en cloud y demostrar administración | Levantar Kafka UI en EC2 y mostrar brokers, tópicos y mensajes |

## 4. Arquitectura objetivo

```text
Angular (S3 + CloudFront)
        |
        | HTTPS + Authorization: Bearer <JWT Entra>
        v
Amazon API Gateway
  |- JWT authorizer OIDC (Entra ID)
  |- /api/public/*        -> EC2:8080  (sin autorizador)
  |- /api/kafka/*         -> EC2:8081
  |- /api/rabbit/*        -> EC2:8082
  |- /api/*               -> EC2:8080
        |
        v
EC2 con Docker Compose
  |- biblioteca-api:8080
  |- biblioteca-admin-kafka:8081
  |- biblioteca-admin-rabbit:8082
  |- RabbitMQ: 2 nodos
  |- Kafka: 3 ZooKeeper + 3 brokers
  |- Kafka UI:8085
        |
        +--> PostgreSQL cloud
        +--> Microsoft Entra ID
```

Regla de seguridad: el frontend nunca llama directo a los puertos 8080, 8081 u 8082. Todo pasa por el API Gateway. El backend sigue validando JWT como segunda capa.

## 5. Fases de trabajo

### Fase 0 — Preparación y seguridad (día 0)

- Congelar cambios funcionales que no aporten a la pauta.
- Crear una rama de trabajo para el cierre, por ejemplo `feat/final-eft`.
- Revisar que `.env` no esté versionado.
- Retirar contraseñas por defecto del repositorio: `.env.example`, README y configuración compartida deben usar placeholders, no credenciales reales.
- Confirmar accesos a AWS, Entra ID y PostgreSQL cloud.
- Anotar proveedor de base de datos, región, IDs de tenant, client ID y audience.
- Ejecutar `./mvnw clean verify` y `npm test` como línea base.

Criterio de salida: repositorio sin secretos, pruebas en verde y accesos cloud confirmados.

### Fase 1 — API Manager y JWT (días 1 a 3)

Prioridad máxima: aquí están 35% de la nota y hoy es el mayor bloqueo.

1. Revisar en la consola de AWS el API Gateway actual:
   - tipo de API;
   - stage;
   - rutas existentes;
   - integraciones;
   - autorizador;
   - CORS.
2. Crear o corregir las rutas:
   - `ANY /api/public/{proxy+}` sin autorizador;
   - `ANY /api/kafka` y `ANY /api/kafka/{proxy+}` hacia 8081;
   - `ANY /api/rabbit` y `ANY /api/rabbit/{proxy+}` hacia 8082;
   - `ANY /api/{proxy+}` hacia 8080 con autorizador.
3. Configurar un JWT authorizer OIDC contra Entra ID:
   - issuer;
   - audience;
   - JWKS;
   - claim de usuario si se necesita.
4. Alinear el token que emite el frontend con lo que valida el backend:
   - revisar `iss`, `aud`, `ver` y `scp` del access token;
   - decidir si se usa v1 o v2;
   - corregir `application-common.yml` y el autorizador si no coinciden.
5. Configurar CORS en API Gateway para:
   - `http://localhost:4200`;
   - el dominio de CloudFront.
6. Probar la matriz:
   - sin token → 401;
   - token inválido → 401;
   - token válido → 200;
   - `/api/public/health` sin token → 200;
   - `/api/kafka/topics` con token → 200;
   - `/api/rabbit/queues` con token → 200;
   - preflight `OPTIONS` → 204/200.

Criterio de salida: todos los endpoints del backend responden a través del Gateway, y el Gateway rechaza JWT inválidos antes de llegar al backend.

### Fase 2 — IDaaS y frontend cloud (días 2 a 5)

1. En Entra ID:
   - confirmar tenant;
   - crear o verificar 2 usuarios de prueba;
   - revisar app registration de la SPA;
   - revisar app registration de la API y el scope `recurso.read`;
   - agregar redirect URI de CloudFront;
   - agregar la URL de CloudFront al CORS del backend y del Gateway;
   - confirmar consentimiento del scope.
2. En Angular:
   - crear o ajustar el environment de producción con `apiUrl` del Gateway;
   - dejar `redirectUri` con la URL de CloudFront;
   - mantener `kafkaUiUrl` apuntando a la Kafka UI cloud o a una URL visible;
   - verificar que el interceptor envía el Bearer a las tres bases del Gateway.
3. Desplegar:
   - `npm run build:prod`;
   - subir el contenido de `dist/` a S3;
   - configurar CloudFront con fallback SPA a `index.html`;
   - invalidar caché.
4. Probar desde la URL pública:
   - login;
   - obtención del token;
   - carga de libros;
   - un CRUD;
   - un endpoint de Kafka;
   - un endpoint de Rabbit.

Criterio de salida: un usuario de Entra inicia sesión en el frontend cloud y consume el backend solo por el API Gateway.

### Fase 3 — Backend y base de datos cloud (días 3 a 7)

1. Preparar EC2:
   - instancia con Docker y Docker Compose;
   - security group con solo los puertos necesarios;
   - volumen suficiente para Kafka y Rabbit.
2. Copiar el proyecto o clonar el repositorio en la instancia.
3. Crear `.env` en la instancia, nunca en Git:
   - `SPRING_PROFILES_ACTIVE=cloud`;
   - `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`;
   - `RABBITMQ_USER`, `RABBITMQ_PASSWORD`;
   - `CORS_ALLOWED_ORIGINS` con el dominio de CloudFront.
4. Levantar el backend:
   - `docker compose -f docker-compose.backend.yml up -d --build`;
   - verificar health en 8080;
   - verificar logs sin `UnknownHostException` ni `Connection refused`.
5. Verificar persistencia:
   - crear un libro o préstamo;
   - reiniciar el contenedor;
   - confirmar que el dato sigue en PostgreSQL.
6. Configurar el Gateway para apuntar a la IP o DNS de EC2.
7. Revisar que el perfil `dev` no quede activo en el entorno final.

Criterio de salida: backend activo en EC2, con PostgreSQL cloud y health accesible por el Gateway.

### Fase 4 — RabbitMQ y Kafka en cloud (días 5 a 9)

#### RabbitMQ

1. Levantar `docker-compose.yml` en EC2.
2. Confirmar dos nodos:
   - `rabbitmqctl cluster_status`;
   - ambos nodos en `Running Nodes`;
   - sin particiones de red.
3. Confirmar colas y DLQ:
   - `notificaciones.queue` / `notificaciones.dlq`;
   - `tickets.queue` / `tickets.dlq`;
   - `documentos.queue` / `documentos.dlq`.
4. Confirmar exchanges:
   - `biblioteca.direct`;
   - `biblioteca.topic`;
   - `biblioteca.dlx`.
5. Demostrar:
   - publicación y consumo por cada cola;
   - mensaje inválido que termina en la DLQ;
   - binding direct y binding topic.
6. Mostrar el panel de RabbitMQ con los dos nodos y las colas.

#### Kafka

1. Levantar `docker-compose.kafka.yml` en EC2.
2. Confirmar 3 ZooKeeper y 3 brokers healthy.
3. Confirmar tópicos:
   - `biblioteca.notificaciones` con 3 particiones y 3 réplicas;
   - `biblioteca.prestamos` con 3 particiones y 3 réplicas;
   - sus DLT.
4. Levantar Kafka UI con `docker-compose.kafka-ui.yml`.
5. En Kafka UI mostrar:
   - brokers;
   - tópicos;
   - particiones y réplicas;
   - mensajes;
   - consumer groups;
   - DLT.
6. Demostrar publicación, consumo, métricas y fallo controlado hacia DLT.

Criterio de salida: RabbitMQ y Kafka funcionando en cloud, con evidencia visual y comandos.

### Fase 5 — Evidencia y ensayo (días 8 a 12)

1. Capturar evidencia por indicador, con nombres claros:
   - `01-api-manager-instancia.png`;
   - `02-api-manager-rutas.png`;
   - `03-jwt-401.png`;
   - `04-jwt-200.png`;
   - `05-entra-tenant-usuarios.png`;
   - `06-login-frontend.png`;
   - `07-frontend-cloud.png`;
   - `08-backend-cloud.png`;
   - `09-postgres-persistencia.png`;
   - `10-rabbit-nodos.png`;
   - `11-rabbit-colas-dlq.png`;
   - `12-rabbit-exchanges.png`;
   - `13-kafka-ui-topicos.png`;
   - `14-kafka-dlt.png`;
   - `15-docker-compose-cloud.png`.
2. Grabar video individual de 5 a 10 minutos.
3. Ensayar el orden exacto de la demo.
4. Tener un plan B local por si falla internet o un servicio cloud.
5. Actualizar README y contratos con las URLs cloud.
6. Hacer revisión final de secretos y repositorios accesibles.

Criterio de salida: video, capturas y repositorios listos; cada indicador tiene evidencia directa.

## 6. Guion sugerido del video

| Minuto | Contenido | Indicador |
|---:|---|---|
| 0:00 | Arquitectura general y tecnologías | Contexto |
| 0:40 | API Gateway creado, stage, rutas e integraciones | 7% + 9% |
| 2:00 | Prueba sin token 401, token inválido 401, token válido 200 | 10% |
| 3:00 | Tenant Entra, usuarios y app registrations | 6% |
| 3:50 | Login en el frontend cloud y token emitido | 11% |
| 4:50 | Frontend consumiendo libros, Kafka y Rabbit por el Gateway | 9% |
| 5:40 | Backend EC2 y PostgreSQL con persistencia | 9% |
| 6:40 | RabbitMQ: 2 nodos, clúster, 3 colas, DLQ y exchanges | 24% |
| 8:10 | Kafka UI: 2 tópicos 3/3, DLT, consumer groups | 15% |
| 9:30 | Cierre y resumen de cumplimiento | — |

## 7. Riesgos y mitigaciones

| Riesgo | Impacto | Mitigación |
|---|---|---|
| El API Gateway actual solo tiene `/api/libros` | Bloquea 27% de la pauta | Corregir rutas antes de desplegar frontend |
| Token de Entra con issuer/audience distinto al backend | 401 en todas las llamadas | Decodificar el token y alinear v1/v2, issuer y audience |
| Redirect URI de producción no registrado | Login falla en CloudFront | Registrar la URL exacta y actualizar `redirectUri` |
| CORS incompleto | El navegador bloquea las llamadas | Incluir CloudFront y localhost en Gateway y backend |
| EC2 sin memoria suficiente para Kafka + Rabbit + backend | Contenedores reinician | Usar t3.xlarge o separar Kafka en otra instancia |
| Contraseñas por defecto en el repositorio | Incumple requisito de seguridad | Reemplazar por placeholders, usar `.env` y rotar credenciales |
| Kafka UI expuesto sin autenticación | Riesgo de seguridad | Restringir security group por IP o ponerlo detrás de autenticación |
| Falta de tiempo para todo el cloud | Se pierden indicadores | Priorizar API Manager, JWT, frontend, backend y Rabbit; Kafka ya está local |
| Evidencia incompleta | Baja calificación individual | Grabar contra la matriz de la sección 3, no contra la memoria |

## 8. Decisiones que hay que confirmar

1. ¿Se mantiene AWS API Gateway o el docente exige Azure API Management?
2. ¿Qué proveedor de PostgreSQL cloud se está usando y cuál es la región?
3. ¿El tenant de Entra ID es propio y permite crear usuarios de prueba?
4. ¿Hay presupuesto para una EC2 temporal (t3.large o t3.xlarge) durante la defensa?
5. ¿Cuál es la fecha exacta de entrega y defensa para ajustar los días?

## 9. Próximos cinco pasos

1. Confirmar las decisiones de la sección 8.
2. Corregir las rutas del API Gateway y el autorizador JWT.
3. Probar la matriz 401/200 con un token real de Entra.
4. Desplegar el frontend en S3/CloudFront y registrar el redirect URI.
5. Levantar RabbitMQ y Kafka en EC2 y capturar la evidencia de clúster.
