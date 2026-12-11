# Keep rules for the release build.
#
# The launcher is reached through the manifest (MainActivity, BootReceiver,
# ProtectionService) so those are kept automatically. What R8 cannot see is what the
# WireGuard library and the VPN system service do at runtime.

# The WireGuard tunnel backend is instantiated by the system as a VpnService and reflects
# over its own model classes; shrinking it produces a release that connects once and then
# fails on the first config change.
-keep class com.wireguard.** { *; }
-keepclassmembers class * extends android.net.VpnService { *; }

# org.json is on the platform but the client parses the backend's responses with the
# org.json classes it is compiled against.
-keep class org.json.** { *; }

# Annotation-only references from the WireGuard library; the classes are compile-time
# markers, not used at runtime.
-dontwarn javax.annotation.**

# Enum label properties and kotlin metadata are used for `values()` lookups at runtime.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions

# Keep line numbers so a release crash report is still readable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
