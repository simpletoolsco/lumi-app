import fs from 'node:fs'

// Moves the MP4 index (moov) in front of the video data so viewers don't get stuck loading.
export function faststart(src, dst) {
  const fd = fs.openSync(src, 'r'); const size = fs.fstatSync(fd).size
  const atoms = []; const h = Buffer.alloc(16)
  for (let pos = 0; pos < size;) {
    fs.readSync(fd, h, 0, 16, pos)
    let len = h.readUInt32BE(0); const type = h.toString('latin1', 4, 8)
    if (len === 1) len = Number(h.readBigUInt64BE(8)); else if (len === 0) len = size - pos
    if (len < 8) break
    atoms.push({ type, pos, len }); pos += len
  }
  const mi = atoms.findIndex(a => a.type === 'moov'), di = atoms.findIndex(a => a.type === 'mdat')
  if (mi < 0 || di < 0 || mi < di) { fs.closeSync(fd); return false }
  const m = atoms[mi]; const moov = Buffer.alloc(m.len); fs.readSync(fd, moov, 0, m.len, m.pos)
  const shift = m.len
  const walk = (b, start, end) => {
    for (let p = start; p + 8 <= end;) {
      const len = b.readUInt32BE(p), type = b.toString('latin1', p + 4, p + 8)
      if (len < 8) return
      if (['moov', 'trak', 'mdia', 'minf', 'stbl', 'edts', 'dinf', 'mvex'].includes(type)) walk(b, p + 8, p + len)
      else if (type === 'stco') { const n = b.readUInt32BE(p + 12); for (let i = 0; i < n; i++) { const o = p + 16 + i * 4; b.writeUInt32BE(b.readUInt32BE(o) + shift, o) } }
      else if (type === 'co64') { const n = b.readUInt32BE(p + 12); for (let i = 0; i < n; i++) { const o = p + 16 + i * 8; b.writeBigUInt64BE(b.readBigUInt64BE(o) + BigInt(shift), o) } }
      p += len
    }
  }
  walk(moov, 8, moov.length)
  const out = fs.openSync(dst, 'w'); const buf = Buffer.alloc(1 << 20)
  const copy = (pos, len) => { while (len > 0) { const n = fs.readSync(fd, buf, 0, Math.min(buf.length, len), pos); fs.writeSync(out, buf, 0, n); pos += n; len -= n } }
  for (const a of atoms.slice(0, di)) if (a !== m) copy(a.pos, a.len)
  fs.writeSync(out, moov)
  for (const a of atoms.slice(di)) if (a !== m) copy(a.pos, a.len)
  fs.closeSync(out); fs.closeSync(fd); return true
}

// ---------------- picture and sound side by side ----------------
// Some editing apps write all the sound after all the picture. A viewer then has to download nearly the
// whole file before it can start. This puts them side by side again without changing a single frame or sound.
const BOXES = ['moov', 'trak', 'mdia', 'minf', 'stbl']
const kids = (b, start, end) => {
  const out = []
  for (let p = start; p + 8 <= end;) {
    const len = b.readUInt32BE(p); if (len < 8 || p + len > end) return null
    out.push({ type: b.toString('latin1', p + 4, p + 8), p, len }); p += len
  }
  return out
}
const find = (b, box, ...path) => path.reduce((at, t) => at && (kids(b, at.p + 8, at.p + at.len) || []).find(k => k.type === t), box)

