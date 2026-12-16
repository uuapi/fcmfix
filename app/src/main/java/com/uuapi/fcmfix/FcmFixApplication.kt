package com.uuapi.fcmfix

import android.app.Application
import com.itos.coui.material3.CouiMaterial3Style
import com.itos.coui.theme.Coui
import com.uuapi.fcmfix.util.L10n
import java.util.Locale

/**
 * Initialises COUI-Kit once, before any Compose UI is created.
 *
 * [Coui.initialize] binds COUI's default palette/type to the host MaterialTheme through the
 * optional coui-material3 adapter, so COUI components follow dynamic colour and theme animation
 * automatically. Calling it more than once throws, so it lives here and nowhere else.
 */
class FcmFixApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        L10n.useLocale(Locale.getDefault())
        Coui.initialize(defaultStyle = CouiMaterial3Style())
    }
}
