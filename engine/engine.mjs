// crisp engine: the WhatsApp side of the app. Runs in the bundled Node.js and talks to the app
// over stdin/stdout, one JSON object per line.
//   app → engine: {"id":1,"cmd":"state"}            engine → app: {"id":1,"ok":true,"result":{...}}
//   engine → app events (no id): {"event":"pairingCode","code":"ABCD-EFGH"}
// Everything is stored under $HOME (the app's private files dir).
import makeWASocket, {
  DisconnectReason, Browsers, jidNormalizedUser, fetchLatestBaileysVersion, fetchLatestWaWebVersion,
  ALL_WA_PATCH_NAMES, generateWAMessage, getMediaKeys, getWAUploadToServer
} from 'baileys'
import pino from 'pino'
import fs from 'node:fs'
import path from 'node:path'
import crypto from 'node:crypto'
import https from 'node:https'
import readline from 'node:readline'
import { streamable } from './mp4.mjs'
import { UserError, applyBook, sweepBook, fromPrivacy, viewers, freshStatusKey } from './audience.mjs'
import { readJson, writeJson, sealFolder, useVaultAuthState, setKey } from './vault.mjs'

const HOME = path.join(process.env.HOME, 'wa')
const AUTH = path.join(HOME, 'auth')
const BOOK = path.join(HOME, 'address_book.json')      // the phone's address book, see audience.mjs
const BOOK_SYNC = path.join(HOME, 'address_book_sync.json')  // when WhatsApp last sent us all of it
const OLD_CONTACTS = path.join(HOME, 'contacts.json')  // held everyone you ever chatted with, no longer kept
const PRIVACY = path.join(HOME, 'status_privacy.json')
const POSTS = path.join(HOME, 'posts.json')
const SENT = path.join(HOME, 'sent.json')          // when each status went out, for the hourly limit
// Stay well inside normal use so WhatsApp has no reason to see Lumi as a bot.
const MAX_PER_HOUR = 15
// Statuses we sent in the last day, so Baileys can resend one when a viewer's phone asks again (getMessage).
const SENT_MSGS = path.join(HOME, 'sent_msgs.json')
const DAY = 25 * 3600000
const keepSent = (id, message) => {
  const all = readJson(SENT_MSGS, {}), now = Date.now()
  for (const k in all) if (now - all[k].at > DAY) delete all[k]
  all[id] = { at: now, message }
  writeJson(SENT_MSGS, all)
}
const getMessage = async (key) => key.fromMe ? readJson(SENT_MSGS, {})[key.id]?.message : undefined
// Retry counts live outside the socket so they survive reconnects and stop resend loops.
const retryCounts = new Map()
const msgRetryCounterCache = {
  get: (k) => retryCounts.get(k), set: (k, v) => { retryCounts.set(k, v) },
  del: (k) => { retryCounts.delete(k) }, flushAll: () => retryCounts.clear(),
}
let retryMs = 5000                                  // reconnect wait, doubles on each failure up to 5 minutes
fs.mkdirSync(AUTH, { recursive: true })
// Baileys keeps a key file per incoming message (for reactions/polls). crisp only posts, so drop old ones.
function pruneAuth() {
  const cutoff = Date.now() - 3 * 24 * 3600_000
  for (const f of fs.readdirSync(AUTH)) {
    if (!f.startsWith('message-secret-')) continue
    try { const p = path.join(AUTH, f); if (fs.statSync(p).mtimeMs < cutoff) fs.unlinkSync(p) } catch {}
  }
}
try { pruneAuth() } catch {}
setInterval(() => { try { pruneAuth() } catch {} }, 6 * 3600_000).unref()

const logger = pino({ level: process.env.CRISP_DEBUG ? 'debug' : 'silent' }, pino.destination(2))
const send = (o) => process.stdout.write(JSON.stringify(o) + '\n')
const event = (name, data = {}) => send({ event: name, ...data })
const note = (...a) => process.stderr.write(`[lumi ${new Date().toISOString()}] ${a.join(' ')}\n`)
const sleep = (ms) => new Promise(r => setTimeout(r, ms))

