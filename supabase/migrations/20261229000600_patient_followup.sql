-- Diario privado y seguimiento voluntario de un cuidador registrado.
begin;

create table if not exists public.pillbox_symptom_entries (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  observed_at timestamptz not null default now(),
  medication_name text not null default '' check (char_length(medication_name) <= 240),
  scheduled_at timestamptz,
  symptoms text[] not null check (
    cardinality(symptoms) between 1 and 9
    and symptoms <@ array['Mareos','Dolor de cabeza','Náuseas','Cansancio','Erupción',
      'Dificultad para respirar','Hinchazón de labios o lengua','Otra molestia','Ninguna molestia']::text[]
    and (not ('Ninguna molestia' = any(symptoms)) or cardinality(symptoms) = 1)
  ),
  intensity integer not null check (
    (symptoms = array['Ninguna molestia']::text[] and intensity = 0)
    or (not ('Ninguna molestia' = any(symptoms)) and intensity between 1 and 10)
  ),
  notes text not null default '' check (char_length(notes) <= 1000)
);
alter table public.pillbox_symptom_entries enable row level security;
revoke all on public.pillbox_symptom_entries from public, anon, authenticated;
grant select, insert, delete on public.pillbox_symptom_entries to authenticated;
drop policy if exists symptom_read on public.pillbox_symptom_entries;
create policy symptom_read on public.pillbox_symptom_entries for select to authenticated
  using (user_id = auth.uid() and public.pillbox_my_role() = 'user');
drop policy if exists symptom_add on public.pillbox_symptom_entries;
create policy symptom_add on public.pillbox_symptom_entries for insert to authenticated
  with check (user_id = auth.uid() and public.pillbox_my_role() = 'user');
drop policy if exists symptom_delete on public.pillbox_symptom_entries;
create policy symptom_delete on public.pillbox_symptom_entries for delete to authenticated
  using (user_id = auth.uid() and public.pillbox_my_role() = 'user');
create index if not exists pillbox_symptom_owner_date on public.pillbox_symptom_entries(user_id, observed_at desc);

create table if not exists public.pillbox_care_invites (
  patient_id uuid primary key references auth.users(id) on delete cascade,
  code uuid not null unique default gen_random_uuid(),
  expires_at timestamptz not null
);
create table if not exists public.pillbox_care_links (
  id uuid primary key default gen_random_uuid(),
  patient_id uuid not null references auth.users(id) on delete cascade,
  caregiver_id uuid not null references auth.users(id) on delete cascade,
  linked_at timestamptz not null default now(),
  unique(patient_id, caregiver_id),
  check (patient_id <> caregiver_id)
);
alter table public.pillbox_care_invites enable row level security;
alter table public.pillbox_care_links enable row level security;
revoke all on public.pillbox_care_invites, public.pillbox_care_links from public, anon, authenticated;

create or replace function public.pillbox_care_invite()
returns text language plpgsql security definer set search_path = '' as $fn$
declare v_code uuid;
begin
  if auth.uid() is null or public.pillbox_my_role() is distinct from 'user' then
    raise exception 'patient_required' using errcode = '42501';
  end if;
  insert into public.pillbox_care_invites as i(patient_id, code, expires_at)
    values(auth.uid(), gen_random_uuid(), now() + interval '30 minutes')
    on conflict(patient_id) do update set code = excluded.code, expires_at = excluded.expires_at
    returning i.code into v_code;
  return v_code::text;
end;
$fn$;

create or replace function public.pillbox_care_accept(p_code uuid)
returns boolean language plpgsql security definer set search_path = '' as $fn$
declare v_patient uuid;
begin
  if auth.uid() is null or public.pillbox_my_role() is distinct from 'user' then
    raise exception 'patient_required' using errcode = '42501';
  end if;
  delete from public.pillbox_care_invites i
    where i.code = p_code and i.expires_at > now() and i.patient_id <> auth.uid()
    returning i.patient_id into v_patient;
  if v_patient is null then raise exception 'invalid_invitation' using errcode = '22023'; end if;
  insert into public.pillbox_care_links(patient_id, caregiver_id)
    values(v_patient, auth.uid()) on conflict(patient_id, caregiver_id) do nothing;
  return true;
