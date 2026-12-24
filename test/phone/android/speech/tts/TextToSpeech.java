package android.speech.tts;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingDeque;

/** For the stand: an engine that writes down what it is given and takes a while over each piece, on a thread of its own. */
public class TextToSpeech {
    public static final int SUCCESS = 0, ERROR = -1, QUEUE_ADD = 1, LANG_AVAILABLE = 0, ERROR_NOT_INSTALLED_YET = -9;
    public interface OnInitListener { void onInit(int status); }

    public static volatile String chosen = "engine.one";
    public static volatile int status = SUCCESS;
    public static volatile boolean mute;
    public static volatile int takes = 30;
    public static volatile int fail;
    public static volatile int refuse;
    public static volatile String knows = "ru en";
    public static volatile int opened, closed;
    /** What was spoken to its end, and what was begun, each with its language. */
    public static final List<String> spoken = java.util.Collections.synchronizedList(new ArrayList<String>());
    public static final List<String> begun = java.util.Collections.synchronizedList(new ArrayList<String>());

    private final LinkedBlockingDeque<String[]> queue = new LinkedBlockingDeque<String[]>();
    private volatile UtteranceProgressListener told;
    private volatile String language = "fi";
    private volatile int stops;
    private volatile boolean shut;

    public TextToSpeech(android.content.Context c, OnInitListener l) {
        opened++;
        last = this;
        Thread t = new Thread() { public void run() { speakAll(); } };
        t.setDaemon(true);
        t.start();
        if (!mute) l.onInit(status);
    }

    private void speakAll() {
        while (!shut) {
            try {
                String[] one = queue.poll(20, java.util.concurrent.TimeUnit.MILLISECONDS);
                if (one == null) continue;
                if (deadHere()) return;
                int at = stops;
                busy = true;
                begun.add(one[1] + "|" + one[2]);
                if (told != null) told.onStart(one[0]);
                Thread.sleep(takes);
                busy = false;
                if (deadHere()) return;
                if (stops != at) { if (told != null) told.onStop(one[0], true); continue; }
                if (fail != 0) { if (told != null) told.onError(one[0], fail); continue; }
                spoken.add(one[1] + "|" + one[2]);
                if (told != null) told.onDone(one[0]);
            } catch (InterruptedException e) { return; }
        }
    }

    public static volatile boolean dead;
    public boolean isSpeaking() { return !deadHere() && (busy || !queue.isEmpty()); }
    /** An engine made before it died stays dead; one made after lives. */
    private boolean deadHere() { return dead && this == dying; }
    public static volatile TextToSpeech dying;
    private volatile boolean busy;
    public static void die() { dying = last; dead = true; }
    private static volatile TextToSpeech last;
    public android.speech.tts.Voice getDefaultVoice() { return null; }
    public int setVoice(android.speech.tts.Voice v) { return ERROR; }
    public String getDefaultEngine() { return chosen; }
    public int setLanguage(Locale l) { if (deadHere() || !(" " + knows + " ").contains(" " + l.getLanguage() + " ")) return -2; language = l.getLanguage(); return LANG_AVAILABLE; }
    public int setOnUtteranceProgressListener(UtteranceProgressListener l) { told = l; return SUCCESS; }
    public int setAudioAttributes(android.media.AudioAttributes a) { return SUCCESS; }
    public int speak(CharSequence s, int mode, android.os.Bundle b, String id) {
        if (refuse > 0) { refuse--; return ERROR; }
        queue.add(new String[] {id, language, s.toString()});
        return SUCCESS;
    }
    public int stop() { stops++; queue.clear(); return SUCCESS; }
    public void shutdown() { shut = true; closed++; queue.clear(); }
}
