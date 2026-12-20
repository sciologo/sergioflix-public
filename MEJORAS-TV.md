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
