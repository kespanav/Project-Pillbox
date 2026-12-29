-- Shared Pillbox logo. The image payload is stored in Postgres so every signed-in
-- installation (including the sign-in screen) reads the same logo. Only an active
-- administrator can replace it.
begin;

create table if not exists public.pillbox_app_branding (
  singleton boolean primary key default true check (singleton),
  logo_base64 text,
  updated_at timestamptz not null default now(),
  updated_by uuid references auth.users(id) on delete set null,
  constraint pillbox_app_branding_logo_size check (
    logo_base64 is null or (length(logo_base64) between 4 and 4000000
      and logo_base64 ~ '^[A-Za-z0-9+/]*={0,2}$')
  )
);

insert into public.pillbox_app_branding(singleton, logo_base64)
values (true, null)
on conflict (singleton) do nothing;

alter table public.pillbox_app_branding enable row level security;
revoke all on table public.pillbox_app_branding from public, anon, authenticated;

create or replace function public.pillbox_get_app_logo()
returns text
language sql
stable
security definer
set search_path = ''
as $fn$
  select b.logo_base64
    from public.pillbox_app_branding b
   where b.singleton = true;
$fn$;
revoke all on function public.pillbox_get_app_logo() from public;
grant execute on function public.pillbox_get_app_logo() to anon, authenticated;

create or replace function public.pillbox_set_app_logo(p_logo_base64 text)
returns boolean
language plpgsql
security definer
set search_path = ''
as $fn$
declare
  v_actor uuid := auth.uid();
begin
  if v_actor is null or public.pillbox_my_role() is distinct from 'admin' then
    raise exception 'admin_required' using errcode = '42501';
  end if;
  if p_logo_base64 is not null and (
      length(p_logo_base64) not between 4 and 4000000
      or p_logo_base64 !~ '^[A-Za-z0-9+/]*={0,2}$'
  ) then
    raise exception 'invalid_logo' using errcode = '22023';
  end if;
  insert into public.pillbox_app_branding(singleton, logo_base64, updated_at, updated_by)
    values (true, p_logo_base64, clock_timestamp(), v_actor)
  on conflict (singleton) do update
    set logo_base64 = excluded.logo_base64,
        updated_at = excluded.updated_at,
        updated_by = excluded.updated_by;
  return true;
end;
$fn$;
revoke all on function public.pillbox_set_app_logo(text) from public, anon;
grant execute on function public.pillbox_set_app_logo(text) to authenticated;

notify pgrst, 'reload schema';
commit;

select
  (select rowsecurity from pg_tables where schemaname = 'public' and tablename = 'pillbox_app_branding') as rls_enabled,
  has_function_privilege('anon', 'public.pillbox_get_app_logo()', 'EXECUTE') as sign_in_screen_can_read_logo,
  has_function_privilege('authenticated', 'public.pillbox_set_app_logo(text)', 'EXECUTE') as signed_in_can_call_guarded_write,
  not has_function_privilege('anon', 'public.pillbox_set_app_logo(text)', 'EXECUTE') as anonymous_write_blocked;
