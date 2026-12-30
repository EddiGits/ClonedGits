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
  assert.equal((await rpc('tools/list')).result.tools[0].name, 'show_popup')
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
