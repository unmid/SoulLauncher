import { useEffect, useState } from 'react'
import { api } from './api.js'
import { Face } from './Face.jsx'
import FriendCard, { Game } from './FriendCard.jsx'
import { doing } from './friends.js'
import { IconCheck, IconCopy, IconPlay, IconPlayers, IconPlus, IconX } from './icons.jsx'
import SocialGate from './SocialGate.jsx'

function Person({ person, sub, status, children, onOpen }) {
  return (
    <div className={`acct-row ${onOpen ? 'can-open' : ''}`} onClick={(e) => { if (onOpen && !e.target.closest('.acct-actions')) onOpen() }}>
      <span className="friend-face">
        <Face name={person.name} uuid={person.offline ? null : person.uuid} className="acct-avatar" />
        {status && <span className={`friend-dot ${status}`} />}
      </span>
      <div className="acct-info">
        <div className="acct-name">{person.name}{person.offline && <span className="friend-tag">Offline account</span>}</div>
        <div className="toggle-sub" style={{ marginTop: 0 }}>{sub}</div>
      </div>
      <div className="acct-actions">{children}</div>
    </div>
  )
}

export default function FriendsPage(props) {
  const { social, settings, spaces, join, notify, setGiftTo, navigate } = props
  const [name, setName] = useState('')
  const [busy, setBusy] = useState('')
  const [open, setOpen] = useState('')
  const [, setNow] = useState(0)
  useEffect(() => { // "online for 5 min" moves on by itself
    const t = setInterval(() => setNow((n) => n + 1), 30000)
    return () => clearInterval(t)
  }, [])

  const act = async (key, action) => {
    setBusy(key)
    try {
      const said = await api.socialAct(action)
      if (said) notify(said)
      return true
    } catch (e) {
      notify(String(e), 'error')
      return false
    } finally {
      setBusy('')
    }
  }
  const add = async () => {
    if (await act('add', { do: 'add', name: name.trim() })) setName('')
  }

  const ready = ['online', 'connecting', 'error'].includes(social.phase)
  const rank = (f) => (f.status === 'game' ? 0 : f.status ? 1 : 2)
  const friends = [...social.friends].sort((a, b) => rank(a) - rank(b) || a.name.localeCompare(b.name))
  const online = friends.filter((f) => f.status).length
  const shown = friends.find((f) => f.uuid === open)

  return (
    <div className="page">
      <div className="content-head">
        <div>
          <h1 className="page-title">Friends</h1>
          <p className="page-sub">See who is online, what they play, and play together.</p>
        </div>
      </div>

      <SocialGate {...props} />

      {ready && (
        <>
          <section className="add-card">
          {social.me && (
            <div className="my-uid">
              <span>Your UID. Send it to a friend</span>
              <code>{social.me.uid}</code>
              <button className="btn btn-small" onClick={() => navigator.clipboard.writeText(social.me.uid).then(() => notify('UID copied')).catch(() => notify('Couldn’t copy it', 'error'))}><IconCopy size={13} /> Copy</button>
            </div>
          )}
          <form className="friend-add" onSubmit={(e) => { e.preventDefault(); add() }}>
            <input className="input" value={name} onChange={(e) => setName(e.target.value)} placeholder="Your friend’s UID or name" maxLength={16} spellCheck={false} aria-label="UID or Minecraft name" />
            <button className="btn btn-primary" disabled={busy === 'add' || !/^[\w-]{3,16}$/.test(name.trim())}>
              {busy === 'add' ? <span className="mini-spinner" /> : <IconPlus size={15} />} Add
            </button>
          </form>
          </section>

          {social.requests.length > 0 && (
            <>
              <h2 className="friend-head">Requests</h2>
              <div className="acct-list">
                {social.requests.map((p) => (
                  <Person key={p.uuid} person={p} sub={`Wants to be friends · ${p.uid}`}>
                    <button className="btn btn-primary btn-small" disabled={busy === p.uuid} onClick={() => act(p.uuid, { do: 'accept', uuid: p.uuid })}><IconCheck size={14} /> Accept</button>
                    <button className="btn btn-small" disabled={busy === p.uuid} onClick={() => act(p.uuid, { do: 'decline', uuid: p.uuid })}>Decline</button>
                  </Person>
                ))}
              </div>
            </>
          )}

          <h2 className="friend-head">Friends {friends.length > 0 && <span>{online} of {friends.length} online</span>}</h2>
          <div className="acct-list">
            {friends.map((f) => (
              <Person key={f.uuid} person={f} status={f.status} onOpen={() => setOpen(f.uuid)} sub={f.space ? `Shares “${f.space.name}” with you` : f.invite ? `Asks you to join them on ${f.invite}` : doing(f)}>
                {f.invite && <button className="btn btn-primary btn-small" onClick={() => join(f)}><IconPlay size={13} /> Join</button>}
                <button className="btn btn-small" onClick={() => setOpen(f.uuid)}>Open</button>
              </Person>
            ))}
            {friends.length === 0 && (
              <div className="mods-empty">
                <div className="mods-empty-icon"><IconPlayers size={30} /></div>
                <div>No friends yet</div>
                <div className="mods-empty-sub">Send somebody your UID, or type theirs above. You both need Soul Launcher with Soul Online turned on.</div>
              </div>
            )}
          </div>

          {social.recent.length > 0 && (
            <>
              <h2 className="friend-head">Your last games <span>{settings.socialShareActivity === false ? 'Only you see them' : 'Friends see them too'}</span></h2>
              <div className="profile">{social.recent.map((g) => <Game key={g.t} g={g} />)}</div>
            </>
          )}

          {social.sent.length > 0 && (
            <>
              <h2 className="friend-head">Sent</h2>
              <div className="acct-list">
                {social.sent.map((p) => (
                  <Person key={p.uuid} person={p} sub="Waiting. Arrives when you are both online at the same time">
                    <button className="btn btn-ghost btn-small" disabled={busy === p.uuid} onClick={() => act(p.uuid, { do: 'remove', uuid: p.uuid })} title="Cancel request" aria-label={`Cancel request to ${p.name}`}><IconX size={14} /></button>
                  </Person>
                ))}
              </div>
            </>
          )}
        </>
      )}
      {shown && (
        <FriendCard f={shown} social={social} spaces={spaces} join={join} act={act} busy={busy === shown.uuid} notify={notify}
          onGift={(f) => { setGiftTo(f.uuid); navigate('locker') }} onClose={() => setOpen('')} />
      )}
    </div>
  )
}
