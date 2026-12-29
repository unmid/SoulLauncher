import { useEffect, useRef, useState } from 'react'
import { api, avatarUrl } from './api.js'

/** A plain figure for people who aren't signed in. */
export function plainSkin() {
  const c = document.createElement('canvas')
  c.width = c.height = 64
  const x = c.getContext('2d')
  const box = (color, u, v, w, h) => { x.fillStyle = color; x.fillRect(u, v, w, h) }
  const [skin, hair, shirt, sleeve, trousers, shoes] = ['#d9a47c', '#4a3324', '#5b7f8f', '#4f7180', '#3c4350', '#24272e']
  // head: hair all around, face in front
  box(hair, 0, 0, 32, 16)
  box(skin, 16, 0, 8, 8)
  box(skin, 1, 12, 6, 4)
  box(skin, 17, 12, 6, 4)
  box(skin, 8, 10, 8, 6)
  box(hair, 8, 10, 1, 1)
  box(hair, 15, 10, 1, 1)
  for (const u of [9, 13]) {
    box('#ffffff', u, 12, 2, 1)
    box('#35506b', u === 9 ? 10 : 13, 12, 1, 1)
  }
  box('#b98260', 11, 13, 2, 1)
  box('#9c5f4a', 10, 14, 4, 1)
  // body, arms, legs
  box(shirt, 16, 16, 24, 16)
  box('#e8e6e0', 23, 20, 2, 2)
  for (const [u, v] of [[40, 16], [32, 48]]) {
    box(sleeve, u, v, 16, 10)
    box(skin, u, v + 10, 16, 6)
    box(skin, u + 8, v, 4, 4)
  }
  for (const [u, v] of [[0, 16], [16, 48]]) {
    box(trousers, u, v, 16, 13)
    box(shoes, u, v + 13, 16, 3)
    box(shoes, u + 8, v, 4, 4)
  }
  return c
}

/** Parts of a skin seen from the front: from (x, y), size, to (x, y). */
const FRONT = [
  [8, 8, 8, 8, 4, 0], [20, 20, 8, 12, 4, 8], [4, 20, 4, 12, 4, 20], [20, 52, 4, 12, 8, 20], [44, 20, 0, 12, 0, 8], [36, 52, 0, 12, 12, 8],
  [40, 8, 8, 8, 4, 0], [20, 36, 8, 12, 4, 8], [4, 36, 4, 12, 4, 20], [4, 52, 4, 12, 8, 20], [44, 36, 0, 12, 0, 8], [52, 52, 0, 12, 12, 8],
]

function load(src) {
  return new Promise((yes, no) => {
    const img = new Image()
    img.onload = () => yes(img)
    img.onerror = no
    img.src = src
  })
}

/** A skin as a small flat figure. */
export function SkinFigure({ data, slim }) {
  const ref = useRef(null)
  useEffect(() => {
    let live = true
    load(data).then((img) => {
      const g = live && ref.current?.getContext('2d')
      if (!g) return
      g.clearRect(0, 0, 16, 32)
      const old = img.naturalHeight === 32
      const arm = slim ? 3 : 4
      FRONT.forEach(([x, y, w, h, tx, ty], i) => {
        const width = w || arm
        if (!w && tx === 0) tx = 4 - arm
        if (old && y >= 32) {
          // Skins from before 2014 have one arm and one leg, and only a hat on top.
          if (i > 5) return
          ;[x, y] = w ? [4, 20] : [44, 20]
        }
        g.drawImage(img, x, y, width, h, tx, ty, width, h)
      })
    }).catch(() => {})
    return () => { live = false }
  }, [data, slim])
  return <canvas ref={ref} className="skin-figure" width={16} height={32} />
}

/** Face of a player. Without internet it comes from the skin saved on this PC. */
export function Face({ name, uuid, size = 56, className }) {
  const [src, setSrc] = useState(avatarUrl(name, size))
  useEffect(() => { setSrc(avatarUrl(name, size)) }, [name, size])
  const fallback = async () => {
    if (src.startsWith('data:')) return
    let skin = plainSkin()
    try { skin = (uuid && (await api.playerSkin(uuid))?.[0]) || skin } catch { /* the plain one */ }
    try {
      const img = typeof skin === 'string' ? await load(skin) : skin
      const c = document.createElement('canvas')
      c.width = c.height = 64
      const g = c.getContext('2d')
      g.imageSmoothingEnabled = false
      g.drawImage(img, 8, 8, 8, 8, 0, 0, 64, 64)
      g.drawImage(img, 40, 8, 8, 8, 0, 0, 64, 64)
      setSrc(c.toDataURL())
    } catch { /* stays empty */ }
  }
  return <img className={className} src={src} onError={fallback} alt="" draggable={false} />
}
