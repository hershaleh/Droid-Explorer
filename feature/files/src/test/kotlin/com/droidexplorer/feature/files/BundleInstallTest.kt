package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Test

class BundleInstallTest {
    private val parts = listOf(
        "base.apk", "split_config.arm64_v8a.apk", "split_config.armeabi_v7a.apk", "split_config.x86.apk",
        "split_config.hdpi.apk", "split_config.xhdpi.apk", "split_config.xxhdpi.apk",
        "split_config.en.apk", "split_config.he.apk", "split_config.fr.apk", "split_config.pt-rBR.apk", "feature_video.apk", "icon.png", "manifest.json",
    )

    @Test fun onlyThePartsThatFitThePhoneAreChosen() {
        val d = DeviceProfile(listOf("arm64-v8a", "armeabi-v7a", "armeabi"), 440, listOf("he", "en"))
        assertEquals(listOf("base.apk", "feature_video.apk", "split_config.arm64_v8a.apk", "split_config.en.apk", "split_config.he.apk", "split_config.xxhdpi.apk"), BundleInstall.select(parts, d))
    }

    @Test fun anotherPhoneGetsItsOwnParts() {
        val d = DeviceProfile(listOf("x86_64", "x86"), 300, listOf("fr", "en"))
        assertEquals(listOf("base.apk", "feature_video.apk", "split_config.en.apk", "split_config.fr.apk", "split_config.x86.apk", "split_config.xhdpi.apk"), BundleInstall.select(parts, d))
    }

    @Test fun unsafeNamesAndNonApksAreIgnored() {
        val d = DeviceProfile(listOf("arm64-v8a"), 320, listOf("en"))
        assertEquals(listOf("a/base.apk"), BundleInstall.select(listOf("a/base.apk", "../evil.apk", "readme.txt"), d))
    }
}
