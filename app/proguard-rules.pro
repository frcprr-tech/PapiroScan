# OpenCV JNI keep rules
-keep class org.opencv.** { *; }
-dontwarn org.opencv.**

# ONNX Runtime (PaddleOCR): usa JNI y reflexión
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# PDFBox-Android: carga fuentes y recursos por reflexión; el decodificador JPEG2000 es opcional
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-dontwarn com.tom_roush.**
-dontwarn com.gemalto.jp2.**

# ML Kit (QR/códigos, texto, traducción, idioma): sus componentes se registran y se buscan por
# reflexión (firebase-components). R8 en modo completo rompía esa búsqueda en la versión firmada
# y la cámara se cerraba al abrir (BarcodeScanning.getClient devolvía null).
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-keep class com.google.firebase.components.** { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar { *; }
-dontwarn com.google.mlkit.**
