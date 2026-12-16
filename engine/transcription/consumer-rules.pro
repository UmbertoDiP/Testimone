# Il ponte JNI risolve i nomi Java dei metodi: senza questa regola, minificando, la trascrizione
# fallirebbe con UnsatisfiedLinkError a runtime.
-keep class com.genoma.shiftrecorder.engine.transcription.WhisperNative { *; }
