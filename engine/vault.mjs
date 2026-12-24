// Encrypts everything Lumi stores (the WhatsApp session, contacts, posts) with a key the app
// keeps in Android's hardware Keystore. Files written before encryption are read as plain JSON
// once and encrypted on the spot.
import fs from 'node:fs'
import fsp from 'node:fs/promises'
import path from 'node:path'
import crypto from 'node:crypto'
import { BufferJSON, initAuthCreds, proto } from 'baileys'

// The key arrives over stdin as the first message from the app, not through the environment, so it
// never lands in /proc/<pid>/environ where root could read it for the life of the process.
let KEY = null
export const setKey = (hex) => { KEY = hex ? Buffer.from(hex, 'hex') : null }
const TAG = 'c1:'

export const seal = (text) => {
  if (!KEY) return text
  const iv = crypto.randomBytes(12), c = crypto.createCipheriv('aes-256-gcm', KEY, iv)
  const ct = Buffer.concat([c.update(text, 'utf8'), c.final()])
  return TAG + Buffer.concat([iv, c.getAuthTag(), ct]).toString('base64')
}
// Returns the plain text, or null if the file can't be opened with this key.
export const open = (raw) => {
  if (!raw.startsWith(TAG)) return raw
  if (!KEY) return null
  try {
    const b = Buffer.from(raw.slice(TAG.length), 'base64')
    const d = crypto.createDecipheriv('aes-256-gcm', KEY, b.subarray(0, 12))
    d.setAuthTag(b.subarray(12, 28))
    return Buffer.concat([d.update(b.subarray(28)), d.final()]).toString('utf8')
  } catch { return null }
}
const writeAtomic = (f, text) => { fs.writeFileSync(f + '.tmp', seal(text)); fs.renameSync(f + '.tmp', f) }

export const readJson = (f, def) => {
  try { const t = open(fs.readFileSync(f, 'utf8')); return t == null ? def : JSON.parse(t, BufferJSON.reviver) } catch { return def }
}
export const writeJson = (f, v) => writeAtomic(f, JSON.stringify(v, BufferJSON.replacer))

/** Encrypts any plain files left from before. Run once at start. */
export const sealFolder = (dir) => {
  if (!KEY) return
  for (const name of fs.readdirSync(dir)) {
    const f = path.join(dir, name)
    if (!name.endsWith('.json') || !fs.statSync(f).isFile()) continue
    const raw = fs.readFileSync(f, 'utf8')
    if (!raw.startsWith(TAG)) writeAtomic(f, raw)
  }
}

const fixName = (f) => f.replace(/\//g, '__').replace(/\\/g, '__').replace(/:/g, '-')

/** Same layout as Baileys' useMultiFileAuthState, but every file is encrypted. */
export const useVaultAuthState = async (folder) => {
  await fsp.mkdir(folder, { recursive: true })
  const locks = new Map()
  const locked = async (key, fn) => {
    const prev = locks.get(key) || Promise.resolve()
    const run = prev.then(fn, fn), tail = run.catch(() => {})
    locks.set(key, tail)
    try { return await run } finally { if (locks.get(key) === tail) locks.delete(key) }
  }
  const file = (n) => path.join(folder, fixName(n))
  const read = (n) => locked(n, async () => readJson(file(n), null))
  const write = (n, v) => locked(n, async () => writeJson(file(n), v))
  const remove = (n) => locked(n, async () => { await fsp.unlink(file(n)).catch(() => {}) })
  const creds = (await read('creds.json')) || initAuthCreds()
  return {
    state: {
      creds,
      keys: {
        get: async (type, ids) => {
          const out = {}
          await Promise.all(ids.map(async (id) => {
            let v = await read(`${type}-${id}.json`)
            if (type === 'app-state-sync-key' && v) v = proto.Message.AppStateSyncKeyData.fromObject(v)
            if (v != null) out[id] = v
          }))
          return out
        },
        set: async (data) => {
          for (const type in data) for (const id in data[type]) {
            const v = data[type][id], n = `${type}-${id}.json`
            await (v ? write(n, v) : remove(n))
          }
        },
        clear: async () => {
          for (const f of await fsp.readdir(folder)) if (f !== 'creds.json' && f.endsWith('.json')) await fsp.unlink(path.join(folder, f)).catch(() => {})
        }
      }
    },
    saveCreds: () => write('creds.json', creds)
  }
}
