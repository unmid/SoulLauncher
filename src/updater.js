// Updates in place: reads latest.json from the newest release (no GitHub API,
// so no hourly limit), checks its signature, replaces the app and restarts it.

/** The portable exe has no installer to update it. */
export const CAN_UPDATE = typeof window !== 'undefined' && Boolean(window.__TAURI_INTERNALS__) && !import.meta.env.VITE_PORTABLE

let installing = false

/** Resolves to the newer release, or null. */
export async function findUpdate() {
  if (!CAN_UPDATE || installing) return null
  const { check } = await import('@tauri-apps/plugin-updater')
  return check()
}

export async function installUpdate(update, onProgress = () => {}) {
  if (installing) return
  installing = true
  try {
    let done = 0
    let total = 0
    await update.downloadAndInstall(({ event, data }) => {
      if (event === 'Started') total = data.contentLength || 0
      if (event === 'Progress') done += data.chunkLength
      onProgress({ done, total })
    })
    const { relaunch } = await import('@tauri-apps/plugin-process')
    await relaunch()
  } finally {
    installing = false
  }
}
