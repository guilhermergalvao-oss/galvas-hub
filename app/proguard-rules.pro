# Regras do enxugador (R8) do Galvas Hub.
# O código do próprio app é pequeno: fica inteiro, para nada quebrar escondido.
-keep class com.galvas.hub.** { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, SourceFile, LineNumberTable

# Avisos de bibliotecas opcionais que o app não usa
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
