package com.danielsapps.budget1337

import android.app.Application
import com.danielsapps.budget1337.data.local.BudgetDatabase
import com.danielsapps.budget1337.data.repository.BudgetRepository
import com.danielsapps.budget1337.sync.SimpleFinCredentialStore
import com.danielsapps.budget1337.ui.theme.AppPreferencesStore
import com.danielsapps.budget1337.worker.BudgetAutomationWorker

class BudgetApplication : Application() {

    val database: BudgetDatabase by lazy {
        BudgetDatabase.getInstance(this)
    }

    val repository: BudgetRepository by lazy {
        BudgetRepository(database)
    }

    val simpleFinCredentialStore: SimpleFinCredentialStore by lazy {
        SimpleFinCredentialStore(this)
    }

    val appPreferencesStore: AppPreferencesStore by lazy {
        AppPreferencesStore(this)
    }

    override fun onCreate() {
        super.onCreate()
        BudgetAutomationWorker.schedule(this)
    }
}
