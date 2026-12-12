# Keep WebView @JavascriptInterface bridges and methods intact for JS interop.
-keepattributes RuntimeVisibleAnnotations
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.nimrc.piano.score.ScoreWeb$Bridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.nimrc.piano.score.HandsWeb$Bridge {
    @android.webkit.JavascriptInterface <methods>;
}
