# Vosk carica la libreria nativa via JNA e i nomi delle classi compaiono nei metodi nativi.
# Il modulo non e' minificato nella release, ma la regola resta per chi lo compila in futuro.
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-dontwarn org.vosk.**
-dontwarn com.sun.jna.**

# Il ponte JNI risolve i nomi Java dei metodi: senza questa regola, minificando, la trascrizione
# fallirebbe con UnsatisfiedLinkError a runtime.
-keep class com.genoma.shiftrecorder.engine.transcription.WhisperNative { *; }
