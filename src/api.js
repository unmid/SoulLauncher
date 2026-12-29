import { invoke } from '@tauri-apps/api/core'
import { listen } from '@tauri-apps/api/event'
import { open, save } from '@tauri-apps/plugin-dialog'

const loaderVersionCache = new Map() // key -> { at, list }
const CACHE_MS = 10 * 60 * 1000
const isTauriRuntime = () => typeof window !== 'undefined' && Boolean(window.__TAURI_INTERNALS__ || window.__TAURI__)
const SERVER_LIST_URL = 'https://raw.githubusercontent.com/unmid/SoulLauncher/main/serverlist.json'
const PREVIEW_GAME_VERSIONS = [
  { id: '26.2', kind: 'release', releaseTime: '' }, { id: '26.3-rc-1', kind: 'snapshot', releaseTime: '' },
  { id: '26.1.2', kind: 'release', releaseTime: '' }, { id: '26.1.1', kind: 'release', releaseTime: '' },
  { id: '26.1', kind: 'release', releaseTime: '' }, { id: '1.21.11', kind: 'release', releaseTime: '' },
  { id: '1.21.8', kind: 'release', releaseTime: '' }, { id: '1.21.1', kind: 'release', releaseTime: '' },
  { id: 'b1.7.3', kind: 'old_beta', releaseTime: '' }, { id: '1.20.1', kind: 'release', releaseTime: '' },
  { id: 'rd-132211', kind: 'old_alpha', releaseTime: '' }, { id: '1.16.5', kind: 'release', releaseTime: '' },
  { id: '1.12.2', kind: 'release', releaseTime: '' }, { id: '1.8.9', kind: 'release', releaseTime: '' },
]
const PREVIEW_SERVERS = [{ name: 'Soul Community', ip: 'play.soul.example', port: 25565, icon: '', motd: 'Preview server list', category: 'Community', sponsored: false, minVersion: '26.2' }]

export const NO_SOCIAL = {
  phase: 'signedOut', error: '', me: null, look: {}, minutes: 0, days: 0, coins: 0, gifts: [], giving: [], recent: [], today: 0, since: 0,
  wheel: { ready: false, next: 0, last: { place: 0, coins: 0, item: null, n: 0 }, chances: [] },
  unlocked: [], friends: [], requests: [], sent: [], server: null,
}

