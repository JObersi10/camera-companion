# The native part looks up these classes and their members by name. Everything else may be shortened.
-keep class com.google.mediapipe.framework.** { *; }
# The log of MediaPipe looks for its own name among the callers. Without this, hands and things are never found in release builds.
-keep class com.google.common.flogger.** { *; }
# Lite protocol buffers find their own fields by name.
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.auto.value.**
-dontwarn javax.lang.model.**
