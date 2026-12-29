import { readFileSync } from 'node:fs'
import { stripTypeScriptTypes } from 'node:module'
import assert from 'node:assert/strict'
import { test } from 'node:test'

// Node.js 24. El manejador real se prueba con el contexto de Supabase simulado.
const source = readFileSync(new URL('../functions/admin-create-user/index.ts', import.meta.url), 'utf8')
  .replace(/^import .*withSupabase.*$/m, 'const withSupabase = (config, handler) => ({ config, handler });')
const { default: { fetch: { config, handler } } } =
  await import('data:text/javascript;base64,' + Buffer.from(stripTypeScriptTypes(source)).toString('base64'))
assert.equal(config.auth, 'user')
const input = {email:'  prueba@example.test ', role:'admin', password:'  Prueba#1234  '}
const cases = [
  ['Administrador',201,{}],
  ['Paciente',201,{change:{role:'user'}}],
  ['Sin identificación',401,{actor:null}],
  ['Sin sesión',401,{session:null}],
  ['Paciente intentando crear otro administrador',403,{access:'user'}],
  ['Cuenta bloqueada',403,{access:null}],
  ['Sesión revocada al reservar',403,{dbError:'42501'}],
  ['Falta migración',500,{dbError:'PGRST202'}],
  ['No acepta altas por GET',405,{method:'GET'}],
  ['Sin JSON',415,{content:'text/plain'}],
  ['Petición antigua sin contraseña',400,{payload:{email:input.email}}],
  ['Correo inválido',400,{change:{email:'x'}}],
  ['Contraseña corta',400,{change:{password:'1234567'}}],
  ['Contraseña en blanco',400,{change:{password:' '.repeat(10)}}],
  ['Contraseña demasiado larga en bytes',400,{change:{password:'á'.repeat(37)}}],
  ['Rol inválido',400,{change:{role:'service_role'}}],
  ['Prohíbe el ID del cliente',400,{change:{id:'existing'}}],
  ['Prohíbe el actor del cliente',400,{change:{actor:'other'}}],
  ['Prohíbe metadatos',400,{change:{app_metadata:{role:'admin'}}}],
  ['Correo existente',409,{authError:{code:'email_exists',status:422}}],
  ['Política de clave de Auth',400,{authError:{code:'weak_password',status:422}}],
  ['Límite de intentos',429,{authError:{status:429}}],
  ['Fallo de Auth',502,{offline:true}],
  ['Fallo posterior de consulta',201,{verifyError:true,review:true}],
  ['Rol distinto al solicitado',201,{wrongRole:true,review:true}],
  ['Correo sin confirmar',201,{notConfirmed:true,review:true}],
]
for (const [name,status,opts] of cases) test(name, async () => {
  const { actor='actor',session='sid',access='admin',method='POST',content='application/json',
    payload={...input,...opts.change} } = opts
  let calls = [], reservations = []
  const ctx = {
    jwtClaims:{sub:actor,session_id:session},
    supabase:{rpc:async name => {
      assert.equal(name,'pillbox_my_role')
      return {data:access}
    }},
    supabaseAdmin:{
      rpc:async (name,body) => {
        reservations.push({name,body})
        return opts.dbError ? {error:{code:opts.dbError}} : {data:'new-id'}
      },
      auth:{admin:{createUser:async params => {
        calls.push(params)
        if(opts.offline) throw Error()
        return opts.authError ? {error:opts.authError} : {data:{user:{id:'new-id',
          email_confirmed_at:opts.notConfirmed?null:'date', password:params.password}}}
      }}},
      from:table => ({select:column => ({eq:(key,id) => ({single:async () => {
        assert.deepEqual([table,column,key,id],['user_roles','role_code','user_id','new-id'])
        if(opts.verifyError) throw Error()
        return {data:{role_code:opts.wrongRole?'user':payload.role}}
      }})})}),
    },
  }
  const req = new Request('https://pillbox.invalid/',{method,headers:{'Content-Type':content},
      body: method==='GET'?undefined:JSON.stringify(payload)})
  const res = await handler(req,ctx)
  const output = await res.json()
  assert.equal(res.status,status)
  assert.match(res.headers.get('cache-control'),/no-store/)
  assert.ok(!JSON.stringify(output).includes(input.password))
  const submit = Boolean(status===201 || opts.offline || opts.authError)
  assert.equal(calls.length,submit ? 1 : 0)
  assert.equal(reservations.length,submit || opts.dbError ? 1 : 0)
  if(reservations.length) assert.deepEqual(reservations[0], {name:'pillbox_prepare_account',
      body:{p_actor:'actor',p_session:'sid',p_role:payload.role}})
  if(submit) assert.deepEqual(calls[0],{email:input.email.trim(),password:input.password,email_confirm:true,id:'new-id'})
  if(status===201) {
    assert.equal(output.review_required,Boolean(opts.review))
    assert.equal(output.created,true)
    if(!opts.review) assert.equal(output.role,payload.role)
  }
})
