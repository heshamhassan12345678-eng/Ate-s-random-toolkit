package com.accessibilitygiver

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** An installed app that has at least one accessibility service. */
data class AccessibilityApp(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap,
    val services: List<ComponentName>,
    val isSystem: Boolean,
)

/**
 * Reads and writes the two secure settings Android uses for accessibility:
 *  - enabled_accessibility_services: colon-separated list of "package/ServiceClass"
 *  - accessibility_enabled: 1 when any service is on
 *
 * Writes go directly through Settings.Secure once we hold WRITE_SECURE_SETTINGS
 * (granted to ourselves via Shizuku), otherwise through `settings put` in the Shizuku service.
 */
class AccessibilityController(
    private val context: Context,
    private val shizuku: ShizukuManager,
) {
    private val resolver = context.contentResolver
    private val writeLock = Mutex()

    fun hasDirectAccess(): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    /** Uses Shizuku once to grant ourselves WRITE_SECURE_SETTINGS. */
    suspend fun tryGrantSelfWriteSecureSettings(): Boolean = withContext(Dispatchers.IO) {
        if (hasDirectAccess()) return@withContext true
        if (!shizuku.isReady) return@withContext false
        runCatching {
            shizuku.service().exec(
                arrayOf(PM, "grant", context.packageName, Manifest.permission.WRITE_SECURE_SETTINGS)
            )
        }
        hasDirectAccess()
    }

    suspend fun loadApps(): List<AccessibilityApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val am = requireNotNull(context.getSystemService(AccessibilityManager::class.java))
        val iconPx = (48 * context.resources.displayMetrics.density).toInt().coerceAtLeast(48)

        am.installedAccessibilityServiceList
            .mapNotNull { it.resolveInfo?.serviceInfo }
            .filter { it.packageName != context.packageName }
            .groupBy { it.packageName }
            .map { (pkg, services) ->
                val appInfo = services.first().applicationInfo
                AccessibilityApp(
                    packageName = pkg,
                    label = appInfo.loadLabel(pm).toString(),
                    icon = appInfo.loadIcon(pm).toBitmap(iconPx, iconPx).asImageBitmap(),
                    services = services.map { ComponentName(it.packageName, it.name) }.distinct(),
                    isSystem = appInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                )
            }
            .sortedWith(compareBy<AccessibilityApp> { it.isSystem }.thenBy { it.label.lowercase() })
    }

    suspend fun enabledComponents(): Set<ComponentName> =
        readEnabledEntries().mapNotNull { ComponentName.unflattenFromString(it) }.toSet()

    /**
     * Turns the given services on or off in a single write, so a batch of
     * apps is applied at once. Entries we don't touch are kept as they were.
     */
    suspend fun setEnabled(components: Collection<ComponentName>, enable: Boolean) =
        writeLock.withLock {
            withContext(Dispatchers.IO) {
                if (!hasDirectAccess()) tryGrantSelfWriteSecureSettings()
                if (!hasDirectAccess() && !shizuku.isReady) {
                    throw IllegalStateException("Start Shizuku and allow Accessibility Giver first")
                }

                val targets = components.toSet()
                val kept = readEnabledEntries().filter { ComponentName.unflattenFromString(it) !in targets }
                val entries = if (enable) kept + targets.map { it.flattenToString() } else kept
                val value = entries.distinct().joinToString(SEPARATOR)

                writeSecure(KEY_SERVICES, value)
                if (entries.isNotEmpty()) writeSecure(KEY_ENABLED, "1")
            }
        }

    private suspend fun readEnabledEntries(): List<String> = withContext(Dispatchers.IO) {
        val raw = runCatching { Settings.Secure.getString(resolver, KEY_SERVICES) }.getOrNull()
            ?: if (shizuku.isReady) {
                runCatching {
                    shizuku.service().exec(arrayOf(SETTINGS, "get", "secure", KEY_SERVICES)).trim()
                }.getOrNull()?.takeUnless { it == "null" }
            } else null
        raw.orEmpty().split(SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }
    }

    private suspend fun writeSecure(key: String, value: String) {
        if (hasDirectAccess()) {
            if (!Settings.Secure.putString(resolver, key, value)) {
                throw IllegalStateException("Android refused to change $key")
            }
        } else {
            shizuku.service().exec(arrayOf(SETTINGS, "put", "secure", key, value))
        }
    }

    companion object {
        private const val KEY_SERVICES = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        private const val KEY_ENABLED = Settings.Secure.ACCESSIBILITY_ENABLED
        private const val SEPARATOR = ":"
        private const val SETTINGS = "/system/bin/settings"
        private const val PM = "/system/bin/pm"
    }
}