// ---------------- slowing down ----------------
// When WhatsApp says it's getting too much (429), Lumi leaves it alone: 5 minutes, doubling up to an hour if it happens
// again within a day. The wait is kept in a file, so reopening the app or tapping Post doesn't skip it.
const HOLD = path.join(HOME, 'hold.json')
const HOLD_MAX = 60 * 60_000
let holdTimer = null
const tooMuch = (e) => e?.output?.statusCode === 429 || e?.data === 429 || /rate-overlimit/i.test(e?.message || '')
function holdLeft() {
  const left = (readJson(HOLD, {}).until || 0) - Date.now()
  return left > 0 && left <= HOLD_MAX ? left : 0      // longer than possible: the phone's clock was moved back
}
function slowDown() {
  if (holdLeft()) return
  const h = readJson(HOLD, {})
  const n = h.until && Math.abs(Date.now() - h.until) < 24 * 3600_000 ? h.n + 1 : 1
  writeJson(HOLD, { until: Date.now() + Math.min(5 * 60_000 * 2 ** (n - 1), HOLD_MAX), n })
  note('WhatsApp said slow down, waiting', Math.round(holdLeft() / 60_000), 'min')
}
const slowError = () => new UserError('WhatsApp asked us to slow down · try again in {n} min', { n: Math.max(1, Math.ceil(holdLeft() / 60_000)) })
// Asking for pairing codes over and over is a quick way to get refused, so a few per 10 minutes is the most.
const CODES = path.join(HOME, 'codes.json')
const CODES_MAX = 4, CODES_WINDOW = 10 * 60_000
function countCode() {
  const now = Date.now(), recent = readJson(CODES, []).filter(t => t <= now && now - t < CODES_WINDOW)
  if (recent.length >= CODES_MAX) {
    throw new UserError('Too many codes for now · try again in {n} min', { n: Math.max(1, Math.ceil((recent[0] + CODES_WINDOW - now) / 60_000)) })
  }
  writeJson(CODES, [...recent, now])
}
function retryAfterHold() {
  clearTimeout(holdTimer)
  if (wantOnline && isLinked()) holdTimer = setTimeout(() => { if (wantOnline) connect().catch(() => {}) }, holdLeft() + 5000 + Math.random() * 25_000)
}

// ---------------- connection ----------------
const jobs = new Map()   // posts in flight, by the app's ticket, so Cancel can stop one
// Each upload gets its own connection, so Cancel can cut it off mid-way instead of waiting for the whole file.
// Once stopped it also refuses new connections, so Baileys can't move on and retry the next upload server.
class UploadAgent extends https.Agent {
  stop() { this.stopped = true; this.destroy() }
  createConnection(...a) { if (this.stopped) throw new Error('Cancelled.'); return super.createConnection(...a) }
}
let sock = null, ready = null, pairPhone = null, wantOnline = false, gen = 0, abortConnect = null
const myNumber = () => (sock?.user?.id || readJson(path.join(AUTH, 'creds.json'), {}).me?.id || '').split(/[:@]/)[0] || null
// 'registered' is set as soon as a pairing code is requested; 'account' only once WhatsApp confirms the link.
const isLinked = () => { const c = readJson(path.join(AUTH, 'creds.json'), {}); return !!(c.registered && c.account) }
// A new login starts clean: no keys, and no address book or privacy setting from an account that was here before.
const resetAuth = () => {
  fs.rmSync(AUTH, { recursive: true, force: true }); fs.mkdirSync(AUTH, { recursive: true })
  for (const f of [BOOK, BOOK_SYNC, PRIVACY, OLD_CONTACTS]) fs.rmSync(f, { force: true })
}

