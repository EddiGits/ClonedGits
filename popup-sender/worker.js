/**
 * Shows a pop-up in the owner's own Eddi Station, sent by any of their Claude sessions.
 *
 * Claude adds it as a connector (…/mcp) and signs in once with the code that the app copies. The
 * text is encrypted for the phone before it goes to Firebase. Nothing of it is kept or logged. What
 * is kept, the Google key included, is sealed with keys that only the phone and Claude hold, so
 * whoever reads the storage can do nothing with it.
 *
 * There is nothing to fill in here: the app sets it up, and the first phone that does owns it.
 * If that phone is lost, a new value for GENERATION starts afresh.
 */
const KINDS = { done: 'Done', waiting: 'Waiting', question: 'Needs an answer' }
const PER_MINUTE = 10
const PER_DAY = 150
const MAX_BODY = 200_000 // a hook sends the whole last answer along; only its beginning is used
const DAY = 86_400_000
const VERSIONS = ['2025-11-25', '2025-06-18', '2025-03-26']

const PATHS = new Set([
  '/setup', '/send', '/mcp', '/register', '/authorize', '/token', '/.well-known/oauth-authorization-server',
  '/.well-known/oauth-protected-resource', '/.well-known/oauth-protected-resource/mcp',
])

export default {
  async fetch(request, env) {
    if (!PATHS.has(new URL(request.url).pathname)) return new Response('Not found', { status: 404 })
    return env.STATION.get(env.STATION.idFromName(env.GENERATION || '1')).fetch(request)
  },
}

export class Station {
  constructor(state) {
    this.store = state.storage
    this.google = null
  }

  async fetch(request) {
    try {
      return await this.route(request)
    } catch (e) {
      return e instanceof Refusal ? json({ error: e.message }, e.status, e.headers) : json({ error: 'Something went wrong' }, 500)
    }
  }

  async route(request) {
    const { origin, pathname } = new URL(request.url)
    const is = (method, path) => request.method === method && pathname === path
    if (is('POST', '/setup')) return this.setUp(request)
    if (is('DELETE', '/setup')) return this.forget(request)
    if (is('POST', '/send')) {
      const box = await this.unlock(request, origin)
      await this.show(box, check(await body(request)))
      return json({ ok: true })
    }
    if (is('POST', '/mcp')) return this.mcp(request, origin)
    if (is('POST', '/register')) return register(await body(request))
    if (is('GET', '/authorize')) return page(await question(new URL(request.url).searchParams))
    if (is('POST', '/authorize')) return this.authorize(request, origin)
    if (is('POST', '/token')) return this.token(request)
    if (request.method === 'GET' && pathname.startsWith('/.well-known/oauth-protected-resource')) {
      return json({ resource: `${origin}/mcp`, authorization_servers: [origin], bearer_methods_supported: ['header'] })
    }
    if (is('GET', '/.well-known/oauth-authorization-server')) {
      return json({
        issuer: origin,
        authorization_endpoint: `${origin}/authorize`,
        token_endpoint: `${origin}/token`,
        registration_endpoint: `${origin}/register`,
        response_types_supported: ['code'],
        grant_types_supported: ['authorization_code'],
        code_challenge_methods_supported: ['S256'],
        token_endpoint_auth_methods_supported: ['none'],
        authorization_response_iss_parameter_supported: true,
      })
    }
    throw new Refusal(405, 'Not allowed')
  }

