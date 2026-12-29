package com.edwin.phonesearch;

import android.content.Intent;
import android.os.RemoteException;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;

/** Android wants every assistant to name a speech recognizer. This one always says that it can't. */
public final class NoSpeechService extends RecognitionService {
    @Override
    protected void onStartListening(Intent i, Callback c) {
        try {
            c.error(SpeechRecognizer.ERROR_CLIENT);
        } catch (RemoteException ignored) {
            // The caller is gone.
        }
    }

    @Override
    protected void onCancel(Callback c) {}

    @Override
    protected void onStopListening(Callback c) {}
}
