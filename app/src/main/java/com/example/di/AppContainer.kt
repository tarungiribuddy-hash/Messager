package com.example.di

import android.content.Context
import com.example.data.local.MessagesDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.repository.MessagesRepository
import com.example.data.source.DeviceSmsDataSource

class AppContainer(context: Context) {
    private val database = MessagesDatabase.getInstance(context)
    private val deviceSmsDataSource = DeviceSmsDataSource(context)
    private val settingsDataStore = SettingsDataStore(context)

    val messagesRepository = MessagesRepository(
        deviceSmsDataSource = deviceSmsDataSource,
        threadMetaDao = database.threadMetaDao(),
        settingsDataStore = settingsDataStore
    )
}
