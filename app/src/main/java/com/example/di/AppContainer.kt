package com.example.di

import android.content.Context
import com.example.data.local.MessagesDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.repository.MessagesRepository
import com.example.data.source.DeviceSmsDataSource
import com.example.data.source.InboxSnapshotCache

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val database = MessagesDatabase.getInstance(appContext)
    val deviceSmsDataSource = DeviceSmsDataSource(appContext)
    private val settingsDataStore = SettingsDataStore(appContext)
    private val snapshotCache = InboxSnapshotCache(appContext.filesDir)

    val messagesRepository = MessagesRepository(
        deviceSmsDataSource = deviceSmsDataSource,
        threadMetaDao = database.threadMetaDao(),
        settingsDataStore = settingsDataStore,
        snapshotCache = snapshotCache
    )
}
