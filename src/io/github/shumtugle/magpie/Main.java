package io.github.shumtugle.magpie;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The one window: the stream of what was found, a search, a piece read, the
 * shelf of pieces put aside, and the settings.
 *
 * Below everything stands a bar: on the left a field that searches, and
 * that takes words for whatever the screen asks; on the right a round
 * button that reads every source again on the stream, and goes back on
 * every other screen. A screen opened from another is laid over it, and
 * back takes it away; the stream itself is always underneath.
 */
public final class Main extends Activity {

    private static final String STREAM = "stream";
    private static final String SEARCH = "search";
    private static final String READ = "read";
    private static final String SHELF = "shelf";
    private static final String SETTINGS = "settings";
    private static final String JOURNAL = "journal";
    private static final String WEB = "web";
    private static final String TURN = "turn";
    private static final String CATALOG = "catalog";
    private static final String RUBRIC = "rubric";
    private static final String SETS = "sets";

    private static final int SAVE_AS = 7;
    private static final int OPEN_LIST = 8;

    private final Handler main = new Handler(Looper.getMainLooper());

    private LinearLayout root;
    private FrameLayout stage;
    private LinearLayout bar;
    private LinearLayout field;
    private Glyph hereMark;
    private TextView hereWord;
    private EditText ask;
    private Blob blob;

    /** What lies on the stage, the lowest first; the stream is always the lowest. */
    private final ArrayList<String> trail = new ArrayList<String>();
    private final ArrayList<View> scenes = new ArrayList<View>();

    private ArrayList<Item> stream = new ArrayList<Item>();
    /** Whether the cards show their lines translated. */
    private boolean glossing = true;
    /** The piece read in the language asked for, in its own type; the paragraphs touched back to how they were written. */
    private boolean readGloss = true;
    private final java.util.HashSet<Integer> asWritten = new java.util.HashSet<Integer>();
    /** The piece open is written in another language than the one asked for. */
    private boolean foreign;
    private List<String> silent = new ArrayList<String>();
    /** Which source the stream shows, or empty for all. */
    private String only = "";
    /** Cards are laid a page at a time; scrolling near the end lays the next. */
    private static final int PAGE = 40;
    private int streamLimit = PAGE;
    /** Redraws asked for while one is already waiting are folded into it. */
    private final java.util.HashSet<String> pending = new java.util.HashSet<String>();
    private String asked = "";
    private List<Item> found = new ArrayList<Item>();
    private boolean searching;

    /** The piece open now, as found and as read. */
    private Item piece;
    private Article article;
    private ScrollView reading;
    private final ArrayList<View> blockViews = new ArrayList<View>();
    private Scale scale;


    /** What the field is taking words for, or null when it searches. */
    private String asking;
    /** A file waiting for the place it is to be saved at. */
    private String savingType;

    /** The voice; made when first asked for. */
    private Aloud aloud;
    /** The screen being read aloud, the piece or the translation; empty when none is. The voice may stand still on it. */
    private String aloudOn = "";
    /** The part the voice is at: in a piece nought is its name, then its blocks; in the translator its paragraphs. */
    private int sounding = -1;
    private String soundingIn = "";
    private boolean aloudWaits;
    /** Why the voice could not read here, and which language it lacked; shown under the doings until the next try. */
    private String aloudTrouble = "";
    private String aloudLacks = "";
    private LinearLayout player;
    private Glyph playerMark;
    private TextView playerWord;
    private View playerShare;
    private LinearLayout listenPill;
    private Glyph listenMark;
    private TextView listenWord;
    private View nameView;
    private final ArrayList<View> turnViews = new ArrayList<View>();
    private View voiced;
    private android.graphics.drawable.Drawable voicedGround;
    private long touchedAt;
    /** When the page last moved, and whether it stood still as the finger came down: a touch that stops a page is only that. */
    private long movedAt;
    private boolean stoodStill;

    private Bloom bloom;
    private boolean bloomFollow;
    private Pie pie;
    private boolean pieFollow;
    /** A page shown inside, through the translator or as it is. */
    private android.webkit.WebView web;
    private String webOriginal = "";
    /** What another application brought here last, while it or a screen over it is open. */
    private Intent brought;
    private boolean webTranslated;
    private float downRawX;
    private float downRawY;

    // ------------------------------------------------------------------ life

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Trace.watch(getApplicationContext());
        Round.measure(this);
        Tone.read(this);
        Words.load(this);
        Ways.ready(this);
        build();
        Gather.sortLists(this);
        set = Keep.text(this, "set", "");
        setNow = set.length() > 0 ? Sets.of(this, set, Keep.into(this)) : null;
        if (setNow == null) {
            set = "";
        }
        stream = Store.stream(this, set);
        glossing = Keep.gloss(this);
        Trace.note("started, " + stream.size() + " kept");
        trail.add(STREAM);
        scenes.add(null);
        show(STREAM);
        if (System.currentTimeMillis() - (set.length() > 0 ? Store.streamAt(this, set) : Keep.readAt(this)) > 20L * 60L * 1000L) {
            gather();
        }
        /* Made anew (another theme, another size of letters): what was brought in stands, unless it was left. */
        handle(saved == null ? getIntent() : (Intent) saved.getParcelable("brought"));
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (trail.size() > 1 && brought != null) {
            out.putParcelable("brought", brought);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        Faces.keep(this);
    }

    /** The voice reads with the screen lit: out of sight, it stands where it was. */
    @Override
    protected void onStop() {
        super.onStop();
        if (aloud != null && aloud.going()) {
            aloud.pause();
            sounded();
        }
    }

    @Override
    protected void onDestroy() {
        if (aloud != null) {
            aloud.close();
        }
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handle(intent);
    }

