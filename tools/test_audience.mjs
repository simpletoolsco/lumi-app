// Checks who a status goes to, with made-up people going through Baileys' own sync code. Posts nothing, needs no login.
//   node tools/test_audience.mjs
import assert from 'node:assert/strict'
import path from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const ENGINE = process.argv[2] || path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'engine')   // or a built one
const from = (p) => import(pathToFileURL(path.join(ENGINE, p)))
const { applyBook, sweepBook, fromPrivacy, viewers, freshStatusKey, UserError } = await from('audience.mjs')
const { processSyncAction } = await from('node_modules/baileys/lib/Utils/chat-utils.js')
const { makeEventBuffer } = await from('node_modules/baileys/lib/Utils/event-buffer.js')
const { makeLibSignalRepository } = await from('node_modules/baileys/lib/Signal/libsignal.js')
const { addTransactionCapability, initAuthCreds } = await from('node_modules/baileys/lib/Utils/auth-utils.js')
const { proto } = await from('node_modules/protococktail/index.js')
const { SET, REMOVE } = proto.SyncdMutation.SyncdOperation

const logger = { trace() {}, debug() {}, info() {}, warn() {}, error() {}, child() { return logger } }
const pn = (n) => n + '@s.whatsapp.net', lid = (n) => n + '@lid'
const me = { id: pn(1000), lid: lid(9000) }
const people = {
  friend: { pn: pn(1001), lid: lid(9001) },          // saved, on WhatsApp
  chatOnly: { pn: pn(1002), lid: lid(9002) },        // chatted, never saved
  username: { lid: lid(9003) },                      // reached you by username, never saved
  deleted: { pn: pn(1004), lid: lid(9004) },         // was saved, deleted from the address book
  savedUser: { lid: lid(9005) },                     // saved by username
  blocked: { pn: pn(1006), lid: lid(9006) },         // saved, but blocked
  except: { pn: pn(1007), lid: lid(9007) },          // saved, hidden from in "My contacts except"
  offline: { pn: pn(1008) },                         // saved, not on WhatsApp
}
const p = people
const contact = (id, action, operation = SET) => ({ syncAction: { value: { contactAction: action } }, index: ['contact', id], operation })
const lidContact = (id, action, operation = SET) => ({ syncAction: { value: { lidContactAction: action } }, index: ['lid_contact', id], operation })

/** Runs [work] with Baileys' event buffer, then hands the engine's two events to the address book, like trackContacts does. */
function sync(book, listed, work) {
  const ev = makeEventBuffer(logger), got = []
  ev.on('contacts.upsert', (list) => got.push(list))
  ev.on('messaging-history.set', ({ contacts }) => got.push(contacts))
  ev.buffer(); work(ev); ev.flush(true)
  for (const list of got) applyBook(book, list, listed)
  return got.flat()
}
const mutation = (ev, m) => processSyncAction(m, ev, me, undefined, logger)

// 1. Right after linking: the chat history (every chat gets a name) and the address book arrive together.
const book = {}, listed = new Set()
const events = sync(book, listed, (ev) => {
  ev.emit('messaging-history.set', { chats: [], messages: [], contacts: [
    { id: p.friend.pn, lid: p.friend.lid, name: 'Friend' }, { id: p.chatOnly.pn, lid: p.chatOnly.lid, name: 'Chat only' },
    { id: p.username.lid, name: 'someuser', username: 'someuser' }, { id: p.deleted.pn, lid: p.deleted.lid, name: 'Deleted' },
    { id: lid(9013), lid: lid(9013), name: 'LID given', username: 'b' }, { id: lid(9023), phoneNumber: pn(1023), name: 'Number given', username: 'c' }
  ], isLatest: true })
  mutation(ev, contact(p.friend.pn, { fullName: 'Friend', lidJid: p.friend.lid }))
  mutation(ev, contact(p.deleted.pn, { fullName: 'Deleted' }))
  mutation(ev, contact(p.deleted.pn, {}, REMOVE))
  mutation(ev, lidContact(p.savedUser.lid, { fullName: 'Saved user' }))
  mutation(ev, contact(p.blocked.pn, { fullName: 'Blocked', lidJid: p.blocked.lid }))
  mutation(ev, contact(p.except.pn, { fullName: 'Except' }))       // the address book doesn't know this one's LID
  mutation(ev, contact(p.offline.pn, { fullName: 'Offline' }))
})
assert.ok(events.some(c => c.id === p.friend.pn && c.addressBook === 'saved'), 'the friend carries the address book mark')
assert.deepEqual(Object.keys(book).sort(), [p.friend.pn, p.savedUser.lid, p.blocked.pn, p.except.pn, p.offline.pn].sort(), 'only the address book is saved')

