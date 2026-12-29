// Project Pillbox · admin-create-user · index.ts
// Instala primero 20261223000100_admin_create_account.sql.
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
      const checked = await ctx.supabase.rpc("pillbox_my_role");
      if (checked.error) return fail(500, "role_check_failed");
      if (checked.data !== "admin") return fail(403, "forbidden");

      if (req.headers.get("content-type")?.split(";")[0].trim().toLowerCase() !== "application/json") {
        return fail(415, "json_required");
      }
      let input: unknown;
      try {
        input = await req.json();
      } catch {
        return fail(400, "invalid_json");
      }
      if (!input || typeof input !== "object" || Array.isArray(input) ||
          Object.keys(input).length !== 3 || !("email" in input) ||
          !("password" in input) || !("role" in input)) return fail(400, "invalid_fields");
      const email = typeof input.email === "string" ? input.email.trim() : "";
      const { password, role } = input;
      if (role !== "user" && role !== "admin") return fail(400, "invalid_role");
      if (email.length > 254 || !/^[^\s@]+@[^\s@.]+(?:\.[^\s@.]+)+$/.test(email)) {
        return fail(400, "invalid_email");
      }
      if (typeof password !== "string" || !password.trim() || password.length > 72 ||
          Array.from(password).length < 8 || /\p{Cc}/u.test(password) ||
          new TextEncoder().encode(password).length > 72) return fail(400, "invalid_password");

      const server = ctx.supabaseAdmin;
      const reservation = await server.rpc("pillbox_prepare_account", {
        p_actor: actor, p_session: session, p_role: role,
      });
      if (reservation.error?.code === "42501") return fail(403, "forbidden");
      if (reservation.error || typeof reservation.data !== "string" || !reservation.data) {
        return fail(500, "check_sql_installation");
      }

      // La contraseña se entrega exclusivamente a Auth. El rol de Pillbox se
      // resuelve en el trigger, sin modificar el rol de Postgres ni los metadatos.
      const id = reservation.data;
      submitted = true;
      const { data, error } = await server.auth.admin.createUser({
        id, email, password, email_confirm: true,
      });
      if (error) {
        if (error.code === "email_exists" || error.code === "user_already_exists" || error.status === 409) {
          return fail(409, "email_exists");
        }
        if (error.code === "weak_password") return fail(400, "weak_password");
        if (error.code === "email_address_invalid") return fail(400, "invalid_email");
        if (error.status === 429) return fail(429, "rate_limited");
        if (error.status === 400 || error.status === 422) return fail(400, "auth_rejected");
        return fail(502, "creation_uncertain");
      }
      const user = data.user;
      if (!user?.id) return fail(502, "creation_uncertain");
      // Si se pierde la consulta de comprobación, nunca repetir la creación.
      let actual: string | null = null;
      try {
        const result = await server.from("user_roles").select("role_code").eq("user_id", user.id).single();
        if (!result.error && ["user", "admin"].includes(result.data?.role_code)) {
          actual = result.data.role_code;
        }
      } catch {
        // La cuenta ya existe. El panel debe indicar que falta comprobar su rol.
      }
      const confirmed = Boolean(user.email_confirmed_at);
      return reply(201, {
        id: user.id, created: true, role: actual, email_confirmed: confirmed,
        review_required: user.id !== id || actual !== role || !confirmed,
      });
    } catch {
      return submitted ? fail(502, "creation_uncertain") : fail(500, "request_failed");
    }
  }),
};