// A status deleted in WhatsApp itself comes back to linked devices as a revoke. But the phone
// doesn't know who a Lumi status went to, so its delete only hides it on the phone: viewers
// keep seeing it. So Lumi finishes the job, sending the real delete to everyone it posted to,
// and only then drops it from Your posts. If that fails it stays listed, deletable from Lumi.
const finishing = new Set()
function watchDeletes(s) {
  const drop = async (id) => {
    if (!id || finishing.has(id)) return            // each revoke arrives as both an upsert and an update
    const p = loadPosts().find(x => x.id === id)
    if (!p) return                                  // not ours, or already deleted from Lumi
    finishing.add(id)
    try {
      await s.sendMessage('status@broadcast', { delete: { remoteJid: 'status@broadcast', fromMe: true, id } }, { statusJidList: p.jids })
      writeJson(POSTS, loadPosts().filter(x => x.id !== id)); event('postsChanged')
    } catch (e) { process.stderr.write('finish delete: ' + (e?.stack || e) + '\n')
    } finally { finishing.delete(id) }
  }
  s.ev.on('messages.upsert', ({ messages }) => {
    for (const m of messages) {
      const pm = m.message?.protocolMessage
      if (pm && pm.type === 0) drop(pm.key?.id)                        // 0 = REVOKE
    }
  })
  s.ev.on('messages.update', (ups) => {
    for (const { key, update } of ups) if (update?.messageStubType === 1 || update?.message === null) drop(key?.id)  // 1 = REVOKE
  })
}

// Keeps the address book as WhatsApp syncs it (see audience.mjs). Baileys can fold an address book change into a history
// sync contact with the same id, so both events are read. Contacts without the address book mark are ignored.
let listed = null       // what a running full resync has gone through so far
function trackContacts(s) {
  fs.rmSync(OLD_CONTACTS, { force: true })
  const add = (list) => {
    if (!list?.some(c => c.addressBook)) return
    const book = readJson(BOOK, {})
    if (applyBook(book, list, listed)) writeJson(BOOK, book)
  }
  s.ev.on('contacts.upsert', add)
  s.ev.on('messaging-history.set', ({ contacts }) => add(contacts))
  s.ev.on('settings.update', (u) => { if (u.setting === 'statusPrivacy') writeJson(PRIVACY, u.value) })
}

// Set after WhatsApp refuses our version (405): from then on the version comes from WhatsApp itself.
let askWhatsApp = false
async function connect() {
  if (ready) return ready
  wantOnline = true
  if (holdLeft()) { event('connection', { state: 'offline' }); retryAfterHold(); throw slowError() }
  const myGen = ++gen
  ready = (async () => {
    const { state, saveCreds } = await useVaultAuthState(AUTH)
    let version
    try { ({ version } = await (askWhatsApp ? fetchLatestWaWebVersion() : fetchLatestBaileysVersion())) } catch {}
    return await new Promise((resolve, reject) => {
      abortConnect = reject
      let asked = false
      const start = () => {
        const s = makeWASocket({
          auth: state, logger, version, browser: ['Lumi', 'Chrome', '1.0'],
          markOnlineOnConnect: false, syncFullHistory: false, generateHighQualityLinkPreview: false,
          getMessage, msgRetryCounterCache
        })
        sock = s
        s.ev.on('creds.update', saveCreds)
        trackContacts(s)
        watchDeletes(s)
        s.ev.on('connection.update', async (u) => {
          if (myGen !== gen) return
          if (u.qr && !pairPhone) {           // WhatsApp doesn't know this device: it isn't linked (any more)
            gen++; try { s.end(undefined) } catch {}
            sock = null; ready = null; resetAuth()
            event('connection', { state: 'loggedOut' })
            return reject(new UserError('This phone isn\'t linked yet. Link it again.'))
          }
          if (pairPhone && !asked && (u.qr || u.connection === 'connecting')) {
            asked = true
            await sleep(1500)
            try {
              const code = await s.requestPairingCode(pairPhone)
              event('pairingCode', { code: code.match(/.{1,4}/g).join('-') })
            } catch (e) {
              if (tooMuch(e)) { slowDown(); return reject(slowError()) }
              reject(new UserError('Couldn\'t get a pairing code. Check the number and try again.'))
            }
          }
          note('connection.update', JSON.stringify({ c: u.connection, qr: !!u.qr, code: u.lastDisconnect?.error?.output?.statusCode }))
          if (u.connection === 'open') { retryMs = 5000; event('connection', { state: 'online', me: myNumber() }); resolve(s) }
          if (u.connection === 'connecting') event('connection', { state: 'connecting' })
          if (u.connection === 'close') {
            const code = u.lastDisconnect?.error?.output?.statusCode
            sock = null
            if (code === DisconnectReason.restartRequired) return start()
            ready = null
            if (code === DisconnectReason.loggedOut) {
              resetAuth()
              event('connection', { state: 'loggedOut' })
              return reject(new UserError('This phone was unlinked from WhatsApp. Link it again.'))
            }
            event('connection', { state: 'offline' })
            if (code === 429) { slowDown(); reject(slowError()); return retryAfterHold() }
            if (code === 405 && !askWhatsApp) {              // our version is too old: one more try with the current one
              askWhatsApp = true
              return connect().then(resolve, reject)
            }
            // 403: WhatsApp refused this account. 405: too old. 440: another session took over. 411: device mismatch. Retrying would only hammer it.
            const stop = {
              403: 'WhatsApp refused this account. Open WhatsApp and check that it works normally first.',
              405: 'This version of Lumi is too old for WhatsApp. Please update Lumi.',
              [DisconnectReason.connectionReplaced]: 'WhatsApp closed this connection. Open Lumi again in a while.',
              [DisconnectReason.multideviceMismatch]: 'WhatsApp closed this connection. Open Lumi again in a while.',
            }[code]
            if (stop) return reject(new UserError(stop))
            reject(new UserError('Couldn\'t reach WhatsApp. Check your internet and try again.'))
            if (wantOnline && isLinked()) { setTimeout(() => { if (wantOnline) connect().catch(() => {}) }, retryMs); retryMs = Math.min(retryMs * 2, 300000) }
          }
        })
      }
      start()
    })
  })()
  ready.catch(() => { ready = null })
  return ready
}

