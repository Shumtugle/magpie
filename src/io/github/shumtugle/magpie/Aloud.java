package io.github.shumtugle.magpie;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A text read aloud by the phone's own voice. Which voice, and how fast, is
 * the phone's setting and is not asked for here: the engine is the one the
 * phone names, and the language is the text's.
 *
 * The text is given part by part, each asked for only when its turn comes,
 * so a translation that arrives meanwhile is read as it arrives. A part is
 * spoken a few sentences at a time: the voice can be stopped anywhere and
 * goes on from the sentence it was at.
 *
 * Everything here happens on the main thread; the engine's own calls are
 * carried over to it.
 */
final class Aloud {

    /** One part as it is to be read now. */
    static final class Said {
        final String words;
        final String language;

        Said(String words, String language) {
            this.words = words;
            this.language = language;
        }
    }

    /** What is read. */
    interface Text {
        int count();

        /** A part's words and their language; empty words when there is nothing to say; null while they are on their way. */
        Said part(int n);
    }

    /** Who follows the voice. */
    interface Heard {
        /** The voice is at a part. */
        void at(int part, String language);

        /** The next words are on their way. */
        void waiting();

        /** The text is read to its end. */
        void ended();

        /** The voice cannot read: NOVOICE, or NOLANGUAGE and which. */
        void trouble(String kind, String language);

        /** The phone gave the sound to something else, or took the headphones off; the voice has stopped where it was. */
        void hushed();
    }

    static final String NOVOICE = "voice";
    static final String NOLANGUAGE = "language";

    /** Sentences are put together up to about this many letters, and never beyond the second. */
    private static final int TOGETHER = 120;
    private static final int MOST = 400;
    /** How many pieces the engine is given ahead of the one it speaks, so there is no gap between them. */
    private static final int AHEAD = 2;
    private static final long LOOK_AGAIN = 400L;
    private static final long ENGINE_WAIT = 12_000L;
    private static final long WATCH = 3_000L;
    /** Failures in a row, with nothing spoken between them, after which the voice is given up. */
    private static final int FAILS = 3;

    private final Context context;
    private final Heard heard;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Sound sound;

    private TextToSpeech engine;
    private String engineName = "";
    private boolean ready;
    /** The language the engine is set to; empty when it is not set. */
    private String set = "";

    private Text text;
    /** Told apart from every reading before it: what the engine still says of those is passed over. */
    private int run;
    private boolean going;
    /** Where the voice is. */
    private int at;
    private int atPiece;
    /** What the engine is given next. */
    private int next;
    private int nextPiece;
    private List<String> pieces;
    private String piecesIn = "";
    /** The pieces the engine holds and has not finished, the one it speaks first: each its part and its number in it. */
    private final java.util.ArrayDeque<int[]> given = new java.util.ArrayDeque<int[]>();
    private boolean spoke;
    private int failed;
    private int lastFail;
    private String lastIn = "";
    /** Parts given to the voice in this reading, and parts passed over for want of their language. */
    private int taken;
    private int passed;
    private String passedIn = "";
    /** The engine was opened within this reading: what it refuses, it refuses in earnest. */
    private boolean young;
    /** How many looks in a row found the engine idle while it holds pieces. */
    private int idle;
    /** The engine was let go and opened again with nothing spoken since: once is a rest it needed, twice is a fault. */
    private boolean reopened;

    Aloud(Context context, Heard heard) {
        this.context = context.getApplicationContext();
        this.heard = heard;
        this.sound = Sound.of(this.context, new Runnable() {
            public void run() {
                if (going) {
                    pause();
                    Aloud.this.heard.hushed();
                }
            }
        });
    }

    // ------------------------------------------------------------------ asked for

    /** A text read from a part on. */
    void read(Text what, int from) {
        text = what;
        go(from, 0);
    }

    boolean going() {
        return going;
    }

    int part() {
        return at;
    }

    /** Stopped where it is; goOn takes it up from the same sentences. */
    void pause() {
        run++;
        going = false;
        given.clear();
        main.removeCallbacks(watch);
        main.removeCallbacks(look);
        main.removeCallbacks(late);
        if (engine != null) {
            engine.stop();
        }
        if (sound != null) {
            sound.release();
        }
    }

    void goOn() {
        if (text != null) {
            go(at, atPiece);
        }
    }

    /** Another part, at once. */
    void to(int part) {
        if (text != null) {
            go(part, 0);
        }
    }

    /** The words of the part have changed under a voice that stands: it will begin the part again. */
    void anew() {
        atPiece = 0;
    }

    /** Silent, and the text let go. */
    void stop() {
        pause();
        text = null;
    }

    /** The engine let go too. */
    void close() {
        stop();
        letGo();
    }

    // ------------------------------------------------------------------ the engine

    private void letGo() {
        if (engine != null) {
            engine.shutdown();
        }
        engine = null;
        ready = false;
        set = "";
    }

