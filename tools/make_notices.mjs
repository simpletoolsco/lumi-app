// Builds app/src/main/assets/licenses/notices.json: one entry per bundled component, with its
// license name, copyright holder and full license text (hard-wrapped lines joined into paragraphs).
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const root = path.join(path.dirname(fileURLToPath(import.meta.url)), '..')
const read = (p) => fs.readFileSync(p, 'utf8')

/** Joins hard-wrapped lines into paragraphs; keeps list items on their own lines. */
function tidy(text) {
  const paras = text.replace(/\r/g, '').replace(/^\s*"""\s*$/gm, '').split(/\n\s*\n/)
  return paras.map(p => {
    const lines = p.split('\n').map(l => l.trimEnd()).filter(l => l.trim())
    let out = ''
    for (const l of lines) {
      const listy = /^\s*([-*•]|\d+[.)]|[a-z][.)]|\([a-z0-9]+\))\s/i.test(l)
      out += out && !listy ? ' ' + l.trim() : (out ? '\n' : '') + l.trim()
    }
    return out
  }).filter(Boolean).join('\n\n')
}

const holder = (text) => {
  const m = text.match(/^\s*(?:Copyright|\(c\)|©)[^\n]*/im)
  return m ? m[0].replace(/^\s*(Copyright\s*)?(\(c\)|©)?\s*/i, '').replace(/All rights reserved\.?/i, '').trim().replace(/[.,]$/, '') : ''
}

/** Short, readable holder: no years, emails, links or brackets. */
const clean = (by) => (by || '').replace(/<[^>]*>/g, '').replace(/\([^)]*\)/g, '').replace(/https?:\S+/g, '')
  .replace(/\b(19|20)\d\d(\s*[-–]\s*((19|20)\d\d|present))?,?/gi, '').replace(/ and the .*$/i, '').replace(/ listed at.*$/i, '')
  .replace(/\s+/g, ' ').replace(/^[\s,]+|[\s,.]+$/g, '').replace(/^Mateo /, 'Matteo ')
const FIX = { long: 'Daniel Wirtz', '@hapi/boom': 'Sideway Inc and contributors', '@hapi/hoek': 'Sideway Inc and contributors', 'Cormorant Garamond': 'The Cormorant Project Authors', ICU: 'Unicode, Inc.', 'pino-abstract-transport': 'Matteo Collina and pino contributors', 'lru-cache': 'Isaac Z. Schlueter and contributors', 'baileys-core': 'João Lucas' }
/** License ids shown in words, without hyphens. */
const NAMES = { 'BSD-3-Clause': 'BSD 3 Clause', 'Apache-2.0': 'Apache 2.0', 'BlueOak-1.0.0': 'Blue Oak 1.0.0', '0BSD': 'Zero Clause BSD' }
const items = []
const add = (group, name, license, text, by) => items.push({ group, name, license, by: by ?? holder(text), text: tidy(text) })

// ---- engine: native libraries (from the Termux packages the binary came from)
const N = `${root}/tools/native_licenses`
add('Engine', 'Node.js', 'MIT', read(`${N}/nodejs-lts.txt`), 'Node.js contributors')
add('Engine', 'OpenSSL', 'Apache 2.0', read(`${N}/openssl.txt`), 'The OpenSSL Project Authors')
add('Engine', 'ICU', 'Unicode License v3',
  'ICU is licensed under the Unicode License v3. The full text is included in the Node.js license, in the section "ICU, located at deps/icu-small".',
  'Unicode, Inc.')
add('Engine', 'c-ares', 'MIT', read(`${N}/c-ares.txt`))
add('Engine', 'SQLite', 'Public domain', read(`${N}/libsqlite.txt`), 'D. Richard Hipp and contributors')
add('Engine', 'zlib', 'zlib License', read(`${N}/zlib.txt`), 'Jean-loup Gailly and Mark Adler')
add('Engine', 'LLVM libc++', 'Apache 2.0 with LLVM exception', read(`${N}/libc++.txt`), 'LLVM Project')

// ---- engine: JavaScript packages (one entry per package name)
const seen = new Map()
const walk = (d) => {
  for (const n of fs.readdirSync(d).sort()) {
    const q = path.join(d, n)
    if (n.startsWith('@')) { walk(q); continue }
    const pj = path.join(q, 'package.json'); if (!fs.existsSync(pj)) continue
    const j = JSON.parse(read(pj))
    if (!seen.has(j.name)) {
      const lf = fs.readdirSync(q).find(f => /^(licen[cs]e|copying)/i.test(f))
      const lic = typeof j.license === 'string' ? j.license : (j.license?.type || 'see text')
      const author = j.author?.name || (typeof j.author === 'string' ? j.author.replace(/\s*[<(].*$/, '') : '')
      const text = lf ? read(path.join(q, lf)) : `Licensed under the ${lic} license.`
      seen.set(j.name, { group: 'Engine packages', name: j.name, license: lic, by: holder(text) || author, text: tidy(text) })
    }
    if (fs.existsSync(path.join(q, 'node_modules'))) walk(path.join(q, 'node_modules'))
  }
}
walk(`${root}/engine/node_modules`)
items.push(...[...seen.values()].sort((a, b) => a.name.localeCompare(b.name)))

// ---- app libraries
const apache = read(`${root}/engine/node_modules/long/LICENSE`)
add('App', 'Jetpack Compose', 'Apache 2.0', apache, 'The Android Open Source Project')
add('App', 'AndroidX Media3', 'Apache 2.0', apache, 'The Android Open Source Project')
add('App', 'AndroidX Core, Activity, Lifecycle', 'Apache 2.0', apache, 'The Android Open Source Project')
add('App', 'Kotlin and kotlinx.coroutines', 'Apache 2.0', apache, 'JetBrains s.r.o. and Kotlin contributors')

// ---- fonts
const F = `${root}/fonts_src`
add('Fonts', 'Cormorant Garamond', 'SIL Open Font License 1.1', read(`${F}/OFL-CormorantGaramond.txt`))
add('Fonts', 'Jost', 'SIL Open Font License 1.1', read(`${F}/OFL-Jost.txt`))
add('Fonts', 'JetBrains Mono', 'SIL Open Font License 1.1',
  'Copyright 2020 The JetBrains Mono Project Authors (https://github.com/JetBrains/JetBrainsMono).\n\nThis Font Software is licensed under the SIL Open Font License, Version 1.1. The full license text is shown under Jost above; the terms are identical.')

const outDir = `${root}/app/src/main/assets/licenses`
fs.rmSync(outDir, { recursive: true, force: true }); fs.mkdirSync(outDir, { recursive: true })
for (const i of items) { i.by = FIX[i.name] || clean(i.by); i.license = NAMES[i.license] || i.license }
fs.writeFileSync(`${outDir}/notices.json`, JSON.stringify(items))
console.log(items.length, 'entries,', fs.statSync(`${outDir}/notices.json`).size, 'bytes')
for (const i of items) console.log(`${i.group} | ${i.name} | ${i.license} | ${i.by}`)
