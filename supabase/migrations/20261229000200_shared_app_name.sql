-- Nombre global de la aplicación, editable únicamente por administradores.
begin;

alter table public.pillbox_app_branding
  add column if not exists app_name text not null default 'Pillbox';

create or replace function public.pillbox_get_app_name()
returns text
language sql
stable
security definer
set search_path = ''
as $fn$
  select coalesce(nullif(btrim(b.app_name), ''), 'Pillbox')
    from public.pillbox_app_branding b
   where b.singleton = true;
$fn$;
revoke all on function public.pillbox_get_app_name() from public;
grant execute on function public.pillbox_get_app_name() to anon, authenticated;

create or replace function public.pillbox_set_app_name(p_app_name text)
returns boolean
language plpgsql
security definer
set search_path = ''
as $fn$
declare
  v_actor uuid := auth.uid();
  v_name text := btrim(p_app_name);
begin
  if v_actor is null or public.pillbox_my_role() is distinct from 'admin' then
    raise exception 'admin_required' using errcode = '42501';
  end if;
  if v_name is null or length(v_name) not between 1 and 40 or v_name ~ '[[:cntrl:]]' then
    raise exception 'invalid_app_name' using errcode = '22023';
  end if;
  insert into public.pillbox_app_branding(singleton, app_name, updated_at, updated_by)
    values (true, v_name, clock_timestamp(), v_actor)
  on conflict (singleton) do update
    set app_name = excluded.app_name,
        updated_at = excluded.updated_at,
        updated_by = excluded.updated_by;
  return true;
end;
$fn$;
revoke all on function public.pillbox_set_app_name(text) from public, anon;
grant execute on function public.pillbox_set_app_name(text) to authenticated;

notify pgrst, 'reload schema';
commit;

select
  has_function_privilege('anon', 'public.pillbox_get_app_name()', 'EXECUTE') as sign_in_screen_can_read_name,
  has_function_privilege('authenticated', 'public.pillbox_set_app_name(text)', 'EXECUTE') as signed_in_can_call_guarded_write,
  not has_function_privilege('anon', 'public.pillbox_set_app_name(text)', 'EXECUTE') as anonymous_write_blocked;
