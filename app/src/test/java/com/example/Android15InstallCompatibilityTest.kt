package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies Android 15 (API 35) package compatibility, manifest declarations,
 * intent filters, FileProvider configuration, and activity startup.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Android15InstallCompatibilityTest {

    @Test
    fun packageMetadataAndSdkLevelsAreCompatibleWithAndroid15() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(Build.VERSION_CODES.VANILLA_ICE_CREAM, Build.VERSION.SDK_INT)

        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(
                (PackageManager.GET_ACTIVITIES or PackageManager.GET_PROVIDERS or PackageManager.GET_PERMISSIONS).toLong()
            )
        )
        val appInfo = pkgInfo.applicationInfo
        assertNotNull(appInfo)
        assertEquals("com.aistudio.paperpilot.vkmrqx", pkgInfo.packageName)
        assertTrue("versionCode must be >= 1", pkgInfo.longVersionCode >= 1L)
        assertTrue("minSdkVersion must support Android 15 (API 35)", appInfo!!.minSdkVersion <= 35)
        assertTrue("targetSdkVersion must be >= 24 to pass Android 15 low-target-SDK enforcement", appInfo.targetSdkVersion >= 24)
        assertTrue("targetSdkVersion should target Android 15+ (API 35+)", appInfo.targetSdkVersion >= 35)
    }

    @Test
    fun launcherPdfAndOAuthIntentFiltersResolveCleanlyOnAndroid15() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setPackage(context.packageName)
        }
        val launcherMatches = pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
        assertTrue("MainActivity must resolve as LAUNCHER", launcherMatches.any { it.activityInfo.name == MainActivity::class.java.name && it.activityInfo.exported })

        val pdfViewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("content://example/sample.pdf"), "application/pdf")
            setPackage(context.packageName)
        }
        val pdfViewMatches = pm.queryIntentActivities(pdfViewIntent, PackageManager.ResolveInfoFlags.of(0))
        assertTrue("MainActivity must handle PDF VIEW intents", pdfViewMatches.any { it.activityInfo.name == MainActivity::class.java.name })

        val oauthIntent = Intent(Intent.ACTION_VIEW, Uri.parse("${context.packageName}://oauth2redirect?code=test")).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            setPackage(context.packageName)
        }
        val oauthMatches = pm.queryIntentActivities(oauthIntent, PackageManager.ResolveInfoFlags.of(0))
        assertTrue("MainActivity must handle OAuth redirect intents", oauthMatches.any { it.activityInfo.name == MainActivity::class.java.name })
    }

    @Test
    fun fileProviderIsProperlyConfiguredAndNonExportedOnAndroid15() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val authority = "${context.packageName}.fileprovider"
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_PROVIDERS.toLong())
        )
        val provider = pkgInfo.providers?.firstOrNull { it.authority == authority }
        assertNotNull("FileProvider authority $authority must be registered", provider)
        assertFalse("FileProvider must not be exported", provider!!.exported)
        assertTrue("FileProvider must grant URI permissions", provider.grantUriPermissions)
    }

    @Test
    fun admobManifestMetadataAndAdIdPermissionAreConfiguredOnAndroid15() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(
                (PackageManager.GET_PERMISSIONS or PackageManager.GET_META_DATA).toLong()
            )
        )
        val appInfo = context.packageManager.getApplicationInfo(
            context.packageName,
            PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong())
        )
        val admobAppId = appInfo.metaData?.getString("com.google.android.gms.ads.APPLICATION_ID")
        assertNotNull("AdMob APPLICATION_ID meta-data must be declared in AndroidManifest.xml", admobAppId)
        assertTrue(
            "AdMob APPLICATION_ID must be a valid ca-app-pub identifier",
            admobAppId!!.startsWith("ca-app-pub-")
        )
        val requestedPermissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(
            "AD_ID permission must be declared for Google AdMob on Android 13-15",
            "com.google.android.gms.permission.AD_ID" in requestedPermissions
        )
    }

    @Test
    fun mainActivityCreatesCleanlyOnAndroid15() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        assertFalse(activity.isFinishing)
        controller.pause().stop().destroy()
    }
}