export const api = {
  // settings
  getSettings: () => invoke('get_settings'),
  saveSettings: (settings) => isTauriRuntime() ? invoke('save_settings', { settings }) : Promise.resolve(settings),

  // versions / loaders
  listGameVersions: () => isTauriRuntime()
    ? invoke('list_game_versions')
    : Promise.resolve(PREVIEW_GAME_VERSIONS),
  listLoaderVersions: async (loader, mcVersion) => {
    const key = `${loader}:${mcVersion}`
    const cached = loaderVersionCache.get(key)
    if (cached && Date.now() - cached.at < CACHE_MS) return cached.list
    if (!isTauriRuntime()) {
      const preview = loader === 'optifine'
        ? ['HD_U_I9', 'HD_U_I8', 'HD_U_I7', 'HD_U_I6', 'HD_U_G8', 'HD_U_G5']
        : loader === 'forge'
          ? ['52.0.28', '51.0.33', '50.2.0', '47.3.0', '40.2.17']
          : loader === 'neoforge'
            ? ['21.8.31', '21.7.25', '21.1.200', '20.6.139']
            : ['0.17.2', '0.16.14', '0.15.11', '0.14.25']
      loaderVersionCache.set(key, { at: Date.now(), list: preview })
      return preview
    }
    const versions = await invoke('list_loader_versions', { loader, mcVersion })
    const list = Array.isArray(versions) ? versions : []
    // Never cache an empty answer: one transient failure (or an offline
    // moment) would hide every version until the app restarts.
    if (list.length > 0) loaderVersionCache.set(key, { at: Date.now(), list })
    return list
  },
  listInstalledVersions: () => isTauriRuntime() ? invoke('list_installed_versions') : Promise.resolve([]),

  // spaces
  listSpaces: () => invoke('list_spaces'),
  createSpace: (space) => invoke('create_space', { space }),
  updateSpace: (space) => invoke('update_space', { space }),
  duplicateSpace: (spaceId) => invoke('duplicate_space', { spaceId }),
  pinSpaceShortcut: (spaceId) => invoke('pin_space_shortcut', { spaceId }),
  unpinSpaceShortcut: (spaceId) => invoke('unpin_space_shortcut', { spaceId }),

  // categories (shared settings + server list groups)
  // Members share ONE servers.dat + ONE options.txt via
  // OS symlinks to storage/categories/<id>/shared/ (copy fallback).
  listCategories: () => isTauriRuntime() ? invoke('list_categories') : Promise.resolve([]),
  createCategory: (name) => invoke('create_category', { name }),
  renameCategory: (categoryId, name) => invoke('rename_category', { categoryId, name }),
  deleteCategory: (categoryId) => invoke('delete_category', { categoryId }),
  setSpaceCategory: (spaceId, categoryId) => invoke('set_space_category', { spaceId, categoryId }),
  launchArgs: () => isTauriRuntime() ? invoke('launch_args') : Promise.resolve([]),
  deleteSpace: (spaceId, deleteFiles = true) => invoke('delete_space', { spaceId, deleteFiles }),
  openSpaceFolder: (spaceId) => invoke('open_space_folder', { spaceId }),
  exportSpace: (spaceId, path) => invoke('export_space', { spaceId, path }),
  importSpace: (path) => invoke('import_space', { path }),
  /** Say yes to a Space a friend sent. */
  acceptSpace: (uuid) => invoke('accept_space', { uuid }),

  // content (mods / packs / shaders)
  searchContent: ({ source = 'modrinth', kind = 'mod', query = '', mcVersion = '', loader = '', sort = 'relevance', offset = 0 }) =>
    invoke('search_content', { source, kind, query, mcVersion, loader, sort, offset }),
  installContent: (spaceId, { source, kind, projectId }) =>
    invoke('install_content', { spaceId, source, kind, projectId }),
  removeContent: (spaceId, projectId) => invoke('remove_content', { spaceId, projectId }),
  // Swap wrong builds, add what's missing; `update` also moves mods to the newest build.
  checkMods: (spaceId, update = false) => invoke('check_mods', { spaceId, update }),
  reconcileContent: (spaceId) => invoke('reconcile_content', { spaceId }),

  // modpacks + local files
  installModpack: (source, projectId, mcVersion = null) => invoke('install_modpack', { source, projectId, mcVersion }),
  importModpackFile: (path) => invoke('import_modpack_file', { path }),
  // Minecraft versions a Modrinth modpack ships for, newest first. Used to
  // offer client packs (OneClient) only for versions they actually support.
  listModpackMcVersions: async (projectId) => {
    try {
      const r = await fetch(`https://api.modrinth.com/v2/project/${encodeURIComponent(projectId)}/version`)
      if (!r.ok) throw new Error('Modrinth unreachable')
      const list = await r.json()
      const seen = new Set()
      for (const v of Array.isArray(list) ? list : []) {
        for (const gv of v.game_versions || []) seen.add(gv)
      }
      const out = [...seen].sort(compareVersionIdsDesc)
      if (out.length) return out
    } catch {}
    // Offline / API hiccup: last known OneClient targets.
    return ['26.3', '26.2', '26.1.2', '1.21.11', '1.21.10', '1.21.1']
  },
  importContentFiles: (spaceId, paths, kind = null, world = null) =>
    invoke('import_content_files', { spaceId, paths, kind, world }),
  listSpaceWorlds: (spaceId) => isTauriRuntime() ? invoke('list_space_worlds', { spaceId }) : Promise.resolve([]),
  assignDatapack: (spaceId, projectId, world) => invoke('assign_datapack', { spaceId, projectId, world }),

  // soul client (official tuned FPS client)
  listSoulClients: () => isTauriRuntime()
    ? invoke('list_soul_clients')
    : Promise.resolve([{ id: '1.8.9', name: 'Soul Client 1.8.9', mcVersion: '1.8.9', loader: 'ornithe', featured: true, zip: '', modCount: 8, released: '', notes: 'PvP client with an FPS engine, clean HUD and Hypixel tools.' }, { id: '1.21.11', name: 'Soul Client 1.21.11', mcVersion: '1.21.11', zip: 'client/version-1.21.11/soul-client-1-21-11.mrpack', modCount: 27, released: '', notes: 'Preview build' }]),
  installSoulClient: (version) =>
    invoke('install_soul_client', { version }),

  // remote + servers
  getHomePages: () => invoke('get_home_pages'),
  getServerList: () => isTauriRuntime()
    ? invoke('get_server_list')
    : fetch(SERVER_LIST_URL)
        .then((r) => { if (!r.ok) throw new Error('server list unavailable'); return r.json() })
        .then((v) => (v && Array.isArray(v.servers) ? v.servers : PREVIEW_SERVERS))
        .catch(() => PREVIEW_SERVERS),
  pingServer: (host, port) => isTauriRuntime()
    ? invoke('ping_server', { host, port })
    : Promise.resolve({ online: true, playersOnline: 12, playersMax: 100, motd: 'Preview server list', icon: '', version: '1.21.8', pingMs: 42 }),

  // accounts
  listAccounts: () => invoke('list_accounts'),
  addOfflineAccount: (name) => invoke('add_offline_account', { name }),
  /** Gives an offline account a password so it can use Soul Online. */
  offlineLogin: (accountId, password) => invoke('offline_login', { accountId, password }),
  loginMicrosoft: () => invoke('login_microsoft'),
  removeAccount: (accountId) => invoke('remove_account', { accountId }),
  switchAccount: (accountId) => invoke('switch_account', { accountId }),
  validateAccount: (accountId) => invoke('validate_account', { accountId }),
  getAccountProfile: (accountId) => invoke('get_account_profile', { accountId }),
  savedProfile: (accountId) => invoke('saved_profile', { accountId }),
  setCape: (accountId, capeId) => invoke('set_cape', { accountId, capeId }),
  uploadSkin: (accountId, path, variant) => invoke('upload_skin', { accountId, path, variant }),
  /** [{ hash, data, slim, t, name }], worn before or saved in the official launcher */
  skinHistory: (accountId) => invoke('skin_history', { accountId }),
  wearOldSkin: (accountId, hash, slim) => invoke('wear_old_skin', { accountId, hash, slim }),
  /** [data URL, slim arms] or null */
  playerSkin: (uuid) => isTauriRuntime() ? invoke('player_skin', { uuid }) : Promise.resolve(null),

  // optimize / storage
  hardwareScan: () => isTauriRuntime() ? invoke('hardware_scan') : Promise.resolve(null),
  hasVulkan: () => isTauriRuntime() ? invoke('has_vulkan') : Promise.resolve(false),
  recommendedRam: (totalGb) => isTauriRuntime() ? invoke('recommended_ram', { totalGb }) : Promise.resolve(4),
  storageBreakdown: () => isTauriRuntime() ? invoke('storage_breakdown') : Promise.resolve([]),
  cleanStorageJunk: () => isTauriRuntime() ? invoke('clean_storage_junk') : Promise.resolve(0),

  // update
  checkUpdate: () => isTauriRuntime() ? invoke('check_update') : Promise.resolve({ available: false }),

  // misc
  fetchBytesB64: (url) => invoke('fetch_bytes_b64', { url }),
  launchSpace: (spaceId, server) =>
    invoke('launch_space', server ? { spaceId, serverIp: server.ip, serverPort: server.port } : { spaceId }),
  isRunning: (spaceId) => invoke('is_running', { spaceId }),
  appDataDir: () => isTauriRuntime() ? invoke('app_data_dir') : Promise.resolve(''),
  openUrl: (url) => isTauriRuntime() ? invoke('open_url', { url }) : Promise.resolve(window.open(url, '_blank')),
  readLogs: () => isTauriRuntime() ? invoke('read_logs') : Promise.resolve(''),

  onProgress: (handler) => {
    if (!isTauriRuntime()) return Promise.resolve(() => {})
    try { return Promise.resolve(listen('space-progress', (e) => handler(e.payload))).catch(() => () => {}) } catch { return Promise.resolve(() => {}) }
  },
  // cosmetics and friends
  socialState: () => isTauriRuntime() ? invoke('social_state') : Promise.resolve(NO_SOCIAL),
  /** { do: 'equip' | 'add' | 'accept' | 'decline' | 'remove' | 'invite' | 'join' | 'dismiss' | 'buy' | 'gift' | 'open' | 'share' | 'refuse' | 'spin', ... }; resolves to a message for the player or ''. */
  socialAct: (action) => invoke('social_act', { action }),
  onSocial: async (onView, onToast) => {
    if (!isTauriRuntime()) return () => {}
    const stops = await Promise.all([listen('social', (e) => onView(e.payload)), listen('social-toast', (e) => onToast(e.payload))])
    return () => stops.forEach((stop) => stop())
  },
  onAccounts: (handler) => isTauriRuntime() ? listen('accounts-changed', handler) : Promise.resolve(() => {}),
  onLog: (handler) => {
    if (!isTauriRuntime()) return Promise.resolve(() => {})
    try { return Promise.resolve(listen('app-log', (e) => handler(e.payload))).catch(() => () => {}) } catch { return Promise.resolve(() => {}) }
  },
}

export { open as openFileDialog, save as saveFileDialog }

// Numeric-descending compare for version ids like "26.3", "1.21.11", "1.8.9".
function compareVersionIdsDesc(a, b) {
  const pa = String(a).split('.').map((x) => parseInt(x, 10) || 0)
  const pb = String(b).split('.').map((x) => parseInt(x, 10) || 0)
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    const d = (pb[i] || 0) - (pa[i] || 0)
    if (d !== 0) return d
  }
  return 0
}

export function avatarUrl(username, size = 64) {
  return `https://mc-heads.net/avatar/${encodeURIComponent(username)}/${size}`
}

export function fmtDownloads(n) {
  if (n >= 1e6) return (n / 1e6).toFixed(1) + 'M'
  if (n >= 1e3) return (n / 1e3).toFixed(1) + 'K'
  return String(n || 0)
}

export function fmtBytes(n) {
  if (n >= 1e9) return (n / 1e9).toFixed(2) + ' GB'
  if (n >= 1e6) return (n / 1e6).toFixed(1) + ' MB'
  if (n >= 1e3) return (n / 1e3).toFixed(0) + ' KB'
  return String(n || 0) + ' B'
}
