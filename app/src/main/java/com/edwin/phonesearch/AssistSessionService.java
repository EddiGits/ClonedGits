package com.edwin.phonesearch;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.service.voice.VoiceInteractionSession;
import android.service.voice.VoiceInteractionSessionService;

/** The assistant gesture (such as a long press on the power button) opens the search. */
public final class AssistSessionService extends VoiceInteractionSessionService {
    @Override
    public VoiceInteractionSession onNewSession(Bundle args) {
        return new Session(this);
    }

    private static final class Session extends VoiceInteractionSession {
        Session(Context c) {
            super(c);
        }

        @Override
        public void onPrepareShow(Bundle args, int flags) {
            super.onPrepareShow(args, flags);
            setUiEnabled(false);
        }

        @Override
        public void onShow(Bundle args, int flags) {
            super.onShow(args, flags);
            startAssistantActivity(new Intent(getContext(), SearchActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            hide();
        }
    }
}
