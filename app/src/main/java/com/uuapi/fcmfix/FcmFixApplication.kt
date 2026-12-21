package com.uuapi.fcmfix

import android.app.Application
import com.uuapi.apkuikit.ApkUiKit
import com.uuapi.fcmfix.util.L10n
import java.util.Locale

/** Initialises ApkUiKit once, before any Compose UI is created. */
class FcmFixApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        L10n.useLocale(Locale.getDefault())
        ApkUiKit.initialize()
    }
}
