import { readFileSync } from 'node:fs'
import { stripTypeScriptTypes } from 'node:module'
import assert from 'node:assert/strict'
import { test } from 'node:test'

const source = readFileSync(new URL('../functions/admin-reset-password/index.ts', import.meta.url), 'utf8')
  .replace(/^import .*withSupabase.*$/m, 'const withSupabase = (config, handler) => ({ config, handler });')
const { default: { fetch: { config, handler } } } =
  await import('data:text/javascript;base64,' + Buffer.from(stripTypeScriptTypes(source)).toString('base64'))
assert.equal(config.auth, 'user')

const actor = '00000000-0000-4000-8000-000000000001'
const target = '00000000-0000-4000-8000-000000000002'
const password = 'Demo#123456'
const update = { user_id: target, action: 'update', password }
const cases = [
  ['Comprobar sin escribir', 200, { body: { user_id: target, action: 'check' } }],
  ['Actualizar por ID', 200, { writes: 1 }],
  ['Paciente sin autorización', 403, { role: 'user' }],
  ['Administrador bloqueado', 403, { role: null }],
  ['Sesión ausente', 401, { session: null }],
  ['Otro administrador protegido', 403, { targetRole: 'admin' }],
  ['Cuenta propia protegida', 403, { body: { ...update, user_id: actor } }],
  ['Paciente bloqueado', 409, { blocked: true }],
  ['Contraseña corta', 400, { body: { ...update, password: 'abc' } }],
  ['Solicitud de enlace antigua', 400, { body: { user_id: target, action: 'request' } }],
  ['Campos ajenos rechazados', 400, { body: { ...update, role: 'admin' } }],
  ['Fallo de red sin confirmación falsa', 502, { writes: 1, offline: true }],
]
for (const [name, status, opts] of cases) test(name, async () => {
  const writes = []
  const ctx = {
    jwtClaims: { sub: actor, session_id: 'session', ...('session' in opts ? { session_id: opts.session } : {}) },
    supabase: { rpc: async () => ({ data: 'role' in opts ? opts.role : 'admin' }) },
    supabaseAdmin: {
      from: () => ({ select: () => ({ eq: () => ({ maybeSingle: async () => ({
        data: { role_code: opts.targetRole ?? 'user', blocked_at: opts.blocked ? 'date' : null },
      }) }) }) }),
      auth: { admin: {
        getUserById: async (id) => ({ data: { user: { id, email: 'paciente@example.test' } } }),
        updateUserById: async (id, values) => {
          writes.push({ id, values })
          if (opts.offline) throw Error('network')
          return { data: { user: { id } } }
        },
      } },
    },
  }
  const res = await handler(new Request('https://pillbox.invalid/', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(opts.body ?? update),
  }), ctx)
  assert.equal(res.status, status)
  const result = await res.json()
  assert.ok(!JSON.stringify(result).includes(password))
  assert.equal(writes.length, opts.writes ?? 0)
  if (writes.length) assert.deepEqual(writes[0], { id: target, values: { password } })
  if (status === 200) assert.equal(result.updated, Boolean(opts.writes))
})
