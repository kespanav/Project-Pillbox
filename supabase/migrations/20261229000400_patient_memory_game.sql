-- Clasificacion del juego de memoria. Solo alias y mejor tiempo por paciente.
begin;

create table if not exists public.pillbox_memory_records (
    user_id uuid primary key references auth.users(id) on delete cascade,
    alias text not null check (char_length(alias) between 2 and 24 and alias !~ '[[:cntrl:]]'),
    best_ms bigint not null check (best_ms between 1 and 86400000),
    achieved_at timestamptz not null default now()
);
alter table public.pillbox_memory_records enable row level security;
revoke all on table public.pillbox_memory_records from public, anon, authenticated;

create or replace function public.pillbox_memory_submit(p_alias text, p_elapsed_ms bigint)
returns boolean
language plpgsql security definer set search_path = ''
as $fn$
declare
    v_user uuid := auth.uid();
    v_alias text := btrim(p_alias);
begin
    if v_user is null or public.pillbox_my_role() is distinct from 'user' then
        raise exception 'patient_required' using errcode = '42501';
    end if;
    if v_alias is null or char_length(v_alias) not between 2 and 24
        or v_alias ~ '[[:cntrl:]]'
        or p_elapsed_ms is null or p_elapsed_ms not between 1 and 86400000 then
        raise exception 'invalid_memory_record' using errcode = '22023';
    end if;
    insert into public.pillbox_memory_records as r (user_id, alias, best_ms, achieved_at)
    values (v_user, v_alias, p_elapsed_ms, clock_timestamp())
    on conflict (user_id) do update set
        alias = excluded.alias,
        best_ms = least(r.best_ms, excluded.best_ms),
        achieved_at = case when excluded.best_ms < r.best_ms then excluded.achieved_at else r.achieved_at end;
    return true;
end;
$fn$;

create or replace function public.pillbox_memory_rankings()
returns table ("position" bigint, alias text, best_ms bigint, mine boolean)
language plpgsql stable security definer set search_path = ''
as $fn$
begin
    if auth.uid() is null or public.pillbox_my_role() is distinct from 'user' then
        raise exception 'patient_required' using errcode = '42501';
    end if;
    return query
        with ranked as (
            select row_number() over (order by r.best_ms, r.achieved_at, r.user_id) as pos,
                   r.alias, r.best_ms, r.user_id
            from public.pillbox_memory_records r
        )
        select q.pos, q.alias, q.best_ms, q.user_id = auth.uid()
        from ranked q
        where q.pos <= 50 or q.user_id = auth.uid()
        order by q.pos;
end;
$fn$;

revoke all on function public.pillbox_memory_submit(text, bigint) from public, anon, authenticated;
revoke all on function public.pillbox_memory_rankings() from public, anon, authenticated;
grant execute on function public.pillbox_memory_submit(text, bigint) to authenticated;
grant execute on function public.pillbox_memory_rankings() to authenticated;
notify pgrst, 'reload schema';
commit;
