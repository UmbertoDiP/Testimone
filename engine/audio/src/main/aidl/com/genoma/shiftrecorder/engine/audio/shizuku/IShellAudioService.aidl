// Interfaccia AIDL: vive nel processo shell (UID 2000) avviato da Shizuku.
// Il file di output viene passato come descriptor, il processo shell scrive PCM raw
// e l'app finalizza il contenitore WAV (header + hash forense).
//
// Nota: il servizio nuovo espone startCapture/stopCapture/isCapturing. La de-registrazione
// della policy e la chiusura della cattura passano da stopCapture (binder death a valle).

package com.genoma.shiftrecorder.engine.audio.shizuku;

import android.os.ParcelFileDescriptor;

interface IShellAudioService {

    /**
     * Avvia la cattura (channelMask e audioFormat arrivano alla cattura playback).
     * @return true = avviata, false = non avviata
     */
    boolean startCapture(int sourceType, int sampleRate, int channelMask, int audioFormat, in ParcelFileDescriptor output) = 1;

    void stopCapture() = 2;

    boolean isCapturing() = 3;
}
