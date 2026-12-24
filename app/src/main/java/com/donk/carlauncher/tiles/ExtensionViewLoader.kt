package com.donk.carlauncher.tiles

import android.content.Context
import dalvik.system.PathClassLoader

/**
 * Loads tile content view classes from provider APKs (declared via the `view`
 * attribute in tiles.xml). The loader is parent-first: classes the launcher
 * itself bundles — notably the shared tileapi interface — resolve to the
 * launcher's copy, so both sides see one identical interface class; everything
 * else comes from the provider's APK. Failures are cached too.
 */
object ExtensionViewLoader {

    private val loaders = mutableMapOf<String, ClassLoader>()
    private val classes = mutableMapOf<String, Class<*>?>()

    fun load(context: Context, providerPackage: String, className: String): Class<*>? {
        val key = "$providerPackage/$className"
        if (classes.containsKey(key)) return classes[key]
        val cls = try {
            val loader = loaders.getOrPut(providerPackage) {
                val info = context.packageManager.getApplicationInfo(providerPackage, 0)
                PathClassLoader(info.sourceDir, ExtensionViewLoader::class.java.classLoader)
            }
            Class.forName(className, true, loader)
        } catch (e: Exception) {
            null
        }
        classes[key] = cls
        return cls
    }
}
