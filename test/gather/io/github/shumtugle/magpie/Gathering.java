package io.github.shumtugle.magpie;

import android.content.Context;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import io.github.shumtugle.machine.Machine;
import java.io.File;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Gatherings as the window asks for them, over a small web of this machine's own that can fall silent. */
public class Gathering {
  static int fails = 0;
  static void check(String what, boolean ok) { System.out.println((ok ? "  ok   " : "  FAIL ") + what); if (!ok) fails++; }

  static final ConcurrentHashMap<String, String> web = new ConcurrentHashMap<String, String>();
  static final ConcurrentHashMap<String, Integer> slow = new ConcurrentHashMap<String, Integer>();
  static String at;
  static Context c;

  static String list(String name, String... titles) {
    StringBuilder b = new StringBuilder("<?xml version=\"1.0\"?><rss version=\"2.0\"><channel><title>" + name + "</title>");
    for (int i = 0; i < titles.length; i++) {
      b.append("<item><title>").append(titles[i]).append("</title><link>").append(at).append("/").append(name).append("/")
        .append(Integer.toHexString(titles[i].hashCode())).append("</link><pubDate>")
        .append(new java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", java.util.Locale.US)
          .format(new java.util.Date(1796600000000L + (titles.length - i) * 3600000L))).append("</pubDate></item>");
    }
    return b.append("</channel></rss>").toString();
  }

  /** What a window hears of one gathering: every part in turn, the last one the whole. */
  static final class Told {
    final List<List<String>> parts = new ArrayList<List<String>>();
    final List<Boolean> done = new ArrayList<Boolean>();
    List<String> silent;
    List<String> whole() { return parts.get(parts.size() - 1); }
  }

  static List<String> titles(List<Item> items) { List<String> o = new ArrayList<String>(); for (Item i : items) o.add(i.title); return o; }

  static Told gather() throws Exception {
    final Told t = new Told();
    final CountDownLatch end = new CountDownLatch(1);
    Gather.stream(c, new Gather.Heard() { public void heard(List<Item> items, List<String> quiet, boolean done) {
      t.parts.add(titles(items)); t.done.add(done); t.silent = quiet; if (done) end.countDown(); } });
    if (!end.await(20, TimeUnit.SECONDS)) throw new Exception("the gathering did not end");
    Thread.sleep(50);
    return t;
  }

