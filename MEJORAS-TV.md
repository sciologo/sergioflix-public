# Plan de mejora de la reproducción en Samsung

## Objetivo

Al confirmar un salto, la TV debe mostrar la escena elegida con su audio y sus
subtítulos. La videoteca debe recordar el último punto confirmado, incluso tras
un corte breve de red. Se conserva la navegación con el mando.

## Orden de ejecución

1. Reproducir en el simulador la lectura repetida del reloj, la llegada en el
   límite de un fragmento HLS y el arranque lejos del destino. Distinguirlos de
   una imagen congelada, una orden ignorada y una pausa voluntaria.
2. Corregir la confirmación. Aprovechar el rango local disponible y la conversión
   reutilizable del PC. Corregir una vez un inicio desviado de la lista nueva.
   Conservar el texto descargado solo con la misma fuente y el mismo audio.
3. Guardar la posición confirmada cada cinco segundos de reproducción y en las
   transiciones. Conservar envíos pendientes, comprobar la respuesta de la API y
   respetar la sesión más reciente. Refrescar «Continuar viendo» al regresar
   al inicio y al reactivar la TV sin perder la selección.
4. Validar el mando, las respuestas tardías y los fallos de red. Desplegar solo
   el cliente de TV, comprobar el archivo servido por HTTP y respaldar el código.

## Criterios de aceptación

| Prueba | Resultado esperado |
| --- | --- |
| Salto local, fuera del rango y en pausa | Se respeta el destino y el estado de pausa. Una lectura repetida no provoca un rescate. |
| Imagen congelada, reloj lejano o respuesta retirada | El destino no sustituye al punto confirmado. Hay como máximo un rescate por operación. |
| Retroceso con subtítulo manual | Se conserva la corrección horaria y reaparece el texto de la escena. Cambiar audio obliga a revisar la pista. |
| Pérdida de red y reapertura | Se reenvía la última posición pendiente con su secuencia original. Una sesión antigua no pisa a otra. |
| Regreso al inicio | La fila se actualiza, aparece o desaparece según la biblioteca, sin sacar al usuario de otra pantalla. |

## Validación doméstica y reversión

En cada modelo, probar una película y un episodio, saltos de diez segundos y
varios minutos en ambos sentidos, pausa, cambio de audio y retorno al catálogo.
Tras más de 30 segundos de visionado, comprobar la reanudación en el segundo
televisor. Registrar la posición solicitada, la confirmada y la espera sin
incluir claves ni enlaces privados. El simulador no acredita el comportamiento
del hardware. Si hay regresiones, restaurar la versión anterior de `tv/app.js`
y volver a abrir la aplicación.

## Seguimiento

Revisar los tiempos de preparación y los errores de fragmentos por separado de
los fallos del reproductor. Evaluar una caché adicional solo si se siguen
repitiendo conversiones costosas. Medir las sesiones breves y los finales
prematuros antes de cambiar las reglas compartidas con Android (30 segundos
de visión efectiva y 92 % para dar por terminado un título).

## Selección de fuentes y recuperación

- Un sondeo con rechazo HTTP, página de error o cuerpo vacío pierde la ventaja
  de la velocidad histórica. Una medición inconclusa conserva la opción como
  respaldo. El historial de un servidor conocido solo estima el caudal.
- Tras dos fallos consecutivos del mismo proveedor se adelanta otra opción
  compatible. Se saltan las huellas ya fallidas durante la cadena automática.
  No se impone un máximo de intentos que deje fuera la única versión útil.
- Volver a una edición cerrada solicita un identificador nuevo por huella. Si
  ya no figura en el catálogo se mantiene la actual. Si falla al abrirse, la
  TV ofrece buscar otra versión y conserva el punto para el reintento.
- Los subtítulos disponen de 15 segundos en segundo plano. La segunda ronda
  reutiliza las pistas cuando se interrumpió la descarga o la sincronización.
  Se mantienen los controles de identidad, duración y ajuste de audio.
- Si falla la comunicación con el PC se espera su regreso. Una fuente retirada
  o rechazada recientemente da paso a un respaldo. El contador de rescates se
  restablece después de un minuto estable. Los eventos de inicio y resultado
  del rescate comparten un prefijo dentro del mismo intento.

## Verificación después de instalar

1. Cerrar y volver a abrir la aplicación en cada TV. Probar una película y un
   episodio, cambiar A → B → A, retroceder y adelantar con subtítulos y comprobar
   el minuto, la edición y el audio. Cerrar y revisar Continuar viendo en la otra TV.
2. En el panel del PC, actualizar Reproducción. La tabla de siete días agrupa
   por televisor y reproducción. La espera comienza en el primer intento y
   termina cuando se recibe el primer fotograma. Las demoras al enviar eventos
   pueden afectar esta medición. Los errores sin imagen excluyen cancelaciones.
3. Comparar las primeras 50 reproducciones con las 50 previas al despliegue,
   agrupando el diario por dispositivo y reproducción. Revisar por proveedor y
   tipo de contenido si cambia la mezcla. Contrastar la imagen al primer intento,
   mediana, percentil 90, fallos sin imagen, rescates, edición manual y subtítulos.
   Una ventana de siete días puede incluir sesiones de ambas versiones.
4. Para revertir, recuperar juntos los archivos de la versión previa del servidor,
   panel y TV. Reiniciar en un intervalo sin reproducciones y reabrir la app.
   Esta actualización no requiere cambios de esquema.
