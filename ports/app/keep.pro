# The manifest's classes; everything else is reached from them
-keep class org.blueos.look.** { *; }
-keep class org.blueos.arona.** { *; }
# Spine reads its attachments and timelines by class, libgdx has desktop parts that don't exist here
-keep class com.esotericsoftware.spine.** { *; }
-dontwarn **
-dontobfuscate
