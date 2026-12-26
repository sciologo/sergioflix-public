# Guía de SergioFlix

Esta guía describe el código de este repositorio y permite preparar una instalación
propia. Todos los ejemplos de IP y rutas son genéricos. Ejecuta los comandos desde
la raíz del proyecto, salvo que se indique otra carpeta.

## Índice

1. [Sistema y funcionamiento](#sistema-y-funcionamiento)
2. [Requisitos](#requisitos)
3. [Instalar el servidor](#instalar-el-servidor)
4. [Configurar fuentes y funciones opcionales](#configurar-fuentes-y-funciones-opcionales)
5. [Aplicación Android y Chromecast](#aplicación-android-y-chromecast)
6. [Aplicación Samsung Tizen](#aplicación-samsung-tizen)
   - [Juegos en la red local](#juegos-en-la-red-local)
7. [Uso cotidiano](#uso-cotidiano)
8. [Configuración](#configuración)
9. [API y organización del código](#api-y-organización-del-código)
10. [Operación, actualización y respaldo](#operación-actualización-y-respaldo)
11. [Pruebas y solución de problemas](#pruebas-y-solución-de-problemas)
12. [Trabajar con un LLM](#trabajar-con-un-llm)

## Sistema y funcionamiento

SergioFlix utiliza un PC encendido como servidor doméstico. PostgreSQL conserva el
catálogo, configuración cifrada de proveedores, dispositivos, favoritos, progreso y
preferencias. FastAPI centraliza la lógica y exige autenticación en las operaciones
protegidas. El panel web administra el servidor; Android y Tizen son sus clientes.

Al buscar, la API obtiene fichas del catálogo y devuelve películas o series. Al
reproducir, consulta proveedores configurados, valida y ordena fuentes, prepara una
sesión y entrega el contenido mediante el proxy local. FFmpeg inspecciona o adapta
el medio cuando hace falta. Los clientes guardan avance y preferencias a través de
la API. El asistente opcional interpreta consultas y resuelve sus elecciones contra
el catálogo; requiere una clave y un modelo configurados por el usuario.

Las fichas del catálogo no representan archivos incluidos en el repositorio. Cada
proveedor puede imponer condiciones, límites, idiomas o restricciones geográficas.
Usa fuentes y archivos para los que tengas autorización.

## Requisitos

| Componente | Requisito o función |
| --- | --- |
| Servidor principal | Windows, Python 3.11 y una IPv4 LAN estable |
| Base de datos | Docker Desktop en ejecución; Compose inicia PostgreSQL 17 |
| Dependencias Python | `requirements.lock.txt` fija las versiones verificadas; `requirements.txt` define rangos |
| Video | FFmpeg y FFprobe accesibles desde PATH, o en `tools/<distribucion>/bin/` |
| Pruebas TV | Node.js para ejecutar el simulador JavaScript |
| Android | Android Studio/SDK 35, JDK 17 y el Gradle Wrapper 8.11.1 incluido |
| Samsung TV | Televisor Tizen, Tizen Studio, TV Extensions, Samsung Certificate Extension y perfil propio |
| Chromecast | Receptor compatible y teléfono/PC en la misma red local |

La aplicación Android tiene `minSdk=26` (Android 8) y utiliza Media3. El arranque de
TV declara Tizen 2.4; la interfaz se mantiene en JavaScript ES5 para motores antiguos.
Esto describe los requisitos del código: cada modelo físico requiere su validación.
Los scripts de firewall e inicio automático son específicos de Windows. No hay
instaladores equivalentes verificados para Linux/macOS ni clientes nativos de webOS,
Android TV o Apple TV.

Reserva una dirección para el PC en el router o usa otra forma estable de asignar
su IP. La red de invitados puede impedir que teléfono, PC y TV se comuniquen.
Los puertos predeterminados son 8765 (HTTP local/medios), 8443 (HTTPS/API) y
55439 (PostgreSQL solo en loopback). Ejecuta un servidor SergioFlix por PC con esos
puertos. Los scripts operativos asumen esos valores predeterminados.

## Instalar el servidor

### 1. Descargar y crear el entorno

Clona el repositorio o descarga su ZIP. Dentro de la carpeta del proyecto:

```powershell
py -3.11 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.lock.txt
```

Utiliza siempre ese intérprete para instalar, migrar y ejecutar. La dependencia
`libtorrent` requiere una distribución compatible con Python y el sistema; si no
hay una rueda disponible, debe resolverse esa instalación antes de continuar.

Instala FFmpeg/FFprobe desde una distribución indicada por el
[proyecto FFmpeg](https://ffmpeg.org/download.html). Comprueba en una terminal nueva:

```powershell
ffmpeg -version
ffprobe -version
```

No es necesario copiar binarios al repositorio. La aplicación conserva compatibilidad
con una distribución local en `tools/<distribucion>/bin/ffmpeg.exe` y `ffprobe.exe`.

### 2. Crear configuración propia

Sustituye la IP de ejemplo por la IPv4 LAN del PC, no por la del televisor:

```powershell
.\.venv\Scripts\python.exe -m app.manage init --lan-ip 192.168.1.10
```

El comando genera `.env`, claves independientes y una contraseña PostgreSQL. Si
`.env` ya existe, lo conserva. `.env.example` es una referencia; los marcadores
`GENERAR` no son credenciales válidas. Sin `--lan-ip`, se genera loopback para
pruebas locales y debe configurarse `VIDEO_LAN_IP` antes de conectar otros equipos.

### 3. Preparar PostgreSQL y el certificado

**Alternativa para Windows con PostgreSQL 17 nativo ya preparado**

El supervisor admite una instancia exclusiva en `private/postgres17`, con
`listen_addresses='127.0.0.1'`, puerto 55440 y autenticación SCRAM. Configura
`VIDEO_PG_BIN=C:/Program Files/PostgreSQL/17/bin` en .env y apunta
`VIDEO_DATABASE_URL` a 127.0.0.1 y ese puerto. El usuario de la aplicación
debe poder consultar `data_directory` (por ejemplo mediante pg_read_all_settings).
El supervisor ejecuta pg_ctl con la cuenta de Windows que posee la instancia.
No crea bases vacías ni intenta arrancar Docker si falla el modo nativo.

Para migrar, detén el supervisor y la API, exporta con pg_dump -Fc, restaura
con pg_restore --exit-on-error --no-owner en una base nueva del mismo propietario
y compara las tablas antes de detener el contenedor. Conserva .env, claves y volumen.
En modo nativo usa pg_dump directamente para los respaldos. Para volver a Compose,
sincroniza primero los cambios posteriores, detén PostgreSQL nativo con pg_ctl,
retira VIDEO_PG_BIN y recupera la URL anterior. Las indicaciones sobre Docker
del resto de esta guía se aplican únicamente al modo Compose.

Con Docker Desktop iniciado:

```powershell
docker compose up -d --wait
.\.venv\Scripts\python.exe -m app.manage migrate
.\.venv\Scripts\python.exe -m app.manage tls
```

Las migraciones son aditivas y recuerdan sus checksums. El certificado y la clave
HTTPS se crean en `private/`. El comando TLS conserva una pareja existente: cambiar
la IP después requiere revisar su SAN y volver a preparar los clientes; editar
solo `.env` no renueva automáticamente el certificado.

### 4. Iniciar y comprobar

Abre **Iniciar aplicación.cmd**. El lanzador inicia o reutiliza el supervisor y abre
el panel autenticado. El supervisor vigila el backend, prepara Docker/migraciones
cuando corresponde y vuelve a levantar el proceso si falla.

```powershell
.\.venv\Scripts\python.exe -m app.manage health
```

El panel está en `http://127.0.0.1:8765/`; `/health` debe responder 200. Para ejecutar
en primer plano durante diagnóstico, usa `python -m app.manage serve` en lugar del
supervisor, evitando iniciar ambos sobre los mismos puertos.

### 5. Acceso desde la red local e inicio automático

Con `VIDEO_LAN_IP` correcto, ejecuta **Configurar red.cmd** y acepta la elevación de
Windows. El script crea su propia regla `SergioFlix-LAN`, limitada a Python, a la IP
del PC, a los dos puertos de la app y a `LocalSubnet` en el perfil **Privado**.
Si hay un bloqueo explícito previo, revísalo en Windows: el script público no
modifica reglas de otras aplicaciones. `Restaurar-red.ps1` retira esa regla propia.

Ejecuta **Instalar inicio automático.cmd** si quieres iniciar el supervisor al
entrar en Windows. El PC y Docker deben permanecer disponibles; suspender o apagar
el PC interrumpe el servicio. Estos scripts no se ejecutan al clonar ni al instalar
dependencias. Para esta arquitectura doméstica no se requiere abrir puertos del router.

## Configurar fuentes y funciones opcionales

Desde el panel, configura las instancias que quieras utilizar. Sus manifiestos
personales se guardan cifrados en PostgreSQL y no se incorporan a Android ni a Tizen.

| Integración implementada | Variable de dominios permitidos | Sitio de configuración de ejemplo |
| --- | --- | --- |
| PenguPlay | `VIDEO_PENGUPLAY_HOSTS` | https://pengu.uk/ |
| HDHub | `VIDEO_HDHUB_HOSTS` | https://hdhub.thevolecitor.qzz.io/configure |
| Flix-Streams | `VIDEO_FLIXSTREAMS_HOSTS` | https://flixnest.app/flix-streams/configure |
| MediaFusion | `VIDEO_MEDIAFUSION_HOSTS` | https://mediafusionfortheweebs.midnightignite.me/configure |

Son ejemplos de integraciones del código, no servicios operados por este proyecto.
No necesitas usar todos. La disponibilidad depende de cada servicio y no se
garantizan cuentas, contenido, idioma o compatibilidad de cada fuente.

Para usar otra instancia del mismo proveedor, incorpora su dominio a la variable
correspondiente y reinicia el backend. El manifiesto debe ser HTTPS, pertenecer a
un dominio permitido y terminar en `/manifest.json`. La validación de identidad,
DNS público y protección contra destinos locales debe conservarse.

Para añadir **otro proveedor**, no basta con pegar una URL: hay que declarar el
proveedor en `app/providers/stremio.py`, sus dominios en `app/settings.py`, su nombre
en los modelos de `app/main.py` y comprobar su integración en el panel y clientes.
Una API ajena al protocolo Stremio requiere un adaptador. Las dependencias de
software (FastAPI, PostgreSQL, Media3, etc.) son parte de la implementación y no se
pueden sustituir arbitrariamente desde la configuración de contenido.

Funciones opcionales:

- **Asistente de búsqueda:** configura `VIDEO_OPENAI_API_KEY` y `VIDEO_OPENAI_MODEL`
  con tus propias credenciales y un identificador disponible en tu cuenta. Sin
  ambos, el asistente devuelve que no está configurado. Su uso consume tu API.
- **SubDL:** `VIDEO_SUBDL_API_KEY` añade ese catálogo de subtítulos; otras rutas de
  subtítulos implementadas pueden funcionar sin esa clave.
- **Karaoke local:** coloca una subcarpeta por artista en
  `~/Videos/SergioFlix/Karaoke`, o configura `VIDEO_KARAOKE_ROOT`. Dentro van los
  videos propios y, opcionalmente, `poster.jpg`. El sistema permite versiones y favoritos.
- **TV en directo:** la integración reúne señales verificadas del catálogo externo.
  La disponibilidad y las restricciones de cada emisor pueden cambiar.
- **Colecciones:** `python -m app.manage seed` carga las colecciones editoriales.
  `python -m app.seed` realiza una carga ampliada paginada de metadatos; requiere red.

## Aplicación Android y Chromecast

Cada instalación compila un cliente que confía en **su propio certificado público**.
No se publica un APK preconfigurado para un servidor particular.

1. Instala Android Studio/SDK 35 y JDK 17. AGP 8.9.2 y Kotlin 2.1.20 ya están
   declarados; el Gradle Wrapper usa Gradle 8.11.1 con checksum de distribución.
2. Genera TLS en el servidor con la IP correcta. Copia solamente el certificado
   público, nunca `server.key`, al recurso local excluido de Git:

   ```powershell
   New-Item -ItemType Directory -Force android/app/src/main/res/raw
   Copy-Item private/server.crt android/app/src/main/res/raw/home_server.crt
   ```

3. Abre `android/` en Android Studio y configura tu SDK, o usa `ANDROID_HOME`.
   Compila un APK de prueba:

   ```powershell
   cd android
   .\gradlew.bat assembleDebug
   cd ..
   New-Item -ItemType Directory -Force dist
   Copy-Item android/app/build/outputs/apk/debug/app-debug.apk dist/Videoteca.apk
   ```

4. Instala el APK en tu teléfono. El panel puede servir `dist/Videoteca.apk` por su
   enlace de descarga. Genera una conexión Android en el panel y abre el enlace de
   emparejamiento en el teléfono. El código es temporal y de un solo uso.
5. Para Chromecast, conecta teléfono, receptor y PC a la misma red; usa el botón
   Cast de la aplicación. El PC sigue preparando y entregando el video.

Para mantener actualizaciones de una instalación, conserva la misma clave de
firma. La configuración opcional de release busca `private/android-release.p12` y
`private/signing.properties`, con `storePassword`, `keyAlias` y `keyPassword`.
Cada usuario crea su almacén y su configuración; no hay una firma compartida.
Un APK debug sirve para pruebas, no sustituye una distribución release propia.

Referencias oficiales: [compilar con Gradle](https://developer.android.com/build),
[instalar en un dispositivo](https://developer.android.com/studio/run/device) y
[firmar aplicaciones](https://developer.android.com/studio/publish/app-signing).

## Aplicación Samsung Tizen

El paquete instalado en la TV es un arranque pequeño. Abre `/tv/` en el servidor y
la interfaz se actualiza desde allí. El JavaScript del televisor se mantiene en ES5.

Desde la versión 1.0.6 el paquete incluye los estilos y las partículas de Inicio
que copia `tizen/direccion.py` desde `tv/`. El fragmento local `#inicio=` conserva
el instante de arranque al pasar a la página del PC. La portada aparece en cuanto
está lista. Sin Canvas o con movimiento reducido se conserva la marca fija.
La dirección del PC solo aparece en el lanzador si falla la conexión.
Al preparar manualmente un paquete que ya usaba dictado, `python -m tizen.direccion --voz`
conserva su parámetro de voz y sus permisos. El paquete normal no los solicita.

1. Instala Tizen Studio, TV Extensions y Samsung Certificate Extension.
2. Activa el modo desarrollador del televisor y configura la IP de tu PC siguiendo
   la [guía de Samsung para dispositivos](https://developer.samsung.com/smarttv/develop/getting-started/using-sdk/tv-device.html).
3. Crea un perfil Samsung propio y registra tus dispositivos en Certificate Manager.
   Los identificadores y claves de ese perfil son locales. Consulta la
   [guía oficial de certificados](https://developer.samsung.com/smarttv/develop/getting-started/setting-up-sdk/creating-certificates.html).
4. Con el servidor accesible y la TV encendida, ejecuta:

   ```powershell
   & '.\Instalar en televisor.cmd' 192.168.1.50 MiPerfilSamsung
   ```

   La dirección del ejemplo es la de **la TV**. El instalador toma la IP del
   servidor desde `.env` y prepara una copia en `private/tizen-app/`. Ajusta allí
   la URL y `allow-navigation`; firma e instala su `.buildResult/SergioFlix.wgt`.
   Las plantillas `tizen/app/` permanecen genéricas y sin firmas.

5. Abre SergioFlix en la TV. En el panel del PC genera una conexión para TV e
   introduce con el mando el código de ocho dígitos. Caduca a los cinco minutos.

Cambiar solo `tv/app.js` o `tv/style.css` se entrega al reabrir la app con el
servidor disponible. Cambiar la dirección del servidor o el propio arranque exige
volver a preparar el paquete. La aceptación de certificados y los pasos concretos
del modo desarrollador dependen del modelo y de las herramientas Samsung.

### Órbita, inicio local para Samsung

La aplicación opcional `tizen/orbita/` guarda la animación y el menú en el
televisor. Lee la fecha y la hora de la TV. Configura el reloj del equipo para
Chile continental. Para el clima de Temuco consulta [Open-Meteo](https://open-meteo.com/)
por HTTPS con coordenadas fijas de la ciudad. Conserva datos hasta una hora.
Sin Internet el menú sigue disponible. Los accesos a SergioFlix necesitan su
servidor habitual.

1. Desde el servidor, ejecuta `.\.venv\Scripts\python.exe -m tizen.preparar_orbita 192.168.1.10`
   con la IP LAN de tu PC. El comando crea la copia `private/tizen-app/orbita`
   en una carpeta nueva. Para repetirlo, conserva la salida anterior con otro
   nombre. Nunca distribuyas la copia preparada ni el WGT firmado.
2. Reinicia la API una vez creada `private/orbita.key`. Sirve la versión de
   `tv/index.html` con `tv/acceso-orbita.js` y cierra SergioFlix para que se
   recargue. Empaqueta la copia privada como WGT con tu perfil de firma e
   instala Órbita como aplicación independiente. Conserva SergioFlix.
3. Cada acceso abre una sección de SergioFlix. Inicio, Cine, Animé, Series y
   Búsqueda con IA reutilizan los controles del catálogo. Animé requiere la
   sección Animación (`nav-animation`). La búsqueda espera la consulta del usuario.
4. Con el mando, selecciona mediante flechas y pulsa OK. Volver sale de Órbita.
   Para probar la reapertura, habilita «Ejecución de la última aplicación» y
   apaga con una pulsación breve mientras Órbita esté visible. Abrir otra app
   puede cambiar cuál se recupera. Un reinicio largo puede volver a la antena.

El monitor de Windows descrito a continuación es independiente. Déjalo apagado
si quieres conservar Órbita al encender. Para retirar el menú, elimina solo
Órbita desde Aplicaciones. Verifica los accesos con `node tests/prueba-orbita.js`
y prueba el mando, la conectividad y el inicio en el modelo físico.

El paquete utiliza una clave exclusiva de selección en `X-API-Key`. Solo
puede solicitar destinos predefinidos mediante `POST /api/orbita/abrir/{destination}`.
SergioFlix recoge el último destino en `POST /api/orbita/recibir` con su propia
autenticación desde la misma dirección LAN y confirma la sección mostrada en
`POST /api/orbita/visible/{destination}`. La entrega en memoria caduca a los
30 segundos y se consume una sola vez. Usa un único proceso de API para esta
instalación doméstica. Ejecuta `python -m pytest tests/test_orbita.py` para
comprobar permisos, separación de televisores y caducidad.

### Apertura opcional al volver la TV a la red

En Windows, con el usuario conectado y el servidor local en marcha, se puede
solicitar una apertura de SergioFlix al detectar la vuelta del televisor a la
red. Requiere una TV que admita consultar y abrir la aplicación por HTTP local
en el puerto 8001. El aviso de antena puede verse mientras arranca la red.
Una desconexión de al menos 12 segundos también puede activar la apertura.
Si la TV mantiene la red en espera, el encendido puede pasar inadvertido.

Copia `windows/tv_start.py` y `windows/InicioTV.ps1` a una carpeta local fuera
del repositorio. Junto a ellos crea un `tv.json` privado con los campos
`ip` (IPv4 de la TV), `fingerprint` (SHA-256 hexadecimal en minúsculas del
texto UTF-8 de `device.duid` obtenido de `/api/v2/`) y `python` (directorio
de Python 3.11 que contiene pythonw.exe). Verifica el modelo antes de usarlo.
En esa carpeta, `./InicioTV.ps1 Activar` inicia la supervisión y crea un acceso
en Inicio del usuario. `./InicioTV.ps1 Desactivar` retira el acceso y detiene
la supervisión en el siguiente ciclo. El registro local es `inicio.log`.

### Juegos en la red local

La opción **Juegos** del arranque Tizen abre el cliente comunitario
[Moonlight Tizen](https://github.com/brightcraft/moonlight-tizen). El PC ejecuta el
emulador y [Sunshine](https://github.com/LizardByte/Sunshine) transmite su pantalla
y audio a la TV por la red local. Empareja el joystick inalámbrico con Windows.
Desde que se abre el emulador, el joystick controla el menú de juegos y la partida.

1. Instala [DuckStation](https://github.com/stenzek/duckstation) para PS1 y
   configura el mando, la BIOS de tu consola y la carpeta de tus juegos. Comprueba
   que puedes elegir y abrir un juego desde su interfaz Big Picture en el PC.
   Para PS2 se puede configurar [PCSX2](https://github.com/PCSX2/pcsx2) como una
   segunda aplicación de Sunshine, con su propia BIOS y biblioteca.
2. En el [panel local de Sunshine](https://localhost:47990), añade una aplicación
   llamada **PlayStation 1**. En **Command** indica la ruta completa al ejecutable
   de DuckStation entre comillas y añade `-bigpicture` después de las comillas.
   En **Working Directory** indica la carpeta donde se instaló el emulador.
   Mantén Sunshine en la red local.
3. Instala el [paquete estándar de Moonlight](https://github.com/brightcraft/moonlight-tizen/wiki/Installation-Guide)
   en una Samsung con Tizen 5.5 o posterior. El acceso abre el identificador
   `MoonLightS.MoonlightWasm` del paquete de BrightCraft. Abre Moonlight, añade
   el PC y confirma su PIN en Sunshine. Antes de actualizar SergioFlix, prueba
   **PlayStation 1** desde Moonlight con video, audio y mando desde el sofá.
   Como punto de partida en Wi-Fi, prueba 720p, 60 fps y H.264.
4. Instala el arranque de SergioFlix con el mismo perfil de firma de la TV y la
   opción `--juegos`. Sustituye la IP de ejemplo por la del televisor:

   ```powershell
   & '.\Instalar en televisor.cmd' 192.168.1.50 MiPerfilSamsung --juegos
   ```

   Al abrir SergioFlix, elige **Juegos** con el mando de la TV. En Moonlight,
   selecciona el PC y **PlayStation 1**. Una vez visible DuckStation, usa el
   joystick conectado al PC. **Videoteca** abre la interfaz habitual. Para volver
   al arranque que abre la videoteca directamente, vuelve a instalar con el mismo
   perfil y sin el argumento `--juegos`.

## Uso cotidiano

- Navega por películas, series, favoritos y continuar viendo. En TV, las flechas
  mueven la selección y OK abre o confirma.
- En Buscar, escribe un título; Derecha o Abajo selecciona el botón y OK consulta.
  Izquierda permite editar, Arriba desde los resultados vuelve al botón y Backspace
  borra texto conservando la edición.
- Desde el primer título de una fila, pulsa Izquierda y luego OK en el botón
  circular **IA**. Escribe en el teclado del televisor o mantén pulsado el
  micrófono del mando si admite dictado. **Hecho**, **OK** o **Buscar** envían
  la consulta directamente. Para agregar otra frase, cierra el teclado con
  **Cancelar** y elige **Continuar**. **Repetir última parte** sustituye solo
  el último fragmento. **Volver** descarta el borrador sin enviarlo.
  Órbita acompaña la escritura y la búsqueda. Al volver de una ficha se recuperan
  las propuestas y la tarjeta seleccionada.
- El reproductor permite reanudar, buscar otra fuente, cambiar audio y subtítulos
  y avanzar o retroceder. Algunas fuentes requieren preparación y otras fallan;
  la app utiliza los mecanismos de reintento disponibles.
- En la TV abre **Subtítulos → Estilo**. En **Tamaño**, pulsa **OK** y usa
  izquierda o derecha para ajustar de 50 % a 150 % en pasos de 5 %. El 100 %
  conserva el tamaño original. **OK** o **Volver** termina el ajuste. Baja para
  previsualizar estilos y pulsa **OK** para elegir. **Estándar** usa una sombra
  fina y **Flotante** adapta el fondo al texto. Al reanudar se recuperan los
  ajustes guardados con el progreso.
- Cada cliente conserva autenticación y la biblioteca doméstica comparte favoritos
  e historial. El diseño actual no equivale a perfiles independientes por persona.
- En Samsung, la TV envía el avance cada cinco segundos si el video ha avanzado,
  al confirmar un salto, al pausar y al salir. La suspensión permite otro intento
  si el sistema la notifica. Un corte de corriente puede impedir el último envío.
  Se conservan hasta cinco posiciones pendientes en el almacenamiento del televisor
  para reintentarlas mientras las sesiones sigan vigentes. La API exige 30 segundos
  de visionado efectivo por sesión para actualizar la posición y considera terminado
  un título al 92 %. La fila se consulta al volver al inicio y al reactivar la TV.
  Consulta el [plan de mejora y pruebas de reproducción](MEJORAS-TV.md).

### Diagnóstico de reproducción y de búsqueda inteligente

El panel autenticado usa `GET /api/playback/analysis?days=7`. Los campos
`sessions` y `causes` resumen las reproducciones de TV y los intentos distintos
por causa. Un intento puede registrar más de una causa. En una sesión activa,
`GET /api/playback/status` puede incluir `source_error` durante 30 segundos.
Los errores de preparación conservan el código habitual y pueden añadir
`cause` con el motivo detectado en el origen.

Con autenticación de administrador, `POST /api/assistant/check` comprueba la
visibilidad del modelo sin enviar consultas. El permiso para realizar búsquedas
se comprueba al buscar. En el propio PC, la opción **Renovar clave de IA**
envía `api_key` mediante `PUT /api/assistant/key`. La clave solo se escribe en
el archivo local de configuración si el modelo responde correctamente. Una
variable de entorno externa conserva la prioridad y bloquea la edición local.

El supervisor comprueba el motor Docker, el contenedor, PostgreSQL y las
migraciones antes de lanzar la API. Ante un fallo reintenta con pausas de 5 a
120 segundos. Registra la etapa en `logs/supervisor.jsonl`. Al arrancar el
servidor rota `logs/server.log` desde 16 MiB y conserva hasta tres copias.

## Configuración

| Variable | Uso |
| --- | --- |
| `VIDEO_API_KEY` | Credencial administrativa generada localmente; mínimo 32 caracteres |
| `VIDEO_ENCRYPTION_KEY` | Clave Fernet para secretos persistidos; conservarla con el respaldo |
| `VIDEO_DATABASE_URL` | Conexión PostgreSQL del backend |
| `VIDEO_POSTGRES_PASSWORD` | Contraseña con la que Compose inicializa PostgreSQL |
| `VIDEO_LAN_IP` | IPv4 estable del PC, utilizada en enlaces y certificados |
| `VIDEO_*_HOSTS` | Lista de dominios permitidos de cada proveedor, separados por coma |
| `VIDEO_OPENAI_API_KEY`, `VIDEO_OPENAI_MODEL` | Configuración opcional del asistente |
| `VIDEO_SUBDL_API_KEY` | Catálogo opcional de subtítulos |
| `VIDEO_KARAOKE_ROOT` | Carpeta de karaoke propia; por defecto bajo el directorio del usuario |
| `VIDEO_DIRECT_ONLY` | Por defecto true: ofrecer fuentes directas en lugar de P2P |
| `VIDEO_PROBE_SOURCES` | Por defecto true: medir/inspeccionar fuentes antes de ordenarlas |

Reinicia el backend para aplicar cambios de configuración. Cambiar una contraseña
en `.env` no cambia automáticamente una base PostgreSQL ya inicializada. Cambiar
la clave de cifrado sin migrar los datos impide leer los secretos previamente guardados.

### Traducción mensual opcional

Con PostgreSQL migrado y la clave de OpenAI configurada, ejecuta una sola vez
`python -m app.translations --enable` en el servidor. Activa la primera tanda
en ese momento. El servidor comprueba el día 1 de cada mes según el reloj del
PC. Debe estar encendido ese día. Para suspender las tandas futuras, retira
`private/catalog-es.enabled` tras recoger cualquier lote pendiente.

Las sinopsis de catálogo tienen prioridad sobre los episodios de temporadas en
curso. Se envían a OpenAI Batch el texto y un número de orden. Las fichas sin
texto de origen y las que no caben quedan para otro mes. La navegación reutiliza
PostgreSQL y los textos editoriales locales. Si una traducción aún no existe,
se mantiene el original. Vuelve a abrir la TV para refrescar índices ya cargados.

El límite de traducción es de US$0,50 por mes, incluida la primera tanda. La
reserva usa como máximo US$0,45 y contempla la salida máxima de cada petición.
Antes de cambiar el modelo o ante un cambio de precios, revisa los valores de
`app/translations.py` contra las [tarifas Batch](https://developers.openai.com/api/docs/pricing).
Los importes corresponden a tokens de traducción, sin impuestos ni otras funciones.

`translation_month` guarda la reserva en nanodólares, estado, recuentos de tokens
y resultados guardados. `catalog_es` conserva cada sinopsis por identificador.
Un mes reservado no se reenvía, incluso si se corta la conexión. Si permanece
en `reserved`, contrasta el mes con los lotes del proveedor antes de intervenir.
El servidor recoge resultados cada cinco minutos sin iniciar otro lote.

## API y organización del código

Las operaciones protegidas utilizan `X-API-Key`. El emparejamiento crea claves de
dispositivo; las operaciones administrativas requieren el actor administrador.
La sesión del panel se obtiene mediante el lanzador local. Las entregas de medios
utilizan identificadores/enlaces temporales para que los reproductores no necesiten
incorporar las credenciales administrativas. La API interactiva de documentación
está deshabilitada; el contrato actual está en los modelos y rutas de `app/main.py`.

| Área | Rutas representativas |
| --- | --- |
| Salud | `GET /health` |
| Proveedores | `GET /api/providers`, `PUT /api/providers/{provider}` con `manifest_url` |
| Dispositivos | `POST /api/devices/pairing`, `/pairing/tv`, `/pair` |
| Catálogo | `GET /api/catalog/{media_type}`, `/api/content/{media_type}/{content_id}` |
| Asistente | `POST /api/assistant/search` con `prompt` |
| Biblioteca | `/api/library/favorites`, `/api/library/progress`, `/api/library/continue` |
| Reproducción | `/api/playback/sources/{media_type}/{video_id}`, `/start`, `/stop`, `/cast`, `/progress` |
| Audio/subtítulos | `/api/playback/audio/{source_id}`, `/subtitles/{source_id}`, `/subtitles/sync` |
| Diario | `POST /api/playback/event`, `GET /api/playback/analysis` |

| Directorio o módulo | Responsabilidad |
| --- | --- |
| `app/main.py` | Contratos HTTP, autenticación, validación y composición de servicios |
| `app/settings.py`, `app/manage.py` | Configuración y comandos de operación |
| `app/storage.py`, `migrations/` | PostgreSQL, persistencia y evolución del esquema |
| `app/providers/`, `app/catalog.py` | Adaptadores, validación y caché de metadatos |
| `app/playback*.py`, `app/source_*.py`, `app/stream_ranking.py` | Sesiones, ranking, identidad y recuperación |
| `app/media_tools.py`, `app/torrents.py`, `app/subtitle*.py` | Proxy, FFmpeg, torrents y subtítulos |
| `app/devices.py`, `app/admin_session.py`, `app/observability.py` | Acceso, emparejamiento y auditoría |
| `frontend/` | Panel de administración HTML/CSS/JS |
| `tv/` | Interfaz TV servida por el backend, JavaScript ES5 |
| `tizen/app/`, `tizen/direccion.py` | Plantillas de arranque y preparación local del paquete |
| `android/` | Cliente Kotlin/Compose, Media3 y Google Cast |
| `tests/` | Pruebas de API, módulos, PostgreSQL y simulador de TV |

Los logs de auditoría están en `logs/audit.jsonl`; servidor y supervisor utilizan
sus propios archivos rotatorios. Se registran actores, operaciones, tiempos y
errores controlados, evitando cuerpos, claves y URLs privadas. PostgreSQL contiene
también el diario de reproducción. `private/`, `cache/`, `logs/`, `dist/` y las
herramientas locales forman parte de la instalación, no del código público.

### Navegación del catálogo en TV

Los GET de `/api/collections`, `/api/library/continue` y `/api/library/favorites`
aceptan `?compact=true` para excluir los episodios de cada tarjeta. Sin ese
parámetro conservan la respuesta completa. La ficha de contenido sigue
entregando todos los episodios. La TV mantiene la resolución de los afiches,
prepara los de la fila siguiente y reutiliza la primera página de populares
del día al entrar en Películas o Series desde Inicio.

## Operación, actualización y respaldo

Antes de actualizar, conserva `.env`, `private/` y un respaldo de PostgreSQL. Estos
datos permiten conservar acceso, descifrado, certificados, firma y biblioteca.
Aplica las migraciones publicadas sin modificar archivos SQL ya aplicados. Programa
los reinicios cuando no haya reproducción activa. Una actualización del servidor no
debe renovar claves ni desinstalar clientes que conservan su autenticación.

### Comprobar la versión de TV

Desde el repositorio oficial, selecciona el commit aprobado para desplegar.
Ejecuta `python -m tizen.verificar_tv` en el PC después de actualizar el servidor.
Si el puerto es distinto, añade `--puerto` y su número. El comando compara lo que
sirve el PC con los archivos de TV del commit actual y termina con error si
detecta diferencias. En los tres catálogos compara identificadores, grupos y
portadas porque el servidor puede traducir las fichas.

Cierra y vuelve a abrir SergioFlix en cada televisor. Comprueba la navegación
con el mando. El comando no puede comprobar la sesión abierta ni el paquete
Tizen instalado. Registra el commit probado antes de actualizar otra instalación.

### Respaldo

Para exportar la base sin redirigir bytes binarios desde PowerShell:

```powershell
New-Item -ItemType Directory -Force private/backup
docker compose exec -T postgres pg_dump -U android_video -d android_video -f /tmp/sergioflix.sql
docker compose cp postgres:/tmp/sergioflix.sql private/backup/database.sql
```

Ese archivo contiene datos privados. Una restauración se realiza en una base vacía
y separada, usando `psql -v ON_ERROR_STOP=1 -f ...`, y debe comprobarse antes de
sustituir una instalación. Conserva por separado sus secretos y archivos locales.
`docker compose down -v` elimina el volumen de la biblioteca: no es un paso de actualización.

### TV en vivo en Samsung

El piloto se controla en el servidor con variables de entorno. El modo se
decide por el proveedor de la fuente validada y el dispositivo autenticado. Una
película HLS mantiene su reanudación, pistas, avance y recuperación habituales.

| Variable | Función |
|---|---|
| `VIDEO_LIVE_DEVICES` | Activa el flujo independiente de sintonía, reproducción, telemetría y recuperación |
| `VIDEO_LIVE_ADAPTATION` | Permite además convertir el audio o la señal si falla la reproducción directa |
| `VIDEO_LIVE_TVN_VIDEO` | Prioriza video progresivo H.264 con audio AAC desde el inicio de TVN en equipos con problemas de decodificación. Requiere ambas opciones anteriores |

Las tres aceptan los identificadores de actor `device:<id>` separados por comas.
El identificador se obtiene en el emparejamiento. No introducir la clave del
equipo. `*` incluye todos los clientes, también Android y el administrador.
El valor vacío conserva la ruta anterior de reproducción. La segunda opción
solo se aplica a los equipos habilitados en la primera. Las mejoras del catálogo
y del retorno a la lista se incluyen en el cliente de TV para todos.

Aplicar primero a un equipo de prueba, reiniciar el servicio en una ventana
adecuada y volver a abrir el cliente de TV para actualizar el JavaScript. Si hay
alguna regresión, retirar ese actor de las tres variables y reiniciar el servicio.
Para revertir los cambios compartidos del catálogo y del cliente, restaurar
el código anterior del despliegue. Se conserva el esquema PostgreSQL.

- `POST /api/tv/tune` sigue aceptando `channel_id`. El campo opcional `refresh`
  permite renovar el canal actual si la ruta caduca. El cliente recibe modos
  permitidos e identificadores opacos. Las direcciones del emisor quedan en el PC.
- El directo comienza al presente. No escribe progreso, ni busca subtítulos
  externos. El receptor conserva las pistas nativas que admita. El límite es
  de tres intentos y 24 segundos por selección. La consulta del canal tiene
  un límite de 15 s. La preparación de cada ruta dispone de 5 s en directo
  o 13 s con adaptación. Desde que recibe la URL el televisor dispone de
  8 o 10 s respectivamente, más 2 s una sola vez si avanzan el búfer o el
  estado del reproductor. Siempre se respeta el límite total. Un reintento
  requiere al menos 5 s disponibles en directo o 12 s con adaptación.
  Chilevisión prueba sus rutas directas y, ante fallos de decodificación o
  de arranque, puede adaptar video y audio si aún queda margen. Las señales
  que logren un minuto de reproducción estable en dos ocasiones pueden tener
  prioridad en ese televisor. Esta memoria local caduca en 30 minutos.
- La renovación nacional consulta M3U.CL, Free-TV y Alplox en segundo plano.
  Los candidatos se limitan a nombres y destinos revisados en `app/tv_chile.py`.
  Se verifican movimiento, audio y avance de secuencia en memoria. Se registran
  los recuentos en `tv_chile_refresh`. La altura anunciada (`height`) puede ser
  cero si se desconoce. La resolución efectiva se mide en el televisor.
- `POST /api/playback/cast` admite `live_mode` con `direct`, `audio`, `video` y
  `video720` (altura máxima de 720 píxeles). Mega usa espejos para fallos de red
  y adapta video ante errores de decodificación. TVN y Mega conservan primero
  la resolución original y pueden reducirla si falla la conversión o el inicio.
  Se esperan tres fragmentos completos, con un máximo de 11 s en el servidor.
  La adaptación usa FFmpeg, una lista de seis fragmentos y un único proceso
  de adaptación en directo simultáneo por PC. La modalidad de video requiere
  un codificador H.264 libx264. Un segundo televisor puede usar la vía directa.
  Una adaptación abandonada vence después de 90 segundos sin acceso, más el
  intervalo del supervisor. Una pausa prolongada puede requerir reconectar.
- Órbita muestra el progreso estimado de la selección. Los cambios de ruta
  conservan el porcentaje y solo el avance del video completa el último tramo.
  Las medianas locales de TV se guardan en `sergioflix.orbita.tv.v1`, separadas
  del historial de películas. Volver cancela la carga y recupera el canal.
- La auditoría `tv_player` identifica el intento y registra el modo, el estado
  de red y del reproductor, resolución, espera, pausa, error, búfer y avance.
  `src_ms` solo aparece después de entregar la URL y mide la espera en el televisor.
  El cliente envía la muestra junto al evento del diario, sin direcciones de emisión.
- En el evento `first_frame`, `elapsed_ms` mide el intento actual y `duration_ms`
  incluye la espera desde la selección o desde el comienzo de la recuperación.
  La señal de avance del reloj es un indicador del reproductor. Comprobar la
  imagen y el sonido también en el equipo. `tv_tune_failed` cubre fallos previos
  al primer intento. Revisar por separado las cancelaciones del usuario.
- Verificar con `node tests/prueba-salto.js` y `python -m pytest -q` usando
  PostgreSQL independiente. La prueba `tests/test_live_media.py` crea video
  sintético en loopback y comprueba las dos adaptaciones, si existen FFmpeg
  y FFprobe. No depende de que los canales externos estén disponibles.

Antes de extender el piloto, comparar al menos 20 aperturas de cada canal
principal por modelo, alternando caché fría y caliente. Comprobar 30 minutos
continuos, Volver desde Inicio y TV, desconexión, cambios rápidos y una película
o un episodio en el segundo equipo. Invertir ambos. Separar tiempo hasta imagen,
audio, cortes, recuperación y consumo de CPU de la mera preparación del enlace.

## Pruebas y solución de problemas

Usa una configuración de pruebas con credenciales nuevas y una base PostgreSQL
independiente, en otro puerto o contenedor. Las pruebas PostgreSQL crean esquemas
temporales; si no hay una conexión disponible se omiten. Las pruebas de API usan
dobles y no necesitan claves de proveedores o IA reales.

```powershell
.\.venv\Scripts\python.exe -m pytest -q
node tests/prueba-salto.js
node --check tv/app.js
```

| Problema | Comprobación |
| --- | --- |
| Falta configuración o falla autenticación inicial | Ejecutar init; no reutilizar los marcadores de `.env.example` |
| PostgreSQL no responde | Docker iniciado, `docker compose ps`, puerto y credenciales coincidentes |
| El servidor no aparece en el teléfono/TV | IP LAN correcta, misma red, perfil Privado, firewall y `/health` |
| Android no compila por `home_server` | Generar TLS y copiar el certificado público al recurso local indicado |
| Android rechaza HTTPS | Certificado correspondiente al servidor y a la IP usada al emparejar |
| Descarga de APK devuelve 404 | Compilar y colocar un APK propio en `dist/Videoteca.apk` |
| Tizen rechaza el paquete | Perfil propio, dispositivo incluido en el certificado y modo desarrollador |
| Tizen build-web falla por `org/eclipse/core/runtime/Plugin` | Completar o reparar la instalación del SDK y TV Extensions antes de continuar con la firma |
| Faltan herramientas de video | FFmpeg/FFprobe en PATH o distribución local admitida bajo tools/ |
| Hay fichas pero no video | Revisar fuentes configuradas, disponibilidad y diagnóstico de reproducción |
| El asistente devuelve no configurado | Completar tanto la clave como el modelo en `.env` |

La compilación y el simulador no sustituyen probar reproducción, mando, audio y
subtítulos en tus dispositivos físicos. `VALIDACION.md` describe lo comprobado
para esta preparación pública y no garantiza disponibilidad de proveedores externos.

## Trabajar con un LLM

Proporciona este documento, `AGENTS.md`, la tarea concreta y el código relevante.
El agente debe identificar el entorno, revisar evidencia y hacer cambios puntuales.
No necesita recibir `.env`, claves, certificados privados, volcados de base ni logs
completos. Debe crear su entorno Python y una configuración de pruebas separada.

Al ampliar una función, sigue su recorrido completo: cliente → modelo HTTP →
servicio → persistencia/proveedor → respuesta → estado y foco del cliente. Conserva
API-Key, límites, validación DNS, cifrado, trazabilidad y compatibilidad ES5 de TV.
Verifica los módulos afectados y explica cualquier límite de plataforma o dispositivo.
Las nuevas integraciones se documentan según el código implementado y probado.

## Aplicación de Windows

Compila con PowerShell 7, .NET Framework 4.8 e Inno Setup 6 instalado para el
usuario. Ejecuta `./windows/Build.ps1` desde el repositorio. En dist quedan
SergioFlix.exe y SergioFlix-Setup.exe. Distribuye el instalador, no el ejecutable
suelto. Cierra el icono antes de reinstalar.

Selecciona la carpeta de una instalación nativa compatible para añadir solo el
lanzador y los accesos. En una carpeta nueva se requieren Python 3.11 con py,
PostgreSQL 17 en C:\Program Files\PostgreSQL\17, conexión a Internet para pip y
FFmpeg/FFprobe en PATH para vídeo. Usa un PC sin otro servidor SergioFlix en
ejecución. El instalador crea un entorno, configuración local y base nueva.
Para acceso LAN revisa VIDEO_LAN_IP y la configuración de red y certificados.

El acceso del escritorio y del menú Inicio abre el panel. El de inicio de sesión
usa --background. El menú de bandeja distingue cerrar el icono de detener el
servidor. Detenerlo interrumpe la reproducción. Antes de desinstalar, detén el
servidor y cierra el icono. Se conservan datos, entorno y configuración locales.
Una tarea programada anterior es independiente del desinstalador.