// ---------------- settings: address book + status privacy ----------------
const resetAppStateVersions = () => { for (const f of fs.readdirSync(AUTH)) if (f.startsWith('app-state-sync-version')) fs.unlinkSync(path.join(AUTH, f)) }
let refreshing = Promise.resolve()
// One at a time. A full resync goes through the whole address book, and two at once would mix up what each one listed.
const refreshSettings = (full = false) => { const run = refreshing.catch(() => {}).then(() => refreshNow(full)); refreshing = run; return run }
async function refreshNow(full) {
  note('refresh: connecting'); const s = await connect(); note('refresh: connected, resync full=' + full)
  const sync = async (all) => {
    const names = all ? ALL_WA_PATCH_NAMES : ['critical_unblock_low', 'regular_high']
    if (all) { resetAppStateVersions(); listed = new Set() }
    const done = await s.resyncAppState(names, all) || {}
    await sleep(1200)                    // Baileys hands the changes over just after the resync
    if (!all) return
    // Only a resync that finished went through the whole address book, so only then can an entry it didn't list be dropped.
    const finished = names.every(n => done[n]), book = readJson(BOOK, {})
    if (finished && listed.size) sweepBook(book, listed)
    writeJson(BOOK, book)
    writeJson(BOOK_SYNC, { ...readJson(BOOK_SYNC, {}), tried: Date.now(), ...(finished && { full: Date.now() }) })
    note('refresh: full resync finished=' + finished)
  }
  try { await sync(full) }
  catch (e) { if (tooMuch(e)) throw e; await sync(true) }
  finally { listed = null }
  note('refresh: done, privacy file', fs.existsSync(PRIVACY))
}

