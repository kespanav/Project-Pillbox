package com.projectpillbox.app.core.supabase

import com.projectpillbox.app.core.di.AppContainer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SupabaseConfigTest {
    private val url = "https://example.supabase.co"
    private val key = "sb_publishable_example"

    @Test
    fun missingSettingsKeepClientDisabled() {
        assertNull(SupabaseConfig.from("", key))
        assertNull(SupabaseConfig.from(url, ""))
        assertNull(AppContainer(config = null).supabase)
    }

    @Test
    fun publicConfigurationNormalizesUrl() {
        val config = requireNotNull(SupabaseConfig.from("$url/", key))
        assertEquals(url, config.url)
        assertEquals(key, config.publishableKey)
    }

    @Test
    fun rejectsPrivateKeyOrPlainHttp() {
        assertThrows(IllegalArgumentException::class.java) {
            SupabaseConfig.from(url, "sb_secret_example")
        }
        assertThrows(IllegalArgumentException::class.java) {
            SupabaseConfig.from("http://example.supabase.co", key)
        }
    }
}
