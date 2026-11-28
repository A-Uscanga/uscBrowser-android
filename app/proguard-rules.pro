# Project specific ProGuard / R8 rules.

# The page calls these from JavaScript (WebView.addJavascriptInterface): they must keep their names.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
