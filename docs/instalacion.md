# Instalación paso a paso

Guía para levantar el sistema completo en un PC donde nunca se ha ejecutado: frontend, microservicios, API Manager, RabbitMQ y Kafka. Está escrita para **Windows**; las diferencias para Linux y macOS van al final.

Al terminar tendrás la aplicación funcionando en http://localhost:8088 y una dirección pública para abrirla desde otro dispositivo.

**Tiempo estimado:** 40 a 60 minutos la primera vez, casi todo de espera mientras se descarga y se compila.

---

## 1. Requisitos

| Qué | Mínimo |
|---|---|
| Sistema | Windows 10 u 11 de 64 bits |
| Memoria RAM | 8 GB (con 16 GB todo va más holgado) |
| Disco libre | 15 GB |
| Internet | Necesario, sobre todo la primera vez |

No hace falta instalar Java, Maven ni Node: todo se compila dentro de Docker.

## 2. Instalar los programas

1. **Git:** descárgalo desde https://git-scm.com/download/win e instálalo con las opciones por defecto.
2. **Docker Desktop:** descárgalo desde https://www.docker.com/products/docker-desktop/ e instálalo con la opción **WSL 2**, que viene marcada. Reinicia el PC si te lo pide.
3. Abre **Docker Desktop** y espera a que abajo a la izquierda diga **Engine running**. La primera vez puede pedirte aceptar los términos o instalar componentes de WSL: acepta.

Para comprobar que todo quedó bien, abre **PowerShell** y ejecuta:

```powershell
git --version
docker version
```

Ambos deben responder sin errores. En `docker version` tiene que aparecer la sección **Server**.

## 3. Ajustar la memoria de Docker (solo PCs con 8 GB)

Con 8 GB de RAM, Docker necesita un límite claro o el equipo se queda sin memoria al compilar.

1. En PowerShell, ejecuta:
   ```powershell
   notepad $env:USERPROFILE\.wslconfig
   ```
   Si pregunta si quieres crear el archivo, responde **Sí**.
2. Pega este contenido y guarda:
   ```ini
   [wsl2]
   memory=5GB
   swap=4GB
   ```
3. Cierra Docker Desktop (clic derecho en la ballena junto al reloj → **Quit Docker Desktop**) y ejecuta:
   ```powershell
   wsl --shutdown
   ```
4. Vuelve a abrir Docker Desktop y espera a que diga **Engine running**.

Con 16 GB o más puedes saltarte este paso.

## 4. Descargar el proyecto

Los dos repositorios deben quedar **en la misma carpeta**, uno al lado del otro. En PowerShell:

```powershell
cd $env:USERPROFILE\Documents
mkdir biblioteca
cd biblioteca
git clone https://github.com/maxiromeroV05/backend-biblioteca backend
git clone https://github.com/Francisco-dev-code/front_proyecto_cloud frontend
```

El resultado es este:

```text
Documents\biblioteca\
├── backend\     ← aquí están los scripts para levantar todo
└── frontend\
```

Si prefieres descargar los ZIP desde GitHub (botón **Code → Download ZIP**), descomprime ambos en la misma carpeta. Los nombres que deja GitHub (`backend-biblioteca-main`, `front_proyecto_cloud-main`) también funcionan.

## 5. Levantar todo

1. Cierra los programas pesados, como el navegador con muchas pestañas.
2. En PowerShell, entra a la carpeta del backend:
   ```powershell
   cd $env:USERPROFILE\Documents\biblioteca\backend
   ```
3. Permite ejecutar scripts en esta ventana. Hay que hacerlo cada vez que abres una terminal nueva:
   ```powershell
   Set-ExecutionPolicy -Scope Process Bypass
   ```
   Si pregunta, responde **S**.
4. Ejecuta el script:
   ```powershell
   .\levantar-todo.ps1
   ```

El script hace todo solo:

| Paso | Qué hace |
|---|---|
| 1 | Busca la carpeta del frontend junto a la del backend |
| 2 | Crea el archivo `.env` con claves aleatorias (queda solo en tu PC) |
| 3 | Compila las 4 imágenes del backend y la del frontend, de a una |
| 4 | Levanta Kafka, RabbitMQ, Kafka UI, los microservicios, el gateway, el frontend y el túnel público |

La primera compilación tarda entre **15 y 30 minutos**. Es normal que pase varios minutos en líneas como `RUN mvn ... package` o `RUN npm run build:prod`. Cuando termina muestra **"Listo"** y las direcciones locales.

## 6. Comprobar que funciona

Espera **2 minutos** después del "Listo": los microservicios tardan en arrancar. Luego:

```powershell
docker ps --format "table {{.Names}}\t{{.Status}}"
```

Deben aparecer 15 contenedores en estado **Up**: `zookeeper1-3`, `kafka1-3`, `rabbit1-2`, `kafka-ui`, `biblioteca-api`, `biblioteca-admin-kafka`, `biblioteca-admin-rabbit`, `biblioteca-gateway`, `biblioteca-front` y `biblioteca-tunnel`.

