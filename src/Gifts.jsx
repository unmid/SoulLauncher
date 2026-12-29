import { useState } from 'react'
import { createPortal } from 'react-dom'
import { api } from './api.js'
import { Picture } from './Character.jsx'
import { Face } from './Face.jsx'
import { IconCheck, IconGift, IconX } from './icons.jsx'
import { useExit } from './useExit.js'

/** A small window in the middle. */
export function Sheet({ title, onClose, children, wide }) {
  const { closing, close } = useExit(onClose)
  return createPortal(
    <div className={`modal-backdrop ${closing ? 'closing' : ''}`} onMouseDown={(e) => { if (e.target === e.currentTarget) close() }} onKeyDown={(e) => { if (e.key === 'Escape') close() }}>
      <div className={`confirm-card sheet ${wide ? 'sheet-wide' : ''} ${closing ? 'closing' : ''}`} role="dialog" aria-modal="true" aria-label={title}>
        {title && (
          <div className="wheel-head">
            <h3>{title}</h3>
            <button className="icon-btn" autoFocus onClick={close} aria-label="Close"><IconX size={15} /></button>
          </div>
        )}
        {children}
      </div>
    </div>, document.body)
}

/** Friends to pick one from. */
export function FriendList({ friends, onPick, busy, note }) {
  if (!friends.length) return <p className="sheet-none">Add a friend first on the Friends page.</p>
  return (
    <div className="pick-list">
      {friends.map((f) => (
        <button key={f.uuid} className="pick-row" disabled={busy || note?.(f)?.off} onClick={() => onPick(f)}>
          <Face name={f.name} uuid={f.offline ? null : f.uuid} className="acct-avatar" />
          <span className="pick-name">{f.name}</span>
          <span className="pick-note">{note?.(f)?.text ?? (f.status ? 'Online' : 'Offline')}</span>
        </button>
      ))}
    </div>
  )
}

/** Buy an item for a friend: pick who, then say yes. */
export function GiveSheet({ item, social, catalog, pictures, friend, onClose, notify }) {
  const [to, setTo] = useState(friend || null)
  const [busy, setBusy] = useState(false)
  const waiting = (f) => social.giving.some((g) => g.to === f.uuid && g.item === item.id)
  const give = async () => {
    setBusy(true)
    try {
      notify(await api.socialAct({ do: 'gift', uuid: to.uuid, id: item.id }))
      onClose()
    } catch (e) {
      notify(String(e), 'error')
      setBusy(false)
    }
  }
  return (
    <Sheet title={to ? `A gift for ${to.name}` : 'Who gets it?'} onClose={onClose}>
      <div className="give-item">
        <span className="item-pic"><Picture item={item} catalog={catalog} pictures={pictures} /></span>
        <div>
          <div className="locker-name">{item.name}</div>
          <div className={`item-rarity r-${item.rarity}`}>{item.rarity}</div>
        </div>
      </div>
      {to ? (
        <>
          <div className="give-sum">
            <span>You have <b><i className="coin" />{social.coins.toLocaleString('en')}</b></span>
            <span>Costs <b><i className="coin" />{item.price.toLocaleString('en')}</b></span>
            <span>Left <b><i className="coin" />{(social.coins - item.price).toLocaleString('en')}</b></span>
          </div>
          <button className="btn btn-primary btn-big" onClick={give} disabled={busy}>{busy ? <span className="mini-spinner" /> : <IconGift size={16} />} Give it to {to.name}</button>
          <p className="field-hint">It arrives when you are both online. If {to.name} has it already, they get its Soul Coins instead.</p>
          {!friend && <button className="btn btn-ghost btn-small" onClick={() => setTo(null)}>Somebody else</button>}
        </>
      ) : (
        <FriendList friends={social.friends} onPick={setTo} note={(f) => (waiting(f) ? { off: true, text: 'On its way' } : null)} />
      )}
    </Sheet>
  )
}

/** A gift that arrived: closed at first, then the item. */
export function GiftSheet({ gift, catalog, pictures, onClose, notify, social }) {
  const [open, setOpen] = useState(false)
  const item = catalog?.byId[gift.item]
  const look = () => {
    setOpen(true)
    api.socialAct({ do: 'open', n: gift.n }).catch((e) => notify(String(e), 'error'))
  }
  const wear = async () => {
    try {
      await api.socialAct({ do: 'equip', slot: item.slot, id: item.id })
      notify(`You wear ${item.name}`)
      onClose()
    } catch (e) {
      notify(String(e), 'error')
    }
  }
  return (
    <Sheet title={`From ${gift.from}`} onClose={onClose}>
      {open && item ? (
        <div className="gift-open">
          <span className="gift-pic"><Picture item={item} catalog={catalog} pictures={pictures} /></span>
          <div className="locker-name">{item.name}</div>
          <div className={`item-rarity r-${item.rarity}`}>{item.rarity}</div>
          {gift.coins > 0
            ? <p className="field-hint">You had it already, so you got {gift.coins.toLocaleString('en')} Soul Coins instead.</p>
            : social.look[item.slot] === item.id
              ? <p className="field-hint"><IconCheck size={13} /> You wear it</p>
              : <button className="btn btn-primary btn-big" onClick={wear}>Wear it</button>}
        </div>
      ) : (
        <div className="gift-open">
          <button className="gift-box" onClick={look} aria-label="Open the gift"><IconGift size={74} /></button>
          <button className="btn btn-primary btn-big" onClick={look} disabled={!item}>Open</button>
        </div>
      )}
    </Sheet>
  )
}
