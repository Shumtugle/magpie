package io.github.shumtugle.magpie;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * A piece taken away in three shapes: markdown for any editor, a document
 * of pages for reading and printing, and an archive with the markdown and
 * the pictures it shows, for keeping whole.
 *
 * The document is set as a page is set: a column with margins, the name
 * large, where it came from small, the body in a book face with headings,
 * quotations set in, code in a fixed face on a tinted ground, and pictures
 * drawn to the column's width. A block that does not fit what is left of a
 * page goes over to the next; a block longer than a whole page is cut
 * between its lines.
 */
final class Export {

    static final String MD = "text/markdown";
    static final String PDF = "application/pdf";
    static final String ZIP = "application/zip";

    private Export() {
    }

    static String extension(String type) {
        return PDF.equals(type) ? ".pdf" : ZIP.equals(type) ? ".zip" : ".md";
    }

    static void write(Context c, Article a, String type, OutputStream out) throws IOException {
        if (PDF.equals(type)) {
            pdf(c, a, out);
        } else if (ZIP.equals(type)) {
            zip(c, a, out);
        } else {
            out.write(a.markdown(null).getBytes("UTF-8"));
        }
        out.flush();
    }

    // ------------------------------------------------------------------ the archive

    /**
     * The markdown, the pictures beside it in a folder of their own with the
     * markdown pointing at them, and a short note of where it all came from.
     * A picture that could not be fetched stays a link to where it lives.
     */
    static void zip(Context c, Article a, OutputStream out) throws IOException {
        ZipOutputStream z = new ZipOutputStream(out);
        Map<String, String> local = new HashMap<String, String>();
        int n = 0;
        for (Article.Block b : a.blocks) {
            if (b.kind != Article.PICTURE || local.containsKey(b.src)) {
                continue;
            }
            File f = Pictures.fetch(c, b.src);
            if (f == null) {
                continue;
            }
            n++;
            String name = "pictures/" + (n < 10 ? "0" : "") + n + f.getName().substring(f.getName().lastIndexOf('.'));
            local.put(b.src, name);
            z.putNextEntry(new ZipEntry(name));
            FileInputStream in = new FileInputStream(f);
            byte[] chunk = new byte[16384];
            int got;
            while ((got = in.read(chunk)) > 0) {
                z.write(chunk, 0, got);
            }
            in.close();
            z.closeEntry();
        }
        z.putNextEntry(new ZipEntry(a.fileName() + ".md"));
        z.write(a.markdown(local).getBytes("UTF-8"));
        z.closeEntry();
        z.putNextEntry(new ZipEntry("source.txt"));
        String note = a.link + "\n" + a.meta() + "\n" + n + " pictures\n";
        z.write(note.getBytes("UTF-8"));
        z.closeEntry();
        z.finish();
    }

    // ------------------------------------------------------------------ the document

    /** A page of the size most printers take, in points. */
    private static final int WIDE = 595;
    private static final int TALL = 842;
    private static final int MARGIN = 56;

    static void pdf(Context c, Article a, OutputStream out) throws IOException {
        PdfDocument doc = new PdfDocument();
        Setter s = new Setter(doc);
        TextPaint name = paint(Typeface.create(Typeface.SERIF, Typeface.BOLD), 20f, 0xFF111111);
        TextPaint small = paint(Typeface.SANS_SERIF, 9f, 0xFF666666);
        TextPaint body = paint(Typeface.SERIF, 11f, 0xFF161616);
        TextPaint head = paint(Typeface.create(Typeface.SERIF, Typeface.BOLD), 14f, 0xFF111111);
        TextPaint quote = paint(Typeface.create(Typeface.SERIF, Typeface.ITALIC), 11f, 0xFF333333);
        TextPaint code = paint(Typeface.MONOSPACE, 8.5f, 0xFF202020);
        TextPaint caption = paint(Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC), 8.5f, 0xFF555555);

