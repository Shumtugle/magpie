package io.github.shumtugle.magpie;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** The reading aloud, over an engine that only writes down what it is given. */
public class Voice {
  static int fails = 0;
  static void check(String what, boolean ok) { System.out.println((ok ? "  ok   " : "  FAIL ") + what); if (!ok) fails++; }

  static final Handler main = new Handler(Looper.getMainLooper());
  static final List<String> told = java.util.Collections.synchronizedList(new ArrayList<String>());
  static Aloud aloud;

  /** Done on the main thread, as the window does it, and waited for. */
  static void on(final Runnable r) throws Exception { final CountDownLatch l = new CountDownLatch(1); main.post(new Runnable() { public void run() { try { r.run(); } finally { l.countDown(); } } }); l.await(5, TimeUnit.SECONDS); }
  static boolean until(String what) throws Exception { for (int i = 0; i < 1200; i++) { synchronized (told) { for (String t : told) if (t.startsWith(what)) return true; } Thread.sleep(10); } return false; }
  static void fresh() { told.clear(); TextToSpeech.spoken.clear(); TextToSpeech.begun.clear(); }
  static void read(final Aloud.Text t, final int from) throws Exception { fresh(); on(new Runnable() { public void run() { aloud.read(t, from); } }); }

  static final class Parts implements Aloud.Text {
    final Aloud.Said[] parts;
    Parts(String... s) { parts = new Aloud.Said[s.length]; for (int i = 0; i < s.length; i++) { int k = s[i].indexOf('|'); parts[i] = new Aloud.Said(s[i].substring(k + 1), s[i].substring(0, k)); } }
    public int count() { return parts.length; }
    public Aloud.Said part(int n) { return parts[n]; }
  }

