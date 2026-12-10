package io.github.shumtugle.magpie;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pictures of a piece, fetched once and kept: their bytes in the cache on
 * the phone, so an archive can carry them and a second reading needs no
 * network; and, drawn to the width of the screen and no larger, in memory
 * while they are on screen. Three are fetched at a time.
 */
final class Pictures {

    private static final ExecutorService WORK = Executors.newFixedThreadPool(3);
    /** Pictures drawn and on hand, made when first needed, so the fetching itself can be tried off the phone. */
    private static LruCache<String, Bitmap> seen;
    private static Handler main;

    private Pictures() {
    }

    static File dir(Context c) {
        File d = new File(c.getCacheDir(), "pictures");
        if (!d.isDirectory() && !d.mkdirs()) {
            Trace.note("pictures: no room");
        }
        return d;
    }

    /** Where a picture's bytes are kept, whether they are there yet or not. */
    static File file(Context c, String src) {
        String ext = src.toLowerCase(java.util.Locale.ROOT).replaceAll("[?#].*$", "");
        int dot = ext.lastIndexOf('.');
        ext = dot >= 0 && ext.length() - dot <= 5 ? ext.substring(dot) : ".img";
        return new File(dir(c), Integer.toHexString(src.hashCode()) + ext);
    }

    /** A picture's bytes, fetched if they are not kept yet; on the caller's thread. */
    static File fetch(Context c, String src) {
        File f = file(c, src);
        if (f.exists() && f.length() > 0) {
            return f;
        }
        try {
            Net.Got got = Net.get(src);
            FileOutputStream out = new FileOutputStream(f);
            out.write(got.bytes);
            out.close();
            return f;
        } catch (Throwable t) {
            Trace.note("pictures: " + Feed.host(src) + " " + Net.why(t));
            return null;
        }
    }

    /** A picture into its place, at most as wide as given; the place may have been given another picture by then. */
    static void into(final ImageView view, final String src, final int width) {
        into(view, src, width, 0);
    }

    /** The same; a picture narrower than least is not set in, and its place is let go. */
    static void into(final ImageView view, final String src, final int width, final int least) {
        final Context c = view.getContext().getApplicationContext();
        view.setTag(src);
        if (seen == null) {
            seen = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
                @Override
                protected int sizeOf(String key, Bitmap b) {
                    return b.getByteCount();
                }
            };
        }
        final LruCache<String, Bitmap> cache = seen;
        Bitmap ready = cache.get(src + "@" + width);
        if (ready != null) {
            view.setImageBitmap(ready);
            return;
        }
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
        }
        WORK.execute(new Runnable() {
            public void run() {
                File f = fetch(c, src);
                Bitmap d = f == null ? null : decode(f, width);
                if (d != null && d.getWidth() * sampled(f, width) < least) {
                    d = null;
                }
                final Bitmap b = d;
                if (b != null) {
                    cache.put(src + "@" + width, b);
                }
                main.post(new Runnable() {
                    public void run() {
                        if (src.equals(view.getTag())) {
                            if (b != null) {
                                view.setImageBitmap(b);
                            } else {
                                view.setVisibility(android.view.View.GONE);
                            }
                        }
                    }
                });
            }
        });
    }

    /** How much a picture is shrunk when decoded for a width: its own width over the width decoded. */
    private static int sampled(File f, int width) {
        BitmapFactory.Options look = new BitmapFactory.Options();
        look.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), look);
        int sample = 1;
        while (look.outWidth / (sample * 2) >= width) {
            sample *= 2;
        }
        return sample;
    }

    /** Decoded at the smallest power of two that is still at least as wide as needed. */
    static Bitmap decode(File f, int width) {
        BitmapFactory.Options look = new BitmapFactory.Options();
        look.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), look);
        if (look.outWidth <= 0) {
            return null;
        }
        int sample = 1;
        while (look.outWidth / (sample * 2) >= width) {
            sample *= 2;
        }
        BitmapFactory.Options real = new BitmapFactory.Options();
        real.inSampleSize = sample;
        return BitmapFactory.decodeFile(f.getPath(), real);
    }
}
