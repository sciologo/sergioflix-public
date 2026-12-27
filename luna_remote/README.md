# Luna Remote 0.19 | Mando WiFi y Bluetooth

El ícono S Play Esencial identifica a Luna Remote en Android y en la cabecera del mando.

## WiFi y SergioFlix IA

Toca **WiFi** en la cabecera y elige **MU6100 · 55″** o **The Frame · 43″**.
Luna comprueba la red y recupera el mando de la TV elegida. El icono verde
indica que la red y los enlaces de control están listos, el amarillo indica
conexión parcial o en curso, y el rojo indica que no hay conexión. El estado
refleja los enlaces y no confirma cada pulsación en la TV. La comprobación de
red se repite cada 15 segundos con la app en primer plano. Para reintentar,
toca **WiFi → Reconectar**. Si aparece **Abrir WiFi**, vuelve a Luna después
de elegir la red del televisor. Luna conserva tu elección incluso si apagas la TV. La actualización
mantiene el MU6100 como destino inicial cuando están configuradas ambas TV.

Las búsquedas de voz y texto, el volumen y el silencio por WiFi se dirigen a la
pantalla elegida. Cada botón del mando se ilumina brevemente al pulsarlo,
sin sonido ni vibración. La luz confirma el toque en el teléfono.

En **The Frame**, acepta **Permitir** en la TV al seleccionarla por primera vez.
Las flechas, los gestos de navegación, OK, Volver y el volumen usan el mando
Samsung por WiFi. El permiso se guarda en el teléfono. Si lo rechazas, revisa
los permisos de Luna Remote en la TV y vuelve a tocar una flecha.

En **MU6100**, Luna intenta conectar Bluetooth al elegir la TV. Autoriza
**Dispositivos cercanos** y la activación de Bluetooth si Android lo pide.
Solo hay que elegir el equipo si no hay un vínculo válido guardado. Si todavía
no está vinculado, selecciona **Vincular desde la TV** y añade el teléfono como
teclado. Si cancelas, las búsquedas WiFi siguen disponibles. En The Frame,
tocar el mouse solicita Bluetooth cuando hace falta.
Al cambiar de pantalla, Luna suelta el enlace anterior y recupera el de la nueva
TV si ya lo conoce. Los vínculos se guardan por separado.

En la barra superior, toca el ícono de **YouTube** o la **S de SergioFlix IA**
para dirigir la lupa y el dictado. El fondo resalta el destino activo. Luna recuerda
la elección al cerrarse. Cambiar el destino conserva el borrador. Solo al buscar
se abre la aplicación seleccionada en esa TV. Cambiar a mouse conserva el
destino. Si prefieres escribir en el navegador por Bluetooth usa **⋯ → Escritura**.

Para usar SergioFlix por primera vez genera
un código de ocho dígitos en el panel de administración del PC con **Generar
código para el televisor** y escríbelo en Luna. Es de un solo uso y dura cinco
minutos. Si vuelves a abrir el diálogo necesitarás un código vigente.

La TV debe estar encendida, con SergioFlix instalado y vinculado, y el servidor
del PC debe tener su asistente configurado. Luna abre SergioFlix en la TV elegida
al enviar. El mensaje de recepción confirma que la TV inició la consulta.
El resultado de la IA aparece en la TV. Una película en curso puede pausarse.

### Activar la integración en una instalación doméstica

1. En el servidor, guarda las IPv4 locales en `private/luna-tv.ip`, una por línea,
   y reinicia el servicio. Actualiza también la carpeta `tv/` y vuelve a abrir
   SergioFlix en Tizen. Sin ese archivo las rutas de Luna quedan desactivadas.
2. Antes de compilar, copia solo el certificado público `private/server.crt` a
   `private/luna/android-res/raw/sergio_server.crt`. El host de Luna debe ser
   el del servidor HTTPS de SergioFlix en el puerto 8443. Sin ese certificado
   se oculta la S. El APK personal y las direcciones locales quedan fuera de Git.
3. El servidor usa un único proceso para HTTPS y HTTP local. Solo la TV de destino
   y autenticada puede recoger la consulta. Se mantiene en memoria hasta recibir
   confirmación o durante 20 segundos. Una espera anterior de la TV se invalida
   al volver del segundo plano. El teléfono conserva su clave en datos privados.

## Buscar directamente en YouTube

Con el celular y la TV en la misma red doméstica, selecciona **YouTube**.
En una instalación sin selector, elige **⋯ → Escritura → YouTube** y activa
la búsqueda por WiFi. El mensaje debe indicar el nombre de la TV y **por WiFi**.
Escribe o dicta, toca la lupa y revisa los resultados. Edita la frase en el celular
y vuelve a tocar la lupa para sustituir la consulta completa. No hace falta
vaciar el campo de la TV, mover la selección, usar Bluetooth ni encender el PC.
Para dictar, toca una vez el botón rojo, espera la ventana de voz de Android
y di la consulta. Desde 0.9 la búsqueda por voz mediante WiFi se
confirma automáticamente al recibir la frase final. Para revisarla primero,
desactiva **⋯ → Buscar al dictar**. La preferencia de WiFi es independiente
de Enter por Bluetooth. La ventana del sistema puede pausar temporalmente
el mando Bluetooth mientras Android reconoce la voz.

