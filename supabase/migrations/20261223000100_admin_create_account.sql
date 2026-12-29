-- Project Pillbox · Alta de cuentas desde el panel. Requiere el paso 4B.
-- Ejecutar antes de actualizar admin-create-user. Se puede volver a ejecutar.
begin;

-- La autorización solo sirve para el UUID nuevo que emite el servidor.
-- Nunca se busca una cuenta por correo para concederle privilegios.
create table if not exists pillbox_private.pending_account_creations (
  new_id uuid primary key default gen_random_uuid(),
  actor_id uuid not null,
  session_id uuid not null,
  requested_role text not null check (requested_role in ('user', 'admin')),
  expires_at timestamptz not null default (clock_timestamp() + interval '5 minutes')
);
revoke all on pillbox_private.pending_account_creations from public, anon, authenticated, service_role;
alter table pillbox_private.pending_account_creations enable row level security;

-- Mantener en la auditoría el rol original aunque se elimine la cuenta más adelante.
alter table public.admin_audit_log add column if not exists created_role text
  check (created_role in ('user','admin'));

create or replace function pillbox_private.check_creating_admin(p_actor uuid, p_session uuid)
returns void language plpgsql security definer set search_path = '' as $fn$
begin
  perform 1
    from public.user_roles r join auth.sessions s on s.user_id = r.user_id
   where r.user_id = p_actor and s.id = p_session
     and r.role_code = 'admin' and r.blocked_at is null
     and (r.sessions_valid_after is null or s.created_at > r.sessions_valid_after)
   for share of r;
  if not found then
    raise exception 'Acceso denegado' using errcode = '42501';
  end if;
end;
$fn$;
revoke all on function pillbox_private.check_creating_admin(uuid, uuid)
  from public, anon, authenticated, service_role;

-- Solo la Edge Function puede reservar el ID. Los datos del actor proceden del JWT verificado.
create or replace function public.pillbox_prepare_account(p_actor uuid, p_session uuid, p_role text)
returns uuid language plpgsql security definer set search_path = '' as $fn$
declare
  issued uuid;
begin
  perform pillbox_private.check_creating_admin(p_actor, p_session);
  if p_role is null or p_role not in ('user', 'admin') then
    raise exception 'Rol inválido' using errcode = '22023';
  end if;
  -- Si Auth rechazó un alta, el identificador caduca y se limpia en la siguiente operación.
  delete from pillbox_private.pending_account_creations where expires_at <= clock_timestamp();
  insert into pillbox_private.pending_account_creations(actor_id, session_id, requested_role)
    values (p_actor, p_session, p_role) returning new_id into issued;
  return issued;
end;
$fn$;
revoke all on function public.pillbox_prepare_account(uuid, uuid, text)
  from public, anon, authenticated;
grant execute on function public.pillbox_prepare_account(uuid, uuid, text) to service_role;

-- Reutilizar el trigger AFTER INSERT del paso 4B. El alta, el rol y su auditoría
-- se confirman juntos dentro de la misma transacción de Supabase Auth.
create or replace function pillbox_private.assign_default_role() returns trigger
language plpgsql security definer set search_path = '' as $fn$
declare
  pending pillbox_private.pending_account_creations%rowtype;
begin
  delete from pillbox_private.pending_account_creations where new_id = new.id
    returning * into pending;
  if not found then
    -- El registro público siempre recibe el rol de paciente, incluidos los registros con metadatos.
    insert into public.user_roles(user_id, role_code) values (new.id, 'user');
    return new;
  end if;
  if pending.expires_at <= clock_timestamp() then
    raise exception 'Alta caducada' using errcode = '42501';
  end if;
  perform pillbox_private.check_creating_admin(pending.actor_id, pending.session_id);
  insert into public.user_roles(user_id, role_code) values (new.id, pending.requested_role);
  insert into public.admin_audit_log(actor_id, target_id, action, created_role)
    values (pending.actor_id, new.id, 'create_user', pending.requested_role);
  return new;
end;
$fn$;
revoke all on function pillbox_private.assign_default_role() from public, anon, authenticated, service_role;

do $verify$
begin
  if not exists (
    select 1 from pg_catalog.pg_trigger
    where tgrelid = 'auth.users'::regclass and tgname = 'pillbox_assign_default_role'
      and tgfoid = 'pillbox_private.assign_default_role()'::regprocedure and tgenabled in ('O', 'A')
  ) then raise exception 'Falta el trigger de registro del paso 4B'; end if;
end;
$verify$;
notify pgrst, 'reload schema';
commit;

select
  has_function_privilege('service_role', 'public.pillbox_prepare_account(uuid,uuid,text)', 'EXECUTE') as servicio_autorizado,
  not has_function_privilege('authenticated', 'public.pillbox_prepare_account(uuid,uuid,text)', 'EXECUTE') as cliente_bloqueado,
  not has_function_privilege('anon', 'public.pillbox_prepare_account(uuid,uuid,text)', 'EXECUTE') as anon_bloqueado;
