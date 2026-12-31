package com.example

import android.app.Application
import com.example.di.AppContainer

class MessagesApp : Application() {
    val container: AppContainer by lazy(LazyThreadSafetyMode.NONE) { AppContainer(this) }
}
