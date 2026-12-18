package com.example.safetyfirst

import android.app.Application
import com.example.safetyfirst.data.WeeklyReportWorker
import com.example.safetyfirst.feeds.FeedRepository
import com.example.safetyfirst.feeds.FeedUpdateWorker
import com.example.safetyfirst.threat.ThreatEngine
import com.example.safetyfirst.ui.AppPrefs

class SafetyFirstApp : Application() {
    override fun onCreate() {
        super.onCreate()
        FeedUpdateWorker.schedule(this)
        if (!FeedRepository.hasAnyData(this)) FeedUpdateWorker.runNow(this)
        if (AppPrefs.getWeeklyReports(this)) WeeklyReportWorker.schedule(this)
        // Load the model and cached feeds off the main thread so startup stays snappy.
        Thread {
            ThreatEngine.init(this)
            FeedRepository.loadCached(this)
        }.start()
    }
}
