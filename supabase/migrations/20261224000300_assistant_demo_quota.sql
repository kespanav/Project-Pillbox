-- Atomic daily demo quota; no messages or medical data stored.
begin;
create table if not exists public.pillbox_assistant_quota (
  user_id uuid primary key references auth.users(id) on delete cascade,
  day date not null,
  requests integer not null check (requests between 1 and 20),
  last_request timestamptz not null default now()
);
alter table public.pillbox_assistant_quota enable row level security;
revoke all on table public.pillbox_assistant_quota from public, anon, authenticated;
create or replace function public.pillbox_assistant_take_quota(p_actor uuid)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_day date := (now() at time zone 'UTC')::date;
  v_allowed boolean := false;
begin
  insert into public.pillbox_assistant_quota as q (user_id, day, requests, last_request)
  values (p_actor, v_day, 1, now())
  on conflict (user_id) do update
    set day = v_day,
        requests = case when q.day = v_day then q.requests + 1 else 1 end,
        last_request = now()
    where (q.day <> v_day or q.requests < 20)
      and q.last_request <= now() - interval '5 seconds'
  returning true into v_allowed;
  return coalesce(v_allowed, false);
end;
$$;
revoke all on function public.pillbox_assistant_take_quota(uuid) from public, anon, authenticated;
grant execute on function public.pillbox_assistant_take_quota(uuid) to service_role;
notify pgrst, 'reload schema';
commit;
