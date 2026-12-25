package io.github.shumtugle.magpie;
import java.util.*;
import java.io.*;
import java.nio.file.*;
/** Everything that runs without a phone: lists, sources, search pages, pages read for their piece, markdown, the archive, the translator's address. */
public class Probe {
  static int fails = 0;
  static String links(Feed f){ StringBuilder b=new StringBuilder(); for(Feed.Entry e:f.entries) b.append(e.link).append(" "); return b.toString(); }
  static void check(String what, boolean ok){ System.out.println((ok?"  ok   ":"  FAIL ")+what); if(!ok)fails++; }
  static String raw(String n) throws Exception { return new String(Files.readAllBytes(Paths.get("test/fixtures/" + n)), "UTF-8"); }
  /** A sample with the hosts of ways.txt put in place of their marks. */
  static String fx(String n) throws Exception { return raw(n).replace("{site.host}", Ways.get("site.host")).replace("{small.host}", Ways.get("small.host")); }
  static final Map<String, String> E = new HashMap<String, String>();
  /** The words a check expects, kept beside the samples they come from. */
  static String e(String key) { String v = E.get(key); if (v == null) throw new IllegalArgumentException("no expected words: " + key); return v; }
  static Article.Block first(Article a, int kind){ for (Article.Block b : a.blocks) if (b.kind == kind) return b; return null; }
  public static void main(String[] x) throws Exception {
    Ways.read(new FileInputStream(System.getProperty("tree", "magpie") + "/assets/ways.txt"));
    for (String line : raw("expected.txt").split("\n")) {
      int tab = line.indexOf('\t');
      if (line.startsWith("#") || tab < 0) continue;
      E.put(line.substring(0, tab), line.substring(tab + 1).trim());
    }
    String site = "https://" + Ways.get("site.host");
    String small = "https://" + Ways.get("small.host");

    System.out.println("the link board");
    ArrayList<Item> board = Sources.fromBoard(fx("board.json"));
    check("two stories, one without a title left out: " + board.size(), board.size() == 2);
    Item s = board.get(0);
    check("link without the counter's marks: " + s.link, s.link.equals("https://blog.example/sand"));
    check("talk on the board: " + s.talk, s.talk.equals(Ways.get("board.talk").replace("{id}", "41001")));
    check("points, talk, moment: " + s.points + " " + s.comments + " " + s.when, s.points == 312 && s.comments == 88 && s.when == 1796623920000L);
    Item ask = board.get(1);
    check("a question has no link and carries its words: " + ask.summary, ask.link.length() == 0 && ask.summary.equals("I keep a list & want more."));
    Article q = Gather.fromWords(ask);
    check("a question read from its words: " + q.blocks.size() + " " + (q.blocks.isEmpty() ? "" : q.blocks.get(0).text), q.blocks.size() == 1 && q.blocks.get(0).text.equals("I keep a list & want more."));
    check("its link is its talk: " + q.link, q.link.equals(ask.talk));

    System.out.println("the small board");
    ArrayList<Item> lob = Sources.fromSmallBoard(fx("small.json"));
    check("two stories: " + lob.size(), lob.size() == 2);
    check("talk and link: " + lob.get(0).talk + " " + lob.get(0).link, lob.get(0).talk.equals(small + "/s/abc123/a_tiny_forth") && lob.get(0).link.equals("https://forth.example/tiny"));
    check("submitter as a name or as a record: " + lob.get(0).author + ", " + lob.get(1).author, lob.get(0).author.equals("dan") && lob.get(1).author.equals("eve"));
    check("a text post's words: " + lob.get(1).summary, lob.get(1).summary.equals("Tell us & share.") && lob.get(1).link.length() == 0);
    check("moment with an offset: " + lob.get(0).when, lob.get(0).when == Feed.when("2026-12-06T16:00:00Z"));

    System.out.println("a list");
    Feed f = Feed.parse(fx("rss2.xml"), "https://board.example/rss");
    ArrayList<Item> fromList = Sources.fromList(f, Item.BLOG);
    check("entries as found things: " + fromList.size(), fromList.size() == 4);
    check("the counter's marks gone: " + fromList.get(0).link, fromList.get(0).link.equals("https://blog.example/sand"));
    check("the list's name as where it is from: " + fromList.get(0).from, fromList.get(0).from.equals("Link board: front page"));
    check("an article's number from its address", Sources.numberIn(site + "/ru/articles/1113386/").equals("1113386"));
    check("a read-more link taken off a summary", Feed.prose("<![CDATA[<p>Words here.</p> <a href=\"https://x.example/1#cut\">Read on</a>]]>").equals("Words here."));

    System.out.println("together");
    List<List<Item>> both = new ArrayList<List<Item>>();
    both.add(fromList);
    both.add(board);
    ArrayList<Item> merged = Sources.merge(both);
    int sand = 0;
    for (Item i : merged) if (i.link.equals("https://blog.example/sand")) sand++;
    check("one piece from two sources is one: " + sand, sand == 1);
    Item one = null;
    for (Item i : merged) if (i.link.equals("https://blog.example/sand")) one = i;
    check("and takes the other's points and talk: " + one.points + " " + one.talk, one.points == 312 && one.talk.length() > 0);
    check("newest first", merged.get(0).when >= merged.get(1).when);
    ArrayList<Item> near = Sources.local(merged, "fallnig sadn");
    check("searched on the phone, swapped letters forgiven: " + near.size(), near.size() == 1);
    check("every word must be found", Sources.local(merged, "falling unicorn").isEmpty());

    System.out.println("a search page");
    ArrayList<Item> found = Sources.fromSearchPage(fx("site-search.html"), site + "/ru/search/?q=x", Ways.get("site.article"), Item.SITE);
    for (Item i : found) System.out.println("    " + i.link + "  [" + i.title + "]");
    check("two articles, each once, by the shape of their address: " + found.size(), found.size() == 2);
    check("the title is the longest words, not 'read on': " + found.get(0).title, found.get(0).title.equals(e("found.title")));
    check("a company's article too, its marks off: " + found.get(1).link, found.get(1).link.equals(site + "/ru/companies/someco/articles/998877/"));

    System.out.println("a known site's page");
    Article h = Page.read(fx("site-article.html"), site + "/ru/articles/1113386/");
    for (Article.Block b : h.blocks) System.out.println("    [" + b.kind + "/" + b.level + (b.number > 0 ? "#" + b.number : "") + "] " + (b.kind == Article.PICTURE ? b.src : b.text.replace("\n", "\\n")));
    check("title from the heading: " + h.title, h.title.equals(e("title")));
    check("moment and language: " + h.when + " " + h.lang, h.when == Feed.when("2026-12-05T09:30:00Z") && h.lang.equals("ru"));
    check("nothing from the sidebar, the footer or the script", !h.plain().contains(e("aside")) && !h.plain().contains("©") && !h.plain().contains("not text"));
    Article.Block p0 = h.blocks.get(0);
    check("first paragraph with its link over the right words: " + p0.links.size(), p0.links.size() == 1 && p0.text.substring(p0.links.get(0).from, p0.links.get(0).to).equals(e("link.words")));
    Article.Block pic = first(h, Article.PICTURE);
    check("the lazy picture's real address: " + (pic == null ? "-" : pic.src), pic != null && pic.src.equals("https://pictures.example/upload/sand.webp"));
    int pics = 0; for (Article.Block b : h.blocks) if (b.kind == Article.PICTURE) pics++;
    check("the counter's pixel is no picture: " + pics, pics == 1);
    Article.Block hd = first(h, Article.HEAD);
    check("a heading of the second rank: " + (hd == null ? "-" : hd.text + " " + hd.level), hd != null && hd.level == 2);
    Article.Block item = first(h, Article.ITEM);
    check("an ordered list, numbered, a paragraph inside an item kept as the item: " + (item == null ? "-" : item.number + " " + item.text), item != null && item.number == 1 && item.text.equals(e("item")));
    Article.Block code = first(h, Article.CODE);
    check("code keeps its lines and indent", code != null && code.text.contains("\n    move(x, y, x, y + 1);\n"));
    Article.Block quote = first(h, Article.QUOTE);
    check("a quotation: " + (quote == null ? "-" : quote.text), quote != null && quote.text.startsWith(e("quote")));
    check("a non-breaking space read as a space", h.plain().contains(e("nbsp")));
    check("the comments link is outside the body", !h.plain().contains(e("talk")));

    System.out.println("an unknown site's page");
    Article b = Page.read(fx("blog-article.html"), "https://grid.example/2026/hex-again/");
    for (Article.Block k : b.blocks) System.out.println("    [" + k.kind + "/" + k.level + "] " + k.text);
    check("title and author: " + b.title + " / " + b.author, b.title.equals("Hexagons again") && b.author.equals("Grid Author"));
    check("the body is the paragraphs, not the sidebar or the related posts", b.plain().contains("Axial coordinates") && !b.plain().contains("newsletter") && !b.plain().contains("Related:") && !b.plain().contains("Copyright"));
    check("no menu", !b.plain().contains("About"));
    Article.Block withLinks = null; for (Article.Block k : b.blocks) if (k.links.size() > 0) withLinks = k;
    check("an anchor on the page is no link, a short address is read against the page", withLinks != null && withLinks.links.size() == 1 && withLinks.links.get(0).href.equals("https://grid.example/2026/older/"));
    int nested = 0; for (Article.Block k : b.blocks) if (k.kind == Article.ITEM && k.level == 2) nested++;
    check("a list inside a list is one deeper: " + nested, nested == 1);
    check("a table as rows of cells", b.plain().contains("E · +1"));

    System.out.println("the top of a body");
    Article t = Page.read("<html><head><title>Avent of Go</title></head><body><article><p>2026-12-07</p><h2>Avent of Go: //go:inline</h2><p>Short lead.</p><p>go golang</p><p>" + "Inlining is a key optimisation because it lets a compiler see beyond the function as written, and more. ".substring(0) + "</p></article></body></html>", "https://d.example/a");
    t.title = "Avent of Go: //go:inline";
    Page.trimHead(t);
    for (Article.Block k : t.blocks) System.out.println("    [" + k.kind + "] " + k.text);
    check("a lone date and the name again taken off the top: " + t.blocks.get(0).text, t.blocks.get(0).text.equals("Short lead."));
    Article keep = new Article(); keep.title = "X";
    Article.Block body1 = new Article.Block(); body1.text = "This paragraph is long enough to count as the body of the piece, well over eighty letters long."; keep.blocks.add(body1);
    Article.Block late = new Article.Block(); late.text = "2026-12-07"; keep.blocks.add(late);
    Page.trimHead(keep);
    check("a date after the body has begun stays", keep.blocks.size() == 2);

    System.out.println("markdown and the archive");
    String md = h.markdown(null);
    System.out.println(md.substring(0, Math.min(md.length(), 600)));
    check("the name first, then where it came from", md.startsWith("# " + e("title.first")) && md.contains("<" + site + "/ru/articles/1113386/>"));
    check("links as markdown links", md.contains("[" + e("link.words") + "](https://en.example/wiki/Cellular_automaton)"));
    check("code fenced, list numbered, heading ranked, quotation marked", md.contains("```\nif (empty") && md.contains("1. " + e("item")) && md.contains("### " + e("heading")) && md.contains("> " + e("quote")));
    check("a picture by its address", md.contains("](https://pictures.example/upload/sand.webp)"));
    check("a file name in Latin letters: " + h.fileName(), h.fileName().equals(e("file.name")));
    Map<String, String> local = new HashMap<String, String>();
    local.put(pic.src, "pictures/01.webp");
    check("in the archive the picture points at its file", h.markdown(local).contains("](pictures/01.webp)"));
    Article again = Article.of(h.json());
    check("kept and read back the same: " + again.blocks.size(), again.markdown(null).equals(md));

    System.out.println("the translator");
    String way = Ways.get("translate");
    String t1 = Translate.through("https://my-site.example.com/a/b?x=1", "ru");
    check("host with its dashes doubled and dots made dashes: " + t1, t1.equals(way.replace("{host}", "my--site-example-com").replace("{path}", "/a/b").replace("{to}", "ru").replace("{query}", "&x=1")));
    check("a bare host", Translate.through("https://bare.example", "en").equals(way.replace("{host}", "bare-example").replace("{path}", "/").replace("{to}", "en").replace("{query}", "")));

    System.out.println("the cards' translation");
    String g = Gloss.parse(raw("gloss.json"));
    java.util.List<String> gl = Gloss.lines(g, 3);
    check("three lines back in order: " + gl, gl != null && gl.get(1).equals(e("gloss.second")) && gl.get(2).startsWith(e("gloss.third")));
    check("a count that does not match is refused", Gloss.lines(g, 4) == null);
    check("an English title is sent for Russian", Gloss.needs("Proof in code", "ru"));
    check("a Russian title is not", !Gloss.needs(e("title"), "ru"));
    check("a Russian title is sent for English", Gloss.needs(e("title.short"), "en") && !Gloss.needs("Proof in code", "en"));
    check("a piece told to be in another language of the same script is sent",
        Gloss.needs("Kirja on hyva", "en", "fi") && Gloss.needs(e("title"), "ru", "uk") && Gloss.needs("Proof in code", "fi", "en"));
    check("a quotation already in the letters asked for is not", !Gloss.needs(e("title"), "ru", "en")
        && !Gloss.needs("Proof in code", "en", "ru") && !Gloss.needs("2026", "en", "fi"));
    check("a language not told goes by the letters", Gloss.needs("Proof in code", "ru", "") && !Gloss.needs("Proof in code", "en", ""));
    check("numbers alone are not sent", !Gloss.needs("2026 \u00b7 42", "ru"));
    java.util.List<String> many = new java.util.ArrayList<String>();
    for (int k = 0; k < 40; k++) { many.add("A title of some length, number " + k); }
    java.util.List<java.util.List<String>> bs = Gloss.bundles(many, 300);
    int total = 0; boolean fits = true;
    for (java.util.List<String> bun : bs) { total += bun.size(); int len = 0; for (String l : bun) { len += l.length() + 1; } fits &= len <= 300; }
    check("bundles keep every line and stay short: " + bs.size(), total == 40 && fits && bs.size() > 1);
    StringBuilder longer = new StringBuilder();
    for (int k = 0; k < 60; k++) { longer.append("word").append(k).append("  \n "); }
    String gs = Gloss.gist(longer.toString());
    check("a long gist is cut at a word: " + gs.length(), gs.length() <= Gloss.GIST + 1 && gs.endsWith("\u2026") && !gs.contains("\n"));

    System.out.println("a paragraph in pieces");
    StringBuilder para = new StringBuilder();
    for (int k = 0; k < 40; k++) { para.append("Sentence number ").append(k).append(" says a little more than the last one did. "); }
    java.util.List<String> ps = Gloss.pieces(para.toString(), Gloss.PIECE);
    boolean short_ = true, ends = true;
    for (int k = 0; k < ps.size(); k++) { short_ &= ps.get(k).length() <= Gloss.PIECE; if (k < ps.size() - 1) ends &= ps.get(k).endsWith("."); }
    StringBuilder back = new StringBuilder();
    for (String piece : ps) { back.append(back.length() > 0 ? " " : "").append(piece); }
    check("a long paragraph in pieces, each short: " + ps.size(), ps.size() > 1 && short_);
    check("cut where sentences end", ends);
    check("put together, the paragraph again", back.toString().equals(Gloss.key(para.toString())));
    check("a short one whole", Gloss.pieces("One line.", Gloss.PIECE).size() == 1);
    StringBuilder run = new StringBuilder();
    for (int k = 0; k < 300; k++) { run.append("word "); }
    check("no sentence ends: cut at a space", Gloss.pieces(run.toString(), Gloss.PIECE).get(0).endsWith("word"));

    System.out.println("a list of lists");
    String opml = raw("lists.opml");
    ArrayList<String> ls = Opml.addresses(opml);
    for (String l : ls) System.out.println("    " + l);
    check("recognised as such a list", Opml.looksLike(opml) && !Opml.looksLike(raw("rss2.xml")));
    check("three lists, each once, folders walked through: " + ls.size(), ls.size() == 3);
    check("marks in an address read back", ls.contains("https://sand.example/rss?a=1&b=2"));
    check("single quotes, and the scheme in small letters", ls.contains("https://quiet.example/atom"));
    check("nothing but the web's own", !opml.isEmpty() && !ls.toString().contains("javascript"));

    System.out.println("a page with no list");
    Feed fp = Feed.fromPage(raw("front.html"), "https://gadget.example/");
    for (Feed.Entry en : fp.entries) System.out.println("    " + en.link + "  " + en.title);
    check("read as a page", Feed.PAGE.equals(fp.kind) && fp.title.startsWith("Gadget Desk"));
    check("the pieces of its own, each once: " + fp.entries.size(), fp.entries.size() == 5);
    check("a page of the site itself left out among numbered pieces", !links(fp).contains("about-us") && fp.entries.toString().length() > 0);
    check("a picture link gives way to the title", fp.entries.get(0).title.startsWith("Is trading"));
    check("the same site under its longer name", fp.entries.get(1).link.contains("www.gadget.example"));
    check("words of a link joined", fp.entries.get(2).title.equals("A tiny messenger came back ten years after it closed"));
    check("another site's piece left out", !links(fp).contains("other.example") && !fp.entries.get(0).link.contains("#"));
    check("a page that leads to few pieces is no list", Feed.fromPage("<a href='/news/123-a-b-c'>One piece alone on a quiet page</a>", "https://q.example/").entries.isEmpty());
    ArrayList<Item> dated = Gather.datedOnce(Sources.fromList(fp, Item.BLOG));
    long first = dated.get(0).when;
    check("in the page's order", dated.get(0).when > dated.get(1).when);
    check("seen again, the same moment", Gather.datedOnce(Sources.fromList(fp, Item.BLOG)).get(0).when == first);

    System.out.println("pictures");
    Feed pf = Feed.parse(raw("pictures.xml"), "https://pics.example/feed");
    check("a thumbnail", pf.entries.get(0).picture.equals("https://pics.example/1.jpg"));
    check("a picture deep in a group", pf.entries.get(1).picture.equals("https://pics.example/2.webp"));
    check("an enclosure that is a picture", pf.entries.get(2).picture.equals("https://pics.example/3.png"));
    check("a counter passed, a short address read whole: " + pf.entries.get(3).picture, pf.entries.get(3).picture.equals("https://pics.example/media/4.jpg"));
    check("a smiley passed, a picture waiting to load found: " + pf.entries.get(4).picture, pf.entries.get(4).picture.equals("https://pics.example/5.jpg"));
    check("a sound is no picture", pf.entries.get(5).picture.length() == 0);
    check("the picture reaches the card", Sources.fromList(pf, Item.BLOG).get(0).picture.equals("https://pics.example/1.jpg"));
    Item round = Item.of(Sources.fromList(pf, Item.BLOG).get(2).json());
    check("the picture is kept with the stream", round.picture.equals("https://pics.example/3.png"));
    String head = "<html><head><meta name=\"twitter:image\" content=\"/t.jpg\"><meta property=\"og:image\" content=\"https://cdn.example/og.jpg?w=1200&amp;h=630\"></head><body><img src=\"/late.jpg\"></body></html>";
    check("the page's own picture", Feed.pagePicture(head, "https://site.example/a/1").equals("https://cdn.example/og.jpg?w=1200&h=630"));
    check("the second way of naming it", Feed.pagePicture("<head><meta name='twitter:image' content='/t.jpg'></head>", "https://site.example/a/1").equals("https://site.example/t.jpg"));
    check("a page that names none", Feed.pagePicture("<head><title>x</title></head><img src='/a.jpg'>", "https://site.example/").length() == 0);
    Feed fpp = Feed.fromPage("<a href='/news/101-a-b-c'><img src='/p/101.jpg'></a><a href='/news/101-a-b-c'>The first piece with a long enough title</a>"
        + "<a href='/news/102-a-b-c'>The second piece with a long enough title</a><a href='/news/103-a-b-c'>The third piece with a long enough title</a>"
        + "<a href='/news/104-a-b-c'>The fourth piece with a long enough title</a>", "https://front.example/");
    check("a front page's picture joins its title: " + fpp.entries.size(), fpp.entries.size() == 4 && fpp.entries.get(0).picture.equals("https://front.example/p/101.jpg"));

    System.out.println("topics");
    java.util.Map<String, String> tp = Opml.topics(raw("folders.opml"));
    System.out.println("    " + tp);
    check("a folder is a topic", "Tech".equals(tp.get("https://one.example/feed")) && "Tech".equals(tp.get("https://two.example/rss")));
    check("a folder of everything is none", !tp.containsKey("https://three.example/feed"));
    check("a folder's name read back", "Science & nature".equals(tp.get("https://four.example/atom")));
    check("the nearest folder", "Deep".equals(tp.get("https://five.example/feed")));
    check("a list in no folder", !tp.containsKey("https://six.example/feed"));
    check("every address still read", Opml.addresses(raw("folders.opml")).size() == 6);

    System.out.println("links");
    check("a repository", Links.repo("https://github.com/Shumtugle/machine").equals("Shumtugle/machine"));
    check("a page inside one", Links.repo("https://github.com/a/b/blob/main/README.md#x").equals("a/b"));
    check("its clone address", Links.repo("https://gitlab.com/o/n.git").equals("o/n"));
    check("a host's own page is none", Links.repo("https://github.com/topics/rust").length() == 0 && Links.repo("https://github.com/sponsors/x").length() == 0);
    check("an owner alone is none", Links.repo("https://github.com/someone").length() == 0);
    check("a space", Links.repo("https://huggingface.co/spaces/o/demo").equals("o/demo"));
    check("another site is none", Links.repo("https://example.com/a/b").length() == 0);
    String says = "See https://github.com/o/r. Or (https://en.example.org/wiki/A_(b)), and github.com/x/y, not user@github.com/a/b.";
    java.util.regex.Matcher wm = Links.WRITTEN.matcher(says);
    java.util.ArrayList<String> got = new java.util.ArrayList<String>();
    while (wm.find()) got.add(says.substring(wm.start(), Links.trimmed(says, wm.start(), wm.end())));
    System.out.println("    " + got);
    check("addresses written out, the sentence's stops left off", got.size() == 3 && got.get(0).equals("https://github.com/o/r")
        && got.get(1).equals("https://en.example.org/wiki/A_(b)") && got.get(2).equals("github.com/x/y"));

    check("a writer's page is furniture", Links.chrome("https://www.xda-developers.com/author/mahnoor-faisal/") && Links.chrome("https://laptopmag.com/author/mahnoor-faisal"));
    check("a search engine's settings are furniture", Links.chrome("https://www.google.com/preferences/source?q=xda-developers.com"));
    check("a sharing button is furniture", Links.chrome("https://twitter.com/intent/tweet?url=x"));
    check("a piece is no furniture", !Links.chrome("https://www.xda-developers.com/forget-goodreads-use-self-hosted-book-tracker/"));
    check("a repository's topics page is still a repository's", !Links.chrome("https://github.com/o/r/topics"));

    check("a list's own address is no front page", Feed.namesList("https://www.gsmarena.com/rss-news-reviews.php3") && Feed.namesList("https://a.example/feed/") && Feed.namesList("https://a.example/index.xml"));
    check("a front page is one", !Feed.namesList("https://rozetked.me/") && !Feed.namesList("https://a.example/news"));
    check("a date after a title taken off", Feed.withoutDate("iPhone 20 Pro and Pro Max rumored to come in two versions 10 December 2026").equals("iPhone 20 Pro and Pro Max rumored to come in two versions"));
    check("the other ways of writing it", Feed.withoutDate("A new phone is out - Dec 10, 2026").equals("A new phone is out") && Feed.withoutDate("A new phone is out 3 hours ago").equals("A new phone is out")
        && Feed.withoutDate("\u041d\u043e\u0432\u044b\u0439 \u0442\u0435\u043b\u0435\u0444\u043e\u043d \u0432\u044b\u0448\u0435\u043b 10 \u0434\u0435\u043a\u0430\u0431\u0440\u044f 2026").equals("\u041d\u043e\u0432\u044b\u0439 \u0442\u0435\u043b\u0435\u0444\u043e\u043d \u0432\u044b\u0448\u0435\u043b"));
    check("a year in a title stays", Feed.withoutDate("The best phones of 2026").equals("The best phones of 2026"));

    System.out.println("the language of a piece");
    check("a sure detector is believed, not the page", Local.tongue("de", "en", "Das ist ein Haus").equals("de"));
    check("a guess gives way to a claim that agrees with the letters", Local.tongue("da?", "en", "Some words").equals("en"));
    check("not to one that does not: then nothing is told", Local.tongue("en?", "ru", "Some words").equals("") && Local.tongue("ru?", "en", e("title")).equals(""));
    check("a guess alone is no verdict, a claim alone neither", Local.tongue("da?", "", "Some words").equals("") && Local.tongue("", "en", "Ein Haus").equals(""));
    check("a claim is a whole tag", Page.read("<html lang=\"en-GB\"><body><p>x</p></body></html>", "https://a.example/").lang.equals("en") && Page.read("<html lang=\"default\"><body><p>x</p></body></html>", "https://a.example/").lang.equals(""));
    check("a script named after the language", Local.tongue("zh-Hant", "", "x").equals("zh"));
    check("nothing known is nothing said", Local.tongue("", "", "x").equals(""));
    Article mixed = new Article();
    int[] kindsOf = {Article.HEAD, Article.CODE, Article.PARA, Article.PICTURE};
    String[] textsOf = {"Heading", "int a;", "Plain words.", "caption"};
    for (int i = 0; i < kindsOf.length; i++) { Article.Block k = new Article.Block(); k.kind = kindsOf[i]; k.text = textsOf[i]; mixed.blocks.add(k); }
    check("told by paragraphs first, never by code: " + mixed.prose(100), mixed.prose(100).equals("Plain words. Heading ") && mixed.prose(5).equals("Plain"));

    check("read by the page's claim where the letters bear it out", Local.readIn("de", "Ein Haus", "").equals("de") && Local.readIn("de", e("title"), "").equals("ru") && Local.readIn("", "A house", "").equals("en"));
    check("hardly any letters: as before", Local.readIn("en", "2024", "ru").equals("ru") && Local.readIn("en", "2024", "").equals("en"));

    System.out.println("Latin letters");
    check("spelled", Translit.latin(e("spell")).equals("Shchyotka i ya"));
    System.out.println(fails==0 ? "ALL OK" : fails+" FAILED");
  }
}