  public static void main(String[] x) throws Exception {
    System.out.println("the words made ready");
    check("sentences together up to a breath, none cut: " + Aloud.pieces("One is short. Two is short too. " + "This third one is a good deal longer than the others and by itself fills the breath that a voice takes before it goes on to the next. Four."), Aloud.pieces("One is short. Two is short too. This third one is a good deal longer than the others and by itself fills the breath that a voice takes before it goes on to the next. Four.").size() == 2);
    check("a small letter or a number after a stop is no new sentence", Aloud.pieces(rep("See fig. 3 and e.g. the other one, ", 6)).size() == 1);
    int longest = 0; StringBuilder back = new StringBuilder();
    for (String p : Aloud.pieces(rep("word ", 400))) { longest = Math.max(longest, p.length()); back.append(back.length() > 0 ? " " : "").append(p); }
    check("a sentence without an end is cut at spaces, nothing lost: " + longest, longest <= 400 && back.toString().equals(rep("word ", 400).trim()));
    check("an address is its host: " + Aloud.spoken("See https://www.a.example/x/y?z=1, or not."), Aloud.spoken("See https://www.a.example/x/y?z=1, or not.").equals("See a.example, or not."));
    check("signs alone are nothing", Aloud.spoken("* * *").equals("") && Aloud.pieces(" \u2014 ").isEmpty());

    Context c = new Context(Files.createTempDirectory("phone").toFile(), ".");
    aloud = new Aloud(c, new Aloud.Heard() {
      public void at(int part, String language) { told.add("at " + part + " " + language); }
      public void waiting() { told.add("waiting"); }
      public void ended() { told.add("ended"); }
      public void trouble(String kind, String language) { told.add("trouble " + kind + " " + language); }
      public void hushed() { told.add("hushed"); }
    });

    System.out.println("a text from its first part to its last");
    read(new Parts("en|The name", "|", "en|First. Then more.", "ru|Second", "de|Drittens", "en|Last"), 0);
    check("ends", until("ended"));
    check("each part in its language, an unknown one passed over: " + TextToSpeech.spoken, TextToSpeech.spoken.equals(Arrays.asList("en|The name", "en|First. Then more.", "ru|Second", "en|Last")));
    check("the parts told in turn: " + told, told.contains("at 0 en") && told.contains("at 2 en") && told.contains("at 3 ru") && told.contains("at 5 en") && !told.contains("at 1 ") && !aloud.going());

    System.out.println("stopped, and taken up");
    final String s1 = "The first of the sentences is long enough to be a piece of its own, with some words more to make quite sure that it is so.";
    final String s2 = "The second of the sentences is long enough to be a piece of its own, with some words more to make quite sure that it is so.";
    TextToSpeech.takes = 150;
    read(new Parts("en|" + s1 + " " + s2, "en|After"), 0);
    for (int i = 0; i < 200 && TextToSpeech.begun.size() < 2; i++) Thread.sleep(5);
    on(new Runnable() { public void run() { aloud.pause(); } });
    Thread.sleep(300);
    check("nothing more is spoken: " + TextToSpeech.spoken.size(), TextToSpeech.spoken.size() == 1 && !told.contains("ended"));
    TextToSpeech.takes = 20; TextToSpeech.spoken.clear();
    on(new Runnable() { public void run() { aloud.goOn(); } });
    until("ended");
    check("goes on from the sentence it was at: " + TextToSpeech.spoken.size(), TextToSpeech.spoken.equals(Arrays.asList("en|" + s2, "en|After")));

    System.out.println("led elsewhere");
    TextToSpeech.takes = 100;
    read(new Parts("en|Nought", "en|One", "en|Two", "en|Three"), 0);
    until("at 0");
    on(new Runnable() { public void run() { aloud.to(3); } });
    until("ended");
    check("the queue behind is dropped: " + TextToSpeech.spoken, TextToSpeech.spoken.equals(Arrays.asList("en|Three")));
    TextToSpeech.takes = 20;

    System.out.println("words that are on their way");
    final Parts later = new Parts("en|Here", "en|x", "en|End"); final Aloud.Said arrives = later.parts[1]; later.parts[1] = null;
    read(later, 0);
    check("waited for", until("waiting") && !told.contains("ended"));
    Thread.sleep(200); later.parts[1] = arrives;
    check("and read when they come, in their place", until("ended") && TextToSpeech.spoken.equals(Arrays.asList("en|Here", "en|x", "en|End")));

    System.out.println("a voice that cannot");
    read(new Parts("de|Ein Haus", "de|Noch eins"), 0);
    check("a language it lacks is told at once: " + told, until("trouble language de") && TextToSpeech.spoken.isEmpty() && !aloud.going());
    read(new Parts("en|Yes"), 0);
    check("the next text is read all the same", until("ended") && TextToSpeech.spoken.size() == 1);
    TextToSpeech.fail = -4;
    read(new Parts("en|a b", "en|c d", "en|e f", "en|g h", "en|i j"), 0);
    check("one that fails and fails is given up", until("trouble voice") && !aloud.going());
    TextToSpeech.fail = 0;
    int before = TextToSpeech.opened;
    read(new Parts("en|Again"), 0);
    check("and opened anew when asked again", until("ended") && TextToSpeech.opened == before + 1);

    System.out.println("the phone's settings change");
    before = TextToSpeech.opened; int closed = TextToSpeech.closed;
    TextToSpeech.chosen = "engine.two";
    read(new Parts("en|With another voice"), 0);
    check("the engine chosen there is taken, the old one let go", until("ended") && TextToSpeech.opened == before + 1 && TextToSpeech.closed == closed + 1);

    System.out.println("an engine the phone has let go");
    before = TextToSpeech.opened; TextToSpeech.refuse = 1;
    read(new Parts("en|One", "en|Two"), 0);
    check("is opened again and the text read whole: " + TextToSpeech.spoken, until("ended") && TextToSpeech.opened == before + 1 && TextToSpeech.spoken.equals(Arrays.asList("en|One", "en|Two")));
    TextToSpeech.refuse = 99;
    read(new Parts("en|One"), 0);
    check("one that refuses twice is a fault", until("trouble voice"));
    TextToSpeech.refuse = 0;

    System.out.println("an engine that dies while it speaks");
    TextToSpeech.takes = 300;
    read(new Parts("en|One", "en|Two", "en|Three"), 0);
    until("at 1"); TextToSpeech.die();
    check("is noticed, and the reading goes on from what it had not finished: " + TextToSpeech.spoken, until("ended") && TextToSpeech.spoken.equals(Arrays.asList("en|One", "en|Two", "en|Three")));
    TextToSpeech.takes = 20;
    TextToSpeech.die(); before = TextToSpeech.opened;
    read(new Parts("ru|One"), 0);
    check("one that died in between refuses a language, and is asked again alive", until("ended") && TextToSpeech.opened == before + 1 && TextToSpeech.spoken.equals(Arrays.asList("ru|One")));
    TextToSpeech.refuse = 0;

    System.out.println("what was not read is said");
    read(new Parts("en|The name", "de|Eins", "de|Zwei"), 0);
    check("a text passed over all but its name: " + told, until("trouble language de") && !told.contains("ended"));
    TextToSpeech.fail = -6;
    read(new Parts("en|Only one"), 0);
    check("a short text the engine failed on", until("trouble voice") && !told.contains("ended"));
    TextToSpeech.fail = 0;

    System.out.println("no engine");
    TextToSpeech.status = -1;
    read(new Parts("en|One"), 0);
    check("is told", until("trouble voice"));
    fresh();
    TextToSpeech.mute = false;
    on(new Runnable() { public void run() { aloud.read(new Parts("en|One"), 0); aloud.stop(); } });
    Thread.sleep(200);
    check("nothing is told to one who no longer waits: " + told, !told.toString().contains("trouble"));
    TextToSpeech.status = 0;
    on(new Runnable() { public void run() { aloud.close(); } });
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    System.exit(0);
  }

  static String rep(String s, int n) { StringBuilder b = new StringBuilder(); for (int i = 0; i < n; i++) b.append(s); return b.toString(); }
}
