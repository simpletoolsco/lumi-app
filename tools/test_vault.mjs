// Checks the encryption of Lumi's files with a made-up login: a login saved by 2.6 or older has to keep working,
// nothing may stay readable on disk, and a wrong key must never open it. Needs no network and no real login.
//   node tools/test_vault.mjs
import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import crypto from 'node:crypto'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import readline from 'node:readline'
import { fileURLToPath, pathToFileURL } from 'node:url'

const ENGINE = process.argv[2] || path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'engine')
const from = (p) => import(pathToFileURL(path.join(ENGINE, p)))
const { useVaultAuthState, setKey, readJson, open } = await from('vault.mjs')
const { useMultiFileAuthState, BufferJSON, proto } = await from('node_modules/baileys/lib/index.js')

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'lumi-vault-')), wa = path.join(tmp, 'wa'), auth = path.join(wa, 'auth')
const plain = (v) => JSON.parse(JSON.stringify(v, BufferJSON.replacer))     // keys load in any order, so compare contents
const files = (d) => fs.readdirSync(d).filter(f => f.endsWith('.json')).map(f => path.join(d, f))

/** Starts the real engine the way the app does, asks for the posts list, and stops it. */
const runEngine = (key) => new Promise((resolve, reject) => {
  const p = spawn(process.execPath, [path.join(ENGINE, 'engine.mjs')], { env: { ...process.env, HOME: tmp }, stdio: ['pipe', 'pipe', 'pipe'] })
  const out = [], timer = setTimeout(() => { p.kill(); reject(new Error('the engine did not answer: ' + err)) }, 30_000); let err = ''
  p.stderr.on('data', d => { err += d })
  readline.createInterface({ input: p.stdout }).on('line', l => {
    const o = JSON.parse(l); out.push(o)
    if (o.event === 'ready') p.stdin.write(JSON.stringify({ id: 1, cmd: 'posts' }) + '\n')
    if (o.id === 1) p.stdin.end()
  })
  p.on('exit', () => { clearTimeout(timer); resolve({ out, err }) })
  p.stdin.write(JSON.stringify({ cmd: 'init', key }) + '\n')
})

try {
  // A login the way 2.6 saved it: Baileys' own plain files
  const old = await useMultiFileAuthState(auth)
  old.state.creds.me = { id: '1000:1@s.whatsapp.net', name: 'Test' }
  await old.saveCreds()
  const session = crypto.randomBytes(80), syncKey = { keyData: crypto.randomBytes(32), timestamp: 5 }
  await old.state.keys.set({
    session: { '1001.0': session, '9001_1.0': session },
    'pre-key': { 7: { public: crypto.randomBytes(32), private: crypto.randomBytes(32) } },
    'sender-key': { 'status@broadcast::1000::0': crypto.randomBytes(40) },
    'app-state-sync-key': { 'AA/b+c=': proto.Message.AppStateSyncKeyData.fromObject(syncKey) },
  })
  const ids = { session: ['1001.0', '9001_1.0'], 'pre-key': ['7'], 'sender-key': ['status@broadcast::1000::0'], 'app-state-sync-key': ['AA/b+c='] }
  const all = async (s) => { const o = {}; for (const t in ids) o[t] = await s.keys.get(t, ids[t]); return plain(o) }
  const credsBefore = plain(old.state.creds), keysBefore = await all(old.state)
  const posts = [{ id: 'X1', caption: 'hello', at: 1 }]
  fs.writeFileSync(path.join(wa, 'posts.json'), JSON.stringify(posts))
  const count = files(auth).length + files(wa).length
  assert(files(auth).every(f => fs.readFileSync(f, 'utf8').startsWith('{') || fs.readFileSync(f, 'utf8').startsWith('"')), 'starts out plain')

  // First start after the update
  const key = crypto.randomBytes(32).toString('hex')
  const first = await runEngine(key)
  assert(first.out.some(o => o.event === 'ready'), 'engine starts')
  assert(!/seal:/.test(first.err), first.err)
  assert.deepEqual(first.out.find(o => o.id === 1)?.result?.map(p => p.id), ['X1'], 'old posts are still listed')

  // Everything is encrypted now, and nothing went missing
  const now = [...files(auth), ...files(wa)]
  assert.equal(now.length, count, 'same files as before')
  for (const f of now) assert(fs.readFileSync(f, 'utf8').startsWith('c1:'), path.basename(f) + ' is still readable')
  assert(!fs.readdirSync(auth).some(f => f.endsWith('.tmp')), 'no leftovers')

  // The login is the same one, so nobody has to link again
  setKey(key)
  const { state } = await useVaultAuthState(auth)
  assert.deepEqual(plain(state.creds), credsBefore, 'same login')
  assert.deepEqual(await all(state), keysBefore, 'same keys')

  // A second start changes nothing
  const before = now.map(f => fs.readFileSync(f, 'utf8'))
  await runEngine(key)
  assert.deepEqual(now.map(f => fs.readFileSync(f, 'utf8')), before, 'a second start leaves the files alone')

  // The wrong key, or a changed file, opens nothing
  setKey(crypto.randomBytes(32).toString('hex'))
  assert.equal(readJson(path.join(auth, 'creds.json'), null), null, 'wrong key')
  setKey(key)
  const raw = Buffer.from(before[0].slice(3), 'base64'); raw[raw.length - 1] ^= 1
  assert.equal(open('c1:' + raw.toString('base64')), null, 'changed file')
  console.log(`vault ok: ${count} old files encrypted, same login and keys after, a wrong key opens nothing`)
} finally { fs.rmSync(tmp, { recursive: true, force: true }) }