/** Every sample of one track: where it is, how big, and when it plays. Null if the track uses something unusual. */
function samples(b, trak) {
  const stbl = find(b, trak, 'mdia', 'minf', 'stbl'), mdhd = find(b, trak, 'mdia', 'mdhd'), hdlr = find(b, trak, 'mdia', 'hdlr')
  if (!stbl || !mdhd || !hdlr) return null
  const [stts, stsc, stsz, stco, co64, saio] = ['stts', 'stsc', 'stsz', 'stco', 'co64', 'saio'].map(t => find(b, stbl, t))
  if (!stts || !stsc || !stsz || !(stco || co64) || saio) return null
  const u = o => b.readUInt32BE(o), scale = u(mdhd.p + (b[mdhd.p + 8] ? 28 : 20)); if (!scale) return null
  const n = u(stsz.p + 16), fixed = u(stsz.p + 12), size = new Float64Array(n), at = new Float64Array(n), time = new Float64Array(n), desc = new Uint32Array(n)
  for (let i = 0; i < n; i++) size[i] = fixed || u(stsz.p + 20 + i * 4)
  let i = 0, t = 0
  for (let k = 0; k < u(stts.p + 12); k++) for (let c = u(stts.p + 16 + k * 8), d = u(stts.p + 20 + k * 8); c > 0 && i < n; c--) { time[i++] = t / scale; t += d }
  if (i < n) return null
  const box = stco || co64, chunks = u(box.p + 12), runs = u(stsc.p + 12); i = 0
  for (let c = 0, r = 0; c < chunks && i < n; c++) {
    while (r + 1 < runs && u(stsc.p + 16 + (r + 1) * 12) <= c + 1) r++
    let o = stco ? u(box.p + 16 + c * 4) : Number(b.readBigUInt64BE(box.p + 16 + c * 8))
    for (let k = u(stsc.p + 20 + r * 12); k > 0 && i < n; k--) { at[i] = o; desc[i] = u(stsc.p + 24 + r * 12); o += size[i]; i++ }
  }
  return i < n ? null : { n, size, at, time, desc, stbl, kind: b.toString('latin1', hdlr.p + 16, hdlr.p + 20) }
}

/** How many seconds further a viewer must have downloaded than what they're watching, at worst. */
function wait(tracks) {
  const all = []
  for (const t of tracks) if (t.kind === 'vide' || t.kind === 'soun') for (let i = 0; i < t.n; i++) all.push([t.time[i], t.at[i], t.size[i]])
  if (!all.length) return 0
  all.sort((x, y) => x[0] - y[0])
  const first = all.reduce((m, x) => Math.min(m, x[1]), Infinity), end = all[all.length - 1][0]
  let sum = 0, far = 0, worst = 0
  for (const x of all) sum += x[2]
  if (!end || !sum) return 0
  let seen = 0
  for (const x of all) { seen += x[2]; far = Math.max(far, x[1] + x[2] - first); worst = Math.max(worst, far - seen) }
  return worst / (sum / end)
}

