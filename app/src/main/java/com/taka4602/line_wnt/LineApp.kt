package com.taka4602.line_wnt

import android.app.Application
import com.taka4602.line_wnt.data.LineRepository
import com.taka4602.line_wnt.service.Notifier

class LineApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        // The service can be revived by the system without the Activity, so the
        // repository has to be usable before any UI exists. The demo flavor has
        // no session to restore — it seeds its canned data here instead.
        if (BuildConfig.MOCK) {
            LineRepository.initMock(this)
        } else {
            LineRepository.init(this)
        }
    }
}
