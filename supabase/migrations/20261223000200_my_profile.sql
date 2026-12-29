-- Project Pillbox · Mi perfil · Administradores y pacientes
-- Ejecuta el archivo completo en SQL Editor. Requiere pasos 4, 4B y 6.4.
-- Conserva los perfiles existentes y las políticas de privacidad ya configuradas.
begin;

do $check$
begin
  if not exists (
    select 1 from pg_tables where schemaname = 'public' and tablename = 'profiles' and rowsecurity
  ) or not exists (
    select 1 from pg_policies where schemaname = 'public' and tablename = 'profiles'
      and policyname = 'own_rows' and cmd = 'ALL'
  ) or not exists (
    select 1 from pg_policies where schemaname = 'public' and tablename = 'profiles'
      and policyname = 'pillbox_session' and permissive = 'RESTRICTIVE'
  ) then raise exception 'Revisa las políticas de profiles de los pasos 4 y 4B.'; end if;

  if not exists (select 1 from storage.buckets where id = 'avatars' and public is false)
    or not exists (select 1 from pg_tables where schemaname = 'storage' and tablename = 'objects' and rowsecurity)
    or (select count(*) from pg_policies where schemaname = 'storage' and tablename = 'objects'
        and policyname in ('pillbox64_avatars','pillbox64_guard','pillbox64_no_anon')) <> 3
  then raise exception 'Revisa el bucket privado avatars y las políticas del paso 6.4.'; end if;
end;
$check$;

alter table public.profiles
  add column if not exists first_name text check (
    char_length(btrim(first_name)) between 1 and 100 and first_name !~ '[[:cntrl:]]'
  ),
  add column if not exists last_name text check (
    char_length(btrim(last_name)) between 1 and 100 and last_name !~ '[[:cntrl:]]'
  ),
  add column if not exists birth_date date check (
    birth_date between date '0001-01-01' and (now() at time zone time_zone)::date
  ),
  add column if not exists gender text check (
    gender in ('female','male','non_binary','other','prefer_not_to_say')
  ),
  add column if not exists avatar_path text check (
    avatar_path ~ ('^' || user_id::text || '/profile-[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}[.]jpg$')
  ),
  add column if not exists profile_version uuid not null default gen_random_uuid();

-- La versión permite detectar una edición en otro dispositivo sin sobrescribirla.
create or replace function pillbox_private.version_personal_profile()
returns trigger language plpgsql security invoker set search_path = '' as $fn$
begin
  new.profile_version := gen_random_uuid();
  return new;
end;
$fn$;
revoke all on function pillbox_private.version_personal_profile() from public, anon, authenticated;
create or replace trigger pillbox_personal_profile_version
before update on public.profiles
for each row execute function pillbox_private.version_personal_profile();

notify pgrst, 'reload schema';
commit;

-- Resultado esperado: una fila con todos los indicadores en true.
select
  (select count(*) = 6 from information_schema.columns
    where table_schema = 'public' and table_name = 'profiles'
      and column_name in ('first_name','last_name','birth_date','gender','avatar_path','profile_version')) as campos_listos,
  (select rowsecurity from pg_tables where schemaname = 'public' and tablename = 'profiles') as rls_activa,
  (select public is false from storage.buckets where id = 'avatars') as avatars_privado,
  exists (select 1 from pg_trigger where tgrelid = 'public.profiles'::regclass
    and tgname = 'pillbox_personal_profile_version' and tgenabled in ('O','A')) as version_activa;
