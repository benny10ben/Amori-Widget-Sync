# Add project specific ProGuard rules here.

# Keep your main application classes
-keep class com.ben.amori.** { *; }

# Firebase rules
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**

# Billing client (crucial for subscriptions)
-keep class com.android.billingclient.** { *; }
-dontwarn com.android.billingclient.**

# Gson rules
-keepattributes Signature
-keepattributes *Annotation*
-dontwarn sun.misc.**
-keep class com.google.gson.** { *; }
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# Keep your specific packages based on your structure
-keep class com.ben.amori.model.** { *; }
-keep class com.ben.amori.datastore.** { *; }
-keep class com.ben.amori.billing.** { *; }
-keep class com.ben.amori.subscription.** { *; }
-keep class com.ben.amori.viewmodel.** { *; }
-keep class com.ben.amori.widgets.** { *; }

# Keep widget providers and components
-keep class * extends android.appwidget.AppWidgetProvider { *; }
-keep class * extends android.content.BroadcastReceiver { *; }

# Jetpack Compose rules
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**

# Keep Parcelable classes
-keep class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator *;
}

# Keep enums
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Glide rules
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep class * extends com.bumptech.glide.module.AppGlideModule {
    <init>(...);
}
-keep public enum com.bumptech.glide.load.ImageHeaderParser$** {
    **[] $VALUES;
    public *;
}

# Coil rules
-keep class coil.** { *; }
-dontwarn coil.**

# Coroutines rules
-keepclassmembernames class kotlinx.** {
    volatile <fields>;
}

# Tink crypto rules
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**

# Keep ViewModels
-keep class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keep class * extends androidx.lifecycle.AndroidViewModel {
    <init>(...);
}

# Navigation rules
-keep class androidx.navigation.** { *; }

# Material Design rules
-keep class com.google.android.material.** { *; }

# Keep custom views
-keep public class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# DataStore rules
-keep class androidx.datastore.** { *; }
-dontwarn androidx.datastore.**

# Keep serialization annotations
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

# R8 full mode rules
-allowaccessmodification
-repackageclasses