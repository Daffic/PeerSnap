# JNA lädt die Rust-Bibliothek über Reflection und Callbacks (UniFFI).
-dontwarn java.awt.*
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class uniffi.** { *; }

# SQLCipher (JNI greift auf Klassen und Methoden per Name zu).
-keep class net.zetetic.database.** { *; }

# Tink (Streaming AEAD) nutzt Protobuf-Reflection; die mitgelieferten Regeln decken das meiste ab.
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.joda.time.**
