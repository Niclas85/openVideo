-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn javax.lang.model.SourceVersion
-dontwarn javax.lang.model.element.Element
-dontwarn javax.lang.model.element.ElementKind
-dontwarn javax.lang.model.type.TypeMirror
-dontwarn javax.lang.model.type.TypeVisitor
-dontwarn javax.lang.model.util.SimpleTypeVisitor8

-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
