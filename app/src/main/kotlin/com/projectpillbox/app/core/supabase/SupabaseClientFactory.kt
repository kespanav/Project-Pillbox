package com.projectpillbox.app.core.supabase

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage

internal fun SupabaseConfig.createClient(): SupabaseClient =
    createSupabaseClient(supabaseUrl = url, supabaseKey = publishableKey) {
        install(Auth)
        install(Postgrest)
        install(Storage)
        install(Functions)
    }
