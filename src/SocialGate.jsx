import { useState } from 'react'
import { api } from './api.js'
import PasswordFields, { passwordReady } from './PasswordFields.jsx'
import { IconMicrosoft, IconPlayers, IconRefresh, IconUser, IconWarn } from './icons.jsx'

/** Says what is missing before cosmetics and friends work. Shows nothing once online. */
export default function SocialGate({ social, accounts, activeAccount, saveSettings, refreshAccounts, notify }) {
  const [busy, setBusy] = useState(false)
  const [password, setPassword] = useState({ a: '', b: '' })
  const offline = activeAccount?.kind === 'offline' ? activeAccount : null
  const microsoft = accounts.find((a) => a.kind === 'microsoft')

  const turnOn = async (first) => {
    setBusy(true)
    try {
      if (first) await first()
      await refreshAccounts()
      // Signing in changed the saved settings, so start from those.
      await saveSettings({ ...(await api.getSettings()), socialOn: true })
    } catch (e) {
      notify(String(e), 'error')
    } finally {
      setBusy(false)
    }
  }

  let form = null
  const button = (Icon, label, onClick) => (
    <button type="button" className={`btn ${offline && social.phase === 'signedOut' ? '' : 'btn-primary'}`} onClick={onClick} disabled={busy}>
      {busy ? <span className="mini-spinner" /> : <Icon size={15} />} {label}
    </button>
  )
  const about = 'Players with Soul Client see your cosmetics, and friends see when you are online. You can hide both in Settings.'

  let icon = IconPlayers, title, text, action = null
  switch (social.phase) {
    case 'signedOut':
      icon = IconUser
      title = 'Sign in to earn Soul Coins and add friends'
      text = (offline ? `Choose a password for ${offline.username}, or use your Microsoft account.` : 'Use your Microsoft account, or add an offline account with a password.') + ' ' + about
      action = microsoft
        ? button(IconUser, `Use ${microsoft.username}`, () => turnOn(() => api.switchAccount(microsoft.id)))
        : button(IconMicrosoft, busy ? 'Complete sign-in in the window…' : 'Sign in with Microsoft', () => turnOn(() => api.loginMicrosoft()))
      form = offline && (
        <form className="gate-form" onSubmit={(e) => { e.preventDefault(); turnOn(() => api.offlineLogin(offline.id, password.a)) }}>
          <PasswordFields value={password} onChange={setPassword} />
          <div className="gate-ways">
          <button className="btn btn-primary" disabled={busy || !passwordReady(password)}>{busy ? <span className="mini-spinner" /> : <IconUser size={15} />} Continue as {offline.username}</button>
          {action}
          </div>
        </form>
      )
      if (form) action = null
      break
    case 'off':
      title = 'Soul Online is off'
      text = about
      action = button(IconPlayers, 'Turn on', () => turnOn())
      break
    case 'connecting':
      return <div className="gate-line"><span className="mini-spinner" /> Connecting…</div>
    case 'error':
      icon = IconWarn
      title = 'Not connected'
      text = `${social.error} Trying again on its own.`
      break
    case 'unavailable':
      icon = IconRefresh
      title = 'Not available in this build'
      text = 'Get Soul Launcher from its releases page to use cosmetics and friends.'
      break
    default:
      return null
  }
  const Icon = icon
  return (
    <section className="gate">
      <Icon size={20} />
      <div className="gate-text">
        <div className="gate-title">{title}</div>
        <div className="toggle-sub">{text}</div>
        {form}
      </div>
      {action}
    </section>
  )
}
