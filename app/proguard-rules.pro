# ClockDesk ProGuard / R8 Rules

# Preserve stack traces for CrashActivity & bug reporting
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep all XML-instantiated custom Views and ViewGroups
-keep public class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
    public void set*(...);
}

# Glide
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep class * extends com.bumptech.glide.module.AppGlideModule { <init>(...); }
-dontwarn com.bumptech.glide.**

# Bouncy Castle: JCA registers algorithm classes reflectively; the rest is
# accessed through direct API calls and does not need keeping.
-keep class org.bouncycastle.jcajce.provider.** { *; }
-dontwarn org.bouncycastle.**

# DeskConnect network protocol models (serialized over the wire)
-keep class com.nxd1frnt.clockdesk2.connect.model.** { *; }
-keepclassmembers class com.nxd1frnt.clockdesk2.connect.model.** { *; }

# Plugin contracts exposed to external apps (IPC/intent-based plugins)
-keep interface com.nxd1frnt.clockdesk2.smartchips.** { *; }
-keep interface com.nxd1frnt.clockdesk2.music.** { *; }
