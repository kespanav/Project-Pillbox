import { readFileSync } from 'node:fs'
import { stripTypeScriptTypes } from 'node:module'
import assert from 'node:assert/strict'
import { test } from 'node:test'

const source = readFileSync(new URL('../functions/patient-assistant/index.ts', import.meta.url), 'utf8')
  .replace(/^import .*withSupabase.*$/m, 'const withSupabase = (config, handler) => ({ config, handler });')
const { default: { fetch: { config, handler } } } =
  await import('data:text/javascript;base64,' + Buffer.from(stripTypeScriptTypes(source)).toString('base64'))
assert.equal(config.auth, 'user')
const valid = { demo: true, image: '/9j/AAAA' }

for (const [name, expected, setup] of [
  ['etiqueta encontrada en openFDA', 'openFDA', {}],
  ['falla FDA usa mock explícito', 'fallback_gemini', { noFda: true }],
  ['medicamento sin mock informa no disponible', 'openFDA', { noFda: true, active: 'metformina' }],
  ['imagen ilegible devuelve error estructurado', 'imagen_no_legible', { unreadable: true }],
  ['imagen no es medicina', 'imagen_no_legible', { notMedicine: true }],
  ['sin sesión', 401, { actor: '' }],
  ['admin bloqueado', 403, { role: 'admin' }],
  ['otro paciente autenticado puede usar demo', 'openFDA', { actor: 'other' }],
  ['sin secreto', 503, { key: '' }],
  ['sin cuota disponible', 429, { quota: false }],
  ['body inválido', 400, { body: { demo: false, image: 'bad' } }],
]) test(name, async t => {
  const actor = setup.actor ?? 'test-id'
  const env = { GEMINI_API_KEY: setup.key ?? 'secret' }
  globalThis.Deno = { env: { get: k => env[k] } }
  t.mock.method(globalThis, 'fetch', async url => {
    if (String(url).startsWith('https://generativelanguage.googleapis.com')) {
      if (setup.unreadable || setup.notMedicine) return Response.json({ candidates: [{ finishReason: 'STOP', content: { parts: [{ text: JSON.stringify({ medicamento: !setup.notMedicine && !setup.unreadable, principio_activo: setup.unreadable || setup.notMedicine ? '' : (setup.active ?? 'ibuprofeno'), nombre_comercial: 'Caja demo', concentracion: '200 mg' }) }] } }] })
      return Response.json({ candidates: [{ finishReason: 'STOP', content: { parts: [{ text: JSON.stringify({ medicamento: true, principio_activo: setup.active ?? 'ibuprofeno', nombre_comercial: 'Caja demo', concentracion: '200 mg' }) }] } }] })
    }
    if (String(url).startsWith('https://api.fda.gov')) {
      if (setup.noFda) return Response.json({ error: 'not found' }, { status: 404 })
      return Response.json({ results: [{ active_ingredient: ['ibuprofeno'], indications_and_usage: ['Public label text'], dosage_and_administration: ['Label dosage text'], warnings: ['Label warning'] }] })
    }
    throw new Error('unexpected upstream')
  })
  const ctx = { jwtClaims: { sub: actor, session_id: 'session' },
    supabase: { rpc: async () => ({ data: setup.role ?? 'user' }) },
    supabaseAdmin: { rpc: async () => ({ data: setup.quota ?? true }) } }
  const body = setup.body ?? valid
  const res = await handler(new Request('https://pillbox.invalid', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) }), ctx)
  assert.equal(res.status, typeof expected === 'number' ? expected : (expected === 'imagen_no_legible' ? 200 : 200))
  const data = await res.json()
  if (typeof expected === 'string' && expected !== 'imagen_no_legible') {
    assert.equal(data.fuente, expected)
    for (const k of ['nombre_comercial','principio_activo','concentracion','para_que_sirve','poblacion_indicada','dosis_referencia_prospecto','advertencias','aviso']) assert.ok(k in data)
    if (expected === 'fallback_gemini') assert.match(data.advertencias[0], /ficticio/)
  }
  if (expected === 'imagen_no_legible') assert.equal(data.error, expected)
})
