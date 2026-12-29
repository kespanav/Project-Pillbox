package com.projectpillbox.app.core.di

import com.projectpillbox.app.BuildConfig
import com.projectpillbox.app.core.supabase.SupabaseConfig
import com.projectpillbox.app.core.supabase.createClient
import io.github.jan.supabase.SupabaseClient

/** Dependencias de aplicación compartidas. El arranque no requiere credenciales ni red. */
class AppContainer(
    private val config: SupabaseConfig? = SupabaseConfig.from(
        BuildConfig.SUPABASE_URL,
        BuildConfig.SUPABASE_PUBLISHABLE_KEY,
    ),
) {
    val supabase: SupabaseClient? by lazy { config?.createClient() }
}
