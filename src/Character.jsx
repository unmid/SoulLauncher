import { useCallback, useEffect, useRef, useState } from 'react'
import * as skinview3d from 'skinview3d'
import { LinearSRGBColorSpace } from 'three'
import { api } from './api.js'
import { Dresser, loadCatalog } from './cosmetics.js'
import { plainSkin } from './Face.jsx'

const FROM_BEHIND = new Set(['cape', 'back'])

/** The cosmetics catalog, null until it is read. */
export function useCatalog() {
  const [catalog, setCatalog] = useState(null)
  useEffect(() => {
    let live = true
    loadCatalog().then((c) => live && setCatalog(c)).catch(() => {})
    return () => { live = false }
  }, [])
  return catalog
}

/** Skin and official capes of the account in use, also without internet. Null for offline accounts. */
export function useProfile(account) {
  const id = account?.kind === 'microsoft' ? account.id : null
  const [profile, setProfile] = useState(null)
  const [turn, setTurn] = useState(0)
  useEffect(() => { setProfile(null) }, [id])
  useEffect(() => {
    if (!id) return undefined
    let live = true
    const show = (p) => { if (live && p) setProfile(p) }
    // The one saved on this PC shows at once, Mojang's answer replaces it.
    api.savedProfile(id).then(show).catch(() => {}).then(() => api.getAccountProfile(id)).then(show).catch(() => {})
    return () => { live = false }
  }, [id, turn])
  const reload = useCallback(() => setTurn((n) => n + 1), [])
  return [profile, reload]
}

/** Picture of the official cape an account wears, or nothing. */
export const officialCape = (profile) => profile?.capes?.find((c) => c.active)?.url

/** A player wearing a look, over their official cape. Turns to the side that shows the slot; `sway` looks left and right. */
export function Character({ look, official, catalog, skin, slot, sway = false, className = 'locker-canvas' }) {
  const wrapRef = useRef(null)
  const canvasRef = useRef(null)
  const ref = useRef(null)

  useEffect(() => {
    const wrap = wrapRef.current
    const viewer = new skinview3d.SkinViewer({ canvas: canvasRef.current, width: wrap.clientWidth, height: wrap.clientHeight })
    if (viewer.fxaaPass) viewer.fxaaPass.enabled = false
    viewer.renderer.outputColorSpace = LinearSRGBColorSpace // without that pass colors would be brightened twice
    viewer.renderer.setClearColor(0x000000, 0)
    viewer.renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2))
    viewer.fov = 34
    viewer.zoom = 0.8
    viewer.controls.enableZoom = false
    viewer.controls.enablePan = false
    const dresser = new Dresser(viewer, catalog.sprites)
    const walk = new skinview3d.WalkingAnimation()
    walk.speed = 0.4
    const step = walk.animate.bind(walk)
    const state = { viewer, dresser, turn: 0, zoom: 0.8 }
    walk.animate = (player, dt) => {
      step(player, dt)
      const now = performance.now() / 1000
      dresser.update(now)
      const w = viewer.playerWrapper.rotation
      w.y += (state.turn + (sway ? Math.sin(now / 1.8) * 0.45 : 0) - w.y) * 0.08
      const z = state.zoom - viewer.zoom
      if (Math.abs(z) > 0.002) viewer.zoom += z * 0.1
    }
    viewer.animation = walk
    ref.current = state
    const ro = new ResizeObserver(() => viewer.setSize(wrap.clientWidth, wrap.clientHeight))
    ro.observe(wrap)
    return () => { ro.disconnect(); ref.current = null; viewer.dispose() }
  }, [catalog, sway])

  useEffect(() => { ref.current.viewer.loadSkin(skin || plainSkin(), { model: skin ? 'auto-detect' : 'default' }) }, [skin, catalog, sway])
  useEffect(() => {
    ref.current.dresser.dress(look, catalog.byId, official)
    ref.current.zoom = catalog.byId[look.back]?.model.flap ? 0.56 : 0.8 // room for wings
  }, [look, official, catalog, sway])
  useEffect(() => { ref.current.turn = FROM_BEHIND.has(slot) ? Math.PI - 0.45 : slot ? -0.4 : 0 }, [slot, catalog, sway])

  return <div className={className} ref={wrapRef}><canvas ref={canvasRef} /></div>
}

export function Badge({ item, catalog, size }) {
  return (
    <span
      className="badge-pic"
      style={{ width: size, height: size, backgroundSize: `${catalog.badges * 100}% 100%`, backgroundPosition: `${(item.badge / (catalog.badges - 1)) * 100}% 0` }}
    />
  )
}

/** What an item looks like. Moving capes play. */
export function Picture({ item, catalog, pictures }) {
  if (item.slot === 'cape' && item.frames > 1) {
    return <span className="cape-film" style={{ backgroundImage: `url(./cosmetics/capes/small/${item.id.slice(5)}.jpg)`, backgroundSize: `100% ${item.frames * 100}%`, animationDuration: `${item.frames * item.ms}ms`, animationTimingFunction: `steps(${item.frames}, jump-none)` }} />
  }
  if (item.official) return <span className="cape-pic official" style={{ backgroundImage: `url(${item.url})` }} />
  if (item.slot === 'cape') return <span className="cape-pic" style={{ backgroundImage: `url(./cosmetics/${item.tex})` }} />
  if (item.slot === 'badge') return <Badge item={item} catalog={catalog} size={48} />
  if (item.slot === 'aura') {
    const { sprite, colors } = item.aura
    return (
      <span className="aura-pic">
        {[0, 1, 2].map((i) => (
          <span key={i} style={{ background: colors[i % colors.length], maskSize: `${catalog.sprites * 100}% 100%`, maskPosition: `${(sprite / (catalog.sprites - 1)) * 100}% 0` }} />
        ))}
      </span>
    )
  }
  return pictures[item.id] ? <img src={pictures[item.id]} alt="" draggable={false} /> : null
}

export function Coins({ n }) {
  return <span className="coins"><i className="coin" />{n.toLocaleString('en')}<em>Soul Coins</em></span>
}
