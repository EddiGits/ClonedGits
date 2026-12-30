// node --test worker.test.mjs   (made-up keys only; Google is played by this file)
import test from 'node:test'
import assert from 'node:assert/strict'
import { createHash, createHmac, createDecipheriv, generateKeyPairSync, createVerify, randomBytes } from 'node:crypto'
import { copyFileSync } from 'node:fs'
copyFileSync(new URL('./worker.js', import.meta.url), '/tmp/sender-under-test.mjs')
const worker = await import('/tmp/sender-under-test.mjs')

const home = 'https://sender.example.workers.dev'
const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 })
const google = { type: 'service_account', client_email: 'popup@example.iam', project_id: 'example', private_key: privateKey.export({ type: 'pkcs8', format: 'pem' }), extra: 'x' }
const key = randomBytes(32).toString('base64url')
const mac = (use) => createHmac('sha256', Buffer.from(key, 'base64url')).update(use).digest()

class Store {
  m = new Map()
  async get(k) { return structuredClone(this.m.get(k)) }
  async put(k, v) { typeof k === 'string' ? this.m.set(k, structuredClone(v)) : Object.entries(k).forEach(([a, b]) => this.m.set(a, structuredClone(b))) }
  async delete(k) { [k].flat().forEach((x) => this.m.delete(x)) }
  async deleteAll() { this.m.clear() }
}
function start() {
  const store = new Store()
  const station = new worker.Station({ storage: store })
  const env = { STATION: { idFromName: (n) => n, get: () => station } }
  const sent = []
  let status = 200
  globalThis.fetch = async (url, o) => {
    if (url === 'https://oauth2.googleapis.com/token') {
      const [h, c, s] = new URLSearchParams(o.body).get('assertion').split('.')
      assert.ok(createVerify('RSA-SHA256').update(`${h}.${c}`).verify(publicKey, Buffer.from(s, 'base64url')))
      assert.equal(JSON.parse(Buffer.from(c, 'base64url')).scope, 'https://www.googleapis.com/auth/firebase.messaging')
      return Response.json({ access_token: 'pass', expires_in: 3600 })
    }
    assert.equal(url, 'https://fcm.googleapis.com/v1/projects/example/messages:send')
    assert.equal(o.headers.Authorization, 'Bearer pass')
    sent.push(JSON.parse(o.body).message)
    return new Response('{}', { status })
  }
  const ask = (path, o = {}) => worker.default.fetch(new Request(home + path, {
    method: o.method ?? (o.body === undefined ? 'GET' : 'POST'), redirect: 'manual',
    headers: { ...(o.key ? { Authorization: `Bearer ${o.key}` } : {}), ...(o.form ? { 'Content-Type': 'application/x-www-form-urlencoded' } : {}) },
    body: o.body === undefined ? undefined : typeof o.body === 'string' ? o.body : JSON.stringify(o.body),
  }), env)
  return { store, sent, ask, fail: (s) => (status = s), setUp: () => ask('/setup', { body: { key, google } }) }
}
function shown(message) {
  const all = Buffer.from(message.data.popup, 'base64url')
  const d = createDecipheriv('aes-256-gcm', mac('text'), all.subarray(0, 12))
  d.setAuthTag(all.subarray(-16))
  return JSON.parse(Buffer.concat([d.update(all.subarray(12, -16)), d.final()]))
}
const note = { from: 'Website build', title: 'Build finished', text: 'All tests passed', kind: 'done', link: 'https://claude.ai/code/session_example' }

test('a pop-up reaches Firebase encrypted, for the topic that only the phone knows', async () => {
  const s = start()
  assert.equal((await s.setUp()).status, 200)
  assert.equal((await s.ask('/send', { key, body: note })).status, 200)
  const [m] = s.sent
  assert.equal(m.topic, 'popup-' + mac('topic').toString('hex').slice(0, 40))
  assert.equal(m.android.priority, 'HIGH')
  assert.ok(!JSON.stringify(m).includes('Build'))
  const { at, ...rest } = shown(m)
  assert.deepEqual(rest, note)
  assert.ok(Math.abs(at - Date.now()) < 5000)
})

test('what is stored gives nothing away', async () => {
  const s = start()
  await s.setUp()
  await s.ask('/send', { key, body: note })
  const all = JSON.stringify([...s.store.m])
  for (const secret of [key, 'PRIVATE KEY', google.client_email, 'popup-', 'Build finished', mac('text').toString('base64url')]) assert.ok(!all.includes(secret), secret)
})

