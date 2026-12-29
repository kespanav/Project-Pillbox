-- Expose the existing record timestamp without changing stored scores.
begin;

drop function if exists public.pillbox_memory_rankings();

create function public.pillbox_memory_rankings()
returns table ("position" bigint, alias text, best_ms bigint, mine boolean, achieved_at timestamptz)
language plpgsql stable security definer set search_path = ''
as $fn$
begin
    if auth.uid() is null or public.pillbox_my_role() is distinct from 'user' then
        raise exception 'patient_required' using errcode = '42501';
    end if;
    return query
        with ranked as (
            select row_number() over (order by r.best_ms, r.achieved_at, r.user_id) as pos,
                   r.alias, r.best_ms, r.user_id, r.achieved_at
            from public.pillbox_memory_records r
        )
        select q.pos, q.alias, q.best_ms, q.user_id = auth.uid(), q.achieved_at
        from ranked q
        where q.pos <= 50 or q.user_id = auth.uid()
        order by q.pos;
end;
$fn$;

revoke all on function public.pillbox_memory_rankings() from public, anon, authenticated;
grant execute on function public.pillbox_memory_rankings() to authenticated;
notify pgrst, 'reload schema';
commit;
