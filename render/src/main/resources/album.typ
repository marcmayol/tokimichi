// Plantilla del álbum de Tokimichi. Los datos llegan en album.json, al lado de este fichero.
#let data = json("album.json")
#let pal = data.palette
#let bg = rgb(pal.at(0))
#let ink = rgb(pal.at(1))
#let accent = rgb(pal.at(2))

#set document(title: data.title)
#set page(width: 21cm, height: 21cm, margin: 1.4cm, fill: bg)
#set text(font: data.font, fill: ink, size: 10.5pt, lang: data.lang)

#page(margin: 0pt)[
  #if data.cover != none {
    place(image(data.cover, width: 100%, height: 100%, fit: "cover"))
  }
  #place(bottom + left, dx: 1.4cm, dy: -1.4cm, block(fill: bg.transparentize(12%), inset: 16pt, radius: 12pt, width: 18.2cm)[
    #text(size: 28pt, weight: "bold", data.title)
    #v(-4pt)
    #text(size: 13pt, fill: accent, data.subtitle)
  ])
]

#for pg in data.pages {
  page[
    #if pg.heading != none [
      #text(size: 18pt, weight: "bold", fill: accent, pg.heading)
      #v(4pt)
    ]
    #let n = pg.photos.len()
    #let cols = if n == 1 { 1 } else { 2 }
    #let room = if pg.heading != none { 15.4cm } else { 16.6cm }
    #let h = if n == 1 { room - 1.2cm } else if n == 2 { room - 2cm } else { room / 2 - 1.3cm }
    #grid(
      columns: (1fr,) * cols,
      gutter: 10pt,
      ..pg.photos.enumerate().map(((i, p)) => {
        // Con 3 fotos, la primera ocupa todo el ancho.
        let span = if n == 3 and i == 0 { 2 } else { 1 }
        grid.cell(colspan: span)[
          #box(radius: 8pt, clip: true, image(p.file, width: 100%, height: h, fit: "cover"))
          #if p.caption != none { text(size: 9.5pt, p.caption) }
        ]
      })
    )
  ]
}