// 2. A delete that WhatsApp sends without the contact's details still takes the contact out.
const gone = { ...book, [p.chatOnly.pn]: { pn: p.chatOnly.pn } }
sync(gone, null, (ev) => processSyncAction({ syncAction: { value: null }, index: ['contact', p.chatOnly.pn], operation: REMOVE }, ev, me, undefined, logger))
assert.ok(!(p.chatOnly.pn in gone), 'a deleted contact leaves the address book')
sync(gone, null, (ev) => processSyncAction({ syncAction: { value: null }, index: ['lid_contact', p.savedUser.lid], operation: REMOVE }, ev, me, undefined, logger))
assert.ok(!(p.savedUser.lid in gone) && p.friend.pn in gone, 'a deleted username contact leaves it too, the rest stay')

// 3. A finished full resync drops contacts deleted while Lumi wasn't looking, and keeps the rest.
const stale = { ...book, [pn(1099)]: { pn: pn(1099) } }
assert.ok(sweepBook(stale, new Set(Object.keys(book))) && !(pn(1099) in stale) && Object.keys(stale).length === Object.keys(book).length)

// 4. Who gets the status, per privacy setting.
const LIDS = { [p.friend.pn]: p.friend.lid, [p.blocked.pn]: p.blocked.lid, [p.except.pn]: p.except.lid, [me.id]: me.lid }
const lidsFor = async (pns) => pns.filter(j => LIDS[j]).map(j => [j, LIDS[j]])
const pnsFor = async (lids) => Object.entries(LIDS).filter(([, l]) => lids.includes(l)).map(([n, l]) => [l, n])
const send = async (privacy, extra = {}) => {
  const a = fromPrivacy(privacy, book)
  return (await viewers({ jids: a.jids, except: a.except, blocked: [p.blocked.lid], mine: [me.id, me.lid], pairs: Object.values(book), lidsFor, pnsFor, ...extra })).sort()
}
assert.deepEqual(await send({ mode: 2 }), [p.friend.lid, p.savedUser.lid, p.except.lid, p.offline.pn].sort(), 'My contacts')
assert.deepEqual(await send({ mode: 'DENY_LIST', userJid: [p.except.lid] }), [p.friend.lid, p.savedUser.lid, p.offline.pn].sort(), 'My contacts except, given as a LID')
assert.deepEqual(await send({ mode: 1, modes: [], userJid: [p.except.pn] }), [p.friend.lid, p.savedUser.lid, p.offline.pn].sort(), 'My contacts except, given as a number')
assert.deepEqual(await send({ mode: 0, userJid: [p.friend.pn, p.username.lid, p.blocked.pn] }), [p.friend.lid, p.username.lid], 'Only share with, minus blocked')
const close = (on, userJid) => ({ listId: 'close_friends', name: '', isSelected: on, userJid }), family = (on, userJid) => ({ listId: 'f1', name: 'Family', emoji: 'F', isSelected: on, userJid })
assert.deepEqual(await send({ mode: 'CUSTOM_LIST', customLists: [close(false, [p.offline.pn]), family(true, [p.friend.pn, '12345@g.us', p.blocked.lid])] }), [p.friend.lid], 'a custom list, people only, minus blocked')
assert.deepEqual(await send({ mode: 'CLOSE_FRIENDS', customLists: [close(true, [p.savedUser.lid]), family(false, [p.friend.lid])] }), [p.savedUser.lid], 'Close friends')
assert.deepEqual(await send({ mode: 4, customLists: [family(true, [p.friend.lid]), close(true, [p.savedUser.lid])] }), [p.savedUser.lid], 'two lists selected, Close friends wins like in WhatsApp')
assert.deepEqual(await send({ mode: 3, userJid: [p.friend.lid], customLists: [] }), [p.friend.lid], 'Close friends without lists')
assert.deepEqual(await send({ mode: 3, userJid: [p.friend.lid], customLists: [close(false, [p.friend.lid])] }), [], 'no list selected, nobody')
assert.deepEqual(await send({ mode: 0, modes: [2], userJid: [p.friend.lid] }), [p.friend.lid], 'only [mode] counts, like in WhatsApp')
assert.deepEqual([fromPrivacy({ mode: 3, userJid: [] }, book).title, fromPrivacy({ mode: 4, customLists: [family(true, [])] }, book).title], ['Close friends', 'Family'])
// Someone blocked who can't be matched to a number: a number without a LID could be them, so it's left out.
assert.deepEqual(await send({ mode: 2 }, { blocked: [lid(9999)] }), [p.friend.lid, p.savedUser.lid, p.except.lid, p.blocked.lid].sort(), 'unmatched blocked person')
await assert.rejects(send({ mode: 2 }, { lidsFor: async () => { throw new Error('offline') } }), /offline/, 'a failed lookup never posts')
assert.throws(() => fromPrivacy({ mode: 2 }, {}), UserError, 'no address book yet, no posting')
assert.throws(() => fromPrivacy(null, book), UserError)
assert.throws(() => fromPrivacy({ mode: 9 }, book), UserError, 'a setting Lumi does not know, no posting')
assert.throws(() => fromPrivacy({ modes: [2] }, book), UserError)

