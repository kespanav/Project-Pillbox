// Project Pillbox | Paso 7.1 | Edge Function: admin-list-users
// Pegar en index.ts del editor de Supabase. Mantener verify_jwt activado.
// POST con sesión de Supabase Auth. Cuerpo opcional: {"page":1,"perPage":20}
// Requiere el paso 4B. No pegar claves ni contraseñas en este archivo.
import { withSupabase } from "npm:@supabase/server@1";

function reply(status: number, data: unknown): Response {
  return Response.json(data, {
    status,
    headers: { "Cache-Control": "private, no-store", "Vary": "Authorization" },
  });
}

export default {
  fetch: withSupabase({ auth: "user" }, async (req, ctx) => {
    if (req.method !== "POST") return reply(405, { error: "Usa POST." });
    try {
      // Usar el cliente del solicitante para comprobar sesión, bloqueo y rol.
      // El rol nunca se toma del cuerpo de la solicitud ni de los metadatos.
      const { data: role, error: roleError } =
        await ctx.supabase.rpc("pillbox_my_role");
      if (roleError) return reply(500, { error: "No se pudo verificar el rol del paso 4B." });
      if (role !== "admin") return reply(403, { error: "Acceso denegado." });

      let body: unknown;
      try {
        const raw = await req.text();
        body = raw.trim() ? JSON.parse(raw) : {};
      } catch {
        return reply(400, { error: "JSON inválido." });
      }
      if (!body || typeof body !== "object" || Array.isArray(body) ||
          Object.keys(body).some((k) => k !== "page" && k !== "perPage")) {
        return reply(400, { error: "Solo se admiten page y perPage." });
      }
      const { page = 1, perPage = 20 } = body as Record<string, unknown>;
      if (typeof page !== "number" || !Number.isInteger(page) || page < 1 || page > 1000000 ||
          typeof perPage !== "number" || !Number.isInteger(perPage) || perPage < 1 || perPage > 50) {
        return reply(400, { error: "Usa enteros: page de 1 a 1000000 y perPage de 1 a 50." });
      }

      // Solo después de autorizar al administrador se usa el cliente privilegiado.
      const { data, error } = await ctx.supabaseAdmin.auth.admin.listUsers({ page, perPage });
      if (error) return reply(502, { error: "No se pudo consultar Supabase Auth." });
      const access = new Map<string, { role: string; blocked: boolean }>();
      if (data.users.length > 0) {
        const { data: rows, error: lookupError } = await ctx.supabaseAdmin
          .from("user_roles")
          .select("user_id,role_code,blocked_at")
          .in("user_id", data.users.map((u) => u.id));
        if (lookupError || !rows) return reply(500, { error: "No se pudieron consultar los roles." });
        for (const row of rows) {
          access.set(row.user_id, { role: row.role_code, blocked: row.blocked_at !== null });
        }
      }
      // Compartir únicamente avatares de las cuentas de esta página.
      // Si el proyecto aún no tiene la migración de perfiles, devolver el listado sin fotos.
      const avatars = new Map<string, string>();
      if (data.users.length > 0) {
        try {
          const ids = data.users.map((user) => user.id);
          const { data: profiles, error: profileError } = await ctx.supabaseAdmin.from("profiles")
            .select("user_id,avatar_path").in("user_id", ids).not("avatar_path", "is", null);
          if (profileError) console.warn('No se pudieron leer los avatares del directorio', profileError.code);
          const files = new Map<string, string>();
          for (const profile of profiles ?? []) {
            const path = profile.avatar_path;
            if (typeof path === "string" && ids.includes(profile.user_id) &&
                path.startsWith(`${profile.user_id}/`) &&
                /^profile-[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}\.jpg$/.test(path.split("/")[1]) &&
                path.split("/").length === 2) files.set(path, profile.user_id);
          }
          if (files.size > 0) {
            const { data: signed, error: signingError } = await ctx.supabaseAdmin.storage.from("avatars")
              .createSignedUrls([...files.keys()], 120);
            if (signingError) console.warn('No se pudieron firmar los avatares del directorio', signingError.status);
            for (const item of signed ?? []) {
              const owner = item.path ? files.get(item.path) : undefined;
              if (owner && !item.error && item.signedUrl) avatars.set(owner, item.signedUrl);
            }
          }
        } catch {
          // Las iniciales se muestran si la foto no está disponible.
        }
      }
      // No devolver objetos completos de Auth, datos clínicos ni tokens de sesión.
      const users = data.users.map((u) => {
        const state = access.get(u.id);
        return {
          id: u.id,
          email: u.email ?? null,
          role: state?.role ?? null,
          blocked_in_pillbox: state?.blocked ?? null,
          last_sign_in_at: u.last_sign_in_at ?? null,
          avatar_url: avatars.get(u.id) ?? null,
        };
      });
      return reply(200, { page, perPage, users });
    } catch {
      return reply(500, { error: "No se pudo completar la consulta." });
    }
  }),
};
