import { useEffect, useMemo, useState } from 'react'
import { api } from './api.js'
import { Badge, Character, Coins, Picture, officialCape, useProfile } from './Character.jsx'
import { SLOTS, loadCatalog, modelPictures } from './cosmetics.js'
import { span } from './friends.js'
import { GiveSheet } from './Gifts.jsx'
import { IconGift, IconSparkle, IconX } from './icons.jsx'
import Wheel from './Wheel.jsx'
import SocialGate from './SocialGate.jsx'

/** 10 Soul Coins per hour, so one takes 6 minutes. */
const MINUTES_PER_COIN = 6

const KINDS = [['all', 'All'], ['moving', 'Moving'], ['still', 'Still']]

export default function LockerPage(props) {
  const { social, activeAccount, notify, giftTo, setGiftTo } = props
  const [catalog, setCatalog] = useState(null)
  const [pictures, setPictures] = useState({})
  const [slot, setSlot] = useState('cape')
  const [mine, setMine] = useState(false)
  const [picked, setPicked] = useState(null)
  const [profile, reloadProfile] = useProfile(activeAccount)
  const [kind, setKind] = useState('all')
  const [giving, setGiving] = useState(false)
  const [saving, setSaving] = useState(false)
  const [wheel, setWheel] = useState(false)

  useEffect(() => {
    let live = true
    loadCatalog().then((c) => {
      if (!live) return
      setCatalog(c)
      setTimeout(() => live && setPictures(modelPictures(c.items)), 60)
    }).catch((e) => notify(String(e), 'error'))
    return () => { live = false }
  }, [notify])

  const online = social.phase === 'online' || social.phase === 'connecting' || social.phase === 'error'
  const own = useMemo(() => new Set(online ? social.unlocked : []), [online, social.unlocked])
  const worn = online ? social.look : {}
  const wings = (id) => Boolean(catalog?.byId[id]?.wings)
  const look = useMemo(() => {
    const now = online ? social.look : {}
    if (!picked) return now
    const next = { ...now, [picked.slot]: picked.official ? undefined : picked.id }
    if (picked.slot === 'cape' && catalog?.byId[next.back]?.wings) delete next.back // never both
    return next
  }, [online, social.look, picked, catalog])
  /** Capes from Minecraft itself. Everybody sees them, with or without Soul Client. */
  const official = useMemo(() => (profile?.capes || []).map((c) => ({ id: c.id, slot: 'cape', name: c.alias, official: true, url: c.url, active: c.active })), [profile])
  const officialOn = official.find((c) => c.active)
  const covered = Boolean(worn.cape || wings(worn.back))

  const items = catalog?.items.filter((i) => i.slot === slot && (!mine || own.has(i.id))
    && (slot !== 'cape' || kind === 'all' || (kind === 'moving') === i.frames > 1)) || []
  const friend = social.friends.find((f) => f.uuid === giftTo)
  const officials = slot === 'cape' && kind !== 'moving' && !friend ? official : []

  const act = async (action) => {
    setSaving(true)
    try {
      const said = await api.socialAct(action)
      if (said) notify(said)
      return true
    } catch (e) {
      notify(String(e), 'error')
      return false
    } finally {
      setSaving(false)
    }
  }
  const wear = async (item, on) => {
    if (await act({ do: 'equip', slot: item.slot, id: on ? item.id : null })) setPicked(null)
  }
  const wearOfficial = async (cape) => {
    setSaving(true)
    try {
      await api.setCape(activeAccount.id, cape?.id ?? null)
      notify(cape ? `Everybody sees your ${cape.name} cape now` : 'Cape taken off')
      setPicked(null)
    } catch (e) {
      notify(String(e), 'error')
    } finally {
      reloadProfile()
      setSaving(false)
    }
  }
  const buy = async (item) => {
    if (await act({ do: 'buy', id: item.id })) wear(item, true)
  }

  /** The one thing to do with the picked item. */
  const action = () => {
    const button = (label, onClick, strong = true) => <button className={`btn btn-big ${strong ? 'btn-primary' : ''}`} onClick={onClick} disabled={saving}>{label}</button>
    if (picked.official) {
      if (picked.active && !covered) return <>{button('Take off', () => wearOfficial(null), false)}<p>Everybody sees this cape</p></>
      return <>{button('Wear', () => wearOfficial(picked))}<p>{picked.active ? 'Others see it already. Wear it so Soul players see it too.' : 'Everybody sees this one, with or without Soul Client.'}</p></>
    }
    const missing = picked.price - social.coins
    const more = <p>You need <b>{missing.toLocaleString('en')} more Soul Coins</b>. That is about {span(missing * MINUTES_PER_COIN)} of play.</p>
    if (friend) {
      if (picked.wheel) return <p>Prizes from the wheel can’t be given away</p>
      if (!picked.price) return <p>This one is free for everybody</p>
      return missing > 0 ? more : button(<><IconGift size={16} /> Give it to {friend.name}</>, () => setGiving(true))
    }
    const seen = picked.slot === 'cape' && <p>Soul players see this one. {officialOn ? <>Everybody else sees your {officialOn.name} cape.</> : 'Others see no cape.'}</p>
    if (worn[picked.slot] === picked.id) return <>{button('Take off', () => wear(picked, false), false)}{seen}</>
    if (own.has(picked.id)) return <>{button('Wear', () => wear(picked, true))}{seen}</>
    if (picked.wheel) return <>{button('Open daily wheel', () => setWheel(true))}<p>You can only win this one</p></>
    return missing > 0 ? more : button(<><i className="coin" /> Buy for {picked.price.toLocaleString('en')}</>, () => buy(picked))
  }
  const canGive = online && picked && !friend && picked.price > 0 && !picked.wheel && social.coins >= picked.price && social.friends.length > 0
  /** Short words on a card. */
  const label = (item) => {
    if (item.official) return <span className={`item-state ${item.active && !covered ? 'on' : ''}`}>{!item.active ? 'Yours' : covered ? 'Others see it' : 'Wearing'}</span>
    if (worn[item.slot] === item.id) return <span className="item-state on">Wearing</span>
    if (own.has(item.id)) return <span className="item-state">Yours</span>
    if (item.wheel) return <span className="item-state">Daily wheel</span>
    return item.price ? <span className="item-state"><i className="coin" />{item.price.toLocaleString('en')}</span> : <span className="item-state">Free</span>
  }

  const card = (item) => (
    <button key={item.id} className={`item-card ${picked?.id === item.id ? 'picked' : ''}`} onClick={() => setPicked(picked?.id === item.id ? null : item)} aria-pressed={picked?.id === item.id}>
      <span className="item-pic"><Picture item={item} catalog={catalog} pictures={pictures} /></span>
      <span className="item-name">{item.name}</span>
      {label(item)}
    </button>
  )
  const badge = catalog?.byId[look.badge]
  return (
    <div className="page">
      <h1 className="page-title locker-title">Locker</h1>

      <SocialGate {...props} />

      {online && catalog && (
        <section className="wallet">
          <div>
            <div className="wallet-label">You have</div>
            <Coins n={social.coins} />
          </div>
          <p>Play Soul Client to earn them: 10 every hour.<br />Spend them here on yourself or on a friend.</p>
          <button className={`btn ${social.wheel.ready ? 'btn-primary' : ''}`} onClick={() => setWheel(true)}><IconSparkle size={15} /> {social.wheel.ready ? 'Free daily spin' : 'Daily wheel'}</button>
        </section>
      )}

      {online && friend && (
        <div className="gift-bar">
          <IconGift size={18} />
          <span>Choose a gift for <b>{friend.name}</b></span>
          <button className="btn btn-small" onClick={() => setGiftTo('')}><IconX size={13} /> Stop</button>
        </div>
      )}

      <div className="locker">
        <aside className="locker-side">
          {catalog && <Character look={look} official={picked?.official ? picked.url : officialOn?.url} catalog={catalog} skin={profile?.activeSkinData} slot={slot} />}
          <div className="locker-pick">
            {picked ? (
              <>
                <div className="locker-name">{picked.name}</div>
                <div className={`item-rarity r-${picked.rarity}`}>{picked.official ? 'official' : picked.rarity}</div>
                {online || picked.official ? action() : <p>Sign in above to get it</p>}
                {canGive && <button className="btn give-btn" onClick={() => setGiving(true)}><IconGift size={15} /> Give it to a friend</button>}
              </>
            ) : (
              <>
                <div className="locker-name">
                  {badge && <Badge item={badge} catalog={catalog} size={16} />}
                  {social.me?.name || activeAccount?.username || 'Player'}
                </div>
                <p>Click an item to try it on</p>
              </>
            )}
          </div>
        </aside>

        <div className="locker-main">
          <div className="locker-bar">
            <div className="segment locker-tabs">
              {SLOTS.map((s) => (
                <button key={s.id} className={`segment-btn ${slot === s.id ? 'active' : ''}`} onClick={() => { setSlot(s.id); setPicked(null) }}>{s.label}</button>
              ))}
            </div>
            {slot === 'cape' && (
              <div className="segment">
                {KINDS.map(([id, label]) => <button key={id} className={`segment-btn ${kind === id ? 'active' : ''}`} onClick={() => setKind(id)}>{label}</button>)}
              </div>
            )}
            {online && <label className="locker-mine"><input type="checkbox" checked={mine} onChange={(e) => setMine(e.target.checked)} /> Only mine</label>}
          </div>
          {officials.length > 0 && (
            <>
              <h2 className="item-group">Official capes <span>Everybody sees them</span></h2>
              <div className="item-grid">{officials.map(card)}</div>
              <h2 className="item-group">Soul capes <span>Soul players see them in place of your official one</span></h2>
            </>
          )}
          <div className="item-grid">{items.map(card)}</div>
          {catalog && items.length === 0 && <p className="locker-none">Nothing here yet. Turn off “Only mine” to see everything.</p>}
        </div>
      </div>
      {giving && picked && <GiveSheet item={picked} social={social} catalog={catalog} pictures={pictures} friend={friend} onClose={() => { setGiving(false); if (friend) setGiftTo('') }} notify={notify} />}
      {wheel && <Wheel social={social} catalog={catalog} pictures={pictures} onClose={() => setWheel(false)} notify={notify} />}
    </div>
  )
}