    private void go(int part, int piece) {
        run++;
        main.removeCallbacks(look);
        main.removeCallbacks(watch);
        going = true;
        reopened = false;
        young = false;
        spoke = false;
        failed = 0;
        taken = 0;
        passed = 0;
        given.clear();
        /* Set anew each time: another voice may have been chosen for the same language meanwhile. */
        set = "";
        at = Math.max(0, part);
        atPiece = Math.max(0, piece);
        next = at;
        nextPiece = atPiece;
        pieces = null;
        if (sound != null && !sound.take()) {
            Trace.note("aloud: the phone does not give the sound now");
            going = false;
            heard.hushed();
            return;
        }
        /* The phone's voice may have been changed in its settings since. */
        if (engine != null && ready && !engineName.equals(String.valueOf(engine.getDefaultEngine()))) {
            letGo();
        }
        if (engine == null) {
            open();
            return;
        }
        if (ready) {
            engine.stop();
            fill();
        } else {
            main.removeCallbacks(late);
            main.postDelayed(late, ENGINE_WAIT);
        }
    }

    private void open() {
        final TextToSpeech[] mine = new TextToSpeech[1];
        heard.waiting();
        mine[0] = new TextToSpeech(context, new TextToSpeech.OnInitListener() {
            public void onInit(final int status) {
                /* An engine that is not there may answer before the constructor has ended. */
                main.post(new Runnable() {
                    public void run() {
                        opened(mine[0], status);
                    }
                });
            }
        });
        engine = mine[0];
        main.postDelayed(late, ENGINE_WAIT);
    }

    private final Runnable late = new Runnable() {
        public void run() {
            if (going && !ready) {
                Trace.note("aloud: the engine did not answer");
                give(NOVOICE, "");
            }
        }
    };