    /**
     * What comes in from elsewhere: an address shared from a browser is opened
     * as a piece to read, and translated at once when it was shared to the
     * translation; words shared or chosen in another application's text go to
     * the translator.
     */
    private void handle(Intent intent) {
        if (intent == null) {
            return;
        }
        if (!Intent.ACTION_MAIN.equals(intent.getAction())) {
            brought = intent;
        }
        /* The translator's own icon, or the shortcut on Magpie's: the translator, empty. */
        if (Intent.ACTION_MAIN.equals(intent.getAction()) && intent.getComponent() != null
            && intent.getComponent().getClassName().endsWith(".Translator")) {
            brought = intent;
            turn("");
            return;
        }
        if (Intent.ACTION_PROCESS_TEXT.equals(intent.getAction())) {
            CharSequence chosen = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
            Trace.note("chosen in: " + (chosen == null ? 0 : chosen.length()) + " letters");
            turn(chosen == null ? "" : chosen.toString());
            return;
        }
        if (!Intent.ACTION_SEND.equals(intent.getAction())) {
            return;
        }
        CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        String address = Feed.address(text == null ? "" : text.toString());
        /* An address with a few words around it is a page; more words than that are something to read here. */
        if (address == null || text.toString().replace(address, "").trim().length() > 240) {
            Trace.note("shared in: " + (text == null ? 0 : text.length()) + " letters to translate");
            turn(text == null ? "" : text.toString());
            return;
        }
        Item i = new Item();
        i.source = Item.BLOG;
        i.link = Sources.clean(address);
        i.id = i.link;
        CharSequence subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT);
        String rest = text.toString().replace(address, "").trim();
        i.title = subject != null && subject.length() > 0 ? subject.toString() : rest;
        boolean turned = intent.getComponent() != null
            && intent.getComponent().getClassName().endsWith(".TurnPage");
        Trace.note("shared in: " + Feed.host(address) + (turned ? ", to be translated" : ""));
        /* Asked for by the way it came: the setting of the cards does not decide here. */
        open(i, glossing || turned);
    }

    @Override
    public void onBackPressed() {
        if (pie != null) {
            pie.dismiss();
        } else if (bloom != null) {
            bloom.dismiss();
        } else if (asking != null || ask.getVisibility() == View.VISIBLE) {
            endAsk();
        } else if (WEB.equals(front()) && web != null && web.canGoBack()) {
            web.goBack();
        } else if (trail.size() > 1) {
            back();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downRawX = e.getRawX();
            downRawY = e.getRawY();
            stoodStill = android.os.SystemClock.uptimeMillis() - movedAt > 120L;
        }
        touchedAt = android.os.SystemClock.uptimeMillis();
        if (pie != null && pieFollow) {
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                pie.follow(e.getRawX() - stageX(), e.getRawY() - stageY());
                return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                pieFollow = false;
                pie.release(e.getRawX() - stageX(), e.getRawY() - stageY());
                return true;
            }
        }
        if (bloom != null && bloomFollow) {
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                bloom.follow(e.getRawX(), e.getRawY());
                return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                bloomFollow = false;
                bloom.release(e.getRawX(), e.getRawY());
                return true;
            }
        }
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            int part = touchedPart(e);
            if (part >= 0) {
                /* While the voice reads, a touch on a paragraph leads it there, and means nothing else. */
                MotionEvent off = MotionEvent.obtain(e);
                off.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(off);
                off.recycle();
                aloudWaits = false;
                aloud.to(part);
                sounded();
                return true;
            }
        }
        return super.dispatchTouchEvent(e);
    }

    // ------------------------------------------------------------------ read aloud

    /** Reads what is in front, from what is seen first; stops, and goes on from the same place. */
    private void listen() {
        endAsk();
        if (aloud != null && aloudOn.length() > 0 && aloudOn.equals(front())) {
            if (aloud.going()) {
                aloud.pause();
            } else {
                aloud.goOn();
            }
            sounded();
            return;
        }
        if (aloud == null) {
            aloud = new Aloud(this, new Aloud.Heard() {
                public void at(int part, String language) {
                    boolean moved = part != sounding;
                    aloudWaits = false;
                    sounding = part;
                    soundingIn = language;
                    sounded();
                    if (moved || voiced == null) {
                        mark(moved);
                    }
                }

                public void waiting() {
                    aloudWaits = true;
                    sounded();
                }

                public void ended() {
                    hush();
                }

                public void trouble(String kind, String language) {
                    String on = aloudOn;
                    hush();
                    aloudTrouble = kind;
                    aloudLacks = language;
                    /* Said at once too: the note stands under the name, and the page may be far below it. */
                    flash(troubleWords());
                    if (READ.equals(on)) {
                        redraw(READ);
                    } else {
                        paintTurn();
                    }
                }

                public void hushed() {
                    sounded();
                }
            });
        }
        boolean troubled = aloudTrouble.length() > 0;
        aloudTrouble = "";
        aloudOn = front();
        sounding = -1;
        soundingIn = "";
        aloudWaits = false;
        if (READ.equals(aloudOn)) {
            int from = firstSeen();
            if (troubled) {
                redraw(READ);
            }
            aloud.read(readWords, from);
        } else {
            /* Words typed a moment ago have not been asked for yet: asked for now, not read as they are. */
            main.removeCallbacks(turnLater);
            turnNow(true);
            aloud.read(turnWords, 0);
        }
        sounded();
    }

    /** The voice ended and everything it lit put out. */
    private void hush() {
        if (aloudOn.length() == 0) {
            return;
        }
        aloudOn = "";
        aloud.stop();
        sounding = -1;
        aloudWaits = false;
        mark(false);
        sounded();
    }

    /** What the bar, the doings and the screen show of the voice, brought in step with it. */
    private void sounded() {
        boolean on = aloudOn.length() > 0;
        boolean going = on && aloud.going();
        root.setKeepScreenOn(going);
        player.setVisibility(on ? View.VISIBLE : View.GONE);
        field.setVisibility(on ? View.GONE : View.VISIBLE);
        String act = Words.s(going ? "listen_pause" : on ? "listen_on" : "listen");
        if (listenPill != null) {
            listenMark.kind(going ? Glyph.PAUSE : Glyph.PLAY);
            listenWord.setText(act);
        }
        if (!on) {
            return;
        }
        playerMark.kind(going ? Glyph.PAUSE : Glyph.PLAY);
        playerMark.setContentDescription(act);
        Aloud.Text t = READ.equals(aloudOn) ? readWords : turnWords;
        int all = 0;
        int n = 0;
        int count = t.count();
        for (int k = 0; k < count; k++) {
            if (READ.equals(aloudOn) && (k == 0 || !readable(article.blocks.get(k - 1)))) {
                continue;
            }
            all++;
            n += k <= sounding ? 1 : 0;
        }
        playerWord.setText(!going && sounding < 0 ? Words.s("listen_pause")
            : going && aloudWaits ? Words.s(sounding < 0 ? "listen_voice" : "listen_words")
            : sounding < 0 ? Words.s("listen_voice")
            : (READ.equals(aloudOn) && sounding == 0 ? Words.s("listen_title")
                : Words.s("listen_at").replace("{n}", String.valueOf(n)).replace("{all}", String.valueOf(all)))
                + (soundingIn.length() > 0 ? "  \u00B7  " + language(soundingIn) : ""));
        playerShare.setScaleX(all == 0 ? 0f : Math.min(1f, n / (float) all));
    }

    /** A block with words for a voice: code is for the eye, and a picture's words are under the picture. */
    private static boolean readable(Article.Block b) {
        return b.kind != Article.CODE && b.kind != Article.PICTURE && b.kind != Article.RULE && b.text.trim().length() > 0;
    }

    /** The piece as it stands on the page: its name, then its blocks, translated where the page is. */
    private final Aloud.Text readWords = new Aloud.Text() {
        public int count() {
            return article == null ? 0 : article.blocks.size() + 1;
        }

        public Aloud.Said part(int n) {
            if (n > 0 && !readable(article.blocks.get(n - 1))) {
                return new Aloud.Said("", "");
            }
            String text = n > 0 ? article.blocks.get(n - 1).text
                : article.title.length() > 0 ? article.title : piece.title;
            String mark = n > 0 && article.blocks.get(n - 1).kind == Article.ITEM && article.blocks.get(n - 1).number > 0
                ? article.blocks.get(n - 1).number + ". " : "";
            String told = article.tongue;
            if (told == null) {
                return null;
            }
            String into = Keep.into(Main.this);
            if (foreign && readGloss && (n == 0 || !asWritten.contains(n - 1))) {
                String turned = Gloss.whole(Main.this, text, into, told);
                if (turned != null) {
                    return new Aloud.Said(mark + turned, into);
                }
                boolean needs = false;
                for (String p : Gloss.pieces(text, Gloss.PIECE)) {
                    needs |= Gloss.needs(p, into, told);
                    if (Gloss.pending(p, told)) {
                        return null;
                    }
                }
                if (!needs) {
                    return new Aloud.Said(mark + text, into);
                }
            }
            return new Aloud.Said(mark + text, told.length() > 0 ? told : Local.readIn(article.lang, text, soundingIn));
        }
    };

    private String partedFor;
    private ArrayList<String> partedInto;

    /** The translator's words by paragraphs, parted once for each text. */
    private ArrayList<String> parted() {
        if (!turnText.equals(partedFor)) {
            partedInto = paragraphs(turnText);
            partedFor = turnText;
        }
        return partedInto;
    }

    /** The translator's right page, paragraph by paragraph. */
    private final Aloud.Text turnWords = new Aloud.Text() {
        public int count() {
            return parted().size();
        }

        public Aloud.Said part(int n) {
            ArrayList<String> ps = parted();
            if (n >= ps.size()) {
                return new Aloud.Said("", "");
            }
            String into = Keep.into(Main.this);
            String turned = Gloss.whole(Main.this, ps.get(n), into);
            if (turned != null) {
                return new Aloud.Said(turned, into);
            }
            boolean needs = false;
            for (String p : Gloss.pieces(ps.get(n), Gloss.PIECE)) {
                needs |= Gloss.needs(p, into);
                if (Gloss.pending(p)) {
                    return null;
                }
            }
            String own = turnFrom != null ? turnFrom : turnFound;
            return new Aloud.Said(ps.get(n), !needs ? into : own.length() > 0 ? own
                : Local.readIn("", ps.get(n), soundingIn));
        }
    };

    /** The voice led to a part of the piece, if it is reading one. */
    private boolean led(int part) {
        if (!READ.equals(aloudOn)) {
            return false;
        }
        aloudWaits = false;
        aloud.to(part);
        sounded();
        return true;
    }

    /** The view a part stands in on the screen; null when it is not laid. */
    private View partView(int part) {
        if (READ.equals(aloudOn)) {
            return part == 0 ? nameView : part > 0 && part <= blockViews.size() ? blockViews.get(part - 1) : null;
        }
        return TURN.equals(aloudOn) && part >= 0 && part < turnViews.size() ? turnViews.get(part) : null;
    }

    /** The part the voice is at, lit; and, when asked, brought into sight, unless a hand was on the page just now. */
    private void mark(boolean follow) {
        if (voiced != null) {
            voiced.setBackground(voicedGround);
        }
        voiced = partView(sounding);
        if (voiced == null) {
            return;
        }
        voicedGround = voiced.getBackground();
        android.graphics.drawable.Drawable lit = Round.box((Tone.onPaper(Tone.TERTIARY) & 0x00FFFFFF) | 0x26000000, Round.M);
        /* Wider than the words on every side, so the page does not move when it is lit. */
        voiced.setBackground(new android.graphics.drawable.InsetDrawable(lit, -Round.dp(10), -Round.dp(6), -Round.dp(10),
            -Round.dp(6)) {
            @Override
            public boolean getPadding(android.graphics.Rect padding) {
                return false;
            }
        });
        final ScrollView page = READ.equals(aloudOn) ? reading : scroller(scenes.get(scenes.size() - 1));
        if (!follow || page == null || android.os.SystemClock.uptimeMillis() - touchedAt < 4000L) {
            return;
        }
        if (page.getHeight() > 0 && voiced.getHeight() > 0) {
            follow(page, voiced);
            return;
        }
        /* Drawn anew this very moment and not laid out yet. */
        final View lately = voiced;
        page.post(new Runnable() {
            public void run() {
                if (lately == voiced) {
                    follow(page, lately);
                }
            }
        });
    }

    /** The page moved so that a view on it can be read, if it cannot already. */
    private static void follow(ScrollView page, View v) {
        android.graphics.Rect at = new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight());
        try {
            page.offsetDescendantRectToMyCoords(v, at);
        } catch (IllegalArgumentException gone) {
            return;
        }
        int y = page.getScrollY();
        int tall = page.getHeight();
        if (tall > 0 && (at.top < y + Round.dp(12) || Math.min(at.bottom, at.top + tall / 2) > y + tall - Round.dp(24))) {
            page.smoothScrollTo(0, Math.max(0, at.top - tall / 5));
        }
    }

    /** The first part in sight: the piece's name when the page stands at its top. */
    private int firstSeen() {
        if (reading == null || nameView == null || reading.getScrollY() <= nameView.getBottom()) {
            return 0;
        }
        for (int k = 0; k < blockViews.size() && k < article.blocks.size(); k++) {
            if (readable(article.blocks.get(k)) && blockViews.get(k).getBottom() > reading.getScrollY() + Round.dp(24)) {
                return k + 1;
            }
        }
        return 0;
    }

    /** The part a short touch ended on while the piece is read aloud; -1 for any other touch, a link's among them. */
    private int touchedPart(MotionEvent e) {
        boolean onPiece = READ.equals(aloudOn);
        if (aloudOn.length() == 0 || !aloudOn.equals(front()) || pie != null || bloom != null || e.getPointerCount() > 1
            || onPiece && article == null || !stoodStill
            || e.getEventTime() - e.getDownTime() >= android.view.ViewConfiguration.getLongPressTimeout()) {
            return -1;
        }
        float x = e.getRawX();
        float y = e.getRawY();
        int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        int[] at = new int[2];
        stage.getLocationOnScreen(at);
        if (Math.abs(x - downRawX) > slop || Math.abs(y - downRawY) > slop || y < at[1] || y > at[1] + stage.getHeight()
            || onPiece && x > at[0] + stage.getWidth() - Round.dp(44)) {
            return -1;
        }
        int count = onPiece ? Math.min(blockViews.size(), article.blocks.size()) + 1 : turnViews.size();
        for (int part = 0; part < count; part++) {
            View v = partView(part);
            if (v == null || !v.isAttachedToWindow() || onPiece && part > 0 && !readable(article.blocks.get(part - 1))) {
                continue;
            }
            v.getLocationOnScreen(at);
            if (y >= at[1] && y <= at[1] + v.getHeight() && x >= at[0] && x <= at[0] + v.getWidth()) {
                return linkUnder(v, x - at[0], y - at[1]) ? -1 : part;
            }
        }
        return -1;
    }

    private static boolean linkUnder(View v, float x, float y) {
        if (!(v instanceof TextView) || !(((TextView) v).getText() instanceof Spanned)) {
            return false;
        }
        int at = ((TextView) v).getOffsetForPosition(x, y);
        return ((Spanned) ((TextView) v).getText()).getSpans(at, at, android.text.style.ClickableSpan.class).length > 0;
    }

    /** The capsule that begins the reading, its mark and its word following the voice. */
    private View listenCapsule() {
        listenPill = new LinearLayout(this);
        listenPill.setOrientation(LinearLayout.HORIZONTAL);
        listenPill.setGravity(Gravity.CENTER_VERTICAL);
        listenPill.setMinimumHeight(Round.dp(40));
        listenPill.setPadding(Round.dp(12), 0, Round.dp(18), 0);
        int ink = Tone.of(Tone.ON_SECONDARY_CONTAINER);
        listenPill.setBackground(Round.touch(Round.box(Tone.of(Tone.SECONDARY_CONTAINER), Round.FULL), ink, Round.FULL));
        listenMark = new Glyph(this, Glyph.PLAY, Round.px(24f), 0.72f, 0x00000000, 0x00000000, ink);
        listenMark.setClickable(false);
        listenPill.addView(listenMark);
        listenWord = Letter.set(new TextView(this), Letter.LABEL_L);
        listenWord.setTextColor(ink);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        p.leftMargin = Round.dp(4);
        listenPill.addView(listenWord, p);
        listenPill.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                listen();
            }
        });
        boolean going = aloudOn.length() > 0 && aloud.going();
        listenMark.kind(going ? Glyph.PAUSE : Glyph.PLAY);
        listenWord.setText(Words.s(going ? "listen_pause" : aloudOn.length() > 0 ? "listen_on" : "listen"));
        return listenPill;
    }

    private String troubleWords() {
        return Aloud.NOLANGUAGE.equals(aloudTrouble) && aloudLacks.length() > 0
            ? Words.s("listen_no_language").replace("{lang}", language(aloudLacks)) : Words.s("listen_no_voice");
    }

    /** Why the voice did not read, and what can be done about it; null when nothing is the matter. */
    private View troubleNote(boolean onPiece) {
        if (aloudTrouble.length() == 0) {
            return null;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Round.dp(18), Round.dp(16), Round.dp(18), Round.dp(16));
        box.setBackground(Round.box(col(Tone.SURFACE_HIGH), Round.L));
        box.addView(words(Letter.BODY_L, troubleWords(), Tone.ON_SURFACE), wide());
        Flow f = new Flow(this, Round.dp(8));
        if (onPiece && Aloud.NOLANGUAGE.equals(aloudTrouble) && foreign && !readGloss) {
            f.addView(capsule(Words.s("listen_turned"), true, new View.OnClickListener() {
                public void onClick(View v) {
                    readGloss = true;
                    asWritten.clear();
                    redraw(READ);
                    listen();
                }
            }));
        }
        f.addView(capsule(Words.s("listen_voices"), false, new View.OnClickListener() {
            public void onClick(View v) {
                voices();
            }
        }));
        box.addView(f, wideAt(12));
        return box;
    }

    /** The phone's own settings of its voices; its settings at large where that page has no door. */
    private void voices() {
        try {
            startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
        } catch (Throwable none) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
            } catch (Throwable nothing) {
                flash(Words.s("nothing_opens"));
            }
        }
    }

    private int stageX() {
        int[] at = new int[2];
        stage.getLocationOnScreen(at);
        return at[0];
    }

    private int stageY() {
        int[] at = new int[2];
        stage.getLocationOnScreen(at);
        return at[1];
    }

    // ------------------------------------------------------------------ build

    private void build() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        stage = new FrameLayout(this);
        stage.setOutlineProvider(new ViewOutlineProvider() {
            public void getOutline(View view, Outline shape) {
                shape.setRoundRect(0, 0, view.getWidth(), view.getHeight(), Round.px(Round.XL));
            }
        });
        stage.setClipToOutline(true);
        LinearLayout.LayoutParams stageParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        stageParams.setMargins(Round.dp(6), Round.dp(4), Round.dp(6), 0);
        root.addView(stage, stageParams);

        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Round.dp(6), Round.dp(8), Round.dp(8), Round.dp(8));

        field = new LinearLayout(this);
        field.setOrientation(LinearLayout.HORIZONTAL);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setPadding(Round.dp(16), 0, Round.dp(8), 0);
        field.setMinimumHeight(Round.dp(56));
        /* The keyboard comes by a deliberate touch on the field, and by nothing else. */
        field.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (ask.getVisibility() == View.VISIBLE) {
                    keyboard(true);
                } else if (WEB.equals(front()) && web != null) {
                    webTranslated = !webTranslated;
                    web.loadUrl(webAddress());
                    plate();
                } else {
                    askFor(null, "", Words.s("search_hint"), Glyph.SEARCH);
                }
            }
        });
        hereMark = new Glyph(this, Glyph.SEARCH, Round.px(24f), 0.92f, 0x00000000, 0x00000000,
            Tone.of(Tone.PRIMARY));
        LinearLayout.LayoutParams markParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        markParams.rightMargin = Round.dp(14);
        field.addView(hereMark, markParams);
        hereWord = Letter.set(new TextView(this), Letter.BODY_L);
        hereWord.setSingleLine(true);
        hereWord.setEllipsize(android.text.TextUtils.TruncateAt.END);
        field.addView(hereWord, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ask = new EditText(this);
        Letter.set(ask, Letter.BODY_L);
        ask.setSingleLine(true);
        ask.setBackground(null);
        ask.setPadding(0, 0, 0, 0);
        ask.setImeOptions(EditorInfo.IME_ACTION_GO);
        ask.setVisibility(View.GONE);
        ask.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int action, android.view.KeyEvent e) {
                commit();
                return true;
            }
        });
        field.addView(ask, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(field, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        player = new LinearLayout(this);
        player.setOrientation(LinearLayout.HORIZONTAL);
        player.setGravity(Gravity.CENTER_VERTICAL);
        player.setMinimumHeight(Round.dp(56));
        player.setVisibility(View.GONE);
        playerMark = new Glyph(this, Glyph.PAUSE, Round.px(48f), 0.46f, Tone.of(Tone.TERTIARY_CONTAINER), 0x00000000,
            Tone.of(Tone.ON_TERTIARY_CONTAINER));
        playerMark.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                listen();
            }
        });
        player.addView(playerMark);
        LinearLayout says = new LinearLayout(this);
        says.setOrientation(LinearLayout.VERTICAL);
        playerWord = words(Letter.BODY_M, "", Tone.ON_SURFACE);
        playerWord.setSingleLine(true);
        playerWord.setEllipsize(android.text.TextUtils.TruncateAt.END);
        says.addView(playerWord, wide());
        FrameLayout track = new FrameLayout(this);
        track.setBackground(Round.box(Tone.of(Tone.OUTLINE_VARIANT), Round.FULL));
        playerShare = new View(this);
        playerShare.setBackgroundColor(Tone.of(Tone.LIVE));
        playerShare.setPivotX(0f);
        track.addView(playerShare, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Round.dp(3)));
        says.addView(track, wideAt(6));
        LinearLayout.LayoutParams saysParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        saysParams.leftMargin = Round.dp(12);
        player.addView(says, saysParams);
        Glyph end = new Glyph(this, Glyph.CROSS, Round.px(44f), 0.45f, 0x00000000, 0x00000000,
            Tone.of(Tone.ON_SURFACE_VARIANT));
        end.setContentDescription(Words.s("listen_end"));
        end.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                hush();
            }
        });
        player.addView(end);
        bar.addView(player, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        blob = new Blob(this, Round.px(56f), Tone.of(Tone.PRIMARY_CONTAINER), Tone.of(Tone.ON_PRIMARY_CONTAINER));
        blob.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (bloom != null) {
                    bloom.dismiss();
                } else if (ask.getVisibility() == View.VISIBLE) {
                    commit();
                } else if (trail.size() > 1) {
                    back();
                } else {
                    gather();
                }
            }
        });
        blob.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                if (READ.equals(front()) && article != null && !article.blocks.isEmpty()) {
                    int[] at = new int[2];
                    blob.getLocationOnScreen(at);
                    ring(at[0] + blob.getWidth() / 2f, at[1] - Round.px(170f), true);
                    return true;
                }
                return false;
            }
        });
        LinearLayout.LayoutParams blobParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blobParams.leftMargin = Round.dp(4);
        bar.addView(blob, blobParams);

        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barParams.setMargins(Round.dp(8), Round.dp(8), Round.dp(8), Round.dp(10));
        root.addView(bar, barParams);

        int ground = Tone.of(Tone.SURFACE_LOWEST);
        root.setBackgroundColor(ground);
        getWindow().setStatusBarColor(ground);
        getWindow().setNavigationBarColor(ground);
        stage.setBackground(Round.box(Tone.of(Tone.SURFACE_LOW), Round.XL));
        bar.setBackground(Round.box(Tone.of(Tone.SURFACE_HIGH), Round.FULL));
        field.setBackground(Round.touch(null, Tone.of(Tone.ON_SURFACE), Round.FULL));
        hereWord.setTextColor(Tone.of(Tone.ON_SURFACE_VARIANT));
        ask.setTextColor(Tone.of(Tone.ON_SURFACE));
        ask.setHintTextColor(Tone.of(Tone.ON_SURFACE_VARIANT));
        setContentView(root);
        root.getViewTreeObserver().addOnScrollChangedListener(new android.view.ViewTreeObserver.OnScrollChangedListener() {
            public void onScrollChanged() {
                movedAt = android.os.SystemClock.uptimeMillis();
            }
        });
        fitBars(root);
    }

    /** The window keeps clear of the phone's bars and of the keyboard. */
    private void fitBars(final View view) {
        view.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top;
                int bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                    android.graphics.Insets keys = insets.getInsets(WindowInsets.Type.ime());
                    top = bars.top;
                    bottom = Math.max(bars.bottom, keys.bottom);
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                v.setPadding(0, top, 0, bottom);
                return insets;
            }
        });
        view.requestApplyInsets();
    }

    // ------------------------------------------------------------------ screens

    private String front() {
        return trail.get(trail.size() - 1);
    }

    /** A screen laid over the one in front. */
    private void go(String screen) {
        endAsk();
        trail.add(screen);
        scenes.add(null);
        show(screen);
    }

    private void back() {
        if (trail.size() <= 1) {
            return;
        }
        endAsk();
        if (READ.equals(front())) {
            reading = null;
            scale = null;
            blockViews.clear();
        }
        if (WEB.equals(front()) && web != null) {
            web.destroy();
            web = null;
        }
        trail.remove(trail.size() - 1);
        if (trail.size() == 1) {
            brought = null;
        }
        View gone = scenes.remove(scenes.size() - 1);
        if (gone != null) {
            stage.removeView(gone);
        }
        View under = scenes.get(scenes.size() - 1);
        if (under != null && READ.equals(front()) && under.getTag() instanceof Object[]) {
            /* The piece this page was of, not the one opened over it. */
            Object[] was = (Object[]) under.getTag();
            if (piece != was[0]) {
                piece = (Item) was[0];
                article = (Article) was[1];
                whyNot = (String) was[2];
                readGloss = (Boolean) was[3];
                asWritten.clear();
                aloudTrouble = "";
            }
            show(READ);
        } else if (under == null || TURN.equals(front())) {
            show(front());
        } else {
            under.setVisibility(View.VISIBLE);
            plate();
        }
    }

    /** The screen in front drawn anew, in the place of the one that was there. */
    private void show(String screen) {
        View made;
        if (STREAM.equals(screen)) {
            made = streamScreen();
        } else if (SEARCH.equals(screen)) {
            made = searchScreen();
        } else if (READ.equals(screen)) {
            made = readScreen();
        } else if (SHELF.equals(screen)) {
            made = shelfScreen();
        } else if (SETTINGS.equals(screen)) {
            made = settingsScreen();
        } else if (WEB.equals(screen)) {
            made = webScreen();
        } else if (TURN.equals(screen)) {
            made = turnScreen();
        } else if (CATALOG.equals(screen)) {
            made = catalogScreen();
        } else if (RUBRIC.equals(screen)) {
            made = rubricScreen();
        } else if (SETS.equals(screen)) {
            made = setsScreen();
        } else {
            made = journalScreen();
        }
        int at = scenes.size() - 1;
        View before = scenes.get(at);
        /* The same screen drawn anew stays where it was scrolled to. */
        final int y = before == null ? 0 : scrolled(before);
        if (before != null) {
            stage.removeView(before);
        }
        for (int i = 0; i < at; i++) {
            if (scenes.get(i) != null) {
                scenes.get(i).setVisibility(View.GONE);
            }
        }
        scenes.set(at, made);
        stage.addView(made, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        if (y > 0) {
            final ScrollView sv = scroller(made);
            if (sv != null) {
                sv.post(new Runnable() {
                    public void run() {
                        sv.scrollTo(0, y);
                    }
                });
            }
        }
        plate();
    }

    private static ScrollView scroller(View v) {
        if (v instanceof ScrollView) {
            return (ScrollView) v;
        }
        if (v instanceof FrameLayout && ((FrameLayout) v).getChildCount() > 0
            && ((FrameLayout) v).getChildAt(0) instanceof ScrollView) {
            return (ScrollView) ((FrameLayout) v).getChildAt(0);
        }
        return null;
    }

    private static int scrolled(View v) {
        ScrollView s = scroller(v);
        return s == null ? 0 : s.getScrollY();
    }

    /** Redraws the screen in front if it is the one named. */
    private void redraw(String screen) {
        if (screen.equals(front())) {
            show(screen);
        }
    }

    /** The bar says where the window is, and the round button what it will do. */
    private void plate() {
        if (aloudOn.length() > 0 && !aloudOn.equals(front())) {
            /* What was being read is no longer in front: the voice does not go on from behind another screen. */
            hush();
        }
        if (ask.getVisibility() == View.VISIBLE) {
            return;
        }
        String f = front();
        light(f);
        blob.leaving(trail.size() > 1);
        blob.busy(STREAM.equals(f) && Gather.busy());
        hereMark.kind(Glyph.SEARCH);
        if (WEB.equals(f)) {
            hereMark.kind(Glyph.LANGUAGE);
            hereWord.setText(webTranslated ? Words.s("web_translated") : Words.s("web_original"));
        } else if (READ.equals(f) && piece != null) {
            hereWord.setText(piece.host());
        } else if (SEARCH.equals(f)) {
            hereWord.setText(asked);
        } else if (TURN.equals(f)) {
            hereMark.kind(Glyph.LANGUAGE);
            hereWord.setText(Words.s("turn_title"));
        } else {
            hereWord.setText(Words.s("search_hint"));
        }
    }

    /** The tone the stage is lit with now, so it is drawn again only when it changes. */
    private String lit = "";

    /**
     * The stage lit in the tone of the screen in front: one's own stream in
     * the primary tone, each set in a hue of its own, the sets and the
     * catalogue, the translator and the shelf each in theirs, the settings
     * and the journal in plain light.
     */
    private void light(String screen) {
        String key = screen + "|" + (STREAM.equals(screen) ? set : "");
        if (key.equals(lit)) {
            return;
        }
        lit = key;
        int tint;
        int answer = Tone.of(Tone.SECONDARY);
        if (STREAM.equals(screen) && set.length() > 0) {
            /* A set's own hue, the same each time it is chosen. */
            float hue = ((set.hashCode() & 0x7fffffff) % 360);
            tint = android.graphics.Color.HSVToColor(new float[] {hue, 0.55f, 0.95f});
            answer = android.graphics.Color.HSVToColor(new float[] {(hue + 150) % 360, 0.45f, 0.9f});
        } else if (STREAM.equals(screen) || SEARCH.equals(screen)) {
            tint = Tone.of(Tone.PRIMARY);
        } else if (SETS.equals(screen)) {
            tint = Tone.of(Tone.TERTIARY);
        } else if (CATALOG.equals(screen) || RUBRIC.equals(screen)) {
            tint = Tone.of(Tone.SECONDARY);
            answer = Tone.of(Tone.TERTIARY);
        } else if (TURN.equals(screen)) {
            tint = Tone.of(Tone.LIVE);
        } else if (SHELF.equals(screen)) {
            tint = Tone.of(Tone.TERTIARY);
            answer = Tone.of(Tone.PRIMARY);
        } else {
            tint = Tone.of(Tone.ON_SURFACE);
            answer = Tone.of(Tone.ON_SURFACE);
        }
        stage.setBackground(new Glow(Tone.of(Tone.SURFACE_LOW), tint, answer, Round.dp(Round.XL)));
    }

    private LinearLayout column(ScrollView[] holder) {
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.setVerticalScrollBarEnabled(false);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Round.dp(20), Round.dp(20), Round.dp(20), Round.dp(28));
        s.addView(c, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        holder[0] = s;
        return c;
    }

    /** While a piece is being laid out, its words stand on paper. */
    private boolean paper;

    private int col(int role) {
        return paper ? Tone.onPaper(role) : Tone.of(role);
    }

    private static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams wideAt(int top) {
        LinearLayout.LayoutParams p = wide();
        p.topMargin = Round.dp(top);
        return p;
    }

    private TextView words(int rung, String text, int role) {
        TextView t = Letter.set(new TextView(this), rung);
        t.setText(text);
        t.setTextColor(col(role));
        return t;
    }

    /** A screen's head: its name large, a line under it, and on the right whatever marks it offers. */
    private void head(LinearLayout c, String name, String under, View... marks) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Letter.serif(words(Letter.HEADLINE_L, name, Tone.ON_SURFACE));
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        for (View m : marks) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            p.leftMargin = Round.dp(6);
            row.addView(m, p);
        }
        c.addView(row, wide());
        if (under != null && under.length() > 0) {
            c.addView(words(Letter.BODY_M, under, Tone.ON_SURFACE_VARIANT), wideAt(6));
        }
    }

    /** A round mark that can be touched. */
    private Glyph markButton(int kind, String says, View.OnClickListener act) {
        Glyph g = new Glyph(this, kind, Round.px(48f), 0.46f, Tone.of(Tone.SURFACE_HIGH), 0x00000000,
            Tone.of(Tone.ON_SURFACE));
        g.setContentDescription(says);
        g.setBackground(Round.disc(Tone.of(Tone.ON_SURFACE)));
        g.setOnClickListener(act);
        return g;
    }

    /** A capsule with words, filled or outlined. */
    private TextView capsule(String text, boolean filled, View.OnClickListener act) {
        TextView t = Letter.set(new TextView(this), Letter.LABEL_L);
        t.setText(text);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Round.dp(40));
        t.setPadding(Round.dp(18), Round.dp(8), Round.dp(18), Round.dp(8));
        if (filled) {
            t.setTextColor(col(Tone.ON_SECONDARY_CONTAINER));
            t.setBackground(Round.touch(Round.box(col(Tone.SECONDARY_CONTAINER), Round.FULL),
                col(Tone.ON_SECONDARY_CONTAINER), Round.FULL));
        } else {
            t.setTextColor(col(Tone.PRIMARY));
            t.setBackground(Round.touch(Round.ring(0x00000000, Round.FULL, col(Tone.OUTLINE_VARIANT)),
                col(Tone.PRIMARY), Round.FULL));
        }
        t.setOnClickListener(act);
        return t;
    }

    // ------------------------------------------------------------------ the stream

    private View streamScreen() {
        ScrollView[] holder = new ScrollView[1];
        LinearLayout c = column(holder);
        head(c, "Magpie", streamLine(),
            glossMark(),
            markButton(Glyph.RIBBON, Words.s("shelf"), new View.OnClickListener() {
                public void onClick(View v) {
                    go(SHELF);
                }
            }),
            markButton(Glyph.SETTINGS, Words.s("settings"), new View.OnClickListener() {
                public void onClick(View v) {
                    go(SETTINGS);
                }
            }));
        c.addView(setRow(), wideAt(14));
        if (setNow != null) {
            c.addView(setLine(), wideAt(10));
        }
        Flow chips = new Flow(this, Round.dp(8));
        final java.util.Map<String, String> topics = setNow != null ? setNow.rubricOf : Keep.topics(this);
        /* The sources first, then each topic the blogs are kept under; blogs under none keep the source's own name. */
        ArrayList<String> kinds = new ArrayList<String>();
        kinds.add("");
        if (setNow == null) {
            for (String s : new String[] {Item.SITE, Item.BOARD, Item.SMALL}) {
                kinds.add(s);
            }
        }
        for (String t : new java.util.LinkedHashSet<String>(topics.values())) {
            kinds.add(TOPIC + t);
        }
        if (setNow == null) {
            kinds.add(Item.BLOG);
        }
        for (final String s : kinds) {
            if (setNow == null && s.length() > 0 && !s.startsWith(TOPIC) && !Keep.on(this, s)) {
                continue;
            }
            int n = 0;
            for (Item i : stream) {
                if (within(i, s, topics)) {
                    n++;
                }
            }
            if (s.length() > 0 && n == 0) {
                continue;
            }
            String name = s.length() == 0 ? Words.s("all")
                : s.startsWith(TOPIC) ? s.substring(TOPIC.length())
                : Item.BLOG.equals(s) && topics.size() > 0 ? Words.s("topic_other") : Item.name(s);
            TextView chip = capsule(name + "  " + n,
                s.equals(only), new View.OnClickListener() {
                    public void onClick(View v) {
                        only = s;
                        streamLimit = PAGE;
                        show(STREAM);
                    }
                });
            /* The count speaks lower than the name: the stream is the thing, not its size. */
            android.text.SpannableString said = new android.text.SpannableString(name + "  " + n);
            said.setSpan(new android.text.style.ForegroundColorSpan((chip.getCurrentTextColor() & 0x00FFFFFF) | 0x8C000000),
                name.length(), said.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            chip.setText(said);
            chips.addView(chip);
        }
        c.addView(chips, wideAt(18));
        final ArrayList<Item> pool = new ArrayList<Item>();
        for (Item i : stream) {
            if (within(i, only, topics)) {
                pool.add(i);
            }
        }
        final int shown = Math.min(streamLimit, pool.size());
        for (int k = 0; k < shown; k++) {
            c.addView(card(pool.get(k)), wideAt(k == 0 ? 18 : 10));
        }
        if (!Gather.busy()) {
            glossFor(pool.subList(0, shown), STREAM);
        }
        if (shown < pool.size()) {
            final LinearLayout cards = c;
            final ScrollView sv = holder[0];
            final int[] laid = {shown};
            sv.setOnScrollChangeListener(new View.OnScrollChangeListener() {
                public void onScrollChange(View v, int x, int y, int oldX, int oldY) {
                    if (laid[0] >= pool.size() || y + 2 * sv.getHeight() < cards.getHeight()) {
                        return;
                    }
                    int to = Math.min(laid[0] + PAGE, pool.size());
                    for (int k = laid[0]; k < to; k++) {
                        cards.addView(card(pool.get(k)), wideAt(10));
                    }
                    if (!Gather.busy()) {
                        glossFor(new ArrayList<Item>(pool.subList(laid[0], to)), STREAM);
                    }
                    laid[0] = to;
                    streamLimit = Math.max(streamLimit, to);
                }
            });
        }
        if (shown == 0) {
            c.addView(words(Letter.BODY_L, Gather.busy() ? Words.s("first_read") : Words.s("stream_empty"),
                Tone.ON_SURFACE_VARIANT), wideAt(28));
        }
        return holder[0];
    }

    /** What a chip names before a topic, so a topic never takes a source's place. */
    private static final String TOPIC = "#";

    /** Whether a card belongs under a chip: all, a source, a topic, or blogs under no topic. */
    private static boolean within(Item i, String chip, java.util.Map<String, String> topics) {
        if (chip.length() == 0) {
            return true;
        }
        String topic = i.list.length() > 0 ? topics.get(i.list) : null;
        if (chip.startsWith(TOPIC)) {
            return topic != null && topic.equals(chip.substring(TOPIC.length()));
        }
        if (Item.BLOG.equals(chip)) {
            return Item.BLOG.equals(i.source) && topic == null;
        }
        return chip.equals(i.source);
    }

    private String streamLine() {
        StringBuilder b = new StringBuilder();
        long at = set.length() > 0 ? Store.streamAt(this, set) : Keep.readAt(this);
        if (Gather.busy()) {
            b.append(Words.s("reading"));
        } else if (at > 0) {
            b.append(Words.s("read_at").replace("{t}", ago(System.currentTimeMillis() - at)));
        }
        if (!silent.isEmpty()) {
            /* Each source named once, with how many of its lists were silent when it has more than one. */
            java.util.LinkedHashMap<String, Integer> by = new java.util.LinkedHashMap<String, Integer>();
            for (String s : new java.util.LinkedHashSet<String>(silent)) {
                String kind = s.indexOf('\t') >= 0 ? s.substring(0, s.indexOf('\t')) : s;
                Integer n = by.get(kind);
                by.put(kind, n == null ? 1 : n + 1);
            }
            StringBuilder names = new StringBuilder();
            for (java.util.Map.Entry<String, Integer> e : by.entrySet()) {
                names.append(names.length() > 0 ? ", " : "").append(Item.name(e.getKey()));
                if (Item.BLOG.equals(e.getKey())) {
                    names.append(" ").append(e.getValue());
                }
            }
            b.append(b.length() > 0 ? "  ·  " : "").append(Words.s("silent").replace("{s}", names));
        }
        return b.toString();
    }

    /** Every source read again. */
    private void gather() {
        if (Gather.busy()) {
            return;
        }
        blob.busy(true);
        final String reading = set;
        Gather.Heard told = new Gather.Heard() {
            public void heard(List<Item> items, List<String> quiet, boolean done) {
                if (isFinishing()) {
                    return;
                }
                if (!reading.equals(set)) {
                    /* Another set was chosen meanwhile: what comes is kept for its own, not shown here. */
                    if (done) {
                        blob.busy(false);
                    }
                    return;
                }
                if (!items.isEmpty() || done) {
                    stream = new ArrayList<Item>(items.isEmpty() ? stream : items);
                }
                silent = quiet;
                if (done) {
                    blob.busy(false);
                    redraw(STREAM);
                } else if (STREAM.equals(front()) && trail.size() == 1) {
                    soon(STREAM);
                }
            }
        };
        if (setNow != null) {
            Gather.stream(this, setNow.plan(), set, told);
        } else {
            Gather.stream(this, told);
        }
        redraw(STREAM);
    }

    // ------------------------------------------------------------------ sets looked through

    /** The set the stream shows: empty for one's own lists; and the set made ready. */
    private String set = "";
    private Sets.Set setNow;

    /** The stream switched to a set, or back to one's own with the empty key; read when it is old or was never read. */
    private void choose(String key) {
        Sets.Set next = key.length() > 0 ? Sets.of(this, key, Keep.into(this)) : null;
        if (key.length() > 0 && next == null) {
            return;
        }
        set = key;
        setNow = next;
        Keep.saveText(this, "set", key);
        Sets.touch(this, key);
        stream = Store.stream(this, key);
        only = "";
        streamLimit = PAGE;
        silent = new ArrayList<String>();
        boolean old = System.currentTimeMillis() - (key.length() > 0 ? Store.streamAt(this, key) : Keep.readAt(this))
            > 20L * 60L * 1000L;
        /* Every screen taken off the stage: a screen left on it, untracked, showed through the new one. */
        for (View v : scenes) {
            if (v != null) {
                stage.removeView(v);
            }
        }
        trail.clear();
        brought = null;
        scenes.clear();
        trail.add(STREAM);
        scenes.add(null);
        show(STREAM);
        if (old || stream.isEmpty()) {
            gather();
        }
    }

    /** A set's name on a capsule: its language's, or its rubric's. */
    private String setName(String key) {
        if (key.length() == 0) {
            return Words.s("set_own");
        }
        if (key.startsWith(Sets.LANG)) {
            String l = key.substring(Sets.LANG.length());
            String n = language(l);
            return n.length() > 0 ? Character.toUpperCase(n.charAt(0)) + n.substring(1) : l;
        }
        Catalog.Rubric r = Catalog.find(this, key.substring(Sets.RUBRIC.length()));
        return r == null ? key : r.name(Keep.into(this));
    }

    /**
     * What a set is, under its row: how many of its lists are read and how
     * they will be translated, and the way to take them all as one's own.
     */
    private View setLine() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        String what = Words.s("set_line").replace("{n}", String.valueOf(setNow.feeds.size()))
            .replace("{all}", String.valueOf(setNow.all));
        String lang = setNow.lang;
        if (lang.length() > 0 && !lang.equals(Keep.into(this))) {
            boolean phone = "phone".equals(Keep.mt(this)) && Local.ready(this);
            if (phone && !Local.canTurn(this, lang)) {
                what += "  \u00B7  " + Words.s("set_no_model").replace("{lang}", language(lang));
            }
        }
        box.addView(words(Letter.BODY_S, what, Tone.ON_SURFACE_VARIANT), wide());
        final ArrayList<String> blogs = Gather.addresses(Keep.lists(this, Item.BLOG), new String[0]);
        int missing = 0;
        for (String f : setNow.feeds) {
            if (!blogs.contains(f)) {
                missing++;
            }
        }
        if (missing > 0) {
            final String topic = setName(set);
            box.addView(capsule(Words.s("set_take").replace("{n}", String.valueOf(missing)), false,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        for (String f : setNow.feeds) {
                            takeList(f, setNow.rubricOf.containsKey(f) && setNow.key.startsWith(Sets.LANG)
                                ? setNow.rubricOf.get(f) : topic, true);
                        }
                        flash(Words.s("set_taken"));
                        show(STREAM);
                    }
                }), wideAt(8));
        }
        return box;
    }

    /** The row of sets over the stream: one's own, the sets looked through last, and the way to all of them. */
    private View setRow() {
        Flow row = new Flow(this, Round.dp(8));
        ArrayList<String> keys = new ArrayList<String>();
        keys.add("");
        for (String k : Sets.recent(this)) {
            if (Sets.of(this, k, Keep.into(this)) != null) {
                keys.add(k);
            }
        }
        for (final String k : keys) {
            final boolean on = k.equals(set);
            TextView t = capsule(setName(k), on, new View.OnClickListener() {
                public void onClick(View v) {
                    if (!on) {
                        choose(k);
                    }
                }
            });
            if (k.length() > 0) {
                t.setOnLongClickListener(new View.OnLongClickListener() {
                    public boolean onLongClick(View v) {
                        Sets.forget(Main.this, k);
                        if (k.equals(set)) {
                            choose("");
                        } else {
                            show(STREAM);
                        }
                        return true;
                    }
                });
            }
            row.addView(t);
        }
        row.addView(capsule("+  " + Words.s("sets"), false, new View.OnClickListener() {
            public void onClick(View v) {
                go(SETS);
            }
        }));
        return row;
    }

    /** All the sets: each language the catalogue has, the main topics, any rubric found by words. */
    private View setsScreen() {
        ScrollView[] holder = new ScrollView[1];
        LinearLayout c = column(holder);
        head(c, Words.s("sets"), Words.s("sets_what"));
        final String into = Keep.into(this);
        c.addView(words(Letter.LABEL_L, Words.s("sets_languages"), Tone.PRIMARY), wideAt(22));
        Flow langs = new Flow(this, Round.dp(8));
        for (java.util.Map.Entry<String, Integer> e : Sets.languages(this)) {
            final String key = Sets.LANG + e.getKey();
            if (e.getKey().equals(into)) {
                continue;
            }
            String name = setName(key);
            if (e.getValue() > 1) {
                name += "  \u00B7  " + e.getValue();
            }
            langs.addView(capsule(name, key.equals(set), new View.OnClickListener() {
                public void onClick(View v) {
                    choose(key);
                }
            }));
        }
        c.addView(langs, wideAt(10));
        c.addView(words(Letter.LABEL_L, Words.s("catalog_core"), Tone.PRIMARY), wideAt(22));
        Flow core = new Flow(this, Round.dp(8));
        ArrayList<Catalog.Rubric> main = new ArrayList<Catalog.Rubric>();
        for (Catalog.Rubric r : Catalog.all(this)) {
            if (r.word.length() > 0 && r.feeds.size() >= 3) {
                main.add(r);
            }
        }
        final java.text.Collator order = java.text.Collator.getInstance(new java.util.Locale(into));
        java.util.Collections.sort(main, new java.util.Comparator<Catalog.Rubric>() {
            public int compare(Catalog.Rubric a, Catalog.Rubric b) {
                return order.compare(a.name(into), b.name(into));
            }
        });
        for (final Catalog.Rubric r : main) {
            final String key = Sets.RUBRIC + r.key;
            core.addView(capsule(r.name(into), key.equals(set), new View.OnClickListener() {
                public void onClick(View v) {
                    choose(key);
                }
            }));
        }
        c.addView(core, wideAt(10));
        c.addView(words(Letter.BODY_M, Words.s("sets_more"), Tone.ON_SURFACE_VARIANT), wideAt(22));
        c.addView(capsule(Words.s("catalog_open"), false, new View.OnClickListener() {
            public void onClick(View v) {
                go(CATALOG);
            }
        }), wideAt(10));
        return holder[0];
    }

    /** One thing found, as a card: where it is from and when, its title, a few words, its points and its talk. */
    private View card(final Item i) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Round.dp(18), Round.dp(14), Round.dp(18), Round.dp(16));
        card.setBackground(Round.touch(Round.box(Tone.of(Tone.SURFACE_CONTAINER), Round.L),
            Tone.of(Tone.ON_SURFACE), Round.L));
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView src = words(Letter.LABEL_M, sourceName(i), sourceRole(i.source));
        top.addView(src);
        StringBuilder rest = new StringBuilder();
        String host = i.host();
        if (host.length() > 0 && !host.equals(Ways.get(i.source + ".host"))) {
            rest.append("  ·  ").append(host);
        }
        /* Words shown in translation say so: they are not the author's own. */
        if (glossing && !shown(i.title).equals(i.title)) {
            rest.append("  ·  ").append(Words.s("card_turned"));
        }
        TextView where = words(Letter.LABEL_M, rest.toString(), Tone.ON_SURFACE_VARIANT);
        where.setSingleLine(true);
        where.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(where, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (i.when > 0) {
            top.addView(words(Letter.LABEL_M, ago(System.currentTimeMillis() - i.when), Tone.LIVE));
        }
        card.addView(top, wide());
        picture(card, i);
        TextView title = Letter.serif(words(Letter.TITLE_M, shown(i.title), Tone.ON_SURFACE));
        title.setMaxLines(4);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(title, wideAt(6));
        if (i.summary.length() > 0) {
            TextView gist = words(Letter.BODY_M, shown(Gloss.gist(i.summary)), Tone.ON_SURFACE_VARIANT);
            gist.setMaxLines(3);
            gist.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(gist, wideAt(6));
        }
        StringBuilder foot = new StringBuilder();
        if (i.points >= 0) {
            foot.append("▲ ").append(i.points);
        }
        if (i.comments >= 0) {
            foot.append(foot.length() > 0 ? "   " : "").append(Words.s("talk_n").replace("{n}", String.valueOf(i.comments)));
        }
        if (Store.saved(this, i)) {
            foot.append(foot.length() > 0 ? "   " : "").append(Words.s("kept"));
        }
        if (foot.length() > 0) {
            card.addView(words(Letter.LABEL_M, foot.toString(), Tone.OUTLINE), wideAt(8));
        }
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                open(i);
            }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                menu(itemRows(i), true);
                return true;
            }
        });
        return card;
    }

    /**
     * A card's picture under its first line: the one its list names, else
     * the one its page names, asked for once in the background and set in
     * when it comes. A picture too small to be one, or one that does not
     * come, leaves no gap.
     */
    private void picture(final LinearLayout card, Item i) {
        if (!Keep.pictures(this)) {
            return;
        }
        String src = i.picture;
        if (src.length() == 0 && i.link.length() > 0) {
            String found = Faces.known(this, i.link);
            if (found == null) {
                if (Keep.pagePictures(this)) {
                    Faces.look(this, i.link, new Faces.Found() {
                        public void found(String picture) {
                            if (picture.length() > 0 && card.getChildCount() > 1 && !(card.getChildAt(1) instanceof ImageView)) {
                                card.addView(pictureView(picture), 1, pictureAt());
                            }
                        }
                    });
                }
                return;
            }
            src = found;
        }
        if (src.length() > 0) {
            card.addView(pictureView(src), pictureAt());
        }
    }

    private LinearLayout.LayoutParams pictureAt() {
        LinearLayout.LayoutParams at = wideAt(10);
        at.height = Round.dp(PICTURE_DP);
        return at;
    }

    private ImageView pictureView(String src) {
        ImageView v = new ImageView(this);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v.setBackground(Round.box(Tone.of(Tone.SURFACE_HIGH), Round.M));
        v.setClipToOutline(true);
        Pictures.into(v, src, getResources().getDisplayMetrics().widthPixels, PICTURE_LEAST);
        return v;
    }

    /** A card's picture: this tall, cut to fill the card's width. */
    private static final int PICTURE_DP = 168;
    /** A picture narrower than this is a mark or a face, not a picture of the piece. */
    private static final int PICTURE_LEAST = 240;

    /** A card's line in the language asked for, once its translation is kept; until then as written. */
    private String shown(String text) {
        if (!glossing) {
            return text;
        }
        String t = Gloss.of(this, text, Keep.into(this));
        return t == null ? text : t;
    }

    /** Asks in the background for whatever these cards still lack, and redraws the screen when some comes. */
    private void glossFor(List<Item> items, final String screen) {
        if (!glossing || items.isEmpty()) {
            return;
        }
        Gloss.fill(this, items, Keep.into(this), new Runnable() {
            public void run() {
                if (!isFinishing()) {
                    soon(screen);
                }
            }
        });
    }

    /** A redraw a little later, however many are asked for in between: answers that come in a stream do not each rebuild the screen. */
    private void soon(final String screen) {
        if (!pending.add(screen)) {
            return;
        }
        main.postDelayed(new Runnable() {
            public void run() {
                pending.remove(screen);
                if (!isFinishing()) {
                    redraw(screen);
                }
            }
        }, 1200);
    }

    /** The mark that turns the cards' translation on and off, lit while it is on. */
    private Glyph glossMark() {
        Glyph g = new Glyph(this, Glyph.LANGUAGE, Round.px(48f), 0.46f,
            Tone.of(glossing ? Tone.PRIMARY_CONTAINER : Tone.SURFACE_HIGH), 0x00000000,
            Tone.of(glossing ? Tone.ON_PRIMARY_CONTAINER : Tone.ON_SURFACE));
        g.setContentDescription(Words.s("gloss"));
        g.setBackground(Round.disc(Tone.of(Tone.ON_SURFACE)));
        g.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                setGloss(!glossing);
                flash(Words.s(glossing ? "gloss_on" : "gloss_off"));
            }
        });
        /* Held, the mark opens the translator. */
        g.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                turn(turnText);
                return true;
            }
        });
        return g;
    }

    private void setGloss(boolean on) {
        glossing = on;
        Keep.saveGloss(this, on);
        show(front());
    }

    private String sourceName(Item i) {
        if (Item.BLOG.equals(i.source) && i.from.length() > 0) {
            return i.from;
        }
        return Item.name(i.source);
    }

    private static int sourceRole(String source) {
        if (Item.SITE.equals(source)) {
            return Tone.TERTIARY;
        }
        if (Item.BOARD.equals(source)) {
            return Tone.PRIMARY;
        }
        if (Item.SMALL.equals(source)) {
            return Tone.SECONDARY;
        }
        return Tone.ON_SURFACE_VARIANT;
    }

    // ------------------------------------------------------------------ search

    private void search(String words) {
        asked = words.trim();
        if (asked.length() == 0) {
            return;
        }
        found = new ArrayList<Item>();
        searching = true;
        if (SEARCH.equals(front())) {
            show(SEARCH);
        } else {
            go(SEARCH);
        }
        final String mine = asked;
        Gather.search(this, asked, stream, new Gather.Heard() {
            public void heard(List<Item> items, List<String> quiet, boolean done) {
                if (isFinishing() || !mine.equals(asked)) {
                    return;
                }
                found = items;
                silent = quiet;
                searching = !done;
                redraw(SEARCH);
            }
        });
    }

    private View searchScreen() {
        ScrollView[] holder = new ScrollView[1];
        LinearLayout c = column(holder);
        String line = searching ? Words.s("searching") : Words.s("found_n").replace("{n}", String.valueOf(found.size()));
        head(c, asked, line);
        int n = 0;
        for (Item i : found) {
            c.addView(card(i), wideAt(n == 0 ? 18 : 10));
            n++;
        }
        if (!searching) {
            glossFor(found, SEARCH);
        }
        if (!searching && found.isEmpty()) {
            c.addView(words(Letter.BODY_L, Words.s("found_none"), Tone.ON_SURFACE_VARIANT), wideAt(24));
        }
        return holder[0];
    }

    // ------------------------------------------------------------------ reading

    private void open(Item i) {
        open(i, glossing);
    }

    private void open(final Item i, boolean translated) {
        hush();
        aloudTrouble = "";
        piece = i;
        article = null;
        readGloss = translated;
        asWritten.clear();
        foreign = false;
        if (READ.equals(front())) {
            /* Another piece in the same place begins at its top. */
            View there = scenes.get(scenes.size() - 1);
            ScrollView sv = there == null ? null : scroller(there);
            if (sv != null) {
                sv.scrollTo(0, 0);
            }
            show(READ);
        } else {
            go(READ);
        }
        new Thread(new Runnable() {
            public void run() {
                final Gather.Reading r = Gather.read(getApplicationContext(), i);
                final Article a = r.article;
                /*
                 * Its language told beside: at once as a rule, and then the piece is shown with it. Behind a
                 * translation under way the detector may wait, and the piece does not wait for it: it is shown
                 * as written and drawn again when its language is known.
                 */
                Thread telling = new Thread(new Runnable() {
                    public void run() {
                        if (a == null || a.blocks.isEmpty() || a.tongue != null) {
                            return;
                        }
                        String tongue = Local.tongue(a);
                        Trace.note("read: the piece is in " + (tongue.length() > 0 ? tongue : "no language it can tell")
                            + (a.lang.length() > 0 && !a.lang.equals(tongue) ? ", its page says " + a.lang : ""));
                        a.tongue = tongue;
                        main.post(new Runnable() {
                            public void run() {
                                if (!isFinishing() && article == a && !a.tongue.equals(shownIn)
                                    && !Keep.into(Main.this).equals(a.tongue)) {
                                    redraw(READ);
                                }
                            }
                        });
                    }
                }, "tongue");
                telling.start();
                try {
                    telling.join(400);
                } catch (InterruptedException never) {
                    Thread.currentThread().interrupt();
                }
                main.post(new Runnable() {
                    public void run() {
                        if (isFinishing() || piece != i) {
                            return;
                        }
                        article = a;
                        if (article == null) {
                            article = new Article();
                            article.title = i.title;
                            article.link = i.link;
                        }
                        whyNot = r.why;
                        redraw(READ);
                    }
                });
            }
        }, "read").start();
    }

    private String whyNot = "";
    /** The language the piece was last drawn as being in; null when that was not known yet. */
    private String shownIn;

    private View readScreen() {
        paper = true;
        try {
            return readOnPaper();
        } finally {
            paper = false;
        }
    }

    /** The piece on a light page: the rest of the window stays dark, the words stand on paper. */
    private View readOnPaper() {
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(col(Tone.SURFACE));
        frame.setTag(new Object[] {piece, article, whyNot, readGloss});
        ScrollView[] holder = new ScrollView[1];
        LinearLayout c = column(holder);
        reading = holder[0];
        blockViews.clear();
        Item i = piece;
        TextView src = words(Letter.LABEL_M, sourceName(i) + (i.host().length() > 0 ? "  ·  " + i.host() : ""),
            sourceRole(i.source));
        c.addView(src, wide());
        String name = article != null && article.title.length() > 0 ? article.title : i.title;
        /* One answer through the whole drawing: the language may be told in the middle of it. Before the doings, which name it. */
        shownIn = article == null ? null : article.tongue;
        foreign = article != null && !article.blocks.isEmpty() && glossReading(name);
        String nameShown = glossedLine(name);
        nameView = Letter.serif(words(Letter.HEADLINE_M, nameShown != null ? nameShown : name, Tone.ON_SURFACE));
        c.addView(nameView, wideAt(8));
        /* The part being read is lit a little beyond its own edges. */
        c.setClipChildren(false);
        c.setClipToPadding(false);
        String meta = article != null ? article.meta() : "";
        if (Keep.ring(this)) {
            /* The doings wait in a ring: one mark beside the line of who and when, and the round button held. */
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.addView(words(Letter.BODY_M, meta, Tone.ON_SURFACE_VARIANT),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            final Glyph open = new Glyph(this, Glyph.SPARK, Round.px(44f), 0.5f, col(Tone.SURFACE_HIGH), 0x00000000,
                col(Tone.PRIMARY));
            open.setContentDescription(Words.s("actions"));
            open.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    int[] at = new int[2];
                    open.getLocationOnScreen(at);
                    ring(at[0] + open.getWidth() / 2f, at[1] + open.getHeight() / 2f + Round.px(150f), false);
                }
            });
            line.addView(open);
            c.addView(line, wideAt(6));
        } else {
            if (meta.length() > 0) {
                c.addView(words(Letter.BODY_M, meta, Tone.ON_SURFACE_VARIANT), wideAt(6));
            }
            c.addView(actions(), wideAt(16));
        }
        View trouble = troubleNote(true);
        if (trouble != null) {
            c.addView(trouble, wideAt(14));
        }
        if (article == null) {
            c.addView(words(Letter.BODY_L, Words.s("opening"), Tone.ON_SURFACE_VARIANT), wideAt(24));
        } else if (article.blocks.isEmpty()) {
            String why = whyNot.length() > 0 ? whyNot : Words.s("no_words");
            c.addView(words(Letter.BODY_L, Words.s("not_read").replace("{why}", why), Tone.ON_SURFACE_VARIANT), wideAt(24));
            c.addView(capsule(Words.s("in_browser"), true, new View.OnClickListener() {
                public void onClick(View v) {
                    view(piece.link.length() > 0 ? piece.link : piece.talk);
                }
            }), wideAt(12));
        } else {
            if (foreign && readGloss) {
                LinearLayout note = new LinearLayout(this);
                note.setOrientation(LinearLayout.VERTICAL);
                note.addView(words(Letter.BODY_S, Words.s("glossed_note"), Tone.ON_SURFACE_VARIANT), wide());
                note.addView(capsule(Words.s("web_through"), false, new View.OnClickListener() {
                    public void onClick(View v) {
                        translate(piece);
                    }
                }), wideAt(8));
                c.addView(note, wideAt(16));
            }
            int width = getResources().getDisplayMetrics().widthPixels - Round.dp(52);
            for (int k = 0; k < article.blocks.size(); k++) {
                View v = block(article.blocks.get(k), width, k);
                blockViews.add(v);
                c.addView(v, wideAt(k == 0 ? 22 : spaceBefore(article.blocks.get(k))));
            }
            linksAtEnd(c);
            /* The piece's own address, live: a touch asks where to open it, the browser among them. */
            final String self = article.link.length() > 0 ? article.link : i.link;
            TextView address = words(Letter.BODY_S, self, Tone.LIVE);
            address.setPaintFlags(address.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
            address.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    linkMenu(self, article.title.length() > 0 ? article.title : self);
                }
            });
            c.addView(address, wideAt(28));
        }
        if (READ.equals(aloudOn)) {
            voiced = null;
            mark(false);
        }
        frame.addView(holder[0], new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        if (article != null && article.blocks.size() > 8) {
            scale = new Scale(this);
            scale.setTrack(track());
            scale.show(true);
            frame.addView(scale, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
            holder[0].setOnScrollChangeListener(new View.OnScrollChangeListener() {
                public void onScrollChange(View v, int x, int y, int ox, int oy) {
                    if (scale != null) {
                        scale.invalidate();
                    }
                }
            });
        }
        return frame;
    }

    private static int spaceBefore(Article.Block b) {
        switch (b.kind) {
            case Article.HEAD:
                return 26;
            case Article.ITEM:
                return 6;
            case Article.PICTURE:
            case Article.CODE:
            case Article.QUOTE:
                return 16;
            default:
                return 14;
        }
    }

    /**
     * The piece's words sent for translation when it is to be read so: the
     * name, and every paragraph, heading, item, quotation and caption, each
     * in pieces short enough for a bundle. True when any of them needs it.
     */
    private boolean glossReading(String name) {
        if (article == null) {
            return false;
        }
        String into = Keep.into(this);
        String told = shownIn;
        if (told == null || into.equals(told)) {
            /*
             * Not known yet: as written, and drawn again in a moment. Or in the language asked for already: a
             * name or a quotation in another is as its writer left it.
             */
            return false;
        }
        ArrayList<String> lines = new ArrayList<String>(Gloss.pieces(name, Gloss.PIECE));
        for (Article.Block b : article.blocks) {
            if (b.kind != Article.CODE && b.kind != Article.RULE && b.text.length() > 0) {
                lines.addAll(Gloss.pieces(b.text, Gloss.PIECE));
            }
        }
        boolean any = false;
        for (String l : lines) {
            if (Gloss.needs(l, into, told)) {
                any = true;
                break;
            }
        }
        if (any && readGloss) {
            Gloss.fillPiece(this, lines, into, told, new Runnable() {
                public void run() {
                    if (!isFinishing()) {
                        soon(READ);
                    }
                }
            });
        }
        return any;
    }

    /** A line of the piece in the language asked for, once all of it is kept; nothing while it is not. */
    private String glossedLine(String text) {
        String into = Keep.into(this);
        /* Before the piece is here its name stands as on its card; once it is, all of it goes by its language. */
        String told = article == null ? "" : shownIn;
        return readGloss && told != null && !into.equals(told) ? Gloss.whole(this, text, into, told) : null;
    }

    /** One block as the eye should take it. */
    private View block(Article.Block b, int width, final int at) {
        final String turned = asWritten.contains(at) ? null : glossedLine(b.text);
        switch (b.kind) {
            case Article.HEAD: {
                final String written = b.text;
                final TextView t = Letter.serif(words(b.level <= 2 ? Letter.TITLE_L : Letter.TITLE_M,
                    turned != null ? turned : b.text, Tone.ON_SURFACE));
                t.setTypeface(t.getTypeface(), Typeface.BOLD);
                if (turned != null) {
                    t.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            if (led(at + 1)) {
                                return;
                            }
                            asWritten.add(at);
                            t.setText(written);
                            t.setOnClickListener(null);
                        }
                    });
                }
                return t;
            }
            case Article.CODE: {
                HorizontalScrollView h = new HorizontalScrollView(this);
                h.setBackground(Round.box(col(Tone.SURFACE_HIGH), Round.M));
                TextView t = words(Letter.BODY_S, b.text, Tone.ON_SURFACE);
                t.setTypeface(Typeface.MONOSPACE);
                t.setTextIsSelectable(true);
                t.setPadding(Round.dp(14), Round.dp(12), Round.dp(14), Round.dp(12));
                h.addView(t);
                return h;
            }
            case Article.PICTURE: {
                LinearLayout box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                ImageView img = new ImageView(this);
                img.setAdjustViewBounds(true);
                img.setScaleType(ImageView.ScaleType.FIT_CENTER);
                img.setMinimumHeight(Round.dp(40));
                box.addView(img, wide());
                Pictures.into(img, b.src, width);
                if (b.text.length() > 0) {
                    TextView cap = words(Letter.BODY_S, turned != null ? turned : b.text, Tone.ON_SURFACE_VARIANT);
                    box.addView(cap, wideAt(6));
                }
                return box;
            }
            case Article.RULE: {
                View line = new View(this);
                line.setBackgroundColor(col(Tone.OUTLINE_VARIANT));
                line.setMinimumHeight(Round.dp(1));
                return line;
            }
            default: {
                String mark = b.kind == Article.ITEM ? (b.number > 0 ? b.number + ".  " : "•  ") : "";
                String text = mark + b.text;
                int shift = b.kind == Article.ITEM ? (b.number > 0 ? String.valueOf(b.number).length() + 3 : 3) : 0;
                final TextView t = Letter.serif(Letter.set(new TextView(this), Letter.BODY_L));
                t.setTextColor(col(b.kind == Article.QUOTE ? Tone.ON_SURFACE_VARIANT : Tone.ON_SURFACE));
                t.setLineSpacing(0f, 1.3f);
                t.setHighlightColor(col(Tone.PRIMARY) & 0x40FFFFFF);
                final CharSequence written = linked(text, b.links, shift);
                if (turned != null) {
                    /*
                     * Translated, the words of most links moved; a link whose words came through unchanged
                     * (a name, a repository) stays live, and so does an address written out. The rest are
                     * at the end of the piece. A touch elsewhere brings the paragraph back as written.
                     */
                    t.setText(linkedTurned(mark + turned, b));
                    t.setMovementMethod(LinkMovementMethod.getInstance());
                    t.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            /* A touch on a link is the link's, not the paragraph's. */
                            if (android.os.SystemClock.uptimeMillis() - linkTouchedAt < 600) {
                                return;
                            }
                            if (led(at + 1)) {
                                return;
                            }
                            asWritten.add(at);
                            t.setOnClickListener(null);
                            t.setClickable(false);
                            t.setText(written);
                            t.setTextIsSelectable(true);
                            t.setMovementMethod(LinkMovementMethod.getInstance());
                        }
                    });
                } else {
                    t.setText(written);
                    t.setTextIsSelectable(true);
                    t.setMovementMethod(LinkMovementMethod.getInstance());
                }
                if (b.kind == Article.ITEM) {
                    t.setPadding(Round.dp(14 * (b.level - 1)), 0, 0, 0);
                }
                if (b.kind == Article.QUOTE) {
                    t.setTypeface(t.getTypeface(), Typeface.ITALIC);
                    t.setPadding(Round.dp(16), Round.dp(10), Round.dp(12), Round.dp(10));
                    t.setBackground(Round.box(col(Tone.SURFACE_CONTAINER), Round.M));
                }
                return t;
            }
        }
    }

    /** Words with their links live, and addresses written out in them too: a touch on one asks where to open it. */
    private CharSequence linked(String text, List<Article.Link> links, int shift) {
        SpannableString s = new SpannableString(text);
        for (final Article.Link l : links) {
            int from = l.from + shift;
            int to = l.to + shift;
            if (from < 0 || to > text.length() || from >= to) {
                continue;
            }
            live(s, from, to, l.href, text.substring(from, to));
        }
        written(s, text);
        return s;
    }

    /** A translated paragraph: the links whose words came through unchanged, found once each, and the addresses in it. */
    private CharSequence linkedTurned(String text, Article.Block b) {
        SpannableString s = new SpannableString(text);
        for (Article.Link l : b.links) {
            String words = anchor(b, l);
            if (words.length() < 3) {
                continue;
            }
            int at = text.indexOf(words);
            if (at >= 0 && text.indexOf(words, at + 1) < 0 && s.getSpans(at, at + words.length(), ClickableSpan.class).length == 0) {
                live(s, at, at + words.length(), l.href, words);
            }
        }
        written(s, text);
        return s;
    }

    /** The words a link is written over. */
    private static String anchor(Article.Block b, Article.Link l) {
        return l.from >= 0 && l.to <= b.text.length() && l.from < l.to ? b.text.substring(l.from, l.to).trim() : "";
    }

    /** Addresses written out in the words, and code hosts named without their scheme, made live where nothing covers them. */
    private void written(SpannableString s, String text) {
        java.util.regex.Matcher m = Links.WRITTEN.matcher(text);
        while (m.find()) {
            int from = m.start();
            int to = Links.trimmed(text, from, m.end());
            if (to <= from || s.getSpans(from, to, ClickableSpan.class).length > 0) {
                continue;
            }
            String href = text.substring(from, to);
            if (!href.regionMatches(true, 0, "http", 0, 4)) {
                href = "https://" + href;
            }
            live(s, from, to, href, text.substring(from, to));
        }
    }

    /** When a link was last touched, so the paragraph under it does not take the same touch. */
    private long linkTouchedAt;

    /** One live stretch of words: underlined in the live colour; a repository's stands out with a ground of its own. */
    private void live(SpannableString s, int from, int to, final String href, final String words) {
        final int ink = col(Tone.LIVE);
        final boolean repo = Links.repo(href).length() > 0;
        s.setSpan(new ClickableSpan() {
            @Override
            public void onClick(View widget) {
                linkTouchedAt = android.os.SystemClock.uptimeMillis();
                linkMenu(href, words);
            }

            @Override
            public void updateDrawState(TextPaint paint) {
                paint.setColor(ink);
                paint.setUnderlineText(true);
                if (repo) {
                    paint.setFakeBoldText(true);
                }
            }
        }, from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (repo) {
            s.setSpan(new android.text.style.BackgroundColorSpan(ink & 0x26FFFFFF), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    /** Where a link may be opened: here, in the browser, in an application chosen for it; or copied, or shared. */
    private void linkMenu(final String href, final String words) {
        ArrayList<ArrayList<Bloom.Row>> groups = new ArrayList<ArrayList<Bloom.Row>>();
        ArrayList<Bloom.Row> g = new ArrayList<Bloom.Row>();
        g.add(new Bloom.Row(Glyph.STREAM, Words.s("read_here"), null, false, new Bloom.Act() {
            public boolean act(Bloom.Row row, Bloom b) {
                Item next = new Item();
                next.source = Item.BLOG;
                next.link = href;
                next.id = href;
                open(next);
                return true;
            }
        }));
        g.add(new Bloom.Row(Glyph.OPEN, Words.s("in_browser"), null, false, new Bloom.Act() {
            public boolean act(Bloom.Row row, Bloom b) {
                view(href);
                return true;
            }
        }));
        g.add(new Bloom.Row(Glyph.OPEN, Words.s("open_with"), null, false, new Bloom.Act() {
            public boolean act(Bloom.Row row, Bloom b) {
                try {
                    startActivity(Intent.createChooser(new Intent(Intent.ACTION_VIEW, Uri.parse(href)), Words.s("open_with")));
                } catch (Throwable none) {
                    flash(Words.s("nothing_opens"));
                }
                return true;
            }
        }));
        groups.add(g);
        ArrayList<Bloom.Row> h = new ArrayList<Bloom.Row>();
        h.add(new Bloom.Row(Glyph.COPY, Words.s("copy_link"), null, false, new Bloom.Act() {
            public boolean act(Bloom.Row row, Bloom b) {
                clip(words, href);
                return true;
            }
        }));
        h.add(new Bloom.Row(Glyph.SHARE, Words.s("share_link"), null, false, new Bloom.Act() {
            public boolean act(Bloom.Row row, Bloom b) {
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("text/plain");
                send.putExtra(Intent.EXTRA_TEXT, href);
                startActivity(Intent.createChooser(send, words));
                return true;
            }
        }));
        groups.add(h);
        menu(groups);
    }

    /**
     * The links of a piece gathered at its end, each once: repositories first,
     * named owner and name, then the rest in the order they come, by their words
     * and where they lead. A translated paragraph keeps few of its links live;
     * here they all are.
     */
    private void linksAtEnd(LinearLayout c) {
        ArrayList<String[]> repos = new ArrayList<String[]>();
        ArrayList<String[]> rest = new ArrayList<String[]>();
        java.util.HashSet<String> seen = new java.util.HashSet<String>();
        seen.add(Feed.canonical(article.link));
        for (Article.Block b : article.blocks) {
            ArrayList<String[]> found = new ArrayList<String[]>();
            for (Article.Link l : b.links) {
                found.add(new String[] {l.href, anchor(b, l)});
            }
            java.util.regex.Matcher m = Links.WRITTEN.matcher(b.text);
            while (m.find()) {
                String href = b.text.substring(m.start(), Links.trimmed(b.text, m.start(), m.end()));
                found.add(new String[] {href.regionMatches(true, 0, "http", 0, 4) ? href : "https://" + href, ""});
            }
            for (String[] f : found) {
                if (!f[0].matches("(?i)https?://.+") || f[0].matches("(?i).+\\.(jpe?g|png|gif|webp|svg)([?#].*)?$")
                    || Links.chrome(f[0]) || !seen.add(Feed.canonical(f[0]))) {
                    continue;
                }
                (Links.repo(f[0]).length() > 0 ? repos : rest).add(f);
            }
        }
        if (repos.isEmpty() && rest.isEmpty()) {
            return;
        }
        c.addView(words(Letter.LABEL_L, Words.s("links_title").replace("{n}", String.valueOf(repos.size() + rest.size())),
            Tone.PRIMARY), wideAt(30));
        ArrayList<String[]> all = new ArrayList<String[]>(repos);
        all.addAll(rest);
        for (final String[] f : all) {
            final String repo = Links.repo(f[0]);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(Round.dp(16), Round.dp(10), Round.dp(16), Round.dp(10));
            row.setBackground(Round.touch(Round.box(col(repo.length() > 0 ? Tone.SECONDARY_CONTAINER : Tone.SURFACE_CONTAINER),
                Round.M), col(Tone.ON_SURFACE), Round.M));
            String first = repo.length() > 0 ? repo : f[1].length() > 0 ? f[1] : Feed.host(f[0]);
            TextView head = words(Letter.TITLE_S, first, repo.length() > 0 ? Tone.ON_SECONDARY_CONTAINER : Tone.ON_SURFACE);
            head.setMaxLines(2);
            head.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(head, wide());
            String second = repo.length() > 0
                ? Words.s("link_repo").replace("{host}", Feed.host(f[0])) + (f[1].length() > 0 && !f[1].equals(repo) ? "  \u00B7  " + f[1] : "")
                : f[0].replaceFirst("(?i)^https?://(www\\.)?", "");
            TextView under = words(Letter.BODY_S, second, Tone.ON_SURFACE_VARIANT);
            under.setMaxLines(2);
            under.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            row.addView(under, wideAt(2));
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    linkMenu(f[0], f[1].length() > 0 ? f[1] : f[0]);
                }
            });
            c.addView(row, wideAt(8));
        }
    }

    /** The scale's view of the piece: blocks, their headings, their first words, and where the eye is. */
    private Scale.Track track() {
        return new Scale.Track() {
            public int count() {
                return article == null ? 0 : article.blocks.size();
            }

            public String section(int k) {
                return article.sectionOf(k);
            }

            public String words(int k) {
                Article.Block b = article.blocks.get(k);
                if (b.kind == Article.PICTURE) {
                    return b.text.length() > 0 ? b.text : Words.s("picture");
                }
                return Feed.clip(b.text, 90);
            }

            public int current() {
                if (reading == null || blockViews.isEmpty()) {
                    return 0;
                }
                int y = reading.getScrollY() + Round.dp(40);
                for (int k = 0; k < blockViews.size(); k++) {
                    View v = blockViews.get(k);
                    if (v.getTop() + v.getHeight() > y) {
                        return k;
                    }
                }
                return blockViews.size() - 1;
            }

            public int voice() {
                return -1;
            }

            public void bring(int k) {
                if (reading != null && k >= 0 && k < blockViews.size()) {
                    reading.scrollTo(0, Math.max(0, blockViews.get(k).getTop() - Round.dp(24)));
                }
            }

            public void landed(int k) {
                bring(k);
            }
        };
    }

    /** What can be done with the piece open: a mark, a name, and the doing. */
    private ArrayList<Pie.Slice> acts() {
        ArrayList<Pie.Slice> out = new ArrayList<Pie.Slice>();
        final Item i = piece;
        boolean kept = Store.saved(this, i);
        if (article != null && !article.blocks.isEmpty()) {
            boolean on = READ.equals(aloudOn);
            boolean going = on && aloud.going();
            out.add(new Pie.Slice(going ? Glyph.PAUSE : Glyph.PLAY,
                Words.s(going ? "listen_pause" : on ? "listen_on" : "listen"), new Runnable() {
                    public void run() {
                        listen();
                    }
                }));
        }
        out.add(new Pie.Slice(Glyph.RIBBON, kept ? Words.s("unkeep") : Words.s("keep"), new Runnable() {
            public void run() {
                toggleKept(i);
            }
        }));
        out.add(new Pie.Slice(Glyph.LANGUAGE, foreign && readGloss ? Words.s("original") : Words.s("translate"), new Runnable() {
            public void run() {
                if (!foreign) {
                    /* Nothing to translate in place: the page itself, through the translator. */
                    translate(i);
                    return;
                }
                readGloss = !readGloss;
                asWritten.clear();
                aloudTrouble = "";
                redraw(READ);
                if (READ.equals(aloudOn)) {
                    /* The voice goes over to the words now on the page, from the same place. */
                    if (aloud.going() && sounding >= 0) {
                        aloud.to(sounding);
                    } else {
                        aloud.anew();
                    }
                }
            }
        }));
        out.add(new Pie.Slice(Glyph.OPEN, Words.s("in_browser"), new Runnable() {
            public void run() {
                view(i.link.length() > 0 ? i.link : i.talk);
            }
        }));
        if (i.talk.length() > 0 && !i.talk.equals(i.link)) {
            out.add(new Pie.Slice(Glyph.CHANNEL, Words.s("talk"), new Runnable() {
                public void run() {
                    view(i.talk);
                }
            }));
        }
        out.add(new Pie.Slice(Glyph.COPY, Words.s("copy"), new Runnable() {
            public void run() {
                menu(copyRows());
            }
        }));
        out.add(new Pie.Slice(Glyph.SAVE, Words.s("save_as"), new Runnable() {
            public void run() {
                menu(formatRows(false));
            }
        }));
        out.add(new Pie.Slice(Glyph.SHARE, Words.s("share"), new Runnable() {
            public void run() {
                menu(formatRows(true));
            }
        }));
        out.add(new Pie.Slice(Glyph.SAFE, Words.s("to_journal"), new Runnable() {
            public void run() {
                toJournal();
            }
        }));
        if (Item.BLOG.equals(i.source) && i.link.length() > 0) {
            out.add(new Pie.Slice(Glyph.STREAM, Words.s("follow_site"), new Runnable() {
                public void run() {
                    follow(i.link);
                }
            }));
        }
        return out;
    }

    /** The doings as capsules under the piece's name: the first, keeping, filled. */
    private View actions() {
        Flow f = new Flow(this, Round.dp(8));
        ArrayList<Pie.Slice> all = acts();
        for (int k = 0; k < all.size(); k++) {
            final Pie.Slice one = all.get(k);
            if (one.mark == Glyph.PLAY || one.mark == Glyph.PAUSE) {
                f.addView(listenCapsule());
                continue;
            }
            f.addView(capsule(one.name, false, new View.OnClickListener() {
                public void onClick(View v) {
                    one.act.run();
                }
            }));
        }
        return f;
    }

    /** The doings as a ring at a point; held, the same finger may slide onto a slice. */
    private void ring(float x, float y, boolean held) {
        if (pie != null || piece == null) {
            return;
        }
        int[] at = new int[2];
        stage.getLocationOnScreen(at);
        final Pie made = new Pie(this, x - at[0], y - at[1], "Magpie", acts(), new Pie.Gone() {
            public void gone() {
                pie = null;
                pieFollow = false;
            }
        });
        stage.addView(made, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        made.heldAt(x - at[0], y - at[1]);
        made.open();
        pie = made;
        pieFollow = held;
    }

    // ------------------------------------------------------------------ what can be done

    private void toggleKept(Item i) {
        if (Store.saved(this, i)) {
            Store.unsave(this, i);
            flash(Words.s("unkept"));
        } else {
            Store.save(this, i, article != null && !article.blocks.isEmpty() ? article : null);
            flash(Words.s("kept_now"));
        }
        if (READ.equals(front())) {
            show(READ);
        }
    }

    /** The page through the translator, in the browser; this window stays the original. */
    /** The page through the translator, inside this window; a touch on the bar shows the original. */
    private void translate(Item i) {
        String link = i.link.length() > 0 ? i.link : i.talk;
        Trace.note("translate: " + Feed.host(link));
        webOriginal = link;
        webTranslated = true;
        go(WEB);
    }

    private String webAddress() {
        return webTranslated ? Translate.through(webOriginal, Keep.into(this)) : webOriginal;
    }

    private View webScreen() {
        if (web != null) {
            web.destroy();
        }
        web = new android.webkit.WebView(this);
        android.webkit.WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        web.setBackgroundColor(Tone.onPaper(Tone.SURFACE));
        web.setWebViewClient(new android.webkit.WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(android.webkit.WebView view, android.webkit.WebResourceRequest r) {
                return false;
            }
        });
        web.loadUrl(webAddress());
        return web;
    }

    private void view(String link) {
        if (link == null || link.length() == 0) {
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
        } catch (Throwable none) {
            flash(Words.s("nothing_opens"));
        }
    }

    private ArrayList<ArrayList<Bloom.Row>> copyRows() {
        ArrayList<ArrayList<Bloom.Row>> groups = new ArrayList<ArrayList<Bloom.Row>>();
        ArrayList<Bloom.Row> g = new ArrayList<Bloom.Row>();
        g.add(new Bloom.Row(Glyph.OPEN, Words.s("copy_link"), null, false, new Bloom.Act() {
            public boolean act(Bloom.Row row, Bloom b) {
                clip(piece.title, piece.link.length() > 0 ? piece.link : piece.talk);
                return true;
            }
        }));
        if (article != null && !article.blocks.isEmpty()) {
            g.add(new Bloom.Row(Glyph.COPY, Words.s("copy_text"), "md", false, new Bloom.Act() {
                public boolean act(Bloom.Row row, Bloom b) {
                    clip(article.title, article.markdown(null));
                    return true;
                }
            }));
        }
        groups.add(g);
        return groups;
    }

    private void clip(String label, String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText(label, text));
        flash(Words.s("copied"));
    }

    private ArrayList<ArrayList<Bloom.Row>> formatRows(final boolean share) {
        ArrayList<ArrayList<Bloom.Row>> groups = new ArrayList<ArrayList<Bloom.Row>>();
        ArrayList<Bloom.Row> g = new ArrayList<Bloom.Row>();
        String[][] kinds = {{Export.MD, "Markdown", ".md"}, {Export.PDF, "PDF", ".pdf"}, {Export.ZIP, "ZIP", ".zip"}};
        int[] marks = {Glyph.STREAM, Glyph.PAGE, Glyph.BOX};
        for (int k = 0; k < kinds.length; k++) {
            final String type = kinds[k][0];
            g.add(new Bloom.Row(marks[k], kinds[k][1], kinds[k][2], false, new Bloom.Act() {
                public boolean act(Bloom.Row row, Bloom b) {
                    if (share) {
                        shareAs(type);
                    } else {
                        saveAs(type);
                    }
                    return true;
                }
            }));
        }
        groups.add(g);
        return groups;
    }

    private boolean readable() {
        if (article == null || article.blocks.isEmpty()) {
            flash(Words.s("not_yet_read"));
            return false;
        }
        return true;
    }

    /** The system's own place picker asks where; the file is written once a place is chosen. */
    private void saveAs(String type) {
        if (!readable()) {
            return;
        }
        savingType = type;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(type);
        i.putExtra(Intent.EXTRA_TITLE, article.fileName() + Export.extension(type));
        try {
            startActivityForResult(i, SAVE_AS);
        } catch (Throwable none) {
            flash(Words.s("nothing_opens"));
        }
    }

    /** The system's picker opens a file that another reader wrote its lists into. */
    private void openList() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, OPEN_LIST);
        } catch (Throwable none) {
            flash(Words.s("nothing_opens"));
        }
    }

    /** The lists in the file joined to the blogs, the ones already there left as they are. */
    private void takeLists(final Uri from) {
        new Thread(new Runnable() {
            public void run() {
                String said;
                try {
                    InputStream in = getContentResolver().openInputStream(from);
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    for (int n; (n = in.read(buf)) > 0; ) {
                        bytes.write(buf, 0, n);
                    }
                    in.close();
                    String text = new String(bytes.toByteArray(), "UTF-8");
                    ArrayList<String> found = Opml.looksLike(text) ? Opml.addresses(text) : new ArrayList<String>();
                    if (found.isEmpty()) {
                        said = Words.s("import_none");
                        Trace.note("import: no lists");
                    } else {
                        ArrayList<String> have = Gather.addresses(Keep.lists(Main.this, Item.BLOG), new String[0]);
                        int added = 0;
                        for (String a : found) {
                            if (!have.contains(a)) {
                                have.add(a);
                                added++;
                            }
                        }
                        Keep.saveLists(Main.this, Item.BLOG, join(have, "\n"));
                        /* A folder of the file is a topic; a list already under one keeps it. */
                        java.util.LinkedHashMap<String, String> kept = Keep.topics(Main.this);
                        for (java.util.Map.Entry<String, String> e : Opml.topics(text).entrySet()) {
                            String a = e.getKey().replaceFirst("(?i)^http://", "http://").replaceFirst("(?i)^https://", "https://");
                            if (have.contains(a) && !kept.containsKey(a)) {
                                Keep.saveTopic(Main.this, a, e.getValue());
                            }
                        }
                        if (added > 0) {
                            Keep.setOn(Main.this, Item.BLOG, true);
                        }
                        said = Words.s("imported").replace("{n}", String.valueOf(added)).replace("{m}", String.valueOf(found.size()));
                        Trace.note("import: " + added + " new of " + found.size());
                    }
                } catch (Throwable t) {
                    said = Words.s("not_read").replace("{why}", Net.why(t));
                    Trace.note("import: " + Net.why(t));
                }
                final String s = said;
                main.post(new Runnable() {
                    public void run() {
                        flash(s);
                        redraw(SETTINGS);
                    }
                });
            }
        }, "import").start();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == OPEN_LIST && result == RESULT_OK && data != null && data.getData() != null) {
            takeLists(data.getData());
            return;
        }
        if (request != SAVE_AS || result != RESULT_OK || data == null || data.getData() == null || article == null) {
            return;
        }
        final Uri where = data.getData();
        final String type = savingType;
        final Article a = article;
        flash(Words.s("saving"));
        new Thread(new Runnable() {
            public void run() {
                String said;
                try {
                    OutputStream out = getContentResolver().openOutputStream(where);
                    Export.write(getApplicationContext(), a, type, out);
                    out.close();
                    said = Words.s("saved");
                    Trace.note("saved: " + Export.extension(type));
                } catch (Throwable t) {
                    said = Words.s("not_saved").replace("{why}", Net.why(t));
                    Trace.note("save: " + Net.why(t));
                }
                final String s = said;
                main.post(new Runnable() {
                    public void run() {
                        flash(s);
                    }
                });
            }
        }, "save").start();
    }

    /** The file made in the handing-out folder and given to whatever the person picks. */
    private void shareAs(final String type) {
        if (!readable()) {
            return;
        }
        final Article a = article;
        flash(Words.s("making"));
        new Thread(new Runnable() {
            public void run() {
                try {
                    File f = new File(Handout.dir(getApplicationContext()), a.fileName() + Export.extension(type));
                    FileOutputStream out = new FileOutputStream(f);
                    Export.write(getApplicationContext(), a, type, out);
                    out.close();
                    final Uri u = Handout.uri(getApplicationContext(), f);
                    main.post(new Runnable() {
                        public void run() {
                            Intent send = new Intent(Intent.ACTION_SEND);
                            send.setType(type);
                            send.putExtra(Intent.EXTRA_STREAM, u);
                            send.putExtra(Intent.EXTRA_SUBJECT, a.title);
                            send.setClipData(ClipData.newRawUri(a.title, u));
                            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(Intent.createChooser(send, a.title));
                        }
                    });
                } catch (final Throwable t) {
                    Trace.note("share: " + Net.why(t));
                    main.post(new Runnable() {
                        public void run() {
                            flash(Words.s("not_saved").replace("{why}", Net.why(t)));
                        }
                    });
                }
            }
        }, "share").start();
    }

    /** The piece handed to the journal application as markdown, if it is on the phone and takes it. */
    private void toJournal() {
        if (!readable()) {
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.setPackage(Ways.get("journal"));
        send.putExtra(Intent.EXTRA_SUBJECT, article.title);
        send.putExtra(Intent.EXTRA_TEXT, article.markdown(null));
        if (send.resolveActivity(getPackageManager()) == null) {
            flash(Words.s("no_journal"));
            Trace.note("journal: not on the phone, or takes nothing");
            return;
        }
        startActivity(send);
    }

    /** A site followed: its list found behind the page and added to the blogs. */
    private void follow(final String link) {
        flash(Words.s("looking_list"));
        new Thread(new Runnable() {
            public void run() {
                final Gather.Door d = Gather.door(link);
                main.post(new Runnable() {
                    public void run() {
                        if (d.feed == null) {
                            flash(Words.s("no_list"));
                            return;
                        }
                        addBlog(d.address, d.feed.shown());
                    }
                });
            }
        }, "door").start();
    }

    private void addBlog(String address, String name) {
        ArrayList<String> have = Gather.addresses(Keep.lists(this, Item.BLOG), new String[0]);
        if (have.contains(address)) {
            flash(Words.s("list_there"));
            return;
        }
        have.add(address);
        StringBuilder b = new StringBuilder();
        for (String a : have) {
            b.append(a).append('\n');
        }
        Keep.saveLists(this, Item.BLOG, b.toString());
        flash(Words.s("list_added").replace("{name}", name));
        Trace.note("follow: " + Feed.host(address));
    }

    // ------------------------------------------------------------------ a menu at the finger

    private ArrayList<ArrayList<Bloom.Row>> itemRows(final Item i) {
        ArrayList<ArrayList<Bloom.Row>> groups = new ArrayList<ArrayList<Bloom.Row>>();
        ArrayList<Bloom.Row> g = new ArrayList<Bloom.Row>();
        g.add(new Bloom.Row(Glyph.STREAM, Words.s("read_here"), null, false, new Bloom.Act() {
            public boolean act(Bloom.Row row, Bloom b) {
                open(i);
                return true;
            }
        }));
        g.add(new Bloom.Row(Glyph.OPEN, Words.s("in_browser"), null, false, new Bloom.Act() {
            public boolean act(Bloom.Row row, Bloom b) {
                view(i.link.length() > 0 ? i.link : i.talk);
                return true;
            }
        }));
        if (i.talk.length() > 0 && !i.talk.equals(i.link)) {
            g.add(new Bloom.Row(Glyph.LANGUAGE, Words.s("talk"), null, false, new Bloom.Act() {
                public boolean act(Bloom.Row row, Bloom b) {
                    view(i.talk);
                    return true;
                }
            }));
        }
        groups.add(g);
        ArrayList<Bloom.Row> h = new ArrayList<Bloom.Row>();
        final boolean kept = Store.saved(this, i);
        h.add(new Bloom.Row(Glyph.RIBBON, kept ? Words.s("unkeep") : Words.s("keep"), null, false, new Bloom.Act() {
            public boolean act(Bloom.Row row, Bloom b) {
                if (kept) {
                    Store.unsave(Main.this, i);
                } else {
                    Store.save(Main.this, i, null);
                }
                flash(kept ? Words.s("unkept") : Words.s("kept_now"));
                show(front());
                return true;
            }
        }));
        h.add(new Bloom.Row(Glyph.COPY, Words.s("copy_link"), null, false, new Bloom.Act() {
            public boolean act(Bloom.Row row, Bloom b) {
                clip(i.title, i.link.length() > 0 ? i.link : i.talk);
                return true;
            }
        }));
        h.add(new Bloom.Row(Glyph.SHARE, Words.s("share_link"), null, false, new Bloom.Act() {
            public boolean act(Bloom.Row row, Bloom b) {
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("text/plain");
                send.putExtra(Intent.EXTRA_SUBJECT, i.title);
                send.putExtra(Intent.EXTRA_TEXT, i.title + "\n" + (i.link.length() > 0 ? i.link : i.talk));
                startActivity(Intent.createChooser(send, i.title));
                return true;
            }
        }));
        groups.add(h);
        if (Item.BLOG.equals(i.source) && i.list.length() > 0) {
            final String topic = Keep.topics(this).get(i.list);
            ArrayList<Bloom.Row> t = new ArrayList<Bloom.Row>();
            t.add(new Bloom.Row(Glyph.STREAM, topic == null ? Words.s("topic_set") : Words.s("topic_is").replace("{t}", topic),
                null, false, new Bloom.Act() {
                    public boolean act(Bloom.Row row, Bloom b) {
                        menu(topicRows(i.list), false);
                        return true;
                    }
                }));
            groups.add(t);
        }
        return groups;
    }

    /** The topics a list may be put under: each one there is, a new one, or none. */
    private ArrayList<ArrayList<Bloom.Row>> topicRows(final String list) {
        ArrayList<ArrayList<Bloom.Row>> groups = new ArrayList<ArrayList<Bloom.Row>>();
        ArrayList<Bloom.Row> g = new ArrayList<Bloom.Row>();
        final String now = Keep.topics(this).get(list);
        for (final String t : new java.util.TreeSet<String>(Keep.topics(this).values())) {
            g.add(new Bloom.Row(Glyph.STREAM, (t.equals(now) ? "\u2713  " : "") + t, null, false, new Bloom.Act() {
                public boolean act(Bloom.Row row, Bloom b) {
                    Keep.saveTopic(Main.this, list, t);
                    show(front());
                    return true;
                }
            }));
        }
        groups.add(g);
        ArrayList<Bloom.Row> h = new ArrayList<Bloom.Row>();
        h.add(new Bloom.Row(Glyph.STREAM, Words.s("topic_new"), null, false, new Bloom.Act() {
            public boolean act(Bloom.Row row, Bloom b) {
                topicFor = list;
                askFor("topic", "", Words.s("topic_hint"), Glyph.STREAM);
                return true;
            }
        }));
        if (now != null) {
            h.add(new Bloom.Row(Glyph.STREAM, Words.s("topic_none"), null, false, new Bloom.Act() {
                public boolean act(Bloom.Row row, Bloom b) {
                    Keep.saveTopic(Main.this, list, "");
                    show(front());
                    return true;
                }
            }));
        }
        groups.add(h);
        return groups;
    }

    /** The list a new topic is being named for. */
    private String topicFor = "";

    private void menu(ArrayList<ArrayList<Bloom.Row>> groups) {
        menu(groups, false);
    }

    /** A menu at the finger; held open, the same finger may slide onto a row and let go there. */
    private void menu(ArrayList<ArrayList<Bloom.Row>> groups, boolean held) {
        if (bloom != null) {
            bloom.dismiss();
        }
        int[] at = new int[2];
        stage.getLocationOnScreen(at);
        final Bloom made = new Bloom(this, downRawX - at[0], downRawY - at[1], groups, new Bloom.Gone() {
            public void gone() {
                bloom = null;
                bloomFollow = false;
            }
        });
        stage.addView(made, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        made.heldAt(downRawX, downRawY);
        made.open();
        bloom = made;
        bloomFollow = held;
    }

    // ------------------------------------------------------------------ the shelf

    private View shelfScreen() {
        ScrollView[] holder = new ScrollView[1];
        LinearLayout c = column(holder);
        ArrayList<Store.Kept> all = Store.shelfAll(this);
        head(c, Words.s("shelf"), Words.s("shelf_what"));
        int n = 0;
        ArrayList<Item> kept = new ArrayList<Item>();
        for (Store.Kept k : all) {
            c.addView(card(k.item), wideAt(n == 0 ? 18 : 10));
            kept.add(k.item);
            n++;
        }
        glossFor(kept, SHELF);
        if (n == 0) {
            c.addView(words(Letter.BODY_L, Words.s("shelf_empty"), Tone.ON_SURFACE_VARIANT), wideAt(24));
        }
        return holder[0];
    }

    // ------------------------------------------------------------------ settings

    private View settingsScreen() {
        ScrollView[] holder = new ScrollView[1];
        LinearLayout c = column(holder);
        head(c, Words.s("settings"), null);

        c.addView(words(Letter.LABEL_L, Words.s("sources"), Tone.PRIMARY), wideAt(22));
        String[] sources = {Item.SITE, Item.BOARD, Item.SMALL, Item.BLOG};
        Flow f = new Flow(this, Round.dp(8));
        for (final String s : sources) {
            final boolean on = Keep.on(this, s);
            f.addView(capsule((on ? "✓  " : "") + Item.name(s), on, new View.OnClickListener() {
                public void onClick(View v) {
                    Keep.setOn(Main.this, s, !on);
                    show(SETTINGS);
                }
            }));
        }
        c.addView(f, wideAt(10));

        c.addView(words(Letter.LABEL_L, Words.s("site_lists"), Tone.PRIMARY), wideAt(26));
        for (final String a : Gather.addresses(Keep.lists(this, Item.SITE), Ways.list("site.lists"))) {
            c.addView(row(a.replaceFirst("^https?://", ""), Words.s("remove"), new View.OnClickListener() {
                public void onClick(View v) {
                    ArrayList<String> have = Gather.addresses(Keep.lists(Main.this, Item.SITE), Ways.list("site.lists"));
                    have.remove(a);
                    Keep.saveLists(Main.this, Item.SITE, have.isEmpty() ? "-" : join(have, "\n"));
                    show(SETTINGS);
                }
            }), wideAt(8));
        }
        c.addView(capsule(Words.s("add_list"), false, new View.OnClickListener() {
            public void onClick(View v) {
                askFor("site_list", "", Words.s("site_list_hint"), Glyph.STREAM);
            }
        }), wideAt(10));

        c.addView(words(Letter.LABEL_L, Words.s("blogs"), Tone.PRIMARY), wideAt(26));
        ArrayList<String> blogs = Gather.addresses(Keep.lists(this, Item.BLOG), new String[0]);
        if (blogs.isEmpty()) {
            c.addView(words(Letter.BODY_M, Words.s("blogs_none"), Tone.ON_SURFACE_VARIANT), wideAt(8));
        }
        java.util.LinkedHashMap<String, String> under = Keep.topics(this);
        for (final String a : blogs) {
            String t = under.get(a);
            c.addView(row((t != null ? t + "  \u00B7  " : "") + a.replaceFirst("^https?://", ""), Words.s("remove"), new View.OnClickListener() {
                public void onClick(View v) {
                    ArrayList<String> have = Gather.addresses(Keep.lists(Main.this, Item.BLOG), new String[0]);
                    have.remove(a);
                    Keep.saveLists(Main.this, Item.BLOG, join(have, "\n"));
                    show(SETTINGS);
                }
            }), wideAt(8));
        }
        c.addView(capsule(Words.s("add_blog"), false, new View.OnClickListener() {
            public void onClick(View v) {
                askFor("blog", "", Words.s("blog_hint"), Glyph.STREAM);
            }
        }), wideAt(10));
        c.addView(capsule(Words.s("catalog_open"), false, new View.OnClickListener() {
            public void onClick(View v) {
                go(CATALOG);
            }
        }), wideAt(8));
        c.addView(capsule(Words.s("import_lists"), false, new View.OnClickListener() {
            public void onClick(View v) {
                openList();
            }
        }), wideAt(8));

        c.addView(words(Letter.LABEL_L, Words.s("pictures"), Tone.PRIMARY), wideAt(26));
        Flow pics = new Flow(this, Round.dp(8));
        final boolean picsOn = Keep.pictures(this);
        final boolean pageOn = Keep.pagePictures(this);
        pics.addView(capsule((picsOn ? "\u2713  " : "") + Words.s("pictures_on"), picsOn, new View.OnClickListener() {
            public void onClick(View v) {
                Keep.savePictures(Main.this, !picsOn);
                show(SETTINGS);
            }
        }));
        if (picsOn) {
            pics.addView(capsule((pageOn ? "\u2713  " : "") + Words.s("pictures_page"), pageOn, new View.OnClickListener() {
                public void onClick(View v) {
                    Keep.savePagePictures(Main.this, !pageOn);
                    show(SETTINGS);
                }
            }));
        }
        c.addView(pics, wideAt(10));
        c.addView(words(Letter.BODY_M, Words.s("pictures_how"), Tone.ON_SURFACE_VARIANT), wideAt(8));

        c.addView(words(Letter.LABEL_L, Words.s("actions"), Tone.PRIMARY), wideAt(26));
        Flow shape = new Flow(this, Round.dp(8));
        final boolean ringOn = Keep.ring(this);
        shape.addView(capsule((ringOn ? "" : "\u2713  ") + Words.s("actions_pills"), !ringOn, new View.OnClickListener() {
            public void onClick(View v) {
                Keep.saveRing(Main.this, false);
                show(SETTINGS);
            }
        }));
        shape.addView(capsule((ringOn ? "\u2713  " : "") + Words.s("actions_ring"), ringOn, new View.OnClickListener() {
            public void onClick(View v) {
                Keep.saveRing(Main.this, true);
                show(SETTINGS);
            }
        }));
        c.addView(shape, wideAt(10));
        c.addView(words(Letter.BODY_M, Words.s("actions_ring_how"), Tone.ON_SURFACE_VARIANT), wideAt(8));

        c.addView(words(Letter.LABEL_L, Words.s("translate_into"), Tone.PRIMARY), wideAt(26));
        c.addView(row(Keep.into(this), Words.s("change"), new View.OnClickListener() {
            public void onClick(View v) {
                askFor("into", Keep.into(Main.this), Words.s("into_hint"), Glyph.LANGUAGE);
            }
        }), wideAt(8));
        c.addView(capsule((glossing ? "\u2713  " : "") + Words.s("gloss"), glossing, new View.OnClickListener() {
            public void onClick(View v) {
                setGloss(!glossing);
            }
        }), wideAt(10));
        c.addView(words(Letter.BODY_M, Words.s("gloss_how"), Tone.ON_SURFACE_VARIANT), wideAt(8));
        c.addView(capsule(Words.s("turn_open_app"), false, new View.OnClickListener() {
            public void onClick(View v) {
                turn(turnText);
            }
        }), wideAt(10));
        c.addView(words(Letter.BODY_S, Words.s("turn_how"), Tone.ON_SURFACE_VARIANT), wideAt(8));
        phoneTranslation(c);

        c.addView(words(Letter.LABEL_L, Words.s("listen_head"), Tone.PRIMARY), wideAt(26));
        c.addView(words(Letter.BODY_M, Words.s("listen_how"), Tone.ON_SURFACE_VARIANT), wideAt(8));
        c.addView(capsule(Words.s("listen_voices"), false, new View.OnClickListener() {
            public void onClick(View v) {
                voices();
            }
        }), wideAt(10));

        c.addView(words(Letter.LABEL_L, Words.s("journal"), Tone.PRIMARY), wideAt(26));
        c.addView(capsule(Words.s("journal_open"), false, new View.OnClickListener() {
            public void onClick(View v) {
                go(JOURNAL);
            }
        }), wideAt(10));
        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception none) {
            version = "";
        }
        c.addView(words(Letter.BODY_S, "Magpie " + version + "  ·  MIT", Tone.OUTLINE), wideAt(28));
        return holder[0];
    }

    /** The settings of translation on the phone: fetch the model, choose where lines are translated, take it off. */
    private void phoneTranslation(LinearLayout c) {
        if (Local.part(this) == null) {
            return;
        }
        if (!Local.fetching()) {
            Local.tidy(this);
        }
        String mb = String.valueOf(Local.megabytes(this));
        c.addView(words(Letter.LABEL_L, Words.s("mt_title"), Tone.PRIMARY), wideAt(26));
        c.addView(words(Letter.BODY_M, Words.s("mt_what").replace("{mb}", mb), Tone.ON_SURFACE_VARIANT), wideAt(8));
        if (Local.ready(this)) {
            final boolean phone = "phone".equals(Keep.mt(this));
            Flow where = new Flow(this, Round.dp(8));
            where.addView(capsule((phone ? "" : "\u2713  ") + Words.s("mt_net"), !phone, new View.OnClickListener() {
                public void onClick(View v) {
                    Keep.saveMt(Main.this, "net");
                    show(SETTINGS);
                }
            }));
            where.addView(capsule((phone ? "\u2713  " : "") + Words.s("mt_phone"), phone, new View.OnClickListener() {
                public void onClick(View v) {
                    Keep.saveMt(Main.this, "phone");
                    show(SETTINGS);
                }
            }));
            c.addView(where, wideAt(10));
            c.addView(words(Letter.BODY_S, Words.s("mt_fallback"), Tone.ON_SURFACE_VARIANT), wideAt(8));
            String notice = Local.notice(this);
            if (notice.length() > 0) {
                c.addView(words(Letter.BODY_S, notice, Tone.OUTLINE), wideAt(10));
            }
            c.addView(capsule(Words.s("mt_remove"), false, new View.OnClickListener() {
                public void onClick(View v) {
                    Local.remove(Main.this);
                    Keep.saveMt(Main.this, "net");
                    show(SETTINGS);
                }
            }), wideAt(10));
            otherLanguages(c);
        } else if (Local.fetching()) {
            c.addView(words(Letter.BODY_M, Words.s("mt_fetching").replace("{p}", String.valueOf(Local.percent())),
                Tone.PRIMARY), wideAt(10));
        } else {
            c.addView(capsule(Words.s("mt_fetch").replace("{mb}", mb), true, new View.OnClickListener() {
                public void onClick(View v) {
                    fetchModel();
                }
            }), wideAt(10));
        }
    }

    /** The languages that reach Russian through English: each fetched on its own, held to be taken off. */
    private void otherLanguages(LinearLayout c) {
        Local.refresh(this, new Runnable() {
            public void run() {
                redraw(SETTINGS);
            }
        });
        c.addView(words(Letter.LABEL_L, Words.s("mt_langs"), Tone.PRIMARY), wideAt(22));
        c.addView(words(Letter.BODY_M, Words.s("mt_langs_what"), Tone.ON_SURFACE_VARIANT), wideAt(8));
        ArrayList<String> langs = Local.languages(this);
        langs.remove("en");
        if (langs.isEmpty()) {
            c.addView(words(Letter.BODY_S, Words.s("mt_langs_wait"), Tone.OUTLINE), wideAt(8));
            return;
        }
        /* The languages already met in what was read come first. */
        ArrayList<String> order = new ArrayList<String>();
        for (String u : Local.unmet()) {
            if (langs.contains(u)) {
                order.add(u);
            }
        }
        for (String l : langs) {
            if (!order.contains(l)) {
                order.add(l);
            }
        }
        Flow f = new Flow(this, Round.dp(8));
        String now = Local.fetchingPair();
        for (final String l : order) {
            final String pair = l + "-en";
            final String name = language(l);
            TextView t;
            if (Local.ready(this, pair)) {
                t = capsule("\u2713  " + name, true, new View.OnClickListener() {
                    public void onClick(View v) {
                        flash(Words.s("mt_lang_hold").replace("{lang}", name));
                    }
                });
                t.setOnLongClickListener(new View.OnLongClickListener() {
                    public boolean onLongClick(View v) {
                        Local.remove(Main.this, pair);
                        flash(Words.s("mt_lang_removed").replace("{lang}", name));
                        show(SETTINGS);
                        return true;
                    }
                });
            } else if (pair.equals(now)) {
                t = capsule(Words.s("mt_lang_fetching").replace("{lang}", name)
                    .replace("{p}", String.valueOf(Local.percent())), false, null);
            } else {
                t = capsule(Words.s("mt_lang_fetch").replace("{lang}", name)
                    .replace("{mb}", String.valueOf(Local.megabytes(this, pair))), false, new View.OnClickListener() {
                        public void onClick(View v) {
                            fetchLanguage(pair);
                        }
                    });
            }
            f.addView(t);
        }
        c.addView(f, wideAt(10));
    }

    /** A language's name in the language translated into, as the phone writes it. */
    private String language(String code) {
        java.util.Locale shown = Words.active() ? new java.util.Locale(Keep.into(this)) : java.util.Locale.ENGLISH;
        String n = new java.util.Locale(code).getDisplayLanguage(shown);
        return n == null || n.length() == 0 || n.equals(code) ? code : n;
    }

    private void fetchLanguage(final String pair) {
        if (Local.fetching()) {
            flash(Words.s("mt_busy"));
            return;
        }
        final String name = language(pair.substring(0, pair.indexOf('-')));
        Local.fetch(this, pair, new Local.Heard() {
            public void step(long have, long all) {
                soon(SETTINGS);
                paintTurn();
            }

            public void done(String why) {
                if (why == null) {
                    if (!"phone".equals(Keep.mt(Main.this))) {
                        Keep.saveMt(Main.this, "phone");
                    }
                    flash(Words.s("mt_lang_ready").replace("{lang}", name));
                    if (TURN.equals(front())) {
                        show(TURN);
                        turnNow(true);
                    }
                } else {
                    flash(Words.s("mt_failed").replace("{why}", why));
                }
                redraw(SETTINGS);
                paintTurn();
            }
        });
        redraw(SETTINGS);
        paintTurn();
    }

    // ------------------------------------------------------------------ the translator

    /** The words on the translator's left page, kept across redraws and visits. */
    private String turnText = "";
    /** The translator's right page, filled again in place as lines come back, so the field keeps its cursor. */
    private LinearLayout turnPaper;
    private boolean turnSoon;
    private final Runnable turnLater = new Runnable() {
        public void run() {
            turnNow(true);
        }
    };

    /** The language the translator's words are taken to be in: null to find it, else a code chosen by hand. */
    private String turnFrom;
    /** The language found for the words, and the words it was found for. */
    private String turnFound = "";
    private String turnFoundFor = "";

    /** Whether the translator works on the phone now. */
    private boolean turnOnPhone() {
        return "phone".equals(Keep.mt(this)) && Local.ready(this) && "ru".equals(Keep.into(this));
    }

    /** The language of the words found off the window's thread: the engine may be busy with a long piece. */
    private void findLanguage() {
        final String text = turnText;
        if (!turnOnPhone() || text.trim().length() == 0 || text.equals(turnFoundFor)) {
            return;
        }
        turnFoundFor = text;
        new Thread(new Runnable() {
            public void run() {
                final String found = Local.language(text.length() > 2000 ? text.substring(0, 2000) : text);
                main.post(new Runnable() {
                    public void run() {
                        if (text.equals(turnText)) {
                            turnFound = found;
                            paintTurn();
                        }
                    }
                });
            }
        }, "language").start();
    }

    /** The translator opened with these words, and asked at once. */
    private void turn(String text) {
        hush();
        aloudTrouble = "";
        turnText = text == null ? "" : text.trim();
        if (TURN.equals(front())) {
            show(TURN);
        } else {
            go(TURN);
        }
        turnNow(false);
    }

    /** The paragraphs of the words, each in pieces short enough for a translator. */
    private static ArrayList<String> paragraphs(String text) {
        ArrayList<String> out = new ArrayList<String>();
        for (String p : text.split("\\n")) {
            String k = Gloss.key(p);
            if (k.length() > 0) {
                out.add(k);
            }
        }
        return out;
    }

    /** Asks for whatever the words still lack; again is a fresh try for lines that failed before. */
    private void turnNow(boolean again) {
        ArrayList<String> lines = new ArrayList<String>();
        for (String p : paragraphs(turnText)) {
            lines.addAll(Gloss.pieces(p, Gloss.PIECE));
        }
        if (again) {
            Gloss.forget(lines);
        }
        findLanguage();
        if (!lines.isEmpty()) {
            Gloss.fillLines(this, lines, Keep.into(this), turnOnPhone() ? turnFrom : null, new Runnable() {
                public void run() {
                    if (turnSoon) {
                        return;
                    }
                    turnSoon = true;
                    main.postDelayed(new Runnable() {
                        public void run() {
                            turnSoon = false;
                            paintTurn();
                        }
                    }, 400);
                }
            });
        }
        paintTurn();
    }

    private View turnScreen() {
        ScrollView[] holder = new ScrollView[1];
        LinearLayout c = column(holder);
        boolean phone = turnOnPhone();
        head(c, Words.s("turn_title"), Words.s(phone ? "turn_where_phone" : "turn_where_net"));
        if (phone) {
            Local.refresh(this, null);
            /* From which language: found by itself, or one chosen among those the phone holds. */
            Flow from = new Flow(this, Round.dp(8));
            from.addView(capsule((turnFrom == null ? "\u2713  " : "") + Words.s("turn_auto"), turnFrom == null,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        turnFrom = null;
                        show(TURN);
                        turnNow(true);
                    }
                }));
            for (final String l : Local.languages(this)) {
                if (!Local.canTurn(this, l)) {
                    continue;
                }
                boolean on = l.equals(turnFrom);
                from.addView(capsule((on ? "\u2713  " : "") + language(l), on, new View.OnClickListener() {
                    public void onClick(View v) {
                        turnFrom = l;
                        show(TURN);
                        turnNow(true);
                    }
                }));
            }
            c.addView(from, wideAt(10));
        }
        final EditText field = new EditText(this);
        Letter.set(field, Letter.BODY_L);
        field.setTextColor(Tone.of(Tone.ON_SURFACE));
        field.setHintTextColor(Tone.of(Tone.ON_SURFACE_VARIANT));
        field.setHint(Words.s("turn_hint"));
        field.setText(turnText);
        field.setMinLines(4);
        field.setMaxLines(12);
        field.setGravity(Gravity.TOP | Gravity.START);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setPadding(Round.dp(16), Round.dp(14), Round.dp(16), Round.dp(14));
        field.setBackground(Round.box(Tone.of(Tone.SURFACE_CONTAINER), Round.L));
        field.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int n) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int n) {
            }

            public void afterTextChanged(android.text.Editable s) {
                if (!turnText.equals(s.toString())) {
                    /* Other words than the ones being read. */
                    if (TURN.equals(aloudOn)) {
                        hush();
                    }
                    aloudTrouble = "";
                }
                turnText = s.toString();
                /* A pause in typing is the moment to ask. */
                main.removeCallbacks(turnLater);
                main.postDelayed(turnLater, 900);
            }
        });
        c.addView(field, wideAt(18));
        Flow acts = new Flow(this, Round.dp(8));
        acts.addView(capsule(Words.s("turn_go"), true, new View.OnClickListener() {
            public void onClick(View v) {
                keyboard(false);
                turnNow(true);
            }
        }));
        acts.addView(capsule(Words.s("turn_paste"), false, new View.OnClickListener() {
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData d = cm.getPrimaryClip();
                if (d != null && d.getItemCount() > 0) {
                    CharSequence t = d.getItemAt(0).coerceToText(Main.this);
                    turn(t == null ? "" : t.toString());
                }
            }
        }));
        acts.addView(capsule(Words.s("turn_clear"), false, new View.OnClickListener() {
            public void onClick(View v) {
                turn("");
            }
        }));
        final String address = Feed.address(turnText);
        if (address != null && turnText.replace(address, "").trim().length() < 240) {
            acts.addView(capsule(Words.s("turn_open"), false, new View.OnClickListener() {
                public void onClick(View v) {
                    Item i = new Item();
                    i.source = Item.BLOG;
                    i.link = Sources.clean(address);
                    i.id = i.link;
                    i.title = turnText.replace(address, "").trim();
                    open(i);
                }
            }));
        }
        c.addView(acts, wideAt(10));
        turnPaper = new LinearLayout(this);
        turnPaper.setOrientation(LinearLayout.VERTICAL);
        c.addView(turnPaper, wideAt(18));
        paintTurn();
        return holder[0];
    }

    /** The right page: each paragraph translated when all of it has come back, as written until then. */
    private void paintTurn() {
        if (turnPaper == null || !TURN.equals(front())) {
            return;
        }
        turnPaper.removeAllViews();
        turnViews.clear();
        voiced = null;
        listenPill = null;
        ArrayList<String> ps = paragraphs(turnText);
        if (ps.isEmpty()) {
            turnPaper.addView(words(Letter.BODY_M, Words.s("turn_empty"), Tone.ON_SURFACE_VARIANT), wide());
            return;
        }
        String into = Keep.into(this);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(Round.dp(18), Round.dp(16), Round.dp(18), Round.dp(18));
        sheet.setBackground(Round.box(Tone.onPaper(Tone.SURFACE), Round.L));
        final StringBuilder all = new StringBuilder();
        int waiting = 0;
        int missing = 0;
        int needed = 0;
        for (String p : ps) {
            String t = Gloss.whole(this, p, into);
            boolean needs = false;
            boolean coming = false;
            for (String piece : Gloss.pieces(p, Gloss.PIECE)) {
                if (Gloss.needs(piece, into) && Gloss.of(this, piece, into) == null) {
                    needs = true;
                    coming |= Gloss.pending(piece);
                }
            }
            needed += needs || t != null ? 1 : 0;
            if (t == null && needs) {
                if (coming) {
                    waiting++;
                } else {
                    missing++;
                }
            }
            String shown = t != null ? t : p;
            all.append(all.length() > 0 ? "\n\n" : "").append(shown);
            TextView v = Letter.serif(Letter.set(new TextView(this), Letter.BODY_L));
            v.setText(shown);
            v.setTextColor(Tone.onPaper(t != null || !needs ? Tone.ON_SURFACE : Tone.ON_SURFACE_VARIANT));
            v.setLineSpacing(0f, 1.3f);
            v.setTextIsSelectable(true);
            sheet.addView(v, wideAt(sheet.getChildCount() == 0 ? 0 : 12));
            turnViews.add(v);
        }
        sheet.setClipChildren(false);
        sheet.setClipToPadding(false);
        String state = needed == 0 ? Words.s("turn_same")
            : waiting > 0 ? Words.s("turn_waiting")
            : missing > 0 ? Words.s("turn_missing") : "";
        String lang = turnFrom != null ? turnFrom : turnFound;
        boolean phone = turnOnPhone();
        if (phone && needed > 0 && lang.length() > 0 && !"ru".equals(lang)) {
            String said = Words.s("turn_found").replace("{lang}", language(lang));
            if (!"en".equals(lang) && Local.canTurn(this, lang)) {
                said += " \u00B7 " + Words.s("turn_through");
            }
            state = state.length() > 0 ? said + " \u00B7 " + state : said;
        }
        if (state.length() > 0) {
            turnPaper.addView(words(Letter.BODY_S, state, Tone.ON_SURFACE_VARIANT), wide());
        }
        if (phone && needed > 0 && lang.length() > 0 && !"ru".equals(lang) && !Local.canTurn(this, lang)) {
            final String pair = lang + "-en";
            final String name = language(lang);
            if (Local.pieces(this).containsKey(pair)) {
                turnPaper.addView(words(Letter.BODY_M, Words.s("turn_unmet").replace("{lang}", name), Tone.ON_SURFACE),
                    wideAt(8));
                if (pair.equals(Local.fetchingPair())) {
                    turnPaper.addView(words(Letter.BODY_M, Words.s("mt_lang_fetching").replace("{lang}", name)
                        .replace("{p}", String.valueOf(Local.percent())), Tone.PRIMARY), wideAt(8));
                } else {
                    turnPaper.addView(capsule(Words.s("turn_get").replace("{lang}", name)
                        .replace("{mb}", String.valueOf(Local.megabytes(this, pair))), true, new View.OnClickListener() {
                            public void onClick(View v) {
                                fetchLanguage(pair);
                            }
                        }), wideAt(8));
                }
            } else {
                turnPaper.addView(words(Letter.BODY_M, Words.s("turn_unmet_none").replace("{lang}", name),
                    Tone.ON_SURFACE), wideAt(8));
            }
        }
        turnPaper.addView(sheet, wideAt(state.length() > 0 ? 8 : 0));
        View trouble = troubleNote(false);
        if (trouble != null) {
            turnPaper.addView(trouble, wideAt(10));
        }
        if (TURN.equals(aloudOn)) {
            mark(false);
        }
        Flow acts = new Flow(this, Round.dp(8));
        acts.addView(listenCapsule());
        acts.addView(capsule(Words.s("turn_copy"), false, new View.OnClickListener() {
            public void onClick(View v) {
                clip("translation", all.toString());
            }
        }));
        acts.addView(capsule(Words.s("turn_share"), false, new View.OnClickListener() {
            public void onClick(View v) {
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("text/plain");
                send.putExtra(Intent.EXTRA_TEXT, all.toString());
                try {
                    startActivity(Intent.createChooser(send, Words.s("turn_share")));
                } catch (Throwable none) {
                    flash(Words.s("nothing_opens"));
                }
            }
        }));
        turnPaper.addView(acts, wideAt(10));
    }

    private void fetchModel() {
        flash(Words.s("mt_fetching").replace("{p}", "0"));
        Local.fetch(this, new Local.Heard() {
            public void step(long have, long all) {
                soon(SETTINGS);
            }

            public void done(String why) {
                if (why == null) {
                    Keep.saveMt(Main.this, "phone");
                    flash(Words.s("mt_ready"));
                } else {
                    flash(Words.s("mt_failed").replace("{why}", why));
                }
                redraw(SETTINGS);
            }
        });
        redraw(SETTINGS);
    }

    private static String join(List<String> parts, String by) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) {
            b.append(b.length() > 0 ? by : "").append(p);
        }
        return b.toString();
    }

    /** A setting as a row: what it is, and on its right what can be done with it. */
    private View row(String what, String act, View.OnClickListener go) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Round.dp(16), Round.dp(10), Round.dp(8), Round.dp(10));
        r.setBackground(Round.box(Tone.of(Tone.SURFACE_CONTAINER), Round.M));
        TextView w = words(Letter.BODY_M, what, Tone.ON_SURFACE);
        w.setMaxLines(2);
        w.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        r.addView(w, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView a = Letter.set(new TextView(this), Letter.LABEL_L);
        a.setText(act);
        a.setTextColor(Tone.of(Tone.PRIMARY));
        a.setPadding(Round.dp(12), Round.dp(8), Round.dp(12), Round.dp(8));
        a.setBackground(Round.touch(null, Tone.of(Tone.PRIMARY), Round.FULL));
        a.setOnClickListener(go);
        r.addView(a);
        return r;
    }

    // ------------------------------------------------------------------ the catalogue

    /** The rubric open in the catalogue, and the words the catalogue is narrowed by. */
    private String rubricKey = "";
    private String catalogFilter = "";

    /** How many of a rubric's lists are among one's own blogs. */
    private static int taken(Catalog.Rubric r, ArrayList<String> blogs) {
        int k = 0;
        for (String f : r.feeds) {
            if (blogs.contains(f)) {
                k++;
            }
        }
        return k;
    }

    /** A language's name, from a code that may carry its script or country. */
    private String languageOf(Catalog.Rubric r) {
        return language(r.language());
    }

    private View catalogScreen() {
        ScrollView[] holder = new ScrollView[1];
        LinearLayout c = column(holder);
        /* The storehouse's index asked again when old, and a newer catalogue fetched when it names one. */
        final Runnable fresh = new Runnable() {
            public void run() {
                if (CATALOG.equals(front())) {
                    show(CATALOG);
                }
            }
        };
        Local.refresh(this, new Runnable() {
            public void run() {
                Catalog.refresh(Main.this, fresh);
            }
        });
        Catalog.refresh(this, fresh);
        final List<Catalog.Rubric> all = Catalog.all(this);
        int lists = 0;
        for (Catalog.Rubric r : all) {
            lists += r.feeds.size();
        }
        head(c, Words.s("catalog"), Words.s("catalog_what").replace("{r}", String.valueOf(all.size()))
            .replace("{n}", String.valueOf(lists)));
        final EditText field = new EditText(this);
        Letter.set(field, Letter.BODY_L);
        field.setTextColor(Tone.of(Tone.ON_SURFACE));
        field.setHintTextColor(Tone.of(Tone.ON_SURFACE_VARIANT));
        field.setHint(Words.s("catalog_filter"));
        field.setText(catalogFilter);
        field.setSingleLine(true);
        field.setPadding(Round.dp(16), Round.dp(12), Round.dp(16), Round.dp(12));
        field.setBackground(Round.box(Tone.of(Tone.SURFACE_CONTAINER), Round.FULL));
        c.addView(field, wideAt(14));
        final LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        c.addView(rows, wide());
        fillCatalog(rows, all);
        field.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int n) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int n) {
            }

            public void afterTextChanged(android.text.Editable s) {
                catalogFilter = s.toString();
                fillCatalog(rows, all);
            }
        });
        return holder[0];
    }

    /**
     * The rubrics as rows: those one already reads from first, then the core
     * topics, then every other by its name; narrowed by the words typed, found
     * in any of a rubric's names or its language.
     */
    private void fillCatalog(LinearLayout rows, List<Catalog.Rubric> all) {
        rows.removeAllViews();
        final String into = Keep.into(this);
        ArrayList<String> blogs = Gather.addresses(Keep.lists(this, Item.BLOG), new String[0]);
        String want = catalogFilter.trim().toLowerCase(java.util.Locale.ROOT);
        ArrayList<Catalog.Rubric> mine = new ArrayList<Catalog.Rubric>();
        ArrayList<Catalog.Rubric> core = new ArrayList<Catalog.Rubric>();
        ArrayList<Catalog.Rubric> rest = new ArrayList<Catalog.Rubric>();
        for (Catalog.Rubric r : all) {
            if (want.length() > 0) {
                String hay = (r.name(into) + " " + r.names.values() + " " + languageOf(r)).toLowerCase(java.util.Locale.ROOT);
                if (!hay.contains(want)) {
                    continue;
                }
            }
            if (taken(r, blogs) > 0) {
                mine.add(r);
            } else if (r.word.length() > 0) {
                core.add(r);
            } else {
                rest.add(r);
            }
        }
        final java.text.Collator order = java.text.Collator.getInstance(new java.util.Locale(into));
        java.util.Comparator<Catalog.Rubric> byName = new java.util.Comparator<Catalog.Rubric>() {
            public int compare(Catalog.Rubric a, Catalog.Rubric b) {
                return order.compare(a.name(into), b.name(into));
            }
        };
        java.util.Collections.sort(rest, byName);
        java.util.Collections.sort(core, byName);
        int shown = 0;
        String[] heads = {"catalog_mine", "catalog_core", "catalog_rest"};
        @SuppressWarnings("unchecked")
        ArrayList<Catalog.Rubric>[] groups = new ArrayList[] {mine, core, rest};
        for (int g = 0; g < groups.length; g++) {
            if (groups[g].isEmpty()) {
                continue;
            }
            rows.addView(words(Letter.LABEL_L, Words.s(heads[g]), Tone.PRIMARY), wideAt(22));
            for (final Catalog.Rubric r : groups[g]) {
                rows.addView(rubricRow(r, into, blogs), wideAt(8));
                shown++;
            }
        }
        if (shown == 0) {
            rows.addView(words(Letter.BODY_M, Words.s("catalog_none"), Tone.ON_SURFACE_VARIANT), wideAt(18));
        }
    }

    private View rubricRow(final Catalog.Rubric r, String into, ArrayList<String> blogs) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(Round.dp(18), Round.dp(12), Round.dp(18), Round.dp(12));
        row.setBackground(Round.touch(Round.box(Tone.of(Tone.SURFACE_CONTAINER), Round.L), Tone.of(Tone.ON_SURFACE), Round.L));
        row.addView(words(Letter.TITLE_S, r.name(into), Tone.ON_SURFACE), wide());
        String line = Words.s("catalog_line").replace("{lang}", languageOf(r)).replace("{n}", String.valueOf(r.feeds.size()));
        int k = taken(r, blogs);
        if (k > 0) {
            line += "  \u00B7  " + Words.s("catalog_on").replace("{k}", String.valueOf(k));
        }
        row.addView(words(Letter.BODY_S, line, k > 0 ? Tone.LIVE : Tone.ON_SURFACE_VARIANT), wideAt(2));
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                keyboard(false);
                rubricKey = r.key;
                go(RUBRIC);
            }
        });
        return row;
    }

    /** A list of the catalogue taken as one's own blog, under its rubric; or let go. */
    private void takeList(String feed, String topic, boolean on) {
        ArrayList<String> have = Gather.addresses(Keep.lists(this, Item.BLOG), new String[0]);
        if (on && !have.contains(feed)) {
            have.add(feed);
            if (!Keep.topics(this).containsKey(feed)) {
                Keep.saveTopic(this, feed, topic);
            }
            Keep.setOn(this, Item.BLOG, true);
        } else if (!on) {
            have.remove(feed);
            Keep.saveTopic(this, feed, "");
        }
        Keep.saveLists(this, Item.BLOG, join(have, "\n"));
    }

    private View rubricScreen() {
        ScrollView[] holder = new ScrollView[1];
        LinearLayout c = column(holder);
        final Catalog.Rubric r = Catalog.find(this, rubricKey);
        if (r == null) {
            head(c, Words.s("catalog"), null);
            return holder[0];
        }
        final String topic = r.name(Keep.into(this));
        head(c, topic, Words.s("catalog_line").replace("{lang}", languageOf(r)).replace("{n}", String.valueOf(r.feeds.size())));
        /* Whether these lists will be read in one's own language, and how. */
        String lang = r.language();
        if (!lang.equals(Keep.into(this))) {
            String how;
            boolean phone = "phone".equals(Keep.mt(this)) && Local.ready(this);
            if (!phone) {
                how = Words.s("rubric_net");
            } else if (Local.canTurn(this, lang)) {
                how = "en".equals(lang) ? Words.s("rubric_phone") : Words.s("rubric_phone_through");
            } else if (Local.pieces(this).containsKey(lang + "-en")) {
                how = Words.s("rubric_phone_get").replace("{lang}", language(lang));
            } else {
                how = Words.s("rubric_phone_none").replace("{lang}", language(lang));
            }
            c.addView(words(Letter.BODY_M, how, Tone.ON_SURFACE_VARIANT), wideAt(10));
        }
        final ArrayList<String> blogs = Gather.addresses(Keep.lists(this, Item.BLOG), new String[0]);
        final int k = taken(r, blogs);
        Flow acts = new Flow(this, Round.dp(8));
        if (k < r.feeds.size()) {
            acts.addView(capsule(Words.s("rubric_all_on").replace("{n}", String.valueOf(r.feeds.size() - k)), true,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        for (String f : r.feeds) {
                            takeList(f, topic, true);
                        }
                        show(RUBRIC);
                    }
                }));
        }
        if (k > 0) {
            acts.addView(capsule(Words.s("rubric_all_off").replace("{n}", String.valueOf(k)), false,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        for (String f : r.feeds) {
                            takeList(f, topic, false);
                        }
                        show(RUBRIC);
                    }
                }));
        }
        acts.addView(capsule(Words.s("rubric_look"), false, new View.OnClickListener() {
            public void onClick(View v) {
                choose(Sets.RUBRIC + r.key);
            }
        }));
        c.addView(acts, wideAt(14));
        c.addView(words(Letter.BODY_S, Words.s("rubric_how"), Tone.OUTLINE), wideAt(8));
        /* A list read before is named as it names itself; one never read, by its address. */
        java.util.HashMap<String, String> named = new java.util.HashMap<String, String>();
        for (Item i : stream) {
            if (i.list.length() > 0 && i.from.length() > 0) {
                named.put(i.list, i.from);
            }
        }
        for (final String f : r.feeds) {
            final boolean on = blogs.contains(f);
            String bare = f.replaceFirst("(?i)^https?://(www\\.)?", "");
            String what = named.containsKey(f) ? named.get(f) + "\n" + bare : bare;
            c.addView(row((on ? "\u2713  " : "") + what, on ? Words.s("remove") : Words.s("rubric_add"),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        takeList(f, topic, !on);
                        show(RUBRIC);
                    }
                }), wideAt(8));
        }
        return holder[0];
    }

    private View journalScreen() {
        ScrollView[] holder = new ScrollView[1];
        LinearLayout c = column(holder);
        head(c, Words.s("journal"), Words.s("journal_what"));
        final String text = Trace.write();
        Flow f = new Flow(this, Round.dp(8));
        f.addView(capsule(Words.s("journal_copy"), true, new View.OnClickListener() {
            public void onClick(View v) {
                clip("journal", text);
            }
        }));
        c.addView(f, wideAt(16));
        TextView t = words(Letter.BODY_S, text, Tone.ON_SURFACE_VARIANT);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        c.addView(t, wideAt(16));
        return holder[0];
    }

    // ------------------------------------------------------------------ the field

    /** The field takes words: for a search when kind is null, otherwise for whatever kind names. */
    private void askFor(String kind, String start, String hint, int mark) {
        asking = kind;
        ask.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        if (kind == null || "topic".equals(kind)) {
            ask.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        }
        ask.setText(start);
        ask.setSelection(ask.getText().length());
        ask.setHint(hint);
        hereWord.setVisibility(View.GONE);
        ask.setVisibility(View.VISIBLE);
        hereMark.kind(mark);
        blob.leaving(true);
        keyboard(true);
    }

    private void endAsk() {
        if (ask.getVisibility() != View.VISIBLE) {
            return;
        }
        asking = null;
        keyboard(false);
        ask.setVisibility(View.GONE);
        hereWord.setVisibility(View.VISIBLE);
        plate();
    }

    private void commit() {
        String typed = ask.getText().toString().trim();
        String kind = asking;
        endAsk();
        if (kind == null) {
            if (typed.length() > 0) {
                String address = Feed.shared(typed);
                if (address != null && typed.equals(address)) {
                    Item i = new Item();
                    i.source = Item.BLOG;
                    i.link = address;
                    i.id = address;
                    open(i);
                } else {
                    search(typed);
                }
            }
            return;
        }
        if ("into".equals(kind)) {
            if (typed.matches("[a-zA-Z]{2,3}")) {
                Keep.saveInto(this, typed.toLowerCase(java.util.Locale.ROOT));
            }
            redraw(SETTINGS);
        } else if ("site_list".equals(kind)) {
            String h = typed.startsWith("http") ? Feed.host(typed) : "";
            String home = Ways.get("site.host");
            if (typed.length() > 0 && !(h.equals(home) || h.endsWith("." + home))) {
                /* Not the site's own: it is a blog, whatever list it was typed into. */
                String address = Feed.address(typed);
                if (address == null && typed.matches("[\\w.-]+\\.[a-z]{2,}.*")) {
                    address = "https://" + typed;
                }
                if (address != null) {
                    flash(Words.s("not_site"));
                    follow(address);
                }
                return;
            }
            if (typed.startsWith("http")) {
                ArrayList<String> have = Gather.addresses(Keep.lists(this, Item.SITE), Ways.list("site.lists"));
                if (!have.contains(typed)) {
                    have.add(typed);
                }
                Keep.saveLists(this, Item.SITE, join(have, "\n"));
            }
            redraw(SETTINGS);
        } else if ("topic".equals(kind)) {
            if (typed.length() > 0 && topicFor.length() > 0) {
                Keep.saveTopic(this, topicFor, typed);
            }
            show(front());
        } else if ("blog".equals(kind)) {
            String address = Feed.address(typed);
            if (address == null && typed.matches("[\\w.-]+\\.[a-z]{2,}.*")) {
                address = "https://" + typed;
            }
            if (address != null) {
                follow(address);
            }
        }
    }

    private void keyboard(boolean up) {
        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (up) {
            ask.requestFocus();
            im.showSoftInput(ask, InputMethodManager.SHOW_IMPLICIT);
        } else {
            im.hideSoftInputFromWindow(ask.getWindowToken(), 0);
            ask.clearFocus();
        }
    }

    // ------------------------------------------------------------------ small things

    /** A word in the bar for a moment, in place of where the window is. */
    private void flash(String said) {
        if (ask.getVisibility() == View.VISIBLE) {
            return;
        }
        hereWord.setText(said);
        hereWord.setTextColor(Tone.of(Tone.ON_SURFACE));
        if (aloudOn.length() > 0) {
            playerWord.setText(said);
        }
        main.removeCallbacksAndMessages("flash");
        main.postAtTime(new Runnable() {
            public void run() {
                hereWord.setTextColor(Tone.of(Tone.ON_SURFACE_VARIANT));
                plate();
                if (aloudOn.length() > 0) {
                    sounded();
                }
            }
        }, "flash", android.os.SystemClock.uptimeMillis() + 2600L);
    }

    /** How long ago, in the largest unit that is not nought. */
    static String ago(long ms) {
        long minutes = Math.max(0L, ms) / 60000L;
        if (minutes < 2) {
            return Words.s("ago_now");
        }
        if (minutes < 60) {
            return Words.s("ago_min").replace("{n}", String.valueOf(minutes));
        }
        long hours = minutes / 60;
        if (hours < 48) {
            return Words.s("ago_hour").replace("{n}", String.valueOf(hours));
        }
        return Words.s("ago_day").replace("{n}", String.valueOf(hours / 24));
    }
}
