-- Cierre administrativo, bloqueo y comprobación de la sesión propia.
-- Requiere user_roles, blocked_at, sessions_valid_after y pillbox_my_role del esquema existente.
begin;

create table if not exists pillbox_private.session_notice_receipts (
  session_id uuid primary key,
  owner_id uuid not null references auth.users(id) on delete cascade,
  ticket uuid not null unique default gen_random_uuid(),
  session_created_at timestamptz not null,
  expires_at timestamptz not null default now() + interval '30 days'
);
alter table pillbox_private.session_notice_receipts enable row level security;
revoke all on pillbox_private.session_notice_receipts from public, anon, authenticated;

-- El ticket nunca concede acceso a una cuenta. Solo permite observar el motivo
-- de invalidación de esa sesión, incluso después de que Auth retire su token.
create or replace function public.pillbox_session_status()
returns jsonb language plpgsql security definer set search_path = '' as $fn$
declare
  v_owner uuid := auth.uid();
  v_session uuid := nullif(auth.jwt()->>'session_id', '')::uuid;
  v_role public.user_roles%rowtype;
  v_created timestamptz;
  v_ticket uuid;
begin
  if v_owner is null or v_session is null then return jsonb_build_object('status','invalid'); end if;
  select * into v_role from public.user_roles where user_id = v_owner;
  if not found then return jsonb_build_object('status','invalid'); end if;
  if v_role.blocked_at is not null then return jsonb_build_object('status','blocked'); end if;
  select created_at into v_created from auth.sessions where id = v_session and user_id = v_owner;
  if v_created is null then
    if v_role.sessions_valid_after is not null and
      (select session_created_at from pillbox_private.session_notice_receipts
       where session_id = v_session and owner_id = v_owner) <= v_role.sessions_valid_after then
      return jsonb_build_object('status','closed');
    end if;
    return jsonb_build_object('status','invalid');
  end if;
  if v_role.sessions_valid_after is not null and v_created <= v_role.sessions_valid_after then
    return jsonb_build_object('status','closed');
  end if;
  if public.pillbox_my_role() is distinct from 'admin' and public.pillbox_my_role() is distinct from 'user'
    then return jsonb_build_object('status','invalid'); end if;
  select ticket into v_ticket from pillbox_private.session_notice_receipts
    where session_id = v_session and owner_id = v_owner and expires_at >= now() + interval '29 days';
  if v_ticket is null then
    insert into pillbox_private.session_notice_receipts as r(session_id,owner_id,session_created_at)
    values(v_session,v_owner,v_created)
    on conflict(session_id) do update set expires_at =
      case when r.expires_at < now() + interval '29 days' then now() + interval '30 days' else r.expires_at end
    returning r.ticket into v_ticket;
  end if;
  return jsonb_build_object('status','active','ticket',v_ticket);
end;
$fn$;

create or replace function public.pillbox_session_notice(p_ticket uuid)
returns text language sql stable security definer set search_path = '' as $fn$
  select case when r.blocked_at is not null then 'blocked'
    when r.sessions_valid_after is not null and n.session_created_at <= r.sessions_valid_after then 'closed'
    else null end
  from pillbox_private.session_notice_receipts n
  join public.user_roles r on r.user_id = n.owner_id
  where n.ticket = p_ticket and n.expires_at > now();
$fn$;

create table if not exists pillbox_private.session_admin_audit (
  id bigint generated always as identity primary key,
  actor_id uuid not null,
  target_id uuid not null,
  action text not null check (action in ('logout','block','unblock')),
  occurred_at timestamptz not null default now()
);
alter table pillbox_private.session_admin_audit enable row level security;
revoke all on pillbox_private.session_admin_audit from public, anon, authenticated;

create or replace function public.pillbox_admin_session_action(
  p_user_id uuid, p_action text, p_confirmation text default null
) returns jsonb language plpgsql security definer set search_path = '' as $fn$
declare
  v_actor uuid := auth.uid();
  v_target public.user_roles%rowtype;
  v_email text;
  v_count integer;
  v_closed integer := 0;
  v_cutoff timestamptz;
begin
  if v_actor is null or public.pillbox_my_role() is distinct from 'admin' then
    raise exception 'forbidden' using errcode = '42501';
  end if;
  if p_user_id is null or p_user_id = v_actor then return jsonb_build_object('error','protected'); end if;
  if p_action is null or p_action not in ('preview','status','logout','block','unblock') then
    return jsonb_build_object('error','invalid_fields');
  end if;
  select * into v_target from public.user_roles where user_id = p_user_id for update;
  if not found or v_target.role_code is distinct from 'user' then
    return jsonb_build_object('error','protected');
  end if;
  select email into v_email from auth.users where id = p_user_id;
  if not found then return jsonb_build_object('error','target_not_found'); end if;
  select count(*)::integer into v_count from auth.sessions where user_id = p_user_id
    and (v_target.sessions_valid_after is null or created_at > v_target.sessions_valid_after);
  if p_action in ('preview','status') then
    return jsonb_build_object('user_id',p_user_id,'email',v_email,'blocked',v_target.blocked_at is not null,
      'action',p_action,'session_count',v_count);
  end if;
  if p_action = 'logout' and p_confirmation is distinct from 'CERRAR' then
    return jsonb_build_object('error','confirmation_mismatch');
  end if;
  v_cutoff := clock_timestamp();
  if p_action in ('logout','block') then
    update public.user_roles set sessions_valid_after = v_cutoff,
      blocked_at = case when p_action = 'block' then coalesce(blocked_at,v_cutoff) else blocked_at end
      where user_id = p_user_id;
    delete from auth.sessions where user_id = p_user_id and created_at <= v_cutoff;
    get diagnostics v_closed = row_count;
  else
    -- Una sesión creada durante el bloqueo tampoco debe sobrevivir al desbloqueo.
    if v_target.blocked_at is not null then
      update public.user_roles set blocked_at = null, sessions_valid_after = v_cutoff
        where user_id = p_user_id;
      delete from auth.sessions where user_id = p_user_id and created_at <= v_cutoff;
      get diagnostics v_closed = row_count;
    end if;
  end if;
  insert into pillbox_private.session_admin_audit(actor_id,target_id,action) values(v_actor,p_user_id,p_action);
  delete from pillbox_private.session_notice_receipts where expires_at <= now();
  return jsonb_build_object('user_id',p_user_id,'email',v_email,'action',p_action,'closed',v_closed,
    'blocked',case when p_action = 'block' then true when p_action = 'unblock' then false else v_target.blocked_at is not null end);
end;
$fn$;

revoke all on function public.pillbox_session_status(), public.pillbox_session_notice(uuid),
  public.pillbox_admin_session_action(uuid,text,text) from public, anon, authenticated;
grant execute on function public.pillbox_session_status(), public.pillbox_admin_session_action(uuid,text,text) to authenticated;
grant execute on function public.pillbox_session_notice(uuid) to anon, authenticated;
notify pgrst, 'reload schema';
commit;
