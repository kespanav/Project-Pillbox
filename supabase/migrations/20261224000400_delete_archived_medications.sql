-- Permanent deletion is owner-scoped, archived-only, and atomic.
begin;
create or replace function public.pillbox_delete_archived_medications(p_medication_ids uuid[])
returns table(deleted_count integer)
language plpgsql
security invoker
set search_path = ''
as $$
declare
  v_owner uuid := auth.uid();
  v_count integer;
begin
  if v_owner is null or p_medication_ids is null or cardinality(p_medication_ids) < 1
     or cardinality(p_medication_ids) > 100 then
    raise exception 'invalid_request' using errcode = '22023';
  end if;
  if exists (
    select 1 from unnest(p_medication_ids) as requested(id)
    left join public.medications m on m.id = requested.id and m.user_id = v_owner
    where m.id is null or m.archived_at is null
  ) then
    raise exception 'archived_medication_required' using errcode = '42501';
  end if;
  -- Remove dependent rows explicitly so projects without ON DELETE CASCADE work too.
  delete from public.reminders r
    where r.user_id = v_owner and r.schedule_id in (
      select s.id from public.medication_schedules s
      where s.user_id = v_owner and s.medication_id = any(p_medication_ids)
    );
  delete from public.medication_logs l
    where l.user_id = v_owner and l.schedule_id in (
      select s.id from public.medication_schedules s
      where s.user_id = v_owner and s.medication_id = any(p_medication_ids)
    );
  delete from public.medication_schedules s
    where s.user_id = v_owner and s.medication_id = any(p_medication_ids);
  delete from public.medications m
    where m.user_id = v_owner and m.archived_at is not null and m.id = any(p_medication_ids);
  get diagnostics v_count = row_count;
  return query select v_count;
end;
$$;
revoke all on function public.pillbox_delete_archived_medications(uuid[]) from public, anon;
grant execute on function public.pillbox_delete_archived_medications(uuid[]) to authenticated;
commit;
