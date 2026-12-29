-- Acceso del servidor a las dos columnas que usa admin-list-users.
-- El bucket avatars sigue privado y la función verifica el rol del solicitante.
begin;
grant select (user_id, avatar_path) on public.profiles to service_role;
notify pgrst, 'reload schema';
commit;

select has_column_privilege('service_role','public.profiles','user_id','SELECT')
   and has_column_privilege('service_role','public.profiles','avatar_path','SELECT') as fotos_en_directorio;