// Who gets a status, worked out the way WhatsApp does it. Kept apart from engine.mjs so it can be tested on its own:
// node tools/test_audience.mjs
//
// "My contacts" is the phone's address book, exactly as WhatsApp syncs it. The history sync also gives a name to every
// chat, saved or not, and to people who only reached you by username. Lumi used to count anyone with a name as a contact,
// so they got statuses WhatsApp would never send them. Now only address book entries count. tools/patch_baileys.py marks
// them: addressBook 'saved' or 'removed', and addressBookId, the entry's id in the address book. No names are kept.
import { jidDecode, jidNormalizedUser } from 'baileys'
import { senderKeyId } from 'libsignal'

/** A problem to show the person. [args] fill the {placeholders} once the app has translated the text. */
export class UserError extends Error { constructor(m, args) { super(m); this.args = args } }

const isLid = (j) => /@(hosted\.)?lid$/.test(j)
const isPn = (j) => /@(s\.whatsapp\.net|hosted)$/.test(j)
const norm = (j) => jidNormalizedUser(j)

/**
 * Applies the address book changes in [list] (contacts from Baileys) to [book], a map of address book id to {pn, lid}.
 * [listed] collects the ids a full resync goes through. True if the book changed.
 */
export function applyBook(book, list, listed) {
  let dirty = false
  for (const c of list || []) {
    const id = c?.addressBookId
    if (!id || !c.addressBook) continue
    if (c.addressBook === 'removed') {
      if (id in book) { delete book[id]; dirty = true }
      listed?.delete(id)
      continue
    }
    const old = book[id] || {}
    const pn = c.phoneNumber || (isPn(id) ? id : null), lid = c.lid || (isLid(id) ? id : null)
    book[id] = { pn: pn ? norm(pn) : old.pn, lid: lid ? norm(lid) : old.lid }
    listed?.add(id)
    dirty = true
  }
  return dirty
}

/** Drops the entries a finished full resync no longer has. True if the book changed. */
export function sweepBook(book, listed) {
  let dirty = false
  for (const id of Object.keys(book)) if (!listed.has(id)) { delete book[id]; dirty = true }
  return dirty
}

const MODES = { 0: 'allow', 1: 'deny', 2: 'contacts', 3: 'close', 4: 'custom',
  ALLOW_LIST: 'allow', DENY_LIST: 'deny', CONTACTS: 'contacts', CLOSE_FRIENDS: 'close', CUSTOM_LIST: 'custom' }

/**
 * Who the status privacy setting [sp] sends to, with [book] as "My contacts", and who "My contacts except" leaves out.
 * The same rules as WhatsApp Web: Close friends and custom lists send to the selected list, Close friends first if there
 * are more, and to the people in the setting itself if it has no lists. Only [mode] counts, WhatsApp doesn't use [modes].
 */
export function fromPrivacy(sp, book) {
  if (!sp) throw new UserError('Your status privacy hasn\'t synced yet. Try again in a moment.')
  const mode = MODES[sp.mode]
  if (!mode) throw new UserError('Unknown status privacy setting. Not posting, to be safe.')
  if (mode === 'allow') return { kind: 'allow', title: 'Only share with', jids: sp.userJid || [], except: [] }
  if (mode === 'close' || mode === 'custom') {
    const lists = (sp.customLists || []).filter(l => l.listId), on = lists.filter(l => l.isSelected)
    const list = on.find(l => l.listId === 'close_friends') || on[0]
    const close = list ? list.listId === 'close_friends' : mode === 'close'
    return { kind: close ? 'close' : 'custom', title: list?.name || (close ? 'Close friends' : 'Custom list'),
      emoji: list?.emoji || (close ? '\u2B50' : ''), jids: (lists.length ? list?.userJid : sp.userJid) || [], except: [] }
  }
  const jids = Object.values(book).map(x => x.pn || x.lid).filter(Boolean)
  if (!jids.length) throw new UserError('Your contacts haven\'t synced yet. Try again in a moment.')
  const except = mode === 'deny' ? (sp.userJid || []) : []
  return { kind: mode, title: except.length ? 'My contacts except' : 'My contacts', jids, except }
}

/**
 * The final list, each person once and as a LID where they have one. Never you, never the except list, never anyone you
 * blocked. The same person can be written as a phone number or as a LID, so both are matched. When someone who must be
 * left out is only known in one form, people only known in the other form could be them, so they are left out too.
 *
 * [pairs] are known {pn, lid} pairs. [lidsFor] (numbers) and [pnsFor] (LIDs) look up the other form of the rest and
 * return [[from, to], ...]. If a lookup fails it throws, and nothing gets posted.
 */
export async function viewers({ jids, except = [], blocked = [], mine = [], pairs = [], lidsFor, pnsFor }) {
  const lidOf = new Map(), pnOf = new Map()
  const pair = (pn, lid) => { if (pn && lid) { lidOf.set(norm(pn), norm(lid)); pnOf.set(norm(lid), norm(pn)) } }
  const other = (j) => isLid(j) ? pnOf.get(j) : lidOf.get(j)
  const clean = (list) => [...new Set((list || []).filter(Boolean).map(norm).filter(j => isPn(j) || isLid(j)))]   // people only, lists can hold groups
  for (const { pn, lid } of pairs) pair(pn, lid)

  const send = clean(jids), out = clean([...except, ...blocked]), me = clean(mine)
  const all = [...new Set([...send, ...out, ...me])].filter(j => !other(j))
  const numbers = all.filter(isPn), lids = all.filter(isLid)
  if (numbers.length) for (const [pn, lid] of await lidsFor(numbers)) pair(pn, lid)
  if (lids.length) for (const [lid, pn] of await pnsFor(lids)) pair(pn, lid)

  const never = new Set()
  for (const j of [...me, ...out]) { never.add(j); if (other(j)) never.add(other(j)) }
  const unknown = out.filter(j => !other(j)), lidOnly = unknown.some(isLid), pnOnly = unknown.some(j => !isLid(j))

  const list = new Set()
  for (const j of send) {
    const o = other(j)
    if (never.has(j) || (o && never.has(o))) continue
    if (!o && (isLid(j) ? pnOnly : lidOnly)) continue
    list.add(isLid(j) ? j : (o || j))
  }
  return [...list]
}

/**
 * Gives the next status its own encryption key, which goes out to everyone it's for, like with a first post. Baileys keeps
 * one key for all statuses, so someone who got an earlier one but isn't in the audience any more would still hold it.
 * WhatsApp changes the key when that happens. [keys] is the login's key store and [mine] your own jids.
 */
export const freshStatusKey = (keys, mine) => keys.set({ 'sender-key': Object.fromEntries(mine.filter(Boolean).map(j => {
  const { user, device, domainType } = jidDecode(j)
  return [senderKeyId('status@broadcast', { name: domainType ? `${user}_${domainType}` : user, deviceId: device || 0 }), null]
})) })