Si no se abre el dictado del sistema, mantén pulsado el micrófono de Luna.
El dictado integrado solicita el permiso de audio del teléfono y muestra
«Habla ahora» cuando el servicio está preparado. Android debe disponer de un
servicio de reconocimiento de voz compatible con español de Chile. Puede
requerir Internet. Si falta, Luna ofrece abrir el teclado del celular.
Luna no guarda el audio ni registra la transcripción. Cancelar no inicia
una búsqueda y los resultados parciales nunca se envían al televisor.

La búsqueda usa DIAL directamente desde Android. Solo se habilita al compilar con
una entrada por modelo compatible en `private/luna/config.json` (UN55MU6100 o
QN43LS03AAGXZS). Asigna a cada uno una IPv4 local distinta y resérvala en el
router. Las direcciones están en el APK. DIAL usa HTTP local sin cifrado
en esas direcciones, por lo que solo debe usarse en la red doméstica de confianza.
Antes del envío, Luna comprueba el modelo y que YouTube esté visible.
Para The Frame usa texto plano e identifica el paquete de Luna en la cabecera
`Origin`. El MU6100 conserva su formato anterior. Una respuesta
positiva indica que el receptor aceptó el pedido. El mando no puede leer la pantalla.
No hay reenvío por teclado si falla la red. La selección de pantalla es independiente
del selector de aplicaciones. En **⋯ → Búsqueda** puedes volver al
teclado Bluetooth. El modo **Mando WiFi** con servidor del PC es independiente.

