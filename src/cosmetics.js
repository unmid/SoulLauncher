// Cosmetics in 3D: the same models, motion and numbers as Wear.java in Soul Client.
import {
  AmbientLight, BoxGeometry, Box3, DirectionalLight, Group, Mesh, MeshBasicMaterial, MeshStandardMaterial,
  LinearSRGBColorSpace, NearestFilter, OrthographicCamera, Scene, Sprite, SpriteMaterial, TextureLoader, Vector3, WebGLRenderer,
} from 'three'

export const SLOTS = [
  { id: 'cape', label: 'Capes' }, { id: 'hat', label: 'Hats' }, { id: 'face', label: 'Faces' },
  { id: 'back', label: 'Backs' }, { id: 'aura', label: 'Auras' }, { id: 'badge', label: 'Badges' },
]
const BASE = './cosmetics/'
const RAD = Math.PI / 180
const BLOCK = 17 // skin pixels per block, for auras

let catalog = null
/** { items, byId, sprites, badges } */
export function loadCatalog() {
  catalog ??= fetch(BASE + 'catalog.json').then((r) => r.json()).then((c) => ({ ...c, byId: Object.fromEntries(c.items.map((i) => [i.id, i])) }))
    .catch((e) => { catalog = null; throw e })
  return catalog
}


const at = (base, swing, spin, axis, wave, t) => base[axis] + (swing ? swing[axis] * wave : 0) + (spin ? spin[axis] * t : 0)

/** A hat, mask or back item. Call userData.update(seconds) every frame. */
export function buildModel(model) {
  const root = new Group()
  const moving = []
  const add = (p, parent) => {
    const g = new Group()
    const alpha = p.alpha ?? 1
    const materials = {}
    for (const [x, y, z, w, h, d, c] of p.boxes) {
      const Material = p.glow ? MeshBasicMaterial : MeshStandardMaterial
      materials[c] ??= new Material({ color: model.colors[c], transparent: alpha < 1, opacity: alpha })
      const mesh = new Mesh(new BoxGeometry(w, h, d), materials[c])
      mesh.position.set(x + w / 2, y + h / 2, z + d / 2)
      g.add(mesh)
    }
    const place = (t) => {
      const wave = p.period ? Math.sin(2 * Math.PI * (t / p.period + (p.phase || 0))) : 0
      g.position.set(...[0, 1, 2].map((a) => at(p.pivot, p.move, null, a, wave, t)))
      g.rotation.set(...[0, 1, 2].map((a) => at(p.rot, p.swing, p.spin, a, wave, t) * RAD))
    }
    place(0)
    if (p.swing || p.spin || p.move) moving.push(place)
    parent.add(g)
    p.parts?.forEach((child) => add(child, g)) // the tip of a wing hangs on its inner half
  }
  model.parts.forEach((p) => add(p, root))
  root.userData.update = (t) => moving.forEach((f) => f(t))
  return root
}

const frac = (v) => v - Math.floor(v)

/** Where particle i is at time t: [x, y, z, visibility], in blocks from the feet. */
function particle(a, i, t) {
  let u = frac(t * a.speed + i * 0.618034)
  let ang = i * 2.399963 + a.turn * RAD * t
  let r = a.r * (1 - 0.35 * u)
  let y = u * a.h
  let show = Math.min(1, 4 * Math.min(u, 1 - u))
  const round = Math.floor(t * a.speed + i * 0.618034)
  switch (a.move) {
    case 'fall':
      r = a.r * Math.sqrt(frac(i * 0.7548777))
      y = a.h * (1 - u)
      break
    case 'drift':
      u = t * a.speed
      r = a.r * (0.65 + 0.35 * Math.sin(u * 5 + i * 1.7))
      ang += Math.sin(u * 3 + i) * 1.2
      y = a.h * (0.5 + 0.45 * Math.sin(u * 4 + i * 2.1))
      show = 0.5 + 0.5 * Math.sin(u * 14 + i * 3.3)
      break
    case 'helix':
      ang = u * 4 * Math.PI + (i & 1) * Math.PI + a.turn * RAD * t
      r = a.r * (1 - 0.45 * u)
      break
    case 'orbit':
      ang = 2 * Math.PI * (i / a.n + t * a.speed * (i & 1 ? -1 : 1))
      r = a.r
      y = a.h + (i & 1 ? -0.35 : 0.35) * Math.sin(ang)
      show = 1
      break
    case 'burst':
      ang = round * 2.1 + i * 2.399963
      r = a.r * (0.4 + 0.6 * u)
      y = a.h * frac(i * 0.7548777 + round * 0.37)
      show = u < 0.35 ? 1 : 0
      break
    default:
  }
  return [Math.cos(ang) * r, y, Math.sin(ang) * r, show]
}

