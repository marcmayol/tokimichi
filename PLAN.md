# Tokimichi (時道), plan de la primera versión

El camino del tiempo: una app de experiencias vividas que guarda lo que sentías, en el momento en que lo sentías. Un viaje es solo una de ellas: también una excursión, un cumpleaños, una fiesta, una escapada o una quedada.

## Decisiones cerradas

| Tema | Decisión |
|---|---|
| Plataformas | KMP desde el principio. Android ahora; iOS pronto |
| Datos | Todo local y privado, sin servidor ni cuenta |
| Uso | Individual en esta versión; sirve para cualquier experiencia, no solo para viajes |
| Idioma | Español en la demo, con los textos preparados para traducir |
| Identificador | `com.marcmayol.tokimichi` |
| Dominios | `tokimichi.com` y `tokimichi.app` (los compra Marc) |
| Prueba real | Dentro de una o dos semanas; después, Japón |

## Qué entra

1. **Experiencias:** se elige el tipo (viaje, escapada, excursión, cumpleaños, fiesta, quedada u otra cosa) y el formulario se adapta. Lo que dura un día deja de avisar pasado ese día y no tiene «Finalizar día». Internamente, `Experience` y `ExperienceKind`. La home muestra todos: primero los que están en curso, que pueden ser varios, y después los terminados. Desde un viaje en curso se añaden momentos a mano o se finaliza.
2. **Momentos:** texto, varias fotos o vídeos y notas de voz. Ninguno obligatorio por separado, pero el momento lleva al menos uno.
3. **Avisos:** de 1 a 3 al día dentro de una franja horaria. Cada aviso hace una pregunta, y esa pregunta se guarda junto a la respuesta.
4. **Hora local:** cada momento guarda su instante, su zona horaria y su desfase. Los avisos siguen la hora del país en el que estés.
5. **Exportación:** copia automática a una carpeta elegida, en un formato abierto (JSON y archivos tal cual). Al menos cada noche.
6. **Días:** cualquier viaje, en curso o terminado, se recorre por días con todo lo guardado: texto, fotos, vídeos y audios. Un viaje o una escapada van por días, que cambian a medianoche; algo guardado a las 00:30 ya es del día siguiente. Los eventos (excursión, cumpleaños, fiesta, quedada, otra cosa) son un solo bloque, dure lo que dure; al crearlos se elige «Solo hoy» (los avisos paran pasado ese día) o «Hasta que lo finalice».
7. **Recuerdos del viaje:** en cualquier momento, también con el viaje en curso, se pueden crear dos cosas. Si ya existen, se abren; si no, la app ofrece crearlas. Si hay momentos nuevos, ofrece actualizarlas.
   - **Crea tu película / Ver tu película:** el vídeo conmemorativo del viaje.
   - **Crea tu álbum / Ver tu álbum:** el álbum digital con todos los días y recuerdos.

   Lo normal es vivirlo primero y guardarlo después: cada experiencia, también terminada, tiene «Subir fotos y vídeos» y «Subir audios». Cada archivo va a su día y a su hora según su propia fecha; lo hecho con menos de 30 minutos de diferencia y en el mismo día es un solo momento; lo que no trae fecha queda en hoy y se avisa. El principio y el final de la experiencia se calculan también a partir de sus momentos, así que se puede crear cuando ya ha pasado.

8. **Portada:** en un viaje o escapada a un destino reconocido, una fotografía real y reconocible de ese destino. En lo demás, la foto del tipo (cumpleaños, fiesta, quedada, excursión, escapada) o la genérica, hasta que la primera foto propia pasa a ser la portada. Solo fotos sin copyright (CC0 o dominio público), con autor y origen anotados en `fotos/CREDITOS.md`.

## Qué queda fuera, por ahora

Mapa, GPS, estadísticas de emociones, viajes compartidos y pagos.

## Modelo de datos

- **experience:** título, tipo, origen, objetivo, inicio y su zona horaria, fin previsto, fin real, estado.
- **keepsake:** el vídeo o el álbum de un viaje, uno de cada, con su ruta y cuántos momentos incluía.
- **moment:** viaje, instante, zona horaria, desfase en minutos, texto opcional, estado de ánimo opcional, pregunta que lo provocó.
- **attachment:** momento, ruta **relativa**, tipo (`PHOTO`, `VIDEO`, `AUDIO`), mime, tamaño, duración, orden.
- **check_in:** viaje, avisos al día, franja horaria, activado.

Cuidado con lo siguiente:
- Las rutas son relativas, para que sobrevivan a una restauración en otro móvil.
- La franja horaria puede cruzar la medianoche.
- Nada de `media_operations` ni estados intermedios. Se copia a un temporal, se renombra y se inserta la fila. Para borrar, primero la fila y luego el archivo. Al arrancar, una pasada compara la carpeta con la base de datos y limpia lo que sobre.

## Arquitectura

Un solo módulo `composeApp`, con el mínimo de carpetas:

- `commonMain`: dominio, base de datos (SQLDelight), interfaz (Compose Multiplatform) y las interfaces de lo que depende de la plataforma.
- `androidMain`: archivos, avisos (WorkManager), selector de fotos, cámara, grabación de voz y exportación.
- `iosMain`: los mismos servicios para iOS, cuando se trabaje en un Mac.

La cámara, los avisos y los archivos son específicos de cada plataforma, así que irán detrás de interfaces desde el primer día. Sin Koin: las dependencias se pasan a mano mientras quepan en un archivo.

## Fases

| # | Fase | Hecho cuando |
|---|---|---|
| 0 | Esqueleto KMP | Compila en Android ✅ |
| 1 | Diseño | Tema claro A (Mochi) y tema oscuro C (Luna), elegidos por Marc ✅ |
| 2 | Datos | Esquema, repositorios, zona horaria y limpieza, con tests ✅ |
| 3 | Viajes y momentos | Alpha ✅ en emulador. Falta probar la grabación de vídeo con cámara en un móvil real: la cámara del emulador se cuelga al guardar |
| 4 | Avisos | Llegan y siguen la zona horaria ✅. Falta comprobar uno a su hora real y tras reiniciar |
| 5 | Exportación | Copia manual en zip ✅. Faltan la copia automática y la restauración |
| 6 | Días | Se relee un viaje por días, con fotos, vídeos y audios ✅ |
| 7 | Tu álbum | Se crea y se abre el álbum de un viaje, y se actualiza si hay momentos nuevos |
| 8 | Tu película | Se crea y se reproduce el vídeo en el propio móvil, sin servidor |
| 9 | Prueba real | Marc la usa en un viaje de verdad |
| 10 | iOS | Compila y funciona en un iPhone. **Necesita un Mac con Xcode** |

Si la prueba real llega antes de terminar el vídeo, se puede hacer sin él: se genera después con lo ya guardado.

Antes de dar por buena cualquier pantalla: verla en el móvil, con la letra del sistema a 1,3 y 1,5.

## Criterios de la prueba real

- ¿Sigo contestando a los avisos al tercer día, o los aparto?
- ¿Guardar un momento me saca del momento? Objetivo: menos de 20 segundos.
- ¿Al releerlo vuelvo a sentir algo?

## Pendiente de Marc

- Comprar los dominios.
- Confirmar la fecha del viaje a Japón.
- Tener un Mac para la fase de iOS.
- Preguntar a un japonés nativo cómo suena Tokimichi como marca, antes de lanzarla.
- Registrar la marca cuando la app le convenza (primero en España, con 6 meses para ampliar).