test('refuses everyone and everything else', async () => {
  const s = start()
  const other = randomBytes(32).toString('base64url')
  assert.equal((await s.ask('/send', { key, body: note })).status, 401)
  await s.setUp()
  assert.equal((await s.ask('/setup', { body: { key: other, google } })).status, 403)
  assert.equal((await s.ask('/setup', { method: 'DELETE', key: other })).status, 403)
  for (const k of [undefined, other, 'x']) assert.equal((await s.ask('/send', { key: k, body: note })).status, 401)
  for (const bad of [
    { ...note, title: '' }, { ...note, kind: 'other' }, { ...note, kind: 'toString' },
    { ...note, link: 'https://claude.ai.evil.example/x' }, { ...note, link: 'https://evil.example' }, { ...note, link: 'https://claude.ai@evil.example/' }, { ...note, topic: 'x' }, { title: 5, kind: 'done' },
    { ...note, text: 'x'.repeat(200_001) }, '[]', 'no',
  ]) assert.ok([400, 413].includes((await s.ask('/send', { key, body: bad })).status), JSON.stringify(bad).slice(0, 60))
  assert.equal((await s.ask('/')).status, 404)
  assert.equal((await s.ask('/send')).status, 405)
  assert.equal(s.sent.length, 0)
})

test('the longest pop-up still fits into a Firebase message', async () => {
  const s = start()
  await s.setUp()
  assert.equal((await s.ask('/send', { key, body: { from: 'அ'.repeat(50), title: 'அ'.repeat(90), text: 'அ'.repeat(5000), kind: 'question', link: 'https://claude.ai/' + 'a'.repeat(280) } })).status, 200)
  assert.ok(JSON.stringify(s.sent[0].data).length < 4096, String(JSON.stringify(s.sent[0].data).length))
  assert.equal([...shown(s.sent[0]).text].length, 400)
})

test('at most ten a minute', async () => {
  const s = start()
  await s.setUp()
  for (let i = 0; i < 10; i++) assert.equal((await s.ask('/send', { key, body: note })).status, 200)
  assert.equal((await s.ask('/send', { key, body: note })).status, 429)
  assert.equal(s.sent.length, 10)
})

test('says so when Firebase refuses, and forgets everything when asked', async () => {
  const s = start()
  await s.setUp()
  s.fail(404)
  assert.equal((await s.ask('/send', { key, body: note })).status, 502)
  assert.equal((await s.ask('/setup', { method: 'DELETE', key })).status, 200)
  assert.equal(s.store.m.size, 0)
})

async function signIn(s, over = {}) {
  const verifier = randomBytes(32).toString('base64url')
  const q = {
    client_id: 'claude', redirect_uri: 'https://claude.ai/api/mcp/auth_callback', state: 'st&"<', response_type: 'code', code_challenge_method: 'S256',
    code_challenge: createHash('sha256').update(verifier).digest('base64url'), ...over,
  }
  const page = await s.ask('/authorize?' + new URLSearchParams(q))
  const done = await s.ask('/authorize', { form: true, body: new URLSearchParams({ ...q, key: over.key ?? key }).toString() })
  const code = done.status === 302 ? new URL(done.headers.get('Location')).searchParams.get('code') : null
  const swap = (more = {}) => s.ask('/token', { form: true, body: new URLSearchParams({ grant_type: 'authorization_code', code, client_id: 'claude', redirect_uri: q.redirect_uri, code_verifier: verifier, ...more }).toString() })
  return { page, done, code, swap }
}