  public static void main(String[] x) throws Exception {
    HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    s.setExecutor(Executors.newCachedThreadPool());
    s.createContext("/", new HttpHandler() { public void handle(HttpExchange e) throws java.io.IOException {
      String p = e.getRequestURI().getPath();
      Integer w = slow.get(p); if (w != null) try { Thread.sleep(w); } catch (InterruptedException i) { }
      String body = web.get(p);
      byte[] b = (body == null ? "no" : body).getBytes("UTF-8");
      e.sendResponseHeaders(body == null ? 503 : 200, b.length); e.getResponseBody().write(b); e.close(); } });
    s.start();
    at = "http://127.0.0.1:" + s.getAddress().getPort();
    c = new Context(Files.createTempDirectory("phone").toFile(), System.getProperty("tree", "."));
    Ways.ready(c);
    for (String k : new String[] {Item.SITE, Item.BOARD, Item.SMALL}) Keep.setOn(c, k, false);
    Keep.setOn(c, Item.BLOG, true);
    String one = at + "/one.xml", two = at + "/two.xml", three = at + "/three.xml";
    Keep.saveLists(c, Item.BLOG, one + "\n" + two + "\n" + three);

    System.out.println("every list answers");
    web.put("/one.xml", list("one", "One, old")); web.put("/two.xml", list("two", "Two, old")); web.put("/three.xml", list("three", "Three, old"));
    Told t = gather();
    check("all of them: " + t.whole(), t.whole().size() == 3 && t.silent.isEmpty() && Store.stream(c).size() == 3);
    long moment = Keep.readAt(c);
    check("and the moment is kept", moment > 0);

    System.out.println("one answers, two do not");
    web.put("/one.xml", list("one", "One, new")); web.remove("/two.xml"); web.remove("/three.xml");
    slow.put("/two.xml", 300); slow.put("/three.xml", 600);
    Thread.sleep(5);
    t = gather();
    List<String> kept = titles(Store.stream(c));
    check("the silent keep theirs, the one that answered has only its new: " + kept, kept.size() == 3 && kept.contains("One, new") && !kept.contains("One, old") && kept.contains("Two, old") && kept.contains("Three, old"));
    check("two are named silent", t.silent.size() == 2);
    boolean steady = true;
    for (List<String> part : t.parts) steady &= part.isEmpty() || part.contains("Two, old") && part.contains("Three, old");
    check("the stream does not shrink on the screen while the slow ones are waited for: " + t.parts, steady);
    check("the whole is told last, once", t.done.indexOf(true) == t.done.size() - 1);
    check("the moment moves", Keep.readAt(c) > moment);

    System.out.println("nobody answers");
    web.remove("/one.xml"); slow.clear();
    moment = Keep.readAt(c); String file = Store.read(new File(c.getFilesDir(), "stream.json"));
    Thread.sleep(5);
    t = gather();
    check("nothing is told, so the window keeps what it shows", t.whole().isEmpty() && t.silent.size() == 3);
    check("the kept stream and its moment are untouched", Store.read(new File(c.getFilesDir(), "stream.json")).equals(file) && Keep.readAt(c) == moment);
    check("and another gathering can begin", !Gather.busy());

    System.out.println("a list given up");
    web.put("/one.xml", list("one", "One, newest"));
    Keep.saveLists(c, Item.BLOG, one + "\n" + two);
    t = gather();
    check("its pieces go with it, silent or not: " + t.whole(), t.whole().size() == 2 && !t.whole().contains("Three, old"));

    System.out.println("a list that empties");
    web.put("/two.xml", list("two"));
    t = gather();
    check("has answered: its old pieces go: " + t.whole(), t.whole().size() == 1 && t.whole().contains("One, newest"));

    System.out.println("a set, kept apart");
    ArrayList<String[]> plan = new ArrayList<String[]>(); plan.add(new String[] {Item.BLOG, three}); plan.add(new String[] {Item.BLOG, one});
    final CountDownLatch end = new CountDownLatch(1);
    Gather.stream(c, plan, "lang:xx", new Gather.Heard() { public void heard(List<Item> i, List<String> q, boolean d) { if (d) end.countDown(); } });
    end.await(20, TimeUnit.SECONDS);
    check("one's own stream does not lend it pieces: " + titles(Store.stream(c, "lang:xx")), titles(Store.stream(c, "lang:xx")).equals(java.util.Arrays.asList("One, newest")));

    System.out.println("a set's draw changes");
    ArrayList<String[]> today = new ArrayList<String[]>();
    today.add(new String[] {Item.BLOG, two}); today.add(new String[] {Item.BLOG, at + "/no1.xml"}); today.add(new String[] {Item.BLOG, at + "/no2.xml"});
    web.put("/two.xml", list("two", "Two, today"));
    final CountDownLatch weak = new CountDownLatch(1);
    Gather.stream(c, today, "lang:xx", new Gather.Heard() { public void heard(List<Item> i, List<String> q, boolean d) { if (d) weak.countDown(); } });
    weak.await(20, TimeUnit.SECONDS);
    kept = titles(Store.stream(c, "lang:xx"));
    check("one of three answered: yesterday's stays: " + kept, kept.contains("Two, today") && kept.contains("One, newest"));
    web.put("/no1.xml", list("no1", "Another, today"));
    final CountDownLatch strong = new CountDownLatch(1);
    Gather.stream(c, today, "lang:xx", new Gather.Heard() { public void heard(List<Item> i, List<String> q, boolean d) { if (d) strong.countDown(); } });
    strong.await(20, TimeUnit.SECONDS);
    kept = titles(Store.stream(c, "lang:xx"));
    check("two of three: yesterday's goes: " + kept, kept.contains("Another, today") && !kept.contains("One, newest"));

    System.out.println("one piece from two lists");
    Item a = new Item(); a.link = "https://p.example/1"; a.list = "https://a.example/f"; a.title = "P";
    Item b = new Item(); b.link = "https://p.example/1"; b.list = "https://b.example/f"; b.title = "P";
    List<List<Item>> both = new ArrayList<List<Item>>(); both.add(new ArrayList<Item>(java.util.Arrays.asList(a))); both.add(new ArrayList<Item>(java.util.Arrays.asList(b)));
    Item p = Item.of(Sources.merge(both).get(0).json());
    Item other = new Item(); other.link = "https://p.example/2"; other.list = "https://a.example/f"; other.title = "Q";
    List<List<Item>> came = new ArrayList<List<Item>>(); came.add(new ArrayList<Item>(java.util.Arrays.asList(other)));
    java.util.Set<String> quietB = new java.util.HashSet<String>(java.util.Arrays.asList("https://b.example/f"));
    check("stays while either is unheard", Gather.laid(came, java.util.Arrays.asList(p), quietB).size() == 2);
    check("goes when both have answered without it", Gather.laid(came, java.util.Arrays.asList(p), new java.util.HashSet<String>()).size() == 1);

    System.out.println("a board that answers with a page");
    int walls = 0;
    web.put("/wall", "<html><body>Sign in</body></html>"); web.put("/odd", "{\"error\":1}"); web.put("/bare", "{\"hits\":[]}");
    for (String[] w : new String[][] {{Item.BOARD, "/wall"}, {Item.BOARD, "/odd"}, {Item.SMALL, "/wall"}, {Item.SMALL, "/odd"}}) try { Gather.readOne(w[0], at + w[1]); } catch (Exception e) { walls++; }
    check("is silent: " + walls + " of 4", walls == 4 && Gather.readOne(Item.BOARD, at + "/bare").isEmpty());

    System.out.println("the lines of a piece");
    File d = new File(c.getFilesDir(), Local.part(c).optString("tag")); d.mkdirs();
    for (String f : new String[] {"model.bin", "vocab.spm", "whole"}) new File(d, f).createNewFile();
    Keep.saveMt(c, "phone");
    List<String> lines = java.util.Arrays.asList("Heading un der sich", "A paragraph in English that goes on for a while.");
    final CountDownLatch learned = new CountDownLatch(1);
    Gloss.fillPiece(c, lines, "ru", "en", new Runnable() { public void run() { learned.countDown(); } });
    learned.await(10, TimeUnit.SECONDS);
    check("a heading goes with its piece, whatever it looks like alone: " + Gloss.whole(c, lines.get(0), "ru", "en"), ("[en>ru] " + lines.get(0)).equals(Gloss.whole(c, lines.get(0), "ru", "en")));
    String card = "Ein Garten";
    final CountDownLatch asCard = new CountDownLatch(1);
    Gloss.fillLines(c, java.util.Arrays.asList(card), "ru", "en", new Runnable() { public void run() { asCard.countDown(); } });
    asCard.await(10, TimeUnit.SECONDS);
    File g = new File(c.getFilesDir(), "translate-de-en"); g.mkdirs();
    for (String f : new String[] {"model.bin", "vocab.spm", "whole"}) new File(g, f).createNewFile();
    check("until its piece is turned, what the card had: " + Gloss.whole(c, card, "ru", "de"), "[en>ru] Ein Garten".equals(Gloss.whole(c, card, "ru", "de")));
    final CountDownLatch asPiece = new CountDownLatch(1);
    Gloss.fillPiece(c, java.util.Arrays.asList(card), "ru", "de", new Runnable() { public void run() { asPiece.countDown(); } });
    asPiece.await(10, TimeUnit.SECONDS);
    check("a title turned from the wrong language as a card is turned again in its piece: " + Gloss.whole(c, card, "ru", "de"), "[en>ru] [de>en] Ein Garten".equals(Gloss.whole(c, card, "ru", "de")));
    check("the card keeps its own", "[en>ru] Ein Garten".equals(Gloss.of(c, card, "ru")));
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    System.exit(0);
  }
}
