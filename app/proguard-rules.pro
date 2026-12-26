# The code is public: readable crash reports matter more than short names.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# Called from native code.
-keep class ai.onnxruntime.** { *; }
