# ProGuard / R8 Rules for CycleTracker Release Build
# Guarantees safe Firestore deserialization (reflection toObject<T>()) and ViewModel state preservation.

-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Keep all Firestore models, local entities, and network DTOs
-keep class com.bileneret.cycletracker.data.** { *; }
-keepclassmembers class com.bileneret.cycletracker.data.** { *; }

-keep class com.bileneret.cycletracker.domain.** { *; }
-keepclassmembers class com.bileneret.cycletracker.domain.** { *; }

-keep class com.bileneret.cycletracker.services.** { *; }
-keepclassmembers class com.bileneret.cycletracker.services.** { *; }

-keep class com.bileneret.cycletracker.ui.calendar.ClinicalDayState { *; }
-keep class com.bileneret.cycletracker.services.CyclePhase { *; }

# Keep all classes and members annotated with @androidx.annotation.Keep
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Keep Kotlin reflection and serialization metadata
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    !static !transient <fields>;
    !private <fields>;
    !private <methods>;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}

# Room Database reflection preservation
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Strip verbose, debug, and info logs from release builds to prevent leaking sensitive PII/UIDs
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