test('Claude finds the sign-in, signs in once and sends by its own key', async () => {
  const s = start()
  await s.setUp()
  const first = await s.ask('/mcp', { body: { jsonrpc: '2.0', id: 1, method: 'initialize' } })
  assert.equal(first.status, 401)
  const found = await (await s.ask(new URL(/resource_metadata="([^"]+)"/.exec(first.headers.get('WWW-Authenticate'))[1]).pathname)).json()
  assert.equal(found.resource, home + '/mcp')
  const meta = await (await s.ask('/.well-known/oauth-authorization-server')).json()
  assert.deepEqual(meta.code_challenge_methods_supported, ['S256'])
  assert.equal((await s.ask('/register', { body: { redirect_uris: ['https://claude.ai/api/mcp/auth_callback'] } })).status, 201)

  const { page, done, swap } = await signIn(s)
  const html = await page.text()
  assert.ok(html.includes('type="password"') && !html.includes('st&"<') && !html.includes(key))
  assert.equal(new URL(done.headers.get('Location')).searchParams.get('state'), 'st&"<')
  const { access_token: mine } = await (await swap()).json()
  assert.notEqual(mine, key)
  assert.equal((await swap()).status, 400, 'a code works once')

  const rpc = async (method, params) => (await s.ask('/mcp', { key: mine, body: { jsonrpc: '2.0', id: 1, method, params } })).json()
  assert.equal((await rpc('initialize', { protocolVersion: '2025-06-18' })).result.protocolVersion, '2025-06-18')
  assert.equal((await s.ask('/mcp', { key: mine, body: { jsonrpc: '2.0', method: 'notifications/initialized' } })).status, 202)
  assert.deepEqual((await rpc('tools/list')).result.tools.map((t) => t.name), ['show_popup', 'see_todo_list', 'change_todo_list'])
  assert.equal((await rpc('tools/call', { name: 'show_popup', arguments: { title: 'Which color?', kind: 'question' } })).result.isError, undefined)
  assert.deepEqual([shown(s.sent[0]).title, shown(s.sent[0]).kind], ['Which color?', 'question'])
  assert.equal((await rpc('tools/call', { name: 'show_popup', arguments: { title: 'x', kind: 'y' } })).result.isError, true)
  assert.equal((await rpc('nothing')).error.code, -32601)
  assert.ok(!JSON.stringify([...s.store.m]).includes(mine))
})

test('a sign-in that is not from Claude, or without the code, fails', async () => {
  const s = start()
  await s.setUp()
  assert.equal((await signIn(s, { redirect_uri: 'https://evil.example/api/mcp/auth_callback' })).done.status, 400)
  assert.equal((await signIn(s, { key: randomBytes(32).toString('base64url') })).done.status, 403)
  assert.equal((await signIn(s, { code_challenge_method: 'plain' })).done.status, 400)
  assert.equal((await s.ask('/register', { body: { redirect_uris: ['https://evil.example'] } })).status, 400)
  const { swap } = await signIn(s)
  assert.equal((await swap({ code_verifier: 'wrong' })).status, 400)
  assert.equal((await swap()).status, 400, 'and a wrong try uses the code up')
})

test('names a hook by its folder, and whoever gives no name', async () => {
  const s = start()
  await s.setUp()
  const names = [['/home/me/website', 'website'], ['C:\\Users\\me\\photo sorter\\', 'photo sorter'], ['Recipes / dinner', 'Recipes / dinner'], [undefined, 'Claude'], ['/', 'Claude']]
  for (const [from, name] of names) {
    await s.ask('/send', { key, body: { from, title: 'x', kind: 'done' } })
    assert.equal(shown(s.sent.at(-1)).from, name)
  }
})

/** The connector as Claude uses it, signed in. */
async function claude(s) {
  const { access_token: mine } = await (await (await signIn(s)).swap()).json()
  return async (name, args = {}) => (await (await s.ask('/mcp', { key: mine, body: { jsonrpc: '2.0', id: 1, method: 'tools/call', params: { name, arguments: args } } })).json()).result
}
const phone = async (s, ...changes) => (await (await s.ask('/list', { key, body: { changes, zone: 'Asia/Kolkata' } })).json()).items

test('the phone and Claude change one list', async () => {
  const s = start()
  await s.setUp()
  assert.deepEqual(await phone(s), [])
  await phone(s, { do: 'add', id: 'milk', title: 'Buy  milk\n' }, { do: 'add', id: 'bread', title: 'Buy bread' })
  assert.equal(s.sent.length, 0, 'the phone needs no message about its own changes')
  const ask = await claude(s)
  const seen = (await ask('see_todo_list')).content[0].text
  assert.ok(seen.includes('- milk: "Buy milk"') && seen.includes('Asia/Kolkata'), seen)
  const said = await ask('change_todo_list', { changes: [
    { do: 'add', title: 'Call the plumber', time: '2030-01-31T18:00:00+05:30', before: 'milk' }, { do: 'tick', id: 'milk' }, { do: 'edit', id: 'bread', title: 'Buy rye bread' },
  ] })
  assert.ok(!said.isError && said.content[0].text.includes('comes up 2030-01-31 18:00'), said.content[0].text)
  const [plumber, milk, bread] = await phone(s)
  assert.deepEqual([plumber.title, plumber.at, bread.title], ['Call the plumber', Date.parse('2030-01-31T12:30:00Z'), 'Buy rye bread'])
  assert.ok(milk.done > 0)
  assert.deepEqual([s.sent.length, s.sent[0].data, s.sent[0].android.priority], [1, { list: 'changed' }, 'NORMAL'])
  await phone(s, { do: 'move', id: 'bread', before: plumber.id }, { do: 'untick', id: 'milk' }, { do: 'edit', id: plumber.id, at: null }, { do: 'move', id: 'milk', before: null })
  assert.deepEqual(await phone(s), [{ id: 'bread', title: 'Buy rye bread' }, { id: plumber.id, title: 'Call the plumber' }, { id: 'milk', title: 'Buy milk' }])
})

test('the list is sealed, outlives a new connection of the same phone, and goes with a disconnect', async () => {
  const s = start()
  await s.setUp()
  await phone(s, { do: 'add', id: 'milk', title: 'Buy milk' })
  assert.ok(!JSON.stringify([...s.store.m]).includes('milk'))
  await s.setUp()
  assert.equal((await phone(s)).length, 1)
  assert.equal((await s.ask('/list', { key: randomBytes(32).toString('base64url'), body: { changes: [] } })).status, 401)
  await s.ask('/setup', { method: 'DELETE', key })
  assert.equal(s.store.m.size, 0)
})

test('changes sent twice count once, and one bad change of the phone holds up no other', async () => {
  const s = start()
  await s.setUp()
  const add = { do: 'add', id: 'milk', title: 'Buy milk' }
  assert.equal((await phone(s, add, add, { do: 'tick', id: 'gone' }, { do: 'x', id: 'milk' }, null, { do: 'add', id: 'bread', title: 'Bread' })).length, 2)
  assert.equal((await phone(s, { do: 'remove', id: 'milk' }, add)).length, 1)
  await Promise.all(Array.from({ length: 20 }, (_, i) => phone(s, { do: 'add', id: `item-${i}`, title: `Item ${i}` })))
  assert.equal((await phone(s)).length, 21, 'none is lost when many come at once')
})

test('Claude\u2019s changes are made together or not at all', async () => {
  const s = start()
  await s.setUp()
  await phone(s, { do: 'add', id: 'milk', title: 'Buy milk' })
  const ask = await claude(s)
  for (const bad of [
    { do: 'tick', id: 'none' }, { do: 'add', title: '' }, { do: 'add', title: 'x', time: 'tomorrow' }, { do: 'add', title: 'x', time: '2030-01-31T18:00:00' }, { do: 'edit', id: 'milk' },
    { do: 'remove' }, { do: 'add', title: 'x', before: 'none' }, { do: 'add', title: 'x', url: 'y' }, 5,
  ]) assert.equal((await ask('change_todo_list', { changes: [{ do: 'add', title: 'Good' }, bad] })).isError, true, JSON.stringify(bad))
  assert.equal((await ask('change_todo_list', {})).isError, true)
  assert.equal((await phone(s)).length, 1)
  s.fail(500)
  assert.equal((await ask('change_todo_list', { changes: [{ do: 'add', title: 'Soon', time: new Date(Date.now() + 3_600_000).toISOString() }] })).isError, undefined, 'the change stands without the message')
  assert.equal(s.sent.at(-1).android.priority, 'HIGH')
  assert.equal((await phone(s)).length, 2)
})

test('a full list takes the oldest done item off, and old done ones go by themselves', async () => {
  const s = start()
  await s.setUp()
  const day = 86_400_000
  await phone(s, ...Array.from({ length: 199 }, (_, i) => ({ do: 'add', id: `item-${i}`, title: '\u0b85'.repeat(300) })), { do: 'add', id: 'done', title: 'Done', done: Date.now() - day })
  const items = await phone(s, { do: 'add', id: 'one-more', title: 'One more' }, { do: 'add', id: 'too-many', title: 'Too many' })
  assert.deepEqual([items.length, items.at(-1).id, [...items[0].title].length], [200, 'one-more', 200])
  await phone(s, { do: 'tick', id: 'item-0', done: Date.now() - 31 * day })
  assert.equal((await phone(s)).length, 199)
})
