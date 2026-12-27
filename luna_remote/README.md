# Luna Remote | YouTube en Samsung

Prototipo independiente. No instala nada en la TV ni modifica el servidor de
SergioFlix. El PC debe seguir encendido en la misma LAN. No guarda audio ni
consultas. Usa HTTPS, una clave por móvil y un registro de actividad por
identificador de dispositivo en `private/luna/access.log`. Los resultados se
verifican mirando la TV. El protocolo informa si YouTube está en pantalla,
pero no permite leer el texto, el perfil o la selección dentro de YouTube.

## Preparar en Windows

Desde la raíz del repositorio, con Python 3.12, JDK 17 y Android SDK 35:

1. Crea `private/luna`, copia allí `luna_remote/config.example.json` como
   `config.json` y ajusta la IP del PC, los nombres de las TV, las IP y los modelos
   según el campo `device.modelName` de `http://IP_TV:8001/api/v2/`.
   Reserva las IP en tu router. No subas el archivo, el APK ni los certificados.
2. Ejecuta en PowerShell:

```powershell
py -3.12 -m venv private/luna/venv
private/luna/venv/Scripts/python -m pip install -r luna_remote/requirements.txt
private/luna/venv/Scripts/python -m luna_remote preparar
Set-Location android
.\gradlew.bat -Pluna :luna:assembleDebug
Set-Location ..
```

3. Instala en tu Android el APK local de prueba de
   `android/luna/build/outputs/apk/debug/luna-debug.apk`. Incluye únicamente
   la dirección local y el certificado **público** de Luna como ancla de confianza.
4. Si Windows bloquea el acceso desde el móvil, solo en tu red doméstica de
   confianza ejecuta **Configurar red Luna.cmd**. Si confirmas y aceptas el aviso
   de administrador, la red Pública pasa a Privada y se activan las demás reglas
   privadas de Windows.
   Crea una regla para el Python de Luna, la interfaz, el perfil actual, la IP
   local, TCP 8743 y la subred local. Para retirar solo la regla ejecuta
   `./luna_remote/red.ps1 -Retirar` como administrador. El perfil se puede
   devolver a Público desde Configuración de red de Windows.
5. Ejecuta **Iniciar Luna Remote.cmd** y deja la consola abierta. Introduce
   en el APK el código de seis dígitos una vez. Cada arranque admite una alta,
   cinco intentos y diez minutos. Para revocar todos los móviles, cierra Luna,
   retira `private/luna/devices.txt` y reinicia. La TV tiene su propio permiso
   y su token queda en `private/luna/*.token`. Usa solo una LAN de confianza,
   la biblioteca Samsung acepta el certificado autofirmado de la TV sin verificar.

## Uso

En **Conexión y pruebas** pulsa **Vincular TV** y acepta el aviso del Samsung
la primera vez. En el celular dicta o escribe una consulta y pulsa Buscar en TV
si escribiste. El dictado usa el reconocedor de Android en es-CL. Este servicio
puede requerir Internet. También puedes dictar con el teclado del teléfono.

El botón opcional para mejorar el texto aparece únicamente si el proceso
recibe `VIDEO_OPENAI_API_KEY` y `VIDEO_OPENAI_MODEL` como variables de entorno.
Envía la consulta a OpenAI solo al pulsarlo y permite revisarla antes de buscar.
No requiere claves para el modo literal. No se leen secretos de la instalación activa.

## Diagnóstico

```powershell
private/luna/venv/Scripts/python -m luna_remote estado --tv Sala
private/luna/venv/Scripts/python -m luna_remote vincular --tv Sala
private/luna/venv/Scripts/python -m luna_remote abrir --tv Sala
private/luna/venv/Scripts/python -m luna_remote buscar queen --tv Sala
private/luna/venv/Scripts/python -m pip install pytest
private/luna/venv/Scripts/python -m pytest tests/test_luna_remote.py tests/test_luna_keyboard.py -q
node tests/luna-dictado.js
```

En el APK se elige la pantalla de partida. **Inicio** presupone la página
Principal con el perfil ya seleccionado. **Primera sugerencia** presupone la
primera fila del historial seleccionada y el campo vacío. **Resultados de Luna**
se activa tras enviar una consulta y presupone un resultado con el primer video
en foco. Si no hay videos o alguien mueve el mando, corrige la posición desde
**Conexión y pruebas** antes de repetir. **Detener envío** interrumpe la secuencia
sin deshacer lo que ya se escribió.

El perfil admite letras españolas, espacios y guion. Las tildes se simplifican
y se conserva la ñ. Los números y otros símbolos requieren otro teclado y se
rechazan antes del envío. Para dictar usa solo las palabras que quieres buscar.

El perfil `keyboard: true` usa las flechas con el teclado latinoamericano
observado en el MU6100. `interval` es el tiempo entre teclas y `delay` la espera
tras abrir YouTube. `steps` permite adaptar la ruta al buscador desde Principal.
Sin este perfil se prueba la entrada directa de Samsung. El enlace experimental
abrió un error de video en el MU6100. No uses el mando mientras Luna escribe.
Una actualización del teclado, un anuncio, un perfil pendiente o un cambio de
foco pueden desviar las pulsaciones. Si aparece publicidad pulsa **Detener
envío**, espera a que termine y comprueba la pantalla de partida. Luna no puede
distinguir un anuncio dentro de YouTube. No repite el envío por su cuenta.