  /** From the app: its key, and Google's key that may only send messages. */
  async setUp(request) {
    const { key, google, ...rest } = await body(request)
    if (Object.keys(rest).length || typeof key !== 'string' || !/^[\w-]{43}$/.test(key)) throw new Refusal(400, 'Not understood')
    const g = google ?? {}
    if (![g.client_email, g.private_key, g.project_id].every((v) => typeof v === 'string' && v)) throw new Refusal(400, 'Not a Google key')
    const owner = await this.store.get('owner')
    if (owner && !same(owner, await digest(key))) throw new Refusal(403, 'Another phone has set this up')
    const box = {
      text: encode(await derive(key, 'text')),
      list: encode(await derive(key, 'list')), // for the to-do list to come, so that it needs no new sign-in
      topic: 'popup-' + hex(await derive(key, 'topic')).slice(0, 40),
      google: { client_email: g.client_email, private_key: g.private_key, project_id: g.project_id },
    }
    // Asks Google for its okay now, so that a wrong key shows here and not at the first pop-up.
    await this.access(box, true)
    // Sign-ins from before would still hold the old Google key.
    await this.store.deleteAll()
    await this.store.put({ owner: await digest(key), ['box ' + (await digest(key))]: await seal(key, box) })
    return json({ ok: true })
  }

  async forget(request) {
    const owner = await this.store.get('owner')
    if (owner && !same(owner, await digest(bearer(request)))) throw new Refusal(403, 'Another phone has set this up')
    await this.store.deleteAll()
    this.google = null
    return json({ ok: true })
  }

  /** What the key or a sign-in of Claude opens. */
  async unlock(request, origin) {
    const key = bearer(request)
    const sealed = key && (await this.store.get('box ' + (await digest(key))))
    if (!sealed) {
      throw new Refusal(401, 'Sign in first', {
        'WWW-Authenticate': `Bearer resource_metadata="${origin}/.well-known/oauth-protected-resource/mcp"`,
      })
    }
    return open(key, sealed)
  }

