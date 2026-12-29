import { useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { api } from './api.js'
import { Picture } from './Character.jsx'
import { IconX } from './icons.jsx'

const RAD = Math.PI / 180
const point = (deg, r) => `${100 + r * Math.sin(deg * RAD)} ${100 - r * Math.cos(deg * RAD)}`
const piece = (a, b, r) => `M100 100 L${point(a, r)} A${r} ${r} 0 0 1 ${point(b, r)} Z`

/** One field per prize, small next to big; the last kind is the item. */
const ORDER = [7, 0, 4, 2, 6, 1, 5, 3]
const STEP = 360 / ORDER.length
/** The more coins, the more gold. */
const color = (coins) => coins >= 100 ? '#d79a2b' : coins >= 50 ? '#a87722' : coins >= 25 ? '#74561f' : '#29282b'

export default function Wheel({ social, catalog, pictures, onClose, notify }) {
  const { wheel } = social
  const [turn, setTurn] = useState(0)
  const [phase, setPhase] = useState('idle') // idle, turning, done
  const [won, setWon] = useState(null)
  const [list, setList] = useState(false)
  const [on, setOn] = useState(0) // the item on the wheel, another one every moment
  const [saving, setSaving] = useState(false)
  const timer = useRef(0)
  useEffect(() => () => clearTimeout(timer.current), [])
  useEffect(() => {
    const key = (e) => { if (e.key === 'Escape' && phase !== 'turning') onClose() }
    window.addEventListener('keydown', key)
    return () => window.removeEventListener('keydown', key)
  }, [phase, onClose])

  const prizes = catalog.items.filter((i) => i.wheel)
  const capes = prizes.filter((i) => i.slot === 'cape')
  useEffect(() => {
    if (phase !== 'idle') return undefined
    const t = setInterval(() => setOn((n) => n + 1), 1800)
    return () => clearInterval(t)
  }, [phase])
  const spin = async () => {
    setPhase('turning')
    setWon(null)
    try {
      await api.socialAct({ do: 'spin' })
      const { last } = (await api.socialState()).wheel
      const field = ORDER.indexOf(last.place)
      const stop = -(field + 0.5) * STEP + (Math.random() - 0.5) * STEP * 0.7
      setTurn((t) => Math.ceil(t / 360) * 360 + 360 * 6 + stop)
      timer.current = setTimeout(() => {
        setPhase('done')
        setList(false)
        setWon({ coins: last.coins, item: last.item && catalog.byId[last.item] })
      }, 5200)
    } catch (e) {
      setPhase('idle')
      notify(String(e), 'error')
    }
  }
  const wear = async () => {
    setSaving(true)
    try {
      await api.socialAct({ do: 'equip', slot: won.item.slot, id: won.item.id })
      onClose()
    } catch (e) {
      notify(String(e), 'error')
      setSaving(false)
    }
  }
  const hours = Math.max(1, Math.ceil((wheel.next - Date.now()) / 3600000))
  const turning = phase === 'turning'
  const ready = wheel.ready && !turning

  const prize = capes[on % capes.length]
  const picture = (i) => <Picture item={i} catalog={catalog} pictures={pictures} />

  const board = (
    <>
      <div className={`wheel ${turning ? 'turning' : ''}`}>
        <div className="wheel-disc" style={{ transform: `rotate(${turn}deg)` }}>
          <svg viewBox="0 0 200 200">
            <defs><radialGradient id="wheel-rare" cx="100" cy="100" r="98" gradientUnits="userSpaceOnUse"><stop offset="0.25" stopColor="#0f2c40" /><stop offset="1" stopColor="#55b9ea" /></radialGradient></defs>
            {ORDER.map((p, i) => {
              const coins = wheel.chances[p]?.coins
              return (
                <g key={p} transform={`rotate(${(i + 0.5) * STEP} 100 100)`}>
                  <path d={piece(-STEP / 2, STEP / 2, 98)} fill={coins ? color(coins) : 'url(#wheel-rare)'} stroke="#151416" strokeWidth="2" />
                  {coins && (
                    <>
                      <circle cx="100" cy="22" r="8.5" fill="#b27f1c" /><circle cx="100" cy="22" r="6" fill="#ffd773" />
                      <text x="100" y="51" textAnchor="middle" fontSize="18" fontWeight="600" fill="#fff">{coins}</text>
                    </>
                  )}
                </g>
              )
            })}
          </svg>
          <span className="wheel-prize" key={prize.id} style={{ '--at': `${(ORDER.indexOf(wheel.chances.length) + 0.5) * STEP}deg` }}>{picture(prize)}</span>
        </div>
        <span className="wheel-pin" />
        <button className="wheel-hub" onClick={spin} disabled={!ready}>
          {won ? <>+{won.coins}</> : turning ? '' : ready ? 'Spin' : `${hours} h`}
        </button>
      </div>
      <div className="wheel-said" aria-live="polite">
        {won ? <><strong>You won {won.coins} Soul Coins</strong><span>Next free spin in {hours} h</span></>
          : turning ? <strong>Good luck</strong>
            : <><strong>{prize.name}</strong><span>{wheel.ready ? 'You can only win it here. Chance: 1 in 1,000' : `Next free spin in ${hours} h`}</span></>}
      </div>
    </>
  )
  const chances = (
    <div className="wheel-list">
      <h4>Soul Coins</h4>
      <ul>{wheel.chances.map((c) => <li key={c.coins}><b>{c.coins}</b>{c.chance / 10}%</li>)}</ul>
      <h4>One of these <span>1 in 1,000 (0.1%)</span></h4>
      <div className="wheel-prizes">
        {prizes.map((i) => <div key={i.id} className={social.unlocked.includes(i.id) ? 'got' : ''}><span>{picture(i)}</span>{i.name}</div>)}
      </div>
    </div>
  )
  return createPortal(
    <div className="modal-backdrop" onMouseDown={(e) => { if (e.target === e.currentTarget && !turning) onClose() }}>
      <div className="confirm-card wheel-card" role="dialog" aria-modal="true" aria-label="Daily wheel">
        <button className="icon-btn wheel-close" onClick={onClose} disabled={turning} aria-label="Close"><IconX size={15} /></button>
        {won?.item ? (
          <div className="wheel-won" aria-live="polite">
            <p>You won</p>
            <span>{picture(won.item)}</span>
            <h3>{won.item.name}</h3>
            <p>Only 1 spin in 1,000 does that. It is yours forever.</p>
            <button className="btn btn-primary btn-big" onClick={wear} disabled={saving}>Wear it now</button>
          </div>
        ) : (
          <>
            <h3>Daily wheel</h3>
            <p>One free spin a day for coins or a rare cape.</p>
            {list ? chances : board}
            <button className="wheel-more" onClick={() => setList(!list)} disabled={turning}>{list ? 'Back to the wheel' : 'All prizes and chances'}</button>
          </>
        )}
      </div>
    </div>, document.body)
}
