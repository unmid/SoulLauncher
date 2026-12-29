/** "host" or "host:port" */
export function address(invite) {
  const [ip, port] = invite.split(':')
  return { ip, port: Number(port) || 25565 }
}

/** 125 -> "2 h 5 min" */
export function span(minutes) {
  const m = Math.max(0, Math.round(minutes))
  if (m < 1) return 'less than a minute'
  if (m < 60) return `${m} min`
  const h = Math.floor(m / 60)
  if (h >= 48) return `${Math.floor(h / 24)} days`
  return m % 60 && h < 10 ? `${h} h ${m % 60} min` : `${h} h`
}

export const since = (ms) => span((Date.now() - ms) / 60000)

/** What a server is called: "mc.hypixel.net" -> "Hypixel" */
export function serverName(ip) {
  const host = (ip || '').split(':')[0].toLowerCase()
  if (host === 'hypixel.net' || host.endsWith('.hypixel.net')) return 'Hypixel'
  return host
}

/** One line below a friend's name. */
export function doing(f) {
  const n = f.news
  if (f.status === 'game') {
    if (n?.game) return `${n.game}${n.server ? ` on ${serverName(n.server)}` : ''}${n.since ? ` · ${since(n.since)}` : ''}`
    if (n?.server) return `Playing on ${serverName(n.server)}${n.since ? ` · ${since(n.since)}` : ''}`
    return 'In game'
  }
  if (f.status) return n?.on ? `In the launcher · online for ${since(n.on)}` : 'In the launcher'
  return n?.seen ? `Last online ${since(n.seen)} ago` : 'Offline'
}