  async show(box, note) {
    const now = Date.now()
    const sent = ((await this.store.get('sent')) ?? []).filter((t) => t > now - DAY)
    if (sent.length >= PER_DAY || sent.filter((t) => t > now - 60_000).length >= PER_MINUTE) {
      throw new Refusal(429, 'Too many pop-ups; try again later')
    }
    await this.store.put('sent', [...sent, now])
    const popup = await encrypt(decode(box.text), JSON.stringify({ ...note, at: now }))
    const send = async (fresh) => fetch(`https://fcm.googleapis.com/v1/projects/${encodeURIComponent(box.google.project_id)}/messages:send`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${await this.access(box, fresh)}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ message: { topic: box.topic, data: { popup }, android: { priority: 'HIGH', ttl: '14400s' } } }),
    })
    let answer = await send(false)
    if (answer.status === 401) answer = await send(true)
    if (!answer.ok) throw new Refusal(502, `Firebase refused it (${answer.status})`)
  }

  /** Google's short pass for sending messages, and nothing else. */
  async access(box, fresh) {
    const now = Math.floor(Date.now() / 1000)
    if (!fresh && this.google && this.google.until > now) return this.google.pass
    const part = (o) => encode(bytes(JSON.stringify(o)))
    const claim = `${part({ alg: 'RS256', typ: 'JWT' })}.${part({
      iss: box.google.client_email,
      scope: 'https://www.googleapis.com/auth/firebase.messaging',
      aud: 'https://oauth2.googleapis.com/token',
      iat: now,
      exp: now + 3600,
    })}`
    let key
    try {
      const der = Uint8Array.from(atob(box.google.private_key.replace(/-----[^-]+-----|\s/g, '')), (c) => c.charCodeAt(0))
      key = await crypto.subtle.importKey('pkcs8', der, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign'])
    } catch {
      throw new Refusal(400, 'Not a Google key')
    }
    const signature = encode(await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, bytes(claim)))
    const answer = await fetch('https://oauth2.googleapis.com/token', {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: `${claim}.${signature}` }).toString(),
    })
    if (!answer.ok) throw new Refusal(502, `Google refused the key (${answer.status})`)
    const { access_token: pass, expires_in: lasts } = await answer.json()
    this.google = { pass, until: now + (lasts ?? 3600) - 120 }
    return pass
  }

  // Claude signs in once: the owner pastes the app's code, and Claude gets a key of its own.

  async authorize(request, origin) {
    const form = new URLSearchParams(await text(request))
    const asked = await question(form)
    const key = (form.get('key') ?? '').trim()
    const sealed = key && (await this.store.get('box ' + (await digest(key))))
    if (!sealed || !same((await this.store.get('owner')) ?? '', await digest(key))) return page(asked, 'That code is not right. Copy it again in Eddi Station.')
    const code = random()
    await this.store.put('code', {
      id: await digest(code), box: await seal(code, await open(key, sealed)), until: Date.now() + 300_000,
      challenge: asked.code_challenge, redirect: asked.redirect_uri, client: asked.client_id,
    })
    const back = new URL(asked.redirect_uri)
    back.searchParams.set('code', code)
    if (asked.state) back.searchParams.set('state', asked.state)
    back.searchParams.set('iss', origin)
    return new Response(null, { status: 302, headers: { Location: back.href, 'Cache-Control': 'no-store', 'Referrer-Policy': 'no-referrer' } })
  }

  async token(request) {
    const form = new URLSearchParams(await text(request))
    const saved = await this.store.get('code')
    const code = form.get('code') ?? ''
    const wrong = () => new Refusal(400, 'invalid_grant')
    if (form.get('grant_type') !== 'authorization_code') throw new Refusal(400, 'unsupported_grant_type')
    if (!saved || !same(saved.id, await digest(code))) throw wrong()
    await this.store.delete('code')
    if (
      saved.until < Date.now() || form.get('redirect_uri') !== saved.redirect || form.get('client_id') !== saved.client ||
      !same(saved.challenge, encode(await crypto.subtle.digest('SHA-256', bytes(form.get('code_verifier') ?? ''))))
    ) throw wrong()
    const key = random()
    const id = 'box ' + (await digest(key))
    // Only the latest sign-ins stay; an old one can't pile up for ever.
    const claudes = [...((await this.store.get('claudes')) ?? []), id]
    const gone = claudes.splice(0, Math.max(0, claudes.length - 10))
    if (gone.length) await this.store.delete(gone)
    await this.store.put({ claudes, [id]: await seal(key, await open(code, saved.box)) })
    return json({ access_token: key, token_type: 'Bearer' }, 200, { 'Cache-Control': 'no-store' })
  }

  // The connector itself: one tool, over MCP's plain HTTP.

  async mcp(request, origin) {
    const box = await this.unlock(request, origin)
    const call = await body(request)
    if (call.id === undefined || call.id === null) return new Response(null, { status: 202 })
    const reply = (result) => json({ jsonrpc: '2.0', id: call.id, result })
    switch (call.method) {
      case 'initialize': {
        const asked = call.params?.protocolVersion
        return reply({
          protocolVersion: VERSIONS.includes(asked) ? asked : VERSIONS[0],
          capabilities: { tools: {} },
          serverInfo: { name: 'eddi-station', title: 'Eddi Station', version: '1.0.0' },
        })
      }
      case 'ping':
        return reply({})
      case 'tools/list':
        return reply({ tools: [TOOL] })
      case 'tools/call': {
        if (call.params?.name !== TOOL.name) return json({ jsonrpc: '2.0', id: call.id, error: { code: -32602, message: 'Unknown tool' } })
        try {
          await this.show(box, check(call.params.arguments ?? {}))
          return reply({ content: [{ type: 'text', text: 'Sent to the phone. Whether it was seen is not known.' }] })
        } catch (e) {
          if (!(e instanceof Refusal)) throw e
          return reply({ content: [{ type: 'text', text: e.message }], isError: true })
        }
      }
      default:
        return json({ jsonrpc: '2.0', id: call.id, error: { code: -32601, message: 'Unknown method' } })
    }
  }
}

