// Draws a picture of every cosmetic into public/cosmetics/pictures.png, for the
// launcher and the game. Run after cosmetics.py:   node scripts/pictures.mjs
// Uses the launcher's own 3D code in an invisible Edge window.
import { spawn } from 'node:child_process'
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { build, preview } from 'vite'

const PORT = 9391
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

const outDir = 'node_modules/.pictures'
await build({ logLevel: 'error', build: { outDir, emptyOutDir: true, rolldownOptions: { input: 'scripts/pictures.html' } } })
const server = await preview({ logLevel: 'error', build: { outDir }, preview: { port: 5199 } })
const profile = mkdtempSync(join(tmpdir(), 'soul-pictures-'))
const edge = spawn('C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
  ['--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${profile}`, '--no-first-run', 'http://localhost:5199/scripts/pictures.html'], { stdio: 'ignore' })
let page
for (let i = 0; i < 40 && !page; i++) {
  await sleep(500)
  try { page = (await (await fetch(`http://127.0.0.1:${PORT}/json`)).json()).find((t) => t.type === 'page') } catch { /* still starting */ }
}
const ws = new WebSocket(page.webSocketDebuggerUrl)
await new Promise((r) => { ws.onopen = r })
const answer = new Promise((r) => { ws.onmessage = (m) => { const d = JSON.parse(m.data); if (d.id === 1) r(d.result) } })
await sleep(2500)
ws.send(JSON.stringify({ id: 1, method: 'Runtime.evaluate', params: { awaitPromise: true, returnByValue: true, expression: 'window.pictures()' } }))
const { result, exceptionDetails } = await answer
if (!result?.value) throw new Error(exceptionDetails?.exception?.description || 'no picture')
writeFileSync('public/cosmetics/pictures.png', Buffer.from(result.value.split(',')[1], 'base64'))
ws.close()
edge.kill()
server.httpServer.close()
rmSync(outDir, { recursive: true, force: true })
await sleep(800)
try { rmSync(profile, { recursive: true, force: true }) } catch { /* Edge still lets go of it */ }
console.log('public/cosmetics/pictures.png')
process.exit()