end;
$fn$;

create or replace function public.pillbox_care_revoke(p_link uuid)
returns boolean language plpgsql security definer set search_path = '' as $fn$
begin
  if auth.uid() is null or public.pillbox_my_role() is distinct from 'user' then
    raise exception 'patient_required' using errcode = '42501';
  end if;
  delete from public.pillbox_care_links l
    where l.id = p_link and auth.uid() in (l.patient_id, l.caregiver_id);
  return found;
end;
$fn$;

create or replace function public.pillbox_care_links()
returns table(id uuid, direction text, display_name text)
language plpgsql stable security definer set search_path = '' as $fn$
begin
  if auth.uid() is null or public.pillbox_my_role() is distinct from 'user' then
    raise exception 'patient_required' using errcode = '42501';
  end if;
  return query
    select l.id, case when l.patient_id = auth.uid() then 'outgoing' else 'incoming' end,
      coalesce(nullif(btrim(p.display_name), ''), 'Cuenta vinculada')
    from public.pillbox_care_links l
    left join public.profiles p on p.user_id =
      case when l.patient_id = auth.uid() then l.caregiver_id else l.patient_id end
    where auth.uid() in (l.patient_id, l.caregiver_id)
    order by l.linked_at desc;
end;
$fn$;

-- Los avisos se calculan en el servidor, incluso si el paciente no abre la app.
-- Los horarios vigentes sin registro confirmado durante 30 min aparecen hasta 24 h.
-- No se exponen medicamentos, síntomas ni datos de contacto al cuidador.
create or replace function public.pillbox_care_alerts()
returns table(alert_id text, patient_name text, scheduled_at timestamptz, dose_state text)
language plpgsql stable security definer set search_path = '' as $fn$
begin
  if auth.uid() is null or public.pillbox_my_role() is distinct from 'user' then
    raise exception 'patient_required' using errcode = '42501';
  end if;
  return query
    select l.id::text || ':' || s.id::text || ':' || d.day::text,
      coalesce(nullif(btrim(p.display_name), ''), 'Paciente vinculado'),
      t.at,
      case when exists (
        select 1 from public.medication_logs ml where ml.user_id = l.patient_id
          and ml.schedule_id = s.id and (ml.scheduled_at at time zone s.time_zone)::date = d.day
          and ml.status = 'skipped'
      ) then 'skipped' else 'unconfirmed' end
    from public.pillbox_care_links l
    join auth.users u on u.id = l.patient_id and (u.banned_until is null or u.banned_until <= now())
    join public.medication_schedules s on s.user_id = l.patient_id and s.active
    join public.medications m on m.id = s.medication_id and m.user_id = l.patient_id and m.archived_at is null
    left join public.profiles p on p.user_id = l.patient_id
    cross join generate_series(0, 1) as offsets(n)
    cross join lateral (select (now() at time zone s.time_zone)::date - offsets.n as day) d
    cross join lateral (select (d.day + s.local_time::time) at time zone s.time_zone as at) t
    where l.caregiver_id = auth.uid()
      and t.at >= l.linked_at and t.at >= now() - interval '24 hours'
      and t.at <= now() - interval '30 minutes'
      and d.day >= s.starts_on and (s.ends_on is null or d.day <= s.ends_on)
      and to_jsonb(s.weekdays) @> jsonb_build_array(extract(isodow from d.day)::integer)
      and not exists (
        select 1 from public.medication_logs ml where ml.user_id = l.patient_id
          and ml.schedule_id = s.id and (ml.scheduled_at at time zone s.time_zone)::date = d.day
          and ml.status = 'taken'
      )
    order by t.at desc;
end;
$fn$;

revoke all on function public.pillbox_care_invite(), public.pillbox_care_accept(uuid),
  public.pillbox_care_revoke(uuid), public.pillbox_care_links(), public.pillbox_care_alerts()
  from public, anon, authenticated;
grant execute on function public.pillbox_care_invite(), public.pillbox_care_accept(uuid),
  public.pillbox_care_revoke(uuid), public.pillbox_care_links(), public.pillbox_care_alerts()
  to authenticated;
notify pgrst, 'reload schema';
commit;