Si The Frame abre YouTube en pantalla dividida, revisa **Configuración → General
→ Funciones inteligentes → Inicio automático de Multi View**. En los modelos
de 2021, [Samsung explica cómo desactivar esa opción](https://www.samsung.com/us/support/answer/ANS10002008/).
El cambio se aplica también a otras transmisiones.

## Volumen de la TV seleccionada

Los botones −, altavoz y + ajustan volumen y silencio directamente por WiFi
en la TV elegida, aunque no haya Bluetooth ni esté abierto YouTube.
El PC puede estar apagado. Este ajuste es independiente de la búsqueda y del
modo de puntero. Si vas a controlar otro equipo, selecciona **⋯ → Volumen →
TV conectada por Bluetooth**. Con esa opción se usa HID Consumer Control
y su efecto depende del receptor.

En **The Frame** Luna envía las teclas de volumen y silencio por el canal
de mando Samsung. Comprueba el indicador de la barra externa, ya que la
lectura interna de la TV puede quedarse fija.

En **MU6100** Luna comprueba el modelo y usa el servicio UPnP RenderingControl de la TV
por HTTP local en el puerto 9197. Lee el nivel antes de ajustarlo y después
del cambio. Los toques rápidos en la misma dirección se agrupan y el nivel
se limita al intervalo 0 a 100. Si falla la conexión, se cancelan los toques
pendientes para evitar cambios tardíos.

### Compilación local para The Frame

Guarda el certificado público de la TV verificada (puerto 8002, PEM) en
`private/luna/android-res/raw/frame_server.crt` antes de compilar. Luna verifica
el modelo, la dirección configurada y la huella del certificado al abrir el
canal seguro. Si falta el certificado al compilar, se conservan Bluetooth y
el ajuste UPnP anteriores. No publiques los archivos privados ni el APK doméstico.

## Mando y teclado Bluetooth

Instala el APK sobre la versión anterior. Conserva los datos del modo WiFi si ambos
paquetes usan la misma firma. Bluetooth funciona directamente desde Android 9
en teléfonos con perfil HID Device y receptores que admitan teclado y mouse.
El modo WiFi sigue disponible en Android 8. La pantalla Bluetooth funciona sin
iniciar el PC, abrir la API ni introducir el código de Luna.

1. Cierra la app de teclado anterior. Android solo admite una app HID registrada.
2. Activa Bluetooth y pulsa **Conectar Bluetooth**. Autoriza Dispositivos cercanos y elige
   la TV si ya está vinculada. Comprueba el nombre del equipo antes de enviar.
3. Para un equipo nuevo, pulsa **Vincular desde la TV** y acepta los 120 segundos
   de visibilidad. En Samsung MU de 2017 busca General → Administrador de
   dispositivos externos → Administrador de teclado → Agregar teclado Bluetooth.
   Selecciona el teléfono, confirma el enlace y vuelve a pulsar Conectar si hace falta.
4. Desliza el dedo por el centro para mover la selección o usa las flechas.
   Toca **OK** para elegir. Mantén el centro pulsado para volver o usa la flecha
   curva. En YouTube deja activo el modo de flechas si no aparece el puntero.
5. Con **YouTube** seleccionado, Luna vuelve a **OK** al abrir el mando, tocar
   el selector de YouTube, buscar por WiFi o pulsar una flecha. También puedes
   pasar de **Clic** a **OK** tocando el icono de TV a la derecha del micrófono.
   El mouse sigue disponible para el navegador. Para buscar por teclado Bluetooth,
   sigue estos pasos.
   Abre **Buscar** en la TV y espera a que el campo esté vacío y tenga el foco.
   Escribe y corrige en el celular. La lupa envía el texto y confirma con Enter.
   El MU6100 puede interpretar Backspace como Volver. Este perfil no transmite
   las correcciones ni ofrece el borrado remoto. Si ya hay texto en la TV,
   usa las flechas y **OK** sobre Borrar en el teclado de YouTube.
6. En el modo Bluetooth, **Dictar** pide permiso de micrófono. Revisa la frase y toca
   la lupa o activa **Buscar al dictar** en **⋯** para enviar y confirmar
   automáticamente. El reconocedor del sistema usa es-CL y puede requerir Internet.
   Sin conexión queda un borrador. El botón rojo permite detener el envío o dictado.
7. Para el navegador, toca el icono de mouse. Un toque hace clic, mantener
   y deslizar arrastra y dos dedos mueven la rueda. Mantener Volver en este modo
   hace clic derecho.

### Edición y recuperación

**⋯ → Escritura** permite escoger YouTube, En vivo o Por frase. Cambiar al
mouse usa En vivo por defecto. En vivo envía las ediciones mientras escribes
y admite borrado remoto. Úsalo solo donde funcione Backspace. La lupa o la
tecla de búsqueda espera a que terminen las teclas y confirma con Enter una vez.
La longitud máxima es de 200 caracteres.

El teléfono muestra lo que intentas escribir. Luna solo conoce las teclas enviadas.
Si editas en medio, borra y vuelve a escribir el final desde la primera diferencia.
Mantén el cursor de la TV al final. Navegar o hacer clic puede cambiar el foco y
cierra la edición en vivo. Si ves diferencias, detén el envío, vacía la búsqueda
en la TV y usa **⋯ → Limpiar solo el celular** antes de volver a escribir.
Una desconexión cancela las teclas pendientes y deja un borrador sin retransmitir.
Al pulsar la lupa con un borrador se envía la frase completa.

En **⋯** puedes enviar sin buscar por Bluetooth o pulsar Enter. Elige Español LATAM o Inglés US según el teclado
físico configurado en la TV. Si hay un carácter incompatible como un emoji,
corrígelo para continuar. Las letras ya enviadas pueden seguir en la pantalla.

### Si se pierden letras

Si en YouTube faltan letras incluso con Lento, selecciona **⋯ → Ritmo de escritura → YouTube**.
Este ajuste se guarda hasta que lo cambies. Separa Shift y AltGr de las letras,
espera más antes y después del espacio y desactiva Buscar al dictar al seleccionarlo.
Con el buscador vacío y listo prueba «Karaoke Pink Floyd». Revisa la frase antes
de pulsar Enter. El texto se envía tal cual, sin reintentos de caracteres perdidos.
Usa **Flechas** para navegar si la aplicación no muestra el puntero.

En el navegador puedes volver a TV (predeterminado) o Lento. Rápido conserva
la cadencia de letras de 0.2. Desactiva Enter automático para comprobar el texto
antes de enviarlo a buscar. En un campo vacío compara «queen 1985» y «pink floyd»
en el buscador de la TV y en el navegador. Si solo cambian símbolos o acentos,
revisa que el idioma del teclado físico en la TV coincida con el del mando.
El enlace Bluetooth no informa a Luna qué letras aceptó la aplicación.
No hay reintento automático que pueda duplicar el texto.

La app debe estar en primer plano. Al salir libera las teclas y el enlace.
Intenta reconectar al volver. **Desconectar** borra la preferencia de Luna,
sin eliminar el emparejamiento en Android. Solo se registra la actividad del
mando, nunca el audio o la consulta. Tras hacer clic se reserva un breve margen
para el cambio de pantalla. Si el campo tarda más en aparecer, el receptor puede
perder las primeras letras. No hay lectura de pantalla ni detección de publicidad.
La compatibilidad con cada campo y los gestos depende de la aplicación de TV. Usa **Detener** si cambia el foco. Prueba primero con texto no sensible.

## Modo WiFi anterior y compilación

La opción **⋯ → Mando WiFi** abre el control previo, que usa el servidor del PC. Para regresar
usa Atrás en Android. No instala nada en la TV ni modifica el servidor de
SergioFlix. Para este modo el PC debe seguir encendido en la misma LAN. No guarda audio ni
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
.\gradlew.bat -Pluna :luna:assembleDebug :luna:testDebugUnitTest :luna:lintDebug
Set-Location ..
```

3. Instala en tu Android el APK local de prueba de
   `android/luna/build/outputs/apk/debug/luna-debug.apk`. Incluye únicamente
   las direcciones locales y los certificados **públicos** configurados como anclas de confianza.
Los siguientes pasos solo se necesitan para el modo WiFi.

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

## Uso del modo WiFi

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
