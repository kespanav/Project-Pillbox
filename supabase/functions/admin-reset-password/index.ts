// Project Pillbox - cambio administrativo de contraseña.
// Desplegar como admin-reset-password con la verificación JWT activada.
import { withSupabase } from "npm:@supabase/server@1";

function reply(status: number, body: unknown) {
  return Response.json(body, {
    status,
    headers: { "Cache-Control": "private, no-store", Vary: "Authorization" },
  });
}

function fail(status: number, error: string) {
  return reply(status, { error });
}

export default {
  fetch: withSupabase({ auth: "user" }, async (req, ctx) => {
    if (req.method !== "POST") return fail(405, "method_not_allowed");
    let submitted = false;
    try {
      const actor = ctx.jwtClaims?.sub;
      const session = ctx.jwtClaims?.session_id;
      if (typeof actor !== "string" || !actor || typeof session !== "string" || !session) {
        return fail(401, "session_required");
      }
      // Validar el rol y la vigencia de la sesión mediante el cliente del solicitante.
      const checked = await ctx.supabase.rpc("pillbox_my_role");
      if (checked.error) return fail(500, "role_check_failed");
      if (checked.data !== "admin") return fail(403, "forbidden");

      if (req.headers.get("content-type")?.split(";")[0].trim().toLowerCase() !== "application/json") {
        return fail(415, "json_required");
      }
      let input: unknown;
      try { input = await req.json(); }
      catch { return fail(400, "invalid_json"); }
      if (!input || typeof input !== "object" || Array.isArray(input)) return fail(400, "invalid_fields");
      const body = input as Record<string, unknown>;
      const { user_id, action, password } = body;
      if (action !== "check" && action !== "update") return fail(400, "invalid_fields");
      const expected = action === "check" ? ["user_id", "action"] : ["user_id", "action", "password"];
      if (Object.keys(body).length !== expected.length || Object.keys(body).some((key) => !expected.includes(key))) {
        return fail(400, "invalid_fields");
      }
      if (typeof user_id !== "string" ||
          !/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i.test(user_id)) {
        return fail(400, "invalid_fields");
      }
      const targetId = user_id.toLowerCase();
      if (targetId === actor.toLowerCase()) return fail(403, "protected");
      if (action === "update" && (typeof password !== "string" || !password.trim() ||
          Array.from(password).length < 8 || /\p{Cc}/u.test(password) ||
          new TextEncoder().encode(password).length > 72)) return fail(400, "invalid_password");

      // Comprobaciones del servidor en ambas operaciones: no confiar en el ID ni rol de Android.
      const server = ctx.supabaseAdmin;
      const access = await server.from("user_roles").select("role_code,blocked_at")
        .eq("user_id", targetId).maybeSingle();
      if (access.error) return fail(502, "request_failed");
      if (!access.data || access.data.role_code !== "user") return fail(403, "protected");
      if (access.data.blocked_at !== null) return fail(409, "blocked");
      const current = await server.auth.admin.getUserById(targetId);
      if (current.error) return current.error.status === 404 || current.error.code === "user_not_found"
        ? fail(404, "target_not_found") : fail(502, "request_failed");
      const user = current.data.user;
      if (!user || user.id !== targetId || !user.email) return fail(404, "target_not_found");
      if (user.banned_until && Date.parse(user.banned_until) > Date.now()) return fail(409, "blocked");

      if (action === "check") {
        return reply(200, { action: "check", user_id: targetId, email: user.email,
          blocked: false, eligible: true, updated: false });
      }

      // Auth genera el hash de la contraseña. No usar SQL sobre encrypted_password,
      // no devolver credenciales, no enviar enlaces y no modificar correo o rol.
      submitted = true;
      const result = await server.auth.admin.updateUserById(targetId, { password: password as string });
      if (result.error) {
        if (result.error.code === "weak_password") return fail(400, "weak_password");
        if (result.error.status === 429) return fail(429, "rate_limited");
        if (result.error.status === 400 || result.error.status === 422) return fail(400, "invalid_password");
        if (result.error.status === 404 || result.error.code === "user_not_found") return fail(404, "target_not_found");
        return fail(502, "password_update_uncertain");
      }
      if (result.data.user?.id !== targetId) return fail(502, "password_update_uncertain");
      return reply(200, { action: "update", user_id: targetId, updated: true });
    } catch {
      // No registrar el cuerpo ni el error de Auth, que pueden contener datos sensibles.
      return submitted ? fail(502, "password_update_uncertain") : fail(500, "request_failed");
    }
  }),
};