/** A full resync now and then also catches contacts that were deleted without us hearing about it. Retried after 30 min. */
const bookIsOld = () => { const b = readJson(BOOK_SYNC, {}); return Date.now() - (b.full || 0) > 7 * 86_400_000 && Date.now() - (b.tried || 0) > 1_800_000 }
async function audience({ refresh = true } = {}) {
  const first = !fs.existsSync(BOOK)     // also the first time after updating from a Lumi without an address book
  if (refresh || first) await refreshSettings(first || bookIsOld())
  const s = await connect()
  const book = readJson(BOOK, {}), a = fromPrivacy(readJson(PRIVACY, null), book), map = s.signalRepository.lidMapping
  let list
  try {
    // WhatsApp never shows a status to someone you blocked, so Lumi doesn't either.
    const blocked = await s.fetchBlocklist()
    list = await viewers({ jids: a.jids, except: a.except, blocked, mine: [s.user.id, s.user.lid], pairs: Object.values(book),
      lidsFor: async (pns) => ((await map.getLIDsForPNs(pns, { useUSync: true })) || []).map(m => [m.pn, m.lid]),
      pnsFor: async (lids) => ((await map.getPNsForLIDs(lids)) || []).map(m => [m.lid, m.pn]) })
  } catch (e) {
    if (tooMuch(e)) throw e
    note('audience: ' + String(e?.stack || e)); throw new UserError('Couldn\'t work out who can see your status. Not posting, to be safe.')
  }
  const me = jidNormalizedUser(s.user.lid || s.user.id)
  return { kind: a.kind, title: a.title, emoji: a.emoji || '', count: list.length, jids: [me, ...list] }
}

// ---------------- media ----------------
// Phones play status videos while downloading only with this index (HMAC of each 64 KiB chunk).
// The chunks run over the whole uploaded file, so the 10 byte MAC that Baileys puts at its end counts too.
// Without it the last chunk fails its check on the viewer's phone.
async function streamingSidecar(file, mediaKey) {
  const { iv, cipherKey, macKey } = await getMediaKeys(mediaKey, 'video')
  const c = crypto.createCipheriv('aes-256-cbc', cipherKey, iv)
  const parts = [iv, c.update(fs.readFileSync(file)), c.final()]
  const mac = crypto.createHmac('sha256', macKey)
  for (const p of parts) mac.update(p)
  const enc = Buffer.concat([...parts, mac.digest().subarray(0, 10)])
  const out = []
  for (let i = 0; i < enc.length; i += 65536) out.push(crypto.createHmac('sha256', macKey).update(enc.subarray(i, i + 65536 + 16)).digest().subarray(0, 10))
  return Buffer.concat(out)
}

// ---------------- commands ----------------
const loadPosts = () => readJson(POSTS, [])
const sentLastHour = () => readJson(SENT, []).filter(t => t > Date.now() - 3600000)
/** Throws if [count] more videos shouldn't go out right now. */
function checkPace(count) {
  if (holdLeft()) throw slowError()
  if (sentLastHour().length + count > MAX_PER_HOUR) {
    throw new UserError('You\'ve posted a lot in the last hour. Give it a little while so WhatsApp doesn\'t flag your account.')
  }
}
// One video part, uploaded and ready to send to `to` (a status or the user's own chat). Null if Cancel won.
async function makePart(s, f, caption, job, stopped, to) {
  let file = f.path
  const fixed = file + '.fast.mp4'
  if (streamable(file, fixed)) file = fixed
  const done = () => { if (file === fixed) fs.rmSync(fixed, { force: true }) }
  job.agent = new UploadAgent({ keepAlive: false })
  const upload = getWAUploadToServer({ customUploadHosts: [], fetchAgent: job.agent, logger, options: {} }, s.refreshMediaConn)
  const making = generateWAMessage(to, {
    video: { url: file }, mimetype: 'video/mp4',
    caption: caption || undefined,
    jpegThumbnail: f.thumb ? fs.readFileSync(f.thumb) : undefined
  }, { userJid: s.user.id, upload, logger, mediaUploadTimeoutMs: 120000 })
  making.catch(() => {})                       // if Cancel wins below, this fails on its own a moment later
  const msg = await Promise.race([making, stopped])
  job.agent = null
  if (job.stop) { done(); return null }
  const vm = msg.message.videoMessage
  vm.streamingSidecar = await streamingSidecar(file, vm.mediaKey)
  if (f.width) { vm.width = f.width; vm.height = f.height }
  if (f.seconds) vm.seconds = Math.round(f.seconds)
  // Last chance to stop: the upload is done, but nothing has been sent to anyone for this part yet.
  if (job.stop) { done(); return null }
  return { msg, size: fs.statSync(file).size, done }
}

