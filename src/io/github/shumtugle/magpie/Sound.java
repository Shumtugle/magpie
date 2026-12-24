package io.github.shumtugle.magpie;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;

/**
 * The phone's sound, asked for while the voice reads and given back after:
 * whatever played falls silent, and when a call or a player takes the sound,
 * or the headphones come off, the voice stops. It does not start again by
 * itself: speech that comes back in a pocket is worse than speech that stopped.
 */
final class Sound {

    private final Context context;
    private final AudioManager phone;
    private final Runnable hush;
    private final AudioAttributes speech = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    private AudioFocusRequest held;
    private final BroadcastReceiver unplugged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            hush.run();
        }
    };

    private Sound(Context context, AudioManager phone, Runnable hush) {
        this.context = context;
        this.phone = phone;
        this.hush = hush;
    }

    /** Null on a phone that has no sound to ask for. */
    static Sound of(Context context, Runnable hush) {
        AudioManager phone = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        return phone == null ? null : new Sound(context, phone, hush);
    }

    void dress(TextToSpeech engine) {
        engine.setAudioAttributes(speech);
    }

    /** False when the phone keeps the sound to itself, as in a call. */
    boolean take() {
        if (held != null) {
            return true;
        }
        AudioFocusRequest r = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(speech)
            .setOnAudioFocusChangeListener(new AudioManager.OnAudioFocusChangeListener() {
                public void onAudioFocusChange(int change) {
                    /* A message's short sound may go over the voice; it is no reason to stop reading. */
                    if (change < 0 && change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                        hush.run();
                    }
                }
            }, new Handler(Looper.getMainLooper())).build();
        if (phone.requestAudioFocus(r) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            return false;
        }
        held = r;
        context.registerReceiver(unplugged, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        return true;
    }

    void release() {
        if (held == null) {
            return;
        }
        phone.abandonAudioFocusRequest(held);
        held = null;
        context.unregisterReceiver(unplugged);
    }
}
