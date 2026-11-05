# Tokimichi, investigación de diseño

> Desde el 2-nov-2026 Tokimichi es una app de experiencias vividas, no de viajes. La investigación de abajo se hizo cuando era de viajes, y la mascota que menciona se sustituyó por el logo de la grulla.

Lienzo con las pantallas: https://claude.ai/artifact/2oiZ76gHKbmdUFAy4jJiBs

Pendiente: que Marc elija dirección. Hasta entonces, nada de esto es definitivo.

## El encargo

Muy minimalista, de estilo japonés sin ser invasivo, tierna y preciosa.

## Qué se ha aprendido

- **Ma (間):** el espacio vacío forma parte de la estructura, no es lo que sobra. En la práctica, una escala de espaciado corta y sin valores sueltos.
- **Kanso:** quitar lo innecesario. Una acción principal por pantalla.
- **Shibui:** elegancia discreta, con la función por delante del adorno.
- **Wabi-sabi:** asimetría y textura humana, paleta contenida, sombras casi inexistentes.
- **Movimiento:** opacidad y desplazamientos leves, unos 400 ms, y casi nada al cargar.
- **Trampa:** «japonés minimalista» es una etiqueta de fuera. El diseño japonés real también es denso, así que no hay que reducirlo a un tópico zen.

Ninguna fuente trataba cómo llevar lo tierno a una interfaz minimalista ni diarios de viaje en concreto. Esa parte es criterio propio, y hay que validarla en el móvil.

## Reglas para no caer en el cliché

- La interfaz no lleva toriis, sakuras, olas ni kanji de adorno: lo japonés está en el ritmo, los colores y los materiales.
- **Decisión de Marc:** dentro de cada viaje hay una fotografía real, buena y reconocible de su destino. Iconos y siluetas descartados. `Paisajes.dc.html` solo sirvió para probar la idea con siluetas y no es la dirección final.
- Lo tierno sale poco: aparece en un detalle de cada pantalla, como máximo.
- Letra grande. Pensada para leer con el móvil en la mano y en plena calle.

## Las tres direcciones

| | A · Tsukishiro (月白) | B · Goshuin (御朱印) | C · Yoru (夜) |
|---|---|---|---|
| Idea | Luz de luna y un camino punteado | La libreta de sellos de los templos: cada día, un sello | Un diario que se escribe de noche; cada día, una luna |
| Fondo | Blanco luna frío `#F4F6F5` | Rosa grisáceo `#F7F1EF` | Añil `#1C2433` |
| Tinta | `#2E3A45` | `#3A2F2E` | `#EEF0F2` |
| Acento | Sakura `#D9808C` | Bermellón `#C8452D` | Amarillo luna `#E6B85C` |
| Letra | Zen Maru Gothic | Klee One, como a lápiz | M PLUS Rounded 1c |
| Lo tierno | Mochi, un personaje mínimo | Sellos algo torcidos, como a mano | Las fases de la luna |

Los hexadecimales son propios, inspirados en la paleta tradicional. Las fuentes consultadas no coinciden en el valor exacto de cada color.

## Las 3 propuestas finales (2-nov-2026)

Criterio de Marc: kawaii, minimalista y claro, sin espantar a nadie que no sepa nada de Japón. Sin kanji en la interfaz y con palabras directas. Dentro de cada viaje, una foto real y reconocible del destino.

- **A · Mochi:** pastel, formas de almohada y mascota redonda. La recomendada.
- **B · Postales:** cada viaje es una postal con su sello.
- **C · Luna:** modo noche con la foto a todo lo ancho.

Vista rápida: `propuestas.webp`. Fotos y créditos: `fotos/CREDITOS.md`. Reglas de lo kawaii: pastel armónico, formas de almohada, jerarquía clara, poca decoración. No se ha instalado la skill de Skills UI: el artículo bastaba y su página no aclara si es de pago.

## Segunda ronda, en el proyecto de Claude Design

Proyecto: https://claude.ai/design/p/f76a7e43-6f5c-415e-8596-299f289f343e?file=Tokimichi.dc.html

- **Sin presión:** Tabikaeru encanta porque no exige nada. Tokimichi no tendrá rachas ni reproches, y «Hoy no» no deja rastro.
- **Lo tierno se dosifica:** una mascota y pocos toques encantan; recargarlo lo vuelve infantil. Mochi solo sale en los avisos.
- **La base manda:** con espaciado y jerarquía flojos, lo tierno parece sin acabar.
- **Palabras antes que iconos:** los botones llevan texto.
- **Hueco:** los diarios japoneses se reparten entre sobrios (PenCake, Zebra) y decorados (MOODA).
- **Propuesta:** dirección A, con el sello de la B al cerrar cada día y C como modo oscuro. Pendiente de que Marc decida.

Son sobre todo blogs de profesionales, no estudios.

Más fuentes:
- https://www.skillsui.app/blog/kawaii-ui-design
- https://medium.com/@chow0531/travel-frog-5099b9bd0a43
- https://www.nippon.com/en/articles/-/19939
- https://m-s-y.com/app/ranking/diary/
- https://appgrowthsummit.com/the-intersection-of-culture-and-design-a-comparative-of-japanese-and-western-apps/

## Fuentes

- https://e2japan.com/design/guide
- https://www.utsubo.com/blog/japanese-web-design-style-guide
- https://trends.daisyui.com/trend/japanese-minimalism/
- https://en.wikipedia.org/wiki/Ma_(negative_space)
- https://japanesecolors.com/colors/
- https://fontsource.org/fonts/zen-maru-gothic/about
- https://soreiine.jp/magazine/technique/google-fonts-japanese/
