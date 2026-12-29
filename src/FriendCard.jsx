import { useEffect, useMemo, useState } from 'react'
import { api } from './api.js'
import { Badge, Character, useCatalog } from './Character.jsx'
import { doing, serverName, since, span } from './friends.js'
import { Sheet } from './Gifts.jsx'
import { IconCopy, IconGamepad, IconGift, IconPlay, IconPlayers, IconShare, IconTrash, LOADER_META, SpaceIcon } from './icons.jsx'

export function Game({ g }) {
  return (
    <div className="played">
      <span className={`played-result ${g.result}`}>{g.result === 'won' ? 'Won' : g.result === 'lost' ? 'Lost' : 'Played'}</span>
      <span className="played-name">{g.game || serverName(g.server) || 'Singleplayer'}{g.map && <em>{g.map}</em>}</span>
      <span className="played-lines">{g.lines.join(' · ')}</span>
      <span className="played-when">{since(g.t)} ago · took {span(g.minutes)}</span>
    </div>
  )
}

/** Everything about one friend, and everything to do together. */
export default function FriendCard({ f, social, spaces, join, act, busy, onGift, onClose, notify }) {
  const catalog = useCatalog()
  const [skin, setSkin] = useState(null)
  const [view, setView] = useState('') // '', 'space' or 'remove'
  useEffect(() => {
    let live = true
    if (!f.offline) api.playerSkin(f.uuid).then((s) => { if (live && s) setSkin(s[0]) }).catch(() => {})
    return () => { live = false }
  }, [f.uuid, f.offline])
  // The same look in a new object every few seconds must not dress the figure again.
  const worn = JSON.stringify(f.look)
  const look = useMemo(() => JSON.parse(worn), [worn])
  const badge = catalog?.byId[look.badge]
  const n = f.news
  const playing = f.status === 'game' && n && (n.server || n.game)

  const copy = () => navigator.clipboard.writeText(f.uid).then(() => notify('UID copied')).catch(() => notify('Couldn’t copy it', 'error'))
  const invite = () => (social.server
    ? act(f.uuid, { do: 'invite', uuid: f.uuid })
    : notify('Join a server first. Then your friend gets asked to come there too.'))
  const share = async (space) => { if (await act(f.uuid, { do: 'share', uuid: f.uuid, space: space.id })) setView('') }

  return (
    <Sheet onClose={onClose} wide>
      <div className="fcard">
        <div className="fcard-side">
          {catalog && <Character look={look} catalog={catalog} skin={skin} sway className="fcard-canvas" />}
        </div>
        <div className="fcard-main">
          <h3 className="fcard-name">{badge && <Badge item={badge} catalog={catalog} size={20} />}{f.name}</h3>
          <div className="fcard-status"><span className={`friend-dot ${f.status}`} />{f.status ? doing(f) : n?.seen ? `Last online ${since(n.seen)} ago` : 'Offline'}</div>
          <button className="fcard-uid" onClick={copy} title="Copy UID">{f.uid} <IconCopy size={12} /></button>

          {view === 'space' ? (
            <>
              <div className="profile-title">Which Space?</div>
              <p className="field-hint">{f.name} gets your list of mods. Their launcher downloads them. Your worlds stay on your PC.</p>
              <div className="pick-list">
                {spaces.map((s) => (
                  <button key={s.id} className="pick-row" disabled={busy} onClick={() => share(s)}>
                    <SpaceIcon name={s.icon} size={28} />
                    <span className="pick-name">{s.name}</span>
                    <span className="pick-note">{LOADER_META[s.loader]?.label} {s.mcVersion}</span>
                  </button>
                ))}
              </div>
              <button className="btn btn-small" onClick={() => setView('')}>Back</button>
            </>
          ) : view === 'remove' ? (
            <>
              <p className="fcard-ask">Remove {f.name}? You won’t see each other online anymore. Gifts that haven’t arrived come back as Soul Coins.</p>
              <div className="btn-row">
                <button className="btn btn-danger" onClick={() => { act(f.uuid, { do: 'remove', uuid: f.uuid }); onClose() }}>Remove</button>
                <button className="btn" onClick={() => setView('')}>Keep</button>
              </div>
            </>
          ) : (
            <>
              <div className="fcard-do">
                {f.invite && <button className="btn btn-primary" onClick={() => { join(f); onClose() }}><IconPlay size={14} /> Join {serverName(f.invite)}</button>}
                {f.status && <button className={`btn ${f.invite ? '' : 'btn-primary'}`} disabled={busy} onClick={invite} title="Asks them to join the server you are on"><IconPlayers size={14} /> Invite to play</button>}
                <button className="btn" onClick={() => onGift(f)}><IconGift size={14} /> Send a gift</button>
                <button className="btn" onClick={() => (f.status ? setView('space') : notify(`${f.name} has to be online to get a Space`))}><IconShare size={14} /> Share a Space</button>
              </div>
              {n && (n.on > 0 || n.recent.length > 0) ? (
                <>
                  <div className="fcard-facts">
                    <span><b>{f.status && n.on ? since(n.on) : since(n.seen)}</b>{f.status ? 'online' : 'ago online'}</span>
                    <span><b>{n.today ? span(n.today) : '0 min'}</b>played {f.status ? 'today' : 'that day'}</span>
                    <span><b>{n.recent.filter((g) => g.result === 'won').length} of {n.recent.length}</b>last games won</span>
                  </div>
                  {playing && (
                    <div className="profile-now">
                      <IconGamepad size={18} />
                      <div>
                        <div><b>{n.game || serverName(n.server)}</b>{n.map && ` on ${n.map}`}</div>
                        {n.lines.length > 0 && <div className="profile-lines">{n.lines.map((l) => <span key={l}>{l}</span>)}</div>}
                      </div>
                    </div>
                  )}
                  {n.recent.length > 0 && <div className="profile-title">Last games</div>}
                  <div className="fcard-games">{n.recent.map((g) => <Game key={g.t} g={g} />)}</div>
                </>
              ) : <p className="field-hint">{f.name} doesn’t share what they play, or hasn’t been online since you became friends.</p>}
              <button className="btn btn-ghost btn-small fcard-remove" onClick={() => setView('remove')}><IconTrash size={13} /> Remove friend</button>
            </>
          )}
        </div>
      </div>
    </Sheet>
  )
}