// 5. Every post has its own key, with the real encryption: someone from an earlier status can't open the next one.
const phone = () => {
  const data = {}
  const store = { get: async (t, ids) => Object.fromEntries(ids.map(id => [id, data[t]?.[id]])), set: async (all) => {
    for (const t in all) for (const id in all[t]) { data[t] ||= {}; if (all[t][id] == null) delete data[t][id]; else data[t][id] = all[t][id] } } }
  const keys = addTransactionCapability(store, logger, { maxCommitRetries: 1, delayBetweenTriesMs: 1 })
  return { keys, signal: makeLibSignalRepository({ creds: initAuthCreds(), keys }, logger) }
}
const S = 'status@broadcast', mine = [pn('1000:3'), lid('9000:3')], from9000 = mine[1]
const poster = phone(), before = phone(), after = phone()
const post = async (text) => poster.signal.encryptGroupMessage({ group: S, meId: from9000, data: Buffer.from(text) })
const give = (to, x) => to.signal.processSenderKeyDistributionMessage({ item: { groupId: S, axolotlSenderKeyDistributionMessage: x.senderKeyDistributionMessage }, authorJid: from9000 })
const open = async (who, x) => Buffer.from(await who.signal.decryptGroupMessage({ group: S, authorJid: from9000, msg: x.ciphertext })).toString()
const one = await post('one'); await give(before, one)
assert.equal(await open(before, one), 'one')
assert.equal(await open(before, await post('two')), 'two', 'without a new key, an old viewer still holds the key')
await freshStatusKey(poster.keys, mine)
assert.equal(await poster.signal.hasSenderKey({ group: S, meId: from9000 }), false)
const three = await post('three'); await give(after, three)
assert.equal(await open(after, three), 'three', 'the people it is for can open it')
await assert.rejects(open(before, three), 'an old viewer cannot')
console.log('audience ok: every privacy setting, only people WhatsApp would send it to, and a fresh key per post')
