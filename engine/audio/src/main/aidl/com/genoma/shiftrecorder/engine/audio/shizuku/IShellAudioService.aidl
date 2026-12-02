// Interfaccia AIDL: vive nel processo shell (UID 2000) avviato da Shizuku.
// Il file di output viene passato come descriptor, il processo shell scrive PCM raw
// e l'app finalizza il contenitore WAV (header + hash forense).
//
// Nota: gli id di transazione sono espliciti per tutti i metodi. Shizuku usa
// 16777114 per "destroy" e AIDL pretende coerenza tra i metodi dell'interfaccia.

package com.genoma.shiftrecorder.engine.audio.shizuku;

import android.os.ParcelFileDescriptor;

interface IShellAudioService {

    /**
     * Avvia la cattura.
     * @return 0 = avviata, -1 = eccezione generica, -2 = sorgente non inizializzabile, -3 = gia' attiva
     */
    int startCapture(in ParcelFileDescriptor output, int sampleRate, int channels, int source) = 1;

    void stopCapture() = 2;

    boolean isCapturing() = 3;

    /** Transazione speciale usata da Shizuku per distruggere il processo del servizio. */
    void destroy() = 16777114;
}
