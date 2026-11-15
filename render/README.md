# tokimichi-render

El fabricante de la película y el álbum. Lee una copia de Tokimichi (el zip de «Guardar una copia»
o la carpeta «Tokimichi» de Drive) y deja `pelicula.mp4` (vertical 1080×1920), `album.pdf`,
`guion.json` e `informe.json` (tiempos, intentos de la IA, recibo).

```
gradlew :render:installDist
render/build/install/tokimichi-render/bin/tokimichi-render --copia copia.zip
render/build/install/tokimichi-render/bin/tokimichi-render --copia copia.zip --experiencia Japón --estilo rock
```

Necesita FFmpeg (usa NVENC si hay tarjeta NVIDIA) y Typst. Claves opcionales:
`ANTHROPIC_API_KEY` (guion con IA; sin ella, montaje de reserva) y `ELEVENLABS_API_KEY` (música).
`TOKIMICHI_MUSICA` usa un audio local como música, para pruebas.

El cobro está desactivado mientras estamos en pruebas (`Billing.ENABLED` en `:montaje`).
