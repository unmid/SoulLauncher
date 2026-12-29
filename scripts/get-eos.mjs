// Fetches Epic's online services library, which isn't kept in this repository.
// Runs before every build; does nothing when the right file is already there.
import { createHash } from 'node:crypto'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'

const FILE = new URL('../src-tauri/eos/EOSSDK-Win64-Shipping.dll', import.meta.url)
const URL_ = 'https://media.githubusercontent.com/media/EOS-Contrib/eos_plugin_for_unity/stable/Assets/Plugins/Windows/x64/EOSSDK-Win64-Shipping.dll'
// Version 1.20.1.3, signed by Epic Games Inc.
const SHA256 = '8388bf14d862eac527263d76a5fb144062622b3c38b6043286ccb7767ed6aaf9'
const right = (bytes) => createHash('sha256').update(bytes).digest('hex') === SHA256

if (!existsSync(FILE) || !right(readFileSync(FILE))) {
  console.log('Downloading the EOS library…')
  const r = await fetch(URL_)
  if (!r.ok) throw new Error(`EOS library: HTTP ${r.status}`)
  const bytes = Buffer.from(await r.arrayBuffer())
  if (!right(bytes)) throw new Error('EOS library: the download is not the expected version, update scripts/get-eos.mjs')
  writeFileSync(FILE, bytes)
}
