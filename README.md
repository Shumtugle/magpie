# Magpie

Bright things from technical sites, carried home.

Magpie reads several technical sites into one stream: a Russian technical
site's lists, a link board and a small link board with open data, and any
blog with a list of what it writes. The newest come first, and a piece linked
from two places is one card. Search goes to the sources that can search, and
through what was already gathered, forgiving a typo.

A piece opens on a light page in Magpie's own type, its pictures in place and its links live.
A scale down the right edge goes through a long piece: headings are long
ticks, and the needle, held, magnifies the part under the finger.

The page with the download: <https://shumtugle.github.io/magpie/>

| Item | Value |
|---|---|
| Android | 8.0 and later (`minSdk 26`) |
| Package | `io.github.shumtugle.magpie` |
| Licence | MIT |
| Dependencies | Android platform APIs; one native library for translation on the phone (its components and licences in `assets/notices.txt`) — no AndroidX |
| Build | `aapt`, `javac`, `dalvik-exchange`, `zipalign`, `apksigner`; one shell script |
| Network | the sources and the pictures in what is read |

## What it does with a piece

- **Keep**: on the shelf with its whole text, readable without the network.
- **Copy**: the link, or the whole piece as markdown.
- **Save** and **share**: as markdown, as a document of pages (pictures
  included), or as an archive with the markdown and its pictures beside it.
  Saving asks the phone where; sharing hands the file to whatever is chosen.
- **To the journal**: the piece as markdown to a journal application, if it
  is on the phone and takes text.
- **Listen**: the piece, or its translation, read aloud by the phone's own
  voice, the paragraph being read lit on the page; a touch on another leads the
  voice there. Which voice and how fast is the phone's setting. So far it reads
  with the screen lit.
- **From a browser**: a page shared to Magpie opens as a piece; shared to
  "Translate in Magpie", already translated. Words chosen on a page have the
  same line in the menu over them.
- **Translation on the phone**: English into Russian without the network, by a
  model fetched once (about 34 MB) and a native translator inside the package
  (64-bit ARM phones, Android 9 and later). Chosen in the settings; when the network translator
  is silent, the phone takes over by itself.
- **Translation**: the page opens through a translator inside the application;
  a touch on the bar switches between the translation and the original. The
  language is set in the settings.

The doings stand as capsules under the piece's name, or, chosen in the
settings, wait in a ring around the finger: opened by the spark beside the
date, or by holding the round button and sliding onto a slice.
- **Follow the site**: the site's own list is found behind any of its pages
  and added to the blogs.
- **Bring the lists**: a list of lists written by another reader (OPML) is
  read from a file in the settings; its lists join the blogs, each once.

## Beside the code

`assets/ways.txt` holds every address and every mark a page is read by:
where the lists are, how a search page links to an article, the class a known
site puts on an article's body, the translator's address. When a site
changes, that file is mended, not the code.

`tools/words.py` makes the interface's English (`Words.java`) and the empty
template a language starts from; `modules/ru.txt` is the Russian, travelling
inside. `tools/icon.py` draws the mark into `res/drawable`.

## Installing

Download the APK from the releases, allow installing from the browser or
the file manager, and open it. The certificate's SHA-256:
`CB:58:BA:68:06:24:A2:1D:C0:6C:8A:7E:6B:E8:78:C1:A2:0A:9A:72:27:F3:34:B7:0F:03:A3:79:38:14:AA:33`,
and `apksigner verify --print-certs magpie-<version>.apk` shows it.

## Building

```sh
KEYSTORE=<your keystore> KSPASS=<its password> SDK=<android-33.jar> \
  MACHINE=<libmachine.so for arm64-v8a> \
  sh build.sh magpie-<version>
```

The translator is shared: its library, its class
(`src/io/github/shumtugle/machine/Machine.java`, copied in unchanged) and the
script that builds the library live in their own repository,
<https://github.com/Shumtugle/machine>. The library goes into `lib/`; the
model itself is not in the package. `assets/parts.json`
names the model's piece, its size and sums, and where it is fetched from.