    private void opened(TextToSpeech which, int status) {
        if (which == null || which != engine) {
            return;
        }
        main.removeCallbacks(late);
        if (status != TextToSpeech.SUCCESS) {
            Trace.note("aloud: no engine, " + status);
            if (going) {
                give(NOVOICE, "");
            } else {
                /* Nobody waits for it any more. */
                letGo();
            }
            return;
        }
        ready = true;
        young = true;
        engineName = String.valueOf(engine.getDefaultEngine());
        Trace.note("aloud: the engine is " + engineName);
        if (sound != null) {
            sound.dress(engine);
        }
        engine.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            public void onStart(String id) {
                tell(id, 0, 0);
            }

            public void onDone(String id) {
                tell(id, 1, 0);
            }

            public void onError(String id) {
                tell(id, 2, 0);
            }

            public void onError(String id, int why) {
                Trace.note("aloud: the engine failed, " + why);
                tell(id, 2, why);
            }
        });
        if (going) {
            fill();
        }
    }

    /** What the engine says of a piece, on the main thread and only if it is of this reading. */
    private void tell(final String id, final int what, final int why) {
        main.post(new Runnable() {
            public void run() {
                String[] p = String.valueOf(id).split(":");
                if (p.length != 4 || !p[0].equals(String.valueOf(run)) || !going) {
                    return;
                }
                if (what == 0) {
                    at = Integer.parseInt(p[1]);
                    atPiece = Integer.parseInt(p[2]);
                    heard.at(at, p[3]);
                    return;
                }
                given.poll();
                idle = 0;
                lastFail = why;
                lastIn = p[3];
                if (what == 1) {
                    spoke = true;
                    reopened = false;
                    failed = 0;
                } else if (++failed >= FAILS) {
                    give(lastFail == TextToSpeech.ERROR_NOT_INSTALLED_YET ? NOLANGUAGE : NOVOICE, lastIn);
                    return;
                }
                fill();
            }
        });
    }

    private void give(String kind, String language) {
        pause();
        if (kind.equals(NOVOICE)) {
            letGo();
        }
        heard.trouble(kind, language);
    }

    /**
     * An engine that dies says nothing: no piece ends and none fails. So while
     * it holds pieces it is looked at now and then, and one found idle twice
     * running is opened again.
     */
    private final Runnable watch = new Runnable() {
        public void run() {
            if (!going) {
                return;
            }
            if (ready && !given.isEmpty() && !engine.isSpeaking()) {
                if (++idle >= 2) {
                    Trace.note("aloud: the engine fell silent with words in hand");
                    again();
                    return;
                }
            } else {
                idle = 0;
            }
            main.postDelayed(watch, WATCH);
        }
    };

    /** The engine opened anew, and the reading taken up from the first piece it had not finished. */
    private void again() {
        if (reopened) {
            give(NOVOICE, "");
            return;
        }
        reopened = true;
        if (!given.isEmpty()) {
            next = given.peek()[0];
            nextPiece = given.peek()[1];
        }
        run++;
        given.clear();
        pieces = null;
        idle = 0;
        main.removeCallbacks(watch);
        letGo();
        open();
    }

    private final Runnable look = new Runnable() {
        public void run() {
            if (going) {
                fill();
            }
        }
    };

    /** The engine given what it needs to go on without a gap; at the end of the text, the end. */
    private void fill() {
        main.removeCallbacks(look);
        main.removeCallbacks(watch);
        main.postDelayed(watch, WATCH);
        while (going && given.size() < AHEAD) {
            if (pieces == null) {
                if (next >= text.count()) {
                    if (!given.isEmpty()) {
                        return;
                    }
                    if (!spoke && failed > 0) {
                        give(lastFail == TextToSpeech.ERROR_NOT_INSTALLED_YET ? NOLANGUAGE : NOVOICE, lastIn);
                    } else if (passed > 0 && passed >= taken) {
                        /* More was passed over than read: that is no reading, and it is said. */
                        give(NOLANGUAGE, passedIn);
                    } else {
                        pause();
                        at = 0;
                        atPiece = 0;
                        heard.ended();
                    }
                    return;
                }
                Said said = text.part(next);
                if (said == null) {
                    if (given.isEmpty()) {
                        heard.waiting();
                    }
                    main.postDelayed(look, LOOK_AGAIN);
                    return;
                }
                pieces = pieces(said.words);
                piecesIn = said.language;
                if (nextPiece >= pieces.size()) {
                    nextPiece = 0;
                }
                if (pieces.isEmpty()) {
                    turnLeaf();
                    continue;
                }
                if (!speaks(piecesIn)) {
                    if (!young && given.isEmpty()) {
                        /* An engine that has died refuses every language: asked again of a living one. */
                        again();
                        return;
                    }
                    if (taken == 0) {
                        give(NOLANGUAGE, piecesIn);
                        return;
                    }
                    /* A part in a language the voice does not know, among parts it does: passed over. */
                    passed++;
                    passedIn = piecesIn;
                    turnLeaf();
                    continue;
                }
                taken++;
            }
            String id = run + ":" + next + ":" + nextPiece + ":" + piecesIn;
            if (engine.speak(pieces.get(nextPiece), TextToSpeech.QUEUE_ADD, new Bundle(), id) != TextToSpeech.SUCCESS) {
                Trace.note("aloud: the engine did not take the words");
                /* One left alone for long is let go by the phone, and says so only now. */
                again();
                return;
            }
            given.add(new int[] {next, nextPiece});
            nextPiece++;
            if (nextPiece >= pieces.size()) {
                turnLeaf();
            }
        }
    }

    private void turnLeaf() {
        next++;
        nextPiece = 0;
        pieces = null;
    }

    /**
     * The engine set to a language, if it has it. Setting it is the honest
     * question: asked only whether they have one, some engines say yes to all.
     */
    private boolean speaks(String language) {
        if (language.equals(set)) {
            return true;
        }
        /* The phone's own voice first, when it speaks this language: its region and its sound are the person's choice. */
        try {
            Voice own = engine.getDefaultVoice();
            if (own != null && own.getLocale().getISO3Language().equals(new Locale(language).getISO3Language())
                && engine.setVoice(own) == TextToSpeech.SUCCESS) {
                set = language;
                return true;
            }
        } catch (RuntimeException unnamed) {
            Trace.note("aloud: the phone's voice does not name itself");
        }
        int can = engine.setLanguage(new Locale(language));
        if (can < TextToSpeech.LANG_AVAILABLE) {
            Trace.note("aloud: the voice does not know " + language + ", " + can);
            /* The engine keeps the language it had; what that is is no longer certain. */
            set = "";
            return false;
        }
        set = language;
        return true;
    }

    // ------------------------------------------------------------------ the words

    private static final Pattern END = Pattern.compile("[.!?\\u2026]+[\"'\\u00BB\\u201D\\u2019)\\]]*\\s+(?=[\\p{Lu}\"'\\u00AB\\u201C\\u2018(\\u2014-])");

    /** A part's words as they are spoken: whole sentences, short ones together, a very long one cut at a space. */
    static List<String> pieces(String words) {
        String s = spoken(words);
        List<String> out = new ArrayList<String>();
        StringBuilder now = new StringBuilder();
        int from = 0;
        Matcher m = END.matcher(s);
        while (from < s.length()) {
            int to = m.find(from) ? m.end() : s.length();
            for (String one : Gloss.pieces(s.substring(from, to), MOST)) {
                if (now.length() > 0 && (now.length() >= TOGETHER || now.length() + one.length() + 1 > MOST)) {
                    out.add(now.toString());
                    now.setLength(0);
                }
                now.append(now.length() > 0 ? " " : "").append(one);
            }
            from = to;
        }
        if (now.length() > 0) {
            out.add(now.toString());
        }
        return out;
    }

    /** Words made ready for a voice: an address is only its host, for no ear wants the rest; nothing without a letter or a number. */
    static String spoken(String words) {
        StringBuilder b = new StringBuilder();
        Matcher m = Links.WRITTEN.matcher(words);
        int from = 0;
        while (m.find()) {
            int end = Links.trimmed(words, m.start(), m.end());
            if (m.start() < from || end <= m.start()) {
                continue;
            }
            b.append(words, from, m.start());
            b.append(words.substring(m.start(), end).replaceFirst("(?i)^https?://(?:www\\.)?", "").replaceFirst("[/?#:].*$", ""));
            from = end;
        }
        String s = b.append(words.substring(from)).toString().replaceAll("\\s+", " ").trim();
        for (int i = 0; i < s.length(); i++) {
            if (Character.isLetterOrDigit(s.charAt(i))) {
                return s;
            }
        }
        return "";
    }
}