const TOOL = {
  name: 'show_popup',
  title: 'Show a pop-up on my phone',
  description:
    "Shows a pop-up over the screen of the user's own phone, also when it is locked. Use it when the user asked to be told there, " +
    "for example when work is done, waits on them, or needs their answer. Once per event, in a few plain words that make sense by " +
    'themselves. Never put in a password, a code, or private details of other people, as it can show on a locked screen.',
  inputSchema: {
    type: 'object',
    properties: {
      from: { type: 'string', maxLength: 40, description: 'Which chat, channel or session this is, by the name the user knows it by' },
      title: { type: 'string', maxLength: 80, description: 'What happened or what is needed, in one short line' },
      text: { type: 'string', maxLength: 400, description: 'Optional: one or two sentences more' },
      kind: { type: 'string', enum: Object.keys(KINDS), description: 'done: finished. waiting: waits on the user. question: needs an answer' },
      link: { type: 'string', maxLength: 300, description: 'Optional: the https://claude.ai/ address of the chat or session, for an Open button' },
    },
    required: ['from', 'title', 'kind'],
    additionalProperties: false,
  },
  annotations: { readOnlyHint: false, destructiveHint: false, idempotentHint: false, openWorldHint: false },
}

/** The pop-up as it may be, or a refusal that says what is wrong with it. What is too long is cut. */
function check(note) {
  const extra = Object.keys(note).find((k) => !['from', 'title', 'text', 'kind', 'link'].includes(k))
  if (extra) throw new Refusal(400, 'Only from, title, text, kind and link are allowed')
  const line = (v, max, name) => {
    if (typeof v !== 'string') throw new Refusal(400, `${name} is not text`)
    const letters = [...v.slice(0, 4000).replace(/[\p{Cc}\s]+/gu, ' ').trim()]
    return letters.length > max ? letters.slice(0, max - 1).join('').trimEnd() + '…' : letters.join('')
  }
  const title = line(note.title, 80, 'title')
  if (!title) throw new Refusal(400, 'title is empty')
  if (!Object.hasOwn(KINDS, note.kind)) throw new Refusal(400, `kind is one of ${Object.keys(KINDS).join(', ')}`)
  const text = line(note.text ?? '', 400, 'text')
  // A hook only knows the folder it runs in; its last part is a good name.
  const sender = typeof note.from === 'string' && /^([A-Za-z]:)?[\\/]/.test(note.from) ? note.from.split(/[\\/]/).filter(Boolean).pop() : note.from
  const from = line(sender ?? '', 40, 'from') || 'Claude'
  const link = note.link ?? ''
  if (link && (typeof link !== 'string' || !/^https:\/\/claude\.ai\/[\w\-./?=&%#]{1,280}$/.test(link))) {
    throw new Refusal(400, 'link is not an address on claude.ai')
  }
  return { from, title, text, kind: note.kind, link }
}

/** Only Claude's own addresses get an answer, so nobody else can ask for the owner's okay. */
const mayReturnTo = (address) => {
  if (['https://claude.ai/api/mcp/auth_callback', 'https://claude.com/api/mcp/auth_callback'].includes(address)) return true
  return /^http:\/\/(localhost|127\.0\.0\.1)(:\d{1,5})?\/callback$/.test(address)
}

function register({ redirect_uris: addresses, client_name: name }) {
  if (!Array.isArray(addresses) || !addresses.length || !addresses.every((a) => typeof a === 'string' && mayReturnTo(a))) {
    throw new Refusal(400, 'invalid_redirect_uri')
  }
  return json({
    client_id: 'claude', client_name: String(name ?? 'Claude').slice(0, 60), redirect_uris: addresses,
    grant_types: ['authorization_code'], response_types: ['code'], token_endpoint_auth_method: 'none',
  }, 201)
}

async function question(params) {
  const asked = Object.fromEntries(['client_id', 'redirect_uri', 'state', 'code_challenge', 'code_challenge_method', 'response_type'].map((k) => [k, params.get(k) ?? '']))
  if (!mayReturnTo(asked.redirect_uri) || asked.response_type !== 'code' || asked.code_challenge_method !== 'S256' || !/^[\w-]{43}$/.test(asked.code_challenge)) {
    throw new Refusal(400, 'This sign-in did not come from Claude')
  }
  return asked
}

function page(asked, problem = '') {
  const safe = (s) => s.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`)
  const where = new URL(asked.redirect_uri).host
  const kept = Object.entries(asked).map(([k, v]) => `<input type="hidden" name="${k}" value="${safe(v)}">`).join('')
  return new Response(
    `<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Eddi Station</title>
<style>body{font:17px system-ui;background:#0b0b0c;color:#f4f3ee;max-width:24rem;margin:15vh auto;padding:0 1.5rem}input,button{font:inherit;width:100%;box-sizing:border-box;padding:.9rem;border-radius:1rem;border:1px solid #55555a;background:#151517;color:inherit;margin-top:1rem}button{background:#e8896b;color:#1f1f1e;border:0;font-weight:600}p{color:#a6a49c}b{color:#f4f3ee}</style>
<h1>Eddi Station</h1><p>Lets Claude (<b>${safe(where)}</b>) show pop-ups on your phone, and keep your to-do list here once the app has one. Nothing else.</p>${problem && `<p><b>${safe(problem)}</b></p>`}
<form method="post" action="/authorize">${kept}<input type="password" name="key" placeholder="Paste the sign-in code" aria-label="Sign-in code" autocomplete="off" required><button>Allow</button></form></html>`,
    {
      status: problem ? 403 : 200,
      headers: {
        'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store', 'Referrer-Policy': 'no-referrer', 'X-Frame-Options': 'DENY',
        'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'",
      },
    },
  )
}

class Refusal extends Error {
  constructor(status, message, headers = {}) {
    super(message)
    this.status = status
    this.headers = headers
  }
}

const json = (o, status = 200, headers = {}) => new Response(JSON.stringify(o), { status, headers: { 'Content-Type': 'application/json', ...headers } })

async function text(request) {
  if (Number(request.headers.get('Content-Length') ?? 0) > MAX_BODY) throw new Refusal(413, 'Too long')
  const t = await request.text()
  if (t.length > MAX_BODY) throw new Refusal(413, 'Too long')
  return t
}

async function body(request) {
  let o
  try {
    o = JSON.parse(await text(request))
  } catch (e) {
    throw e instanceof Refusal ? e : new Refusal(400, 'Not understood')
  }
  if (!o || typeof o !== 'object' || Array.isArray(o)) throw new Refusal(400, 'Not understood')
  return o
}

const bearer = (request) => /^Bearer ([\w-]{43})$/.exec(request.headers.get('Authorization') ?? '')?.[1] ?? ''
const bytes = (s) => new TextEncoder().encode(s)
const encode = (b) => btoa(String.fromCharCode(...new Uint8Array(b))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
const decode = (s) => Uint8Array.from(atob(s.replace(/-/g, '+').replace(/_/g, '/')), (c) => c.charCodeAt(0))
const hex = (b) => [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, '0')).join('')
const random = () => encode(crypto.getRandomValues(new Uint8Array(32)))
const digest = async (s) => hex(await crypto.subtle.digest('SHA-256', bytes(s)))

/** Takes the same time wherever two texts differ. */
function same(a, b) {
  let d = a.length ^ b.length
  for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ (b.charCodeAt(i) || 0)
  return d === 0
}

/** One key gives several that say nothing about each other. The app does the same. */
async function derive(key, use) {
  const k = await crypto.subtle.importKey('raw', decode(key), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
  return new Uint8Array(await crypto.subtle.sign('HMAC', k, bytes(use)))
}

async function encrypt(raw, s) {
  const iv = crypto.getRandomValues(new Uint8Array(12))
  const k = await crypto.subtle.importKey('raw', raw, 'AES-GCM', false, ['encrypt'])
  const hidden = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, k, bytes(s)))
  const all = new Uint8Array(12 + hidden.length)
  all.set(iv)
  all.set(hidden, 12)
  return encode(all)
}

const seal = async (key, o) => encrypt(await derive(key, 'box'), JSON.stringify(o))

async function open(key, sealed) {
  const all = decode(sealed)
  const k = await crypto.subtle.importKey('raw', await derive(key, 'box'), 'AES-GCM', false, ['decrypt'])
  return JSON.parse(new TextDecoder().decode(await crypto.subtle.decrypt({ name: 'AES-GCM', iv: all.slice(0, 12) }, k, all.slice(12))))
}