const commands = {
  // rest: posting is paused, so say what's known without connecting
  async state({ rest } = {}) {
    const linked = isLinked()
    if (linked && !rest) connect().catch(() => {})
    return { linked, online: !!sock?.user, me: linked ? myNumber() : null, posts: loadPosts().length }
  },
  // Asked before a video is converted, so nobody waits for that only to be told no.
  async canPost({ count }) { checkPace(count || 1); return { ok: true } },
  // Disconnects and stays quiet until something needs WhatsApp again.
  async rest() {
    wantOnline = false; clearTimeout(holdTimer); gen++
    try { sock?.end(undefined) } catch {}
    sock = null; ready = null
    abortConnect?.(new UserError('Cancelled.')); abortConnect = null
    event('connection', { state: 'offline' })
    return { ok: true }
  },
  async link({ phone }) {
    if (holdLeft()) throw slowError()
    if (isLinked()) throw new UserError('Already linked.')
    if (sock || ready) { gen++; try { sock?.end(undefined) } catch {} ; sock = null; ready = null }
    resetAuth()                        // start every link attempt from a clean slate
    pairPhone = String(phone || '').replace(/\D/g, '')
    if (pairPhone.length < 8) throw new UserError('Enter your full number with country code.')
    countCode()
    await connect()
    pairPhone = null
    event('linked')
    await sleep(8000)                    // let WhatsApp hand over its sync keys
    await refreshSettings(true)
    event('synced')
    return { ok: true }
  },
  // Stops a pairing in progress (wrong number, changed mind).
  async cancelLink() {
    if (isLinked()) return { ok: true }
    gen++; pairPhone = null
    try { sock?.end(undefined) } catch {}
    sock = null; ready = null
    abortConnect?.(new UserError('Cancelled.')); abortConnect = null
    resetAuth()
    return { ok: true }
  },
  async audience() {
    const a = await audience()
    return { kind: a.kind, title: a.title, emoji: a.emoji, count: a.count }
  },
  // files: [{path, thumb, width, height, seconds}], expectCount: what the button showed
  async post({ files, caption, expectCount, ticket }) {
    let wake; const stopped = new Promise(r => { wake = r })
    const job = { stop: false, agent: null, wake }; if (ticket) jobs.set(ticket, job)
    try {
    const s = await connect()
    const ids = []
    if (job.stop) return { cancelled: true, ids }
    event('stage', { stage: 'audience' })
    const a = await audience()
    if (a.count !== expectCount) return { audienceChanged: true, title: a.title, emoji: a.emoji, count: a.count }
    if (!a.count) throw new UserError('Nobody can see your status with your current privacy setting.')
    checkPace(files.length)
    await freshStatusKey(s.authState.keys, [s.user.id, s.user.lid])   // only the people this one is for can open it
    const sent = sentLastHour()
    for (const [i, f] of files.entries()) {
      if (i > 0) await sleep(2000 + Math.random() * 2000)   // a short human pause between parts
      if (job.stop) return { cancelled: true, ids }
      event('stage', { stage: 'upload', part: i + 1, parts: files.length })
      const part = await makePart(s, f, i === 0 ? caption : null, job, stopped, 'status@broadcast')
      if (!part) return { cancelled: true, ids }
      const { msg } = part
      event('stage', { stage: 'send', part: i + 1, parts: files.length })
      await s.relayMessage('status@broadcast', msg.message, { messageId: msg.key.id, statusJidList: a.jids })
      keepSent(msg.key.id, msg.message)
      const posts = loadPosts()
      posts.push({ id: msg.key.id, at: Date.now(), title: a.title, emoji: a.emoji, count: a.count, size: part.size,
        width: f.width, height: f.height, fps: f.fps, seconds: f.seconds, thumb: f.thumbKeep || null, jids: a.jids })
      writeJson(POSTS, posts)
      sent.push(Date.now()); writeJson(SENT, sent)
      part.done()
      ids.push(msg.key.id)
    }
    return { ids, count: a.count, title: a.title }
    } finally { if (ticket) jobs.delete(ticket) }
  },
  // The other way to post: the video lands untouched in the user's own Message yourself chat, and
  // they forward it to their status in WhatsApp, where WhatsApp's own picker decides who sees it.
  async sendToChat({ files, caption, ticket }) {
    let wake; const stopped = new Promise(r => { wake = r })
    const job = { stop: false, agent: null, wake }; if (ticket) jobs.set(ticket, job)
    try {
      const s = await connect()
      const me = jidNormalizedUser(s.user.id), ids = []
      if (job.stop) return { cancelled: true, ids }
      checkPace(files.length)
      const sent = sentLastHour()
      for (const [i, f] of files.entries()) {
        if (i > 0) await sleep(2000 + Math.random() * 2000)   // a short human pause between parts
        if (job.stop) return { cancelled: true, ids }
        event('stage', { stage: 'upload', part: i + 1, parts: files.length })
        const part = await makePart(s, f, i === 0 ? caption : null, job, stopped, me)
        if (!part) return { cancelled: true, ids }
        event('stage', { stage: 'send', part: i + 1, parts: files.length })
        await s.relayMessage(me, part.msg.message, { messageId: part.msg.key.id })
        keepSent(part.msg.key.id, part.msg.message)
        sent.push(Date.now()); writeJson(SENT, sent)
        part.done()
        ids.push(part.msg.key.id)
      }
      return { ids }
    } finally { if (ticket) jobs.delete(ticket) }
  },
  // The app's Cancel button. Too late once a part is being sent, so the app hides it then.
  async cancelPost({ ticket }) { const j = jobs.get(ticket); if (j) { j.stop = true; j.agent?.stop(); j.wake() } return { ok: !!j } },
  async posts() {
    return loadPosts().reverse().map(({ jids, ...p }) => p)
  },
  // A status posted from here can only be removed from here: the phone app doesn't know who received it.
  async delete({ id }) {
    const s = await connect()
    const posts = loadPosts(); const p = posts.find(x => x.id === id)
    if (!p) throw new UserError('That post is already gone.')
    await s.sendMessage('status@broadcast', { delete: { remoteJid: 'status@broadcast', fromMe: true, id } }, { statusJidList: p.jids })
    writeJson(POSTS, posts.filter(x => x.id !== id))
    return { ok: true }
  },
  async logout() {
    wantOnline = false
    // Tell WhatsApp if we can, but never let a bad connection keep the login on this phone.
    if (isLinked()) await Promise.race([connect().then(s => s.logout()).catch(() => {}), sleep(15_000)])
    wantOnline = false; gen++
    try { sock?.end(undefined) } catch {}
    const hold = holdLeft() ? readJson(HOLD, null) : null, codes = readJson(CODES, [])      // unlinking doesn't skip the waits
    fs.rmSync(HOME, { recursive: true, force: true }); fs.mkdirSync(AUTH, { recursive: true })
    if (hold) writeJson(HOLD, hold)
    if (codes.length) writeJson(CODES, codes)
    sock = null; ready = null
    return { ok: true }
  }
}

