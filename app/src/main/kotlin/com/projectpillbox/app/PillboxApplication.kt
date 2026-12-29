package com.projectpillbox.app

import android.app.Application
import com.projectpillbox.app.core.di.AppContainer

class PillboxApplication : Application() {
    val container by lazy { AppContainer() }
}