export function buildAura(a, sprites) {
  const root = new Group()
  const map = new TextureLoader().load(BASE + 'sprites.png')
  map.magFilter = map.minFilter = NearestFilter
  map.generateMipmaps = false
  map.repeat.set(1 / sprites, 1)
  map.offset.set(a.sprite / sprites, 0)
  for (let i = 0; i < a.n; i++) {
    const s = new Sprite(new SpriteMaterial({ map, color: a.colors[i % a.colors.length], transparent: true, depthWrite: false }))
    s.scale.setScalar(a.size * 2 * BLOCK)
    root.add(s)
  }
  root.userData.update = (t) => root.children.forEach((s, i) => {
    const [x, y, z, show] = particle(a, i, t)
    s.position.set(x * BLOCK, y * BLOCK, z * BLOCK)
    s.material.opacity = show
    s.visible = show > 0.03
  })
  root.userData.update(0)
  return root
}

export function dispose(object) {
  object.removeFromParent()
  object.traverse((o) => {
    if (o.isMesh) o.geometry.dispose()
    o.material?.map?.dispose()
    o.material?.dispose()
  })
}

/** Puts a look on a skinview3d player and keeps it moving. */
export class Dresser {
  constructor(viewer, sprites) {
    this.viewer = viewer
    this.sprites = sprites
    this.worn = {}
    this.cape = null
  }

  wear(slot, item) {
    const old = this.worn[slot]
    if (old?.item === item) return
    if (old) dispose(old.object)
    delete this.worn[slot]
    if (!item) return
    const object = item.model ? buildModel(item.model) : buildAura(item.aura, this.sprites)
    const { skin } = this.viewer.playerObject
    if (item.aura) {
      object.position.y = -16
      this.viewer.playerObject.add(object)
    } else if (item.model.at === 'head') {
      skin.head.add(object)
    } else {
      object.position.y = 6
      skin.body.add(object)
    }
    this.worn[slot] = { item, object }
  }

  setCape(item) {
    if (this.cape?.item?.tex === item?.tex) return
    const cape = { item, img: new Image(), frame: -1 }
    this.cape = cape
    if (!item) {
      this.viewer.loadCape(null)
      return
    }
    cape.img.src = item.tex.startsWith('data:') ? item.tex : BASE + item.tex
  }

  /** `official`: picture of the cape from Minecraft, seen when no Soul cape is on. */
  dress(look, byId, official) {
    for (const slot of ['hat', 'face', 'back', 'aura']) this.wear(slot, byId[look[slot]])
    this.setCape(byId[look.back]?.wings ? null : byId[look.cape] || (official && { tex: official, frames: 1, ms: 1 }))
  }

  update(t) {
    for (const { object } of Object.values(this.worn)) object.userData.update(t)
    const c = this.cape
    if (!c?.item || !c.img.complete || !c.img.naturalWidth) return
    const frame = Math.floor((t * 1000) / Math.max(1, c.item.ms)) % c.item.frames
    if (frame === c.frame) return
    c.frame = frame
    const h = c.img.naturalHeight / c.item.frames
    const canvas = document.createElement('canvas')
    canvas.width = c.img.naturalWidth
    canvas.height = h
    canvas.getContext('2d').drawImage(c.img, 0, -frame * h)
    this.viewer.loadCape(canvas)
  }
}

/** Pictures of all hats, masks and back items: { id: dataUrl }. Drawn once with one shared canvas. */
let pictures = null
export function modelPictures(items) {
  if (pictures) return pictures
  const out = {}
  let renderer
  try {
    renderer = new WebGLRenderer({ antialias: true, alpha: true, preserveDrawingBuffer: true })
  } catch {
    return out // no 3D on this PC: cards show the name only
  }
  renderer.setSize(256, 256, false)
  renderer.outputColorSpace = LinearSRGBColorSpace // like the preview
  const scene = new Scene()
  scene.add(new AmbientLight(0xffffff, 3.4))
  const sun = new DirectionalLight(0xffffff, 3)
  sun.position.set(-2, 4, 5)
  scene.add(sun)
  const camera = new OrthographicCamera(-1, 1, 1, -1, 0.1, 400)
  for (const item of items) {
    if (!item.model) continue
    const turned = new Group()
    turned.add(buildModel(item.model))
    turned.rotation.set(0.28, item.slot === 'back' ? Math.PI - 0.45 : -0.5, 0)
    scene.add(turned)
    const box = new Box3().setFromObject(turned)
    const mid = box.getCenter(new Vector3())
    const size = box.getSize(new Vector3())
    const half = Math.max(size.x, size.y) * 0.56
    Object.assign(camera, { left: -half, right: half, top: half, bottom: -half })
    camera.position.set(mid.x, mid.y, mid.z + 150)
    camera.updateProjectionMatrix()
    renderer.render(scene, camera)
    out[item.id] = renderer.domElement.toDataURL()
    dispose(turned)
  }
  renderer.dispose()
  renderer.forceContextLoss()
  pictures = out
  return out
}
