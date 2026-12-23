# The native part looks up these classes and their members by name. Everything else may be shortened.
-keep class com.google.mediapipe.framework.** { *; }
# Lite protocol buffers find their own fields by name.
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.auto.value.**
-dontwarn javax.lang.model.**