let inited = false
readline.createInterface({ input: process.stdin }).on('line', async (line) => {
  let req; try { req = JSON.parse(line) } catch { return }
  // First message from the app carries the vault key. Set it, migrate any plain files, then signal ready.
  if (req.cmd === 'init') {
    if (!inited) {
      inited = true
      setKey(req.key)
      try { sealFolder(AUTH); sealFolder(HOME) } catch (e) { process.stderr.write('seal: ' + (e?.stack || e) + '\n') }
      event('ready', { node: process.version })
    }
    return
  }
  const fn = commands[req.cmd]
  if (!fn) return send({ id: req.id, ok: false, error: 'Unknown command' })
  try { send({ id: req.id, ok: true, result: await fn(req.args || {}) }) }
  catch (err) {
    let e = err
    if (!(e instanceof UserError) && tooMuch(e)) { slowDown(); note(String(e?.stack || e)); e = slowError() }
    logger.error(e)
    process.stderr.write(String(e?.stack || e) + '\n')
    send({ id: req.id, ok: false, args: e.args, error: e instanceof UserError ? e.message : 'Something went wrong: ' + (e?.message || e) })
  }
})
process.stdin.on('end', () => process.exit(0))
process.on('unhandledRejection', (e) => process.stderr.write('unhandled: ' + (e?.stack || e) + '\n'))
