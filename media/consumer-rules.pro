-keepclasseswithmembernames class io.github.jobersi10.cameracompanion.media.** { native <methods>; }
# Made from C++ by name.
-keep class io.github.jobersi10.cameracompanion.media.DeepPhoto { <init>(int, int, java.nio.ByteBuffer); }
# metadata-extractor makes these by their class. Without this, looking at the details of a photo crashes release builds.
-keep class * extends com.drew.metadata.Directory { <init>(...); }