```powershell
curl.exe http://localhost:8090/gateway/health
```

Debe responder `{"servicio":"biblioteca-gateway","status":"UP"}`.

Abre **http://localhost:8088** en el navegador. Deberías ver el catálogo con 15 libros.

## 7. Iniciar sesión

La aplicación usa el proyecto de Firebase del equipo. Hay dos opciones:

- **Crear tu propia cuenta:** en **Iniciar sesión → ¿No tienes cuenta? Créala aquí**, o con **Continuar con Google**. Quedas como **Invitado**: puedes ver el catálogo, los préstamos y las notificaciones.
- **Usar las cuentas de prueba:** `admin@biblioteca.cl` (Administrador) y `trabajador@biblioteca.cl` (Trabajador). Las claves no están en el repositorio: pídeselas al equipo.

| Rol | Puede |
|---|---|
| Invitado | Ver el catálogo, los préstamos y las notificaciones |
| Trabajador | Además: crear y editar libros y préstamos, ver lectores, RabbitMQ y Kafka |
| Administrador | Todo, incluido eliminar registros y administrar colas y tópicos |

## 8. Abrir la aplicación desde otro dispositivo

El contenedor `biblioteca-tunnel` publica la aplicación en Internet con HTTPS. Para ver la dirección:

```powershell
docker logs biblioteca-tunnel 2>&1 | findstr trycloudflare
```

La **última línea** con `https://….trycloudflare.com` es la vigente. Esa dirección **cambia cada vez que se reinicia el túnel** (al reiniciar el PC o Docker).

El inicio de sesión con email y contraseña funciona desde esa dirección. Para que funcione también **Continuar con Google**, alguien con acceso al proyecto de Firebase debe agregar el dominio (sin `https://`) en **Authentication → Configuración → Dominios autorizados**.

## 9. Otras consolas

| Qué | Dirección | Acceso |
|---|---|---|
| Kafka UI | http://localhost:8085 | Libre |
| RabbitMQ, nodo 1 | http://localhost:15672 | Usuario y clave en el archivo `.env` del backend |
| RabbitMQ, nodo 2 | http://localhost:15673 | Lo mismo |
| API Manager | http://localhost:8090/gateway/health | Libre |

## 10. Detener y volver a levantar

```powershell
.\detener-todo.ps1      # apaga todo; los datos de Kafka y RabbitMQ se conservan
.\levantar-todo.ps1     # vuelve a levantar; reutiliza lo compilado (1 a 2 minutos)
```

Cerrar VS Code o la terminal **no** detiene nada: los contenedores siguen corriendo en Docker. Para apagar todo de verdad, usa `detener-todo.ps1` o cierra Docker Desktop.

Para actualizar a la última versión del código:

```powershell
cd ..\frontend; git pull
cd ..\backend;  git pull
.\levantar-todo.ps1
```

## 11. Problemas comunes

| Síntoma | Causa probable | Solución |
|---|---|---|
| "la ejecución de scripts está deshabilitada" | PowerShell bloquea scripts por defecto | Ejecuta `Set-ExecutionPolicy -Scope Process Bypass` en esa misma ventana |
| "Docker no responde" o `failed to connect to the docker API` | Docker Desktop cerrado o todavía arrancando | Ábrelo y espera a que diga **Engine running** |
| La compilación lleva más de 20 minutos sin avanzar | Falta memoria | Cierra programas, revisa el paso 3, reinicia Docker (Quit → `wsl --shutdown` → abrir) y vuelve a ejecutar el script |
| "No encontré el front" | Las carpetas no están una al lado de la otra | Revisa el paso 4 |
| `port is already allocated` | Otro programa usa uno de los puertos (8080-8082, 8085, 8088, 8090, 5672, 15672, 9092-9094, 2181-2183) | Cierra ese programa o el otro proyecto de Docker que lo usa |
| La app carga pero sale **502** | Un microservicio aún está arrancando | Espera 1 o 2 minutos y recarga |
| `auth/unauthorized-domain` al usar Google | El dominio del túnel no está autorizado en Firebase | Usa email y contraseña, o pide que agreguen el dominio (paso 8) |
| Un contenedor aparece como **Restarting** | Error al arrancar | Mira el motivo con `docker logs --tail 50 <nombre-del-contenedor>` |

## Linux y macOS

Los pasos son los mismos, con estas diferencias:

- Instala Git y Docker (Docker Desktop en macOS, Docker Engine en Linux). El paso 3 no aplica.
- Usa la terminal y `./levantar-todo.sh` en vez de `.\levantar-todo.ps1`. No hace falta `Set-ExecutionPolicy`. Para detener: `docker compose -f <archivo> stop` con cada compose, o cierra Docker.
- Para ver la URL pública: `docker logs biblioteca-tunnel 2>&1 | grep trycloudflare`.