        s.text(a.title, name, 0, 6);
        s.text(a.link, small, 0, 2);
        if (a.meta().length() > 0) {
            s.text(a.meta(), small, 0, 2);
        }
        s.gap(14);
        for (Article.Block b : a.blocks) {
            switch (b.kind) {
                case Article.HEAD:
                    s.gap(8);
                    s.text(b.text, head, 0, 6);
                    break;
                case Article.ITEM:
                    s.text((b.number > 0 ? b.number + ". " : "• ") + b.text, body, 14 * b.level, 4);
                    break;
                case Article.QUOTE:
                    s.text(b.text, quote, 18, 8);
                    break;
                case Article.CODE:
                    s.code(b.text, code);
                    break;
                case Article.PICTURE: {
                    File f = Pictures.fetch(c, b.src);
                    Bitmap bitmap = f == null ? null : Pictures.decode(f, (WIDE - 2 * MARGIN) * 2);
                    if (bitmap != null) {
                        s.picture(bitmap);
                        if (b.text.length() > 0) {
                            s.text(b.text, caption, 0, 8);
                        }
                    }
                    break;
                }
                case Article.RULE:
                    s.rule();
                    break;
                default:
                    s.text(b.text, body, 0, 8);
            }
        }
        s.done();
        doc.writeTo(out);
        doc.close();
    }

    private static TextPaint paint(Typeface face, float size, int colour) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(face);
        p.setTextSize(size);
        p.setColor(colour);
        return p;
    }

    /** The one who sets the pages: where the pen is, and the page under it. */
    private static final class Setter {
        private final PdfDocument doc;
        private PdfDocument.Page page;
        private Canvas canvas;
        private float y;
        private int number;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint folio = paint(Typeface.SANS_SERIF, 8f, 0xFF999999);

        Setter(PdfDocument doc) {
            this.doc = doc;
            fresh();
        }

        private void fresh() {
            if (page != null) {
                doc.finishPage(page);
            }
            number++;
            page = doc.startPage(new PdfDocument.PageInfo.Builder(WIDE, TALL, number).create());
            canvas = page.getCanvas();
            y = MARGIN;
            canvas.drawText(String.valueOf(number), WIDE / 2f - folio.measureText(String.valueOf(number)) / 2f,
                TALL - MARGIN / 2f, folio);
        }

        private float room() {
            return TALL - MARGIN - y;
        }

        void gap(float g) {
            y += g;
        }

        void text(String words, TextPaint p, int indent, float after) {
            int width = WIDE - 2 * MARGIN - indent;
            StaticLayout l = StaticLayout.Builder.obtain(words, 0, words.length(), p, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.18f).build();
            int line = 0;
            while (line < l.getLineCount()) {
                if (room() < l.getLineBottom(line) - l.getLineTop(line)) {
                    fresh();
                }
                int last = line;
                float from = l.getLineTop(line);
                while (last + 1 < l.getLineCount() && l.getLineBottom(last + 1) - from <= room()) {
                    last++;
                }
                float tall = l.getLineBottom(last) - from;
                canvas.save();
                canvas.translate(MARGIN + indent, y);
                canvas.clipRect(0, 0, width, tall);
                canvas.translate(0, -from);
                l.draw(canvas);
                canvas.restore();
                y += tall;
                line = last + 1;
                if (line < l.getLineCount()) {
                    fresh();
                }
            }
            y += after;
        }

        void code(String words, TextPaint p) {
            float pad = 6f;
            int width = WIDE - 2 * MARGIN - 2 * (int) pad;
            StaticLayout l = StaticLayout.Builder.obtain(words, 0, words.length(), p, width).build();
            if (l.getHeight() + 2 * pad > room() && l.getHeight() + 2 * pad <= TALL - 2 * MARGIN) {
                fresh();
            }
            float tall = Math.min(l.getHeight() + 2 * pad, room());
            fill.setColor(0xFFF1F1EE);
            canvas.drawRect(MARGIN, y, WIDE - MARGIN, y + tall, fill);
            y += pad;
            text(words, p, (int) pad, pad + 6);
        }

        void picture(Bitmap b) {
            float width = WIDE - 2 * MARGIN;
            float scale = Math.min(1f, width / b.getWidth());
            float w = b.getWidth() * scale;
            float h = b.getHeight() * scale;
            float most = TALL - 2 * MARGIN;
            if (h > most) {
                w *= most / h;
                h = most;
            }
            if (h > room()) {
                fresh();
            }
            Rect to = new Rect(Math.round(MARGIN + (width - w) / 2f), Math.round(y),
                Math.round(MARGIN + (width + w) / 2f), Math.round(y + h));
            canvas.drawBitmap(b, null, to, fill);
            y += h + 6;
        }

        void rule() {
            if (room() < 20) {
                fresh();
                return;
            }
            fill.setColor(0xFFCCCCCC);
            canvas.drawRect(WIDE / 2f - 40, y + 8, WIDE / 2f + 40, y + 9, fill);
            y += 18;
        }

        void done() {
            doc.finishPage(page);
        }
    }
}
