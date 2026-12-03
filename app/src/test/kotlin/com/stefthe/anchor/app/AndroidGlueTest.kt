package com.stefthe.anchor.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.provider.Settings
import com.stefthe.anchor.blocking.AnchorAccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AndroidGlueTest {
    private val context: Context = org.robolectric.RuntimeEnvironment.getApplication()

    @Test
    fun blockListPersists() {
        val store = BlockListStore(context)
        assertTrue(store.load().isEmpty())
        store.save(setOf("com.a", "com.b"))
        assertEquals(setOf("com.a", "com.b"), BlockListStore(context).load())
    }

    @Test
    fun installedAppsListsLaunchablesExceptSelfAndDedupes() {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        fun info(pkg: String) =
            ResolveInfo().apply {
                activityInfo =
                    ActivityInfo().apply {
                        packageName = pkg
                        name = "$pkg.Main"
                        applicationInfo =
                            android.content.pm
                                .ApplicationInfo()
                                .apply { packageName = pkg }
                    }
                nonLocalizedLabel = pkg.uppercase()
            }
        val pm = shadowOf(context.packageManager)
        listOf("com.a", "com.a", context.packageName).forEach { pm.addResolveInfoForIntent(launcher, info(it)) }
        assertEquals(listOf(AppEntry("com.a", "COM.A")), InstalledApps(context).list())
    }

    @Test
    fun gatewayReportsNotGrantedAndBuildsSettingsIntents() {
        val gw = AndroidPermissionGateway(context)
        assertFalse(gw.isGranted(AnchorPermission.Accessibility))
        val actions = AnchorPermission.entries.map { gw.settingsIntent(it).action }
        assertEquals(
            listOf(
                Settings.ACTION_ACCESSIBILITY_SETTINGS,
                Settings.ACTION_USAGE_ACCESS_SETTINGS,
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Settings.ACTION_APP_NOTIFICATION_SETTINGS,
            ),
            actions,
        )
    }

    @Test
    fun accessibilityGrantedWhenServiceEnabled() {
        val name = ComponentName(context, AnchorAccessibilityService::class.java).flattenToShortString()
        val key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        Settings.Secure.putString(context.contentResolver, key, name)
        assertTrue(AndroidPermissionGateway(context).isGranted(AnchorPermission.Accessibility))
    }
}
