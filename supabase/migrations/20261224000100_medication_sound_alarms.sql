begin;

alter table public.medication_schedules
  add column if not exists sound_alarm boolean not null default false;

notify pgrst, 'reload schema';

commit;

select column_name, column_default
from information_schema.columns
where table_schema = 'public' and table_name = 'medication_schedules' and column_name = 'sound_alarm';
