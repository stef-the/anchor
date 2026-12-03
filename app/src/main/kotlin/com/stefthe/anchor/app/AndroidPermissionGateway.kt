package com.stefthe.anchor.app

import android.Manifest
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.stefthe.anchor.blocking.AnchorAccessibilityService

/** Android glue: grant state and Settings intent per [AnchorPermission]. Needs a device to verify. */
class AndroidPermissionGateway(
    private val context: Context,
) : PermissionChecker {
    override fun isGranted(permission: AnchorPermission): Boolean =
        when (permission) {
            AnchorPermission.Accessibility -> accessibilityEnabled()
            AnchorPermission.UsageAccess -> usageAccessGranted()
            AnchorPermission.DrawOverApps -> Settings.canDrawOverlays(context)
            AnchorPermission.Notifications -> notificationsGranted()
        }

    fun settingsIntent(permission: AnchorPermission): Intent {
        val pkg = Uri.parse("package:${context.packageName}")
        return when (permission) {
            AnchorPermission.Accessibility -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            AnchorPermission.UsageAccess -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, pkg)
            AnchorPermission.DrawOverApps -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)
            AnchorPermission.Notifications ->
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun accessibilityEnabled(): Boolean {
        val me = ComponentName(context, AnchorAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        return enabled?.split(':')?.any { it.equals(me, ignoreCase = true) } == true
    }

    private fun usageAccessGranted(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun notificationsGranted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}
