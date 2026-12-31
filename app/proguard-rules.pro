# Preserve stack trace line numbers without exposing original source filenames.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# WebView JS bridge methods invoked reflectively by Chromium JavaBridge.
-keepclassmembers class com.dollchestra.aperire.ui.reader.engine.ReaderBridgeRouter {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class com.dollchestra.aperire.ui.reader.engine.WebBridgeHandler {
    @android.webkit.JavascriptInterface <methods>;
}
