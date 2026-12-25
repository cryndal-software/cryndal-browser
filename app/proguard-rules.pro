# Copyright © 2026 Cryndal Software
#
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at https://mozilla.org/MPL/2.0/.

# --- JavaScript Interfaces for WebView (CRITICAL) ---
-keepattributes JavascriptInterface
-keepattributes *Annotation*
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep the specific JS Bridge inner classes in BrowserViewModel
-keepclassmembers class com.cryndal.browser.ui.browser.BrowserViewModel$* {
    @android.webkit.JavascriptInterface <methods>;
}

# --- Core App Classes and Providers ---
-keep class com.cryndal.browser.CryndalApp { *; }
-keep class com.cryndal.browser.MainActivity { *; }
-keep class com.cryndal.browser.ui.player.PlayerActivity { *; }
-keep class com.cryndal.browser.core.ApkProvider { *; }

# --- Keep model and data structures ---
-keep class com.cryndal.browser.ui.browser.TabSnapshot { *; }
-keep class com.cryndal.browser.ui.browser.ClosedTabRecord { *; }
-keep class com.cryndal.browser.ui.browser.ReaderData { *; }
-keep class com.cryndal.browser.ui.browser.SavedSite { *; }
-keep class com.cryndal.browser.ui.browser.PageRecord { *; }
-keep class com.cryndal.browser.ui.browser.SuggestItem { *; }
-keep class com.cryndal.browser.ui.browser.AutofillPrompt { *; }
-keep class com.cryndal.browser.ui.browser.LinkSheetData { *; }
-keep class com.cryndal.browser.ui.browser.DownloadPickerData { *; }
-keep class com.cryndal.browser.ui.browser.TubePickerData { *; }
-keep class com.cryndal.browser.ui.browser.PendingSslWarning { *; }
-keep class com.cryndal.browser.ui.browser.UpdatePromptData { *; }
-keep class com.cryndal.browser.ui.browser.DoneBannerData { *; }
-keep class com.cryndal.browser.core.DownloadRecord { *; }
-keep class com.cryndal.browser.media.TubeStream { *; }
-keep class com.cryndal.browser.media.MediaCandidate { *; }
-keep class com.cryndal.browser.media.DownloadApps$App { *; }
-keep class com.cryndal.browser.security.Creds$Entry { *; }

# --- Kotlin Serialization ---
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * {
    *** Companion;
}
-keepclasseswithmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keepclassmembers class * {
    @kotlinx.serialization.Serializable class *;
}

# --- Kotlin Serialization / Navigation typed routes ---
-keepclassmembers class com.cryndal.browser.** {
    *** Companion;
}
-keepclasseswithmembers class com.cryndal.browser.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cryndal.browser.**$$serializer { *; }
-keep class com.cryndal.browser.ui.*Route { *; }
-keep class com.cryndal.browser.ui.**Route { *; }

# --- WorkManager / Room ---
-keep class com.cryndal.browser.watch.WatchWorker { *; }
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class androidx.work.impl.model.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class * extends androidx.work.ListenableWorker { *; }

# --- AndroidX WebKit (optional features are called through reflection/version checks) ---
-keep class androidx.webkit.** { *; }

# --- Media3 / ExoPlayer & Biometric ---
-dontwarn androidx.media3.**
-dontwarn androidx.biometric.**
