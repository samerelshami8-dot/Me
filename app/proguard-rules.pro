# NewPipeExtractor uses Rhino / jsoup reflectively
-dontwarn org.schabi.newpipe.extractor.**
-keep class org.schabi.newpipe.extractor.** { *; }
-dontwarn org.mozilla.javascript.**
-keep class org.mozilla.javascript.** { *; }
-dontwarn javax.script.**
-dontwarn java.beans.**