const MAX_WAIT = 3       // phones write about a second at a time
/** Writes [src] to [dst] with picture and sound side by side. False if the file is already fine or too unusual to touch. */
export function sideBySide(src, dst) {
  const fd = fs.openSync(src, 'r')
  try {
    const size = fs.fstatSync(fd).size, h = Buffer.alloc(16), tops = []
    for (let pos = 0; pos + 8 <= size;) {
      fs.readSync(fd, h, 0, 16, pos)
      let len = h.readUInt32BE(0); const type = h.toString('latin1', 4, 8)
      if (len === 1) len = Number(h.readBigUInt64BE(8)); else if (len === 0) len = size - pos
      if (len < 8) return false
      tops.push({ type, pos, len }); pos += len
    }
    const one = t => tops.filter(a => a.type === t), m = one('moov')[0], f = one('ftyp')[0]
    if (!m || !f || one('moov').length > 1 || one('moof').length || m.len > 64 << 20) return false
    const moov = Buffer.alloc(m.len); fs.readSync(fd, moov, 0, m.len, m.pos)
    const top = kids(moov, 8, m.len); if (!top || top.some(k => k.type === 'mvex')) return false
    const traks = top.filter(k => k.type === 'trak'), tracks = traks.map(t => samples(moov, t))
    if (tracks.some(t => !t) || wait(tracks) < MAX_WAIT) return false

    // Half second chunks, ordered by when they play
    const chunks = []
    tracks.forEach((t, k) => {
      t.chunks = []
      for (let i = 0; i < t.n;) {
        const c = { k, from: i, time: t.time[i], bytes: 0 }
        while (i < t.n && t.desc[i] === t.desc[c.from] && (i === c.from || t.time[i] - c.time < 0.5)) c.bytes += t.size[i++]
        c.to = i; t.chunks.push(c); chunks.push(c)
      }
    })
    chunks.sort((x, y) => x.time - y.time || x.k - y.k)
    const total = chunks.reduce((s, c) => s + c.bytes, 0), wide = total + m.len * 2 > 0xf0000000
    const box = (type, ...parts) => { const b = Buffer.concat([Buffer.alloc(8), ...parts]); b.writeUInt32BE(b.length, 0); b.write(type, 4, 'latin1'); return b }
    const tables = t => {
      const runs = []
      t.chunks.forEach((c, i) => { const n = c.to - c.from, d = t.desc[c.from], l = runs[runs.length - 1]; if (!l || l[1] !== n || l[2] !== d) runs.push([i + 1, n, d]) })
      const sc = Buffer.alloc(8 + runs.length * 12); sc.writeUInt32BE(runs.length, 4); runs.forEach((r, i) => r.forEach((v, j) => sc.writeUInt32BE(v, 8 + i * 12 + j * 4)))
      const w = wide ? 8 : 4, co = Buffer.alloc(8 + t.chunks.length * w); co.writeUInt32BE(t.chunks.length, 4)
      t.chunks.forEach((c, i) => wide ? co.writeBigUInt64BE(BigInt(c.out || 0), 8 + i * 8) : co.writeUInt32BE(c.out || 0, 8 + i * 4))
      return { stsc: box('stsc', sc), co: box(wide ? 'co64' : 'stco', co) }
    }
    const build = (b, at, t) => box(at.type, ...kids(b, at.p + 8, at.p + at.len).map(k => {
      if (k.type === 'trak') return build(b, k, tracks[traks.findIndex(x => x.p === k.p)])
      if (t && k.type === 'stsc') return tables(t).stsc
      if (t && (k.type === 'stco' || k.type === 'co64')) return tables(t).co
      return BOXES.includes(k.type) ? build(b, k, t) : b.subarray(k.p, k.p + k.len)
    }))
    const root = { type: 'moov', p: 0, len: m.len }
    const head = wide ? 16 : 8
    let pos = f.len + build(moov, root).length + head      // its size doesn't depend on the positions inside
    for (const c of chunks) { c.out = pos; pos += c.bytes }

    const out = fs.openSync(dst, 'w'); const buf = Buffer.alloc(1 << 20)
    try {
      const copy = (p, len) => { while (len > 0) { const n = fs.readSync(fd, buf, 0, Math.min(buf.length, len), p); if (!n) throw new Error('short file'); fs.writeSync(out, buf, 0, n); p += n; len -= n } }
      copy(f.pos, f.len); fs.writeSync(out, build(moov, root))
      const md = Buffer.alloc(head); md.write('mdat', 4, 'latin1')
      if (wide) { md.writeUInt32BE(1, 0); md.writeBigUInt64BE(BigInt(total + 16), 8) } else md.writeUInt32BE(total + 8, 0)
      fs.writeSync(out, md)
      for (const c of chunks) {
        const t = tracks[c.k]
        for (let i = c.from; i < c.to;) { const p = t.at[i]; let len = 0; while (i < c.to && t.at[i] === p + len) len += t.size[i++]; if (len) copy(p, len) }
      }
    } finally { fs.closeSync(out) }
    return true
  } finally { fs.closeSync(fd) }
}

/** Makes [src] ready to be watched while it downloads. True if [dst] was written and should be used instead. */
export function streamable(src, dst) {
  try { if (sideBySide(src, dst)) return true } catch { fs.rmSync(dst, { force: true }) }   // never stop a post over this
  return faststart(src, dst)
}
