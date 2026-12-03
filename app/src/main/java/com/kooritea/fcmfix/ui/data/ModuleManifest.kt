package com.kooritea.fcmfix.ui.data

import android.content.Context
import android.util.Log
import io.github.libxposed.api.XposedInterface
import java.util.Properties

/**
 * The module's own declaration in META-INF/xposed/module.prop.
 *
 * The interface library this app links against (101) is not the API level the hook side targets
 * (102), so reporting XposedInterface.LIB_API as "the API the module is built for" was wrong:
 * the status footer said 101 while module.prop and the README say 102.
 */
object ModuleManifest {
    private const val TAG = "ModuleManifest"
    private const val PATH = "META-INF/xposed/module.prop"

    @Volatile
    private var cached: Int? = null

    /** targetApiVersion from module.prop; falls back to the linked interface level. */
    fun targetApiVersion(context: Context): Int {
        cached?.let { return it }
        val declared = read(context) ?: XposedInterface.LIB_API
        cached = declared
        return declared
    }

    private fun read(context: Context): Int? {
        val stream = try {
            // Packaged as a Java resource; assets is only a fallback for a repackaged APK.
            ModuleManifest::class.java.classLoader?.getResourceAsStream(PATH)
                ?: context.assets.open(PATH)
        } catch (e: Throwable) {
            Log.w(TAG, "cannot open $PATH", e)
            return null
        }
        return try {
            stream.use { input ->
                val props = Properties()
                props.load(input)
                props.getProperty("targetApiVersion")?.trim()?.toIntOrNull()
            }
        } catch (e: Throwable) {
            Log.w(TAG, "cannot parse $PATH", e)
            null
        }
    }
}
