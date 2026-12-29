import { useState } from 'react'
import { api } from './api.js'
import { useCatalog } from './Character.jsx'
import { Face } from './Face.jsx'
import { modelPictures } from './cosmetics.js'
import { GiftSheet } from './Gifts.jsx'
import { IconCheck, IconDownload, IconGift, IconPlay, IconWarn, IconX, LOADER_META } from './icons.jsx'

const SHOWN = 2

/** What friends send: gifts, Spaces, invites and requests, answered from any page. */
export default function Popups({ social, join, notify, onSpace, quiet }) {
  const catalog = useCatalog()
  const [gift, setGift] = useState(null)
  const [later, setLater] = useState(() => new Set())
  const [busy, setBusy] = useState('')
  const act = async (key, action) => {
    setBusy(key)
    try {
      const said = await api.socialAct(action)
      if (said) notify(said)
    } catch (e) {
      notify(String(e), 'error')
    } finally {
      setBusy('')
    }
  }
  const take = async (f) => {
    setBusy(f.uuid)
    try {
      const space = await api.acceptSpace(f.uuid)
      notify(`Setting up ${space.name}. It is in your Library.`)
      onSpace(space.id)
    } catch (e) {
      notify(String(e), 'error')
    } finally {
      setBusy('')
    }
  }
  const about = (s) => `${s.soul ? 'Soul Client' : LOADER_META[s.loader]?.label || s.loader} ${s.mcVersion}${s.mods.length ? ` · ${s.mods.length} ${s.soul ? 'more ' : ''}mod${s.mods.length > 1 ? 's' : ''}` : ''}`
  const cards = [
    ...social.gifts.map((g) => ({
      key: `g${g.n}`, person: { name: g.from, uuid: g.n }, Icon: IconGift, text: 'Sent you a gift',
      yes: 'Open', YesIcon: IconGift, onYes: () => setGift(g),
    })),
    ...social.friends.filter((f) => f.space).map((f) => ({
      key: `s${f.space.n}`, person: f, text: <>Shares a Space with you: <b>{f.space.name}</b><br />{about(f.space)}</>,
      list: f.space.mods, warn: `Only say yes if you trust ${f.name}. Mods run on your PC.`,
      yes: 'Get it', YesIcon: IconDownload, no: 'Deny',
      onYes: () => take(f),
      onNo: () => act(f.uuid, { do: 'refuse', uuid: f.uuid }),
    })),
    ...social.friends.filter((f) => f.invite).map((f) => ({
      key: `i${f.uuid}${f.invite}`, person: f, text: `Asks you to join them on ${f.invite}`,
      yes: 'Join', YesIcon: IconPlay, no: 'Deny',
      onYes: () => join(f),
      onNo: () => act(f.uuid, { do: 'dismiss', uuid: f.uuid }),
    })),
    ...social.requests.map((p) => ({
      key: `r${p.uuid}`, person: p, text: 'Wants to be friends',
      yes: 'Accept', YesIcon: IconCheck, no: 'Deny',
      onYes: () => act(p.uuid, { do: 'accept', uuid: p.uuid }),
      onNo: () => act(p.uuid, { do: 'decline', uuid: p.uuid }),
    })),
  ].filter((c) => !later.has(c.key) && !(quiet && /^[ir]/.test(c.key)))
  if (gift) return <GiftSheet gift={gift} social={social} catalog={catalog} pictures={catalog ? modelPictures(catalog.items) : {}} onClose={() => setGift(null)} notify={notify} />
  if (!cards.length) return null
  return (
    <div className="popups" role="region" aria-label="Invites">
      {cards.slice(0, SHOWN).map((c) => (
        <div className="popup" key={c.key}>
          {c.Icon ? <span className="popup-icon"><c.Icon size={22} /></span> : <Face name={c.person.name} uuid={c.person.offline ? null : c.person.uuid} />}
          <div className="popup-text">
            <div className="popup-name">{c.person.name}{c.person.offline && <span className="friend-tag">{c.person.uid}</span>}</div>
            <div className="popup-sub">{c.text}</div>
            {c.list?.length > 0 && <details className="popup-list"><summary>See the mods</summary>{c.list.join(', ')}</details>}
            {c.warn && <div className="popup-warn"><IconWarn size={14} /> {c.warn}</div>}
            <div className="popup-actions">
              <button className="btn btn-primary btn-small" disabled={busy === c.person.uuid} onClick={c.onYes}><c.YesIcon size={13} /> {c.yes}</button>
              {c.no && <button className="btn btn-small" disabled={busy === c.person.uuid} onClick={c.onNo}>{c.no}</button>}
            </div>
          </div>
          <button className="popup-x" onClick={() => setLater((l) => new Set(l).add(c.key))} title="Later" aria-label="Later"><IconX size={13} /></button>
        </div>
      ))}
      {cards.length > SHOWN && <div className="popup-more">{cards.length - SHOWN} more</div>}
    </div>
  )
}
