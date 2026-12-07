package io.github.shumtugle.magpie;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Translation made on the phone, without the network: a model fetched once
 * as a piece of the storehouse, kept in the application's own files, and run
 * by the inference engine that travels inside the package.
 *
 * The piece is named in assets/parts.json, copied from the storehouse's index
 * when the package is built; only that copy's sums are trusted. Its sources
 * are tried in order: the shelf, cut into parts, then the release.
 *
 * A line is cut into pieces, read by the encoder once, then written word by
 * word by the decoder, which keeps what it has already read in a cache: the
 * first step fills the cache for the encoder's side, every next step only
 * adds to the decoder's side. The word with the highest score is taken each
 * time, until the end mark.
 */
final class Local {

    /** What the model's files are called inside the piece. */
    private static final String ENCODER = "encoder_model_quantized.onnx";
    private static final String DECODER = "decoder_model_merged_quantized.onnx";
    private static final String CUTTER = "source.spm";
    private static final String WORDS = "vocab.json";
    private static final String NOTICE = "NOTICE.txt";
    private static final String[] NEEDED = {ENCODER, DECODER, CUTTER, WORDS, NOTICE};

    /** The end mark, the empty mark the decoder starts from and the unknown, by the model's own numbering. */
    private static final int END = 0;
    private static final int UNKNOWN = 1;
    private static final int START = 62517;
    private static final int LAYERS = 6;
    private static final int HEADS = 8;
    private static final int HEAD_SIZE = 64;
    /** A line longer than this many pieces is cut: the model cannot see further. */
    private static final int MOST_IN = 480;

    /** How a fetch goes, told on the main thread. */
    interface Heard {
        void step(long have, long all);

        void done(String why);
    }

    private static volatile boolean fetching;
    private static volatile long fetched;
    private static volatile long whole;
    private static Handler main;

    private static OrtEnvironment env;
    private static OrtSession encoder;
    private static OrtSession decoder;
    private static Pieces cutter;
    private static Map<String, Integer> numbers;
    private static String[] pieces;
    private static String broken = "";

    private Local() {
    }

    // ------------------------------------------------------------------ the piece

    /** The piece as the package knows it: its tag, size, sum and sources; null if the package names none. */
    static JSONObject part(Context c) {
        try {
            InputStream in = c.getAssets().open("parts.json");
            String text = new String(drain(in), "UTF-8");
            JSONArray all = new JSONObject(text).getJSONArray("modules");
            for (int i = 0; i < all.length(); i++) {
                JSONObject m = all.getJSONObject(i);
                if ("translate".equals(m.optString("kind"))) {
                    return m;
                }
            }
        } catch (Exception none) {
            Trace.note("local: the package names no translation piece, " + none.getMessage());
        }
        return null;
    }

    /** How many megabytes the piece weighs, for the words on the screen. */
    static long megabytes(Context c) {
        JSONObject p = part(c);
        return p == null ? 0 : (p.optLong("bytes") + 524288) / 1048576;
    }

    private static File dir(Context c) {
        JSONObject p = part(c);
        return new File(c.getFilesDir(), p == null ? "translate" : p.optString("tag", "translate"));
    }

    /** True when the model is on the phone, unpacked whole. */
    static boolean ready(Context c) {
        File d = dir(c);
        if (!new File(d, "whole").exists()) {
            return false;
        }
        for (String n : NEEDED) {
            if (!new File(d, n).exists()) {
                return false;
            }
        }
        return true;
    }

    static boolean fetching() {
        return fetching;
    }

    /** How far the fetch has come, 0 to 100. */
    static int percent() {
        return whole <= 0 ? 0 : (int) (fetched * 100 / whole);
    }

    /** The words that came with the model: who made it, under which licence. */
    static String notice(Context c) {
        try {
            return new String(drain(new FileInputStream(new File(dir(c), NOTICE))), "UTF-8").trim();
        } catch (Exception none) {
            return "";
        }
    }

    /** The model taken off the phone, and the engine let go. */
    static synchronized void remove(Context c) {
        close();
        File d = dir(c);
        File[] in = d.listFiles();
        if (in != null) {
            for (File f : in) {
                f.delete();
            }
        }
        d.delete();
        Trace.note("local: the model is removed");
    }

    /** Fetches the piece in the background: each source in turn, every part and the whole checked against the package's sums. */
    static void fetch(final Context context, final Heard heard) {
        if (fetching) {
            return;
        }
        fetching = true;
        fetched = 0;
        if (main == null) {
            main = new Handler(Looper.getMainLooper());
        }
        final Context c = context.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                String why = null;
                try {
                    JSONObject p = part(c);
                    if (p == null) {
                        throw new IOException("the package names no piece");
                    }
                    whole = p.getLong("bytes");
                    File zip = new File(c.getCacheDir(), p.getString("file"));
                    JSONArray sources = p.getJSONArray("sources");
                    String last = "no source answered";
                    boolean got = false;
                    for (int i = 0; i < sources.length() && !got; i++) {
                        try {
                            take(sources.getJSONObject(i), zip, heard);
                            if (zip.length() != whole || !sum(zip).equals(p.getString("sha256"))) {
                                throw new IOException("the piece is not the one the package names");
                            }
                            got = true;
                        } catch (Exception e) {
                            last = Net.why(e);
                            Trace.note("local: source " + (i + 1) + " failed, " + last);
                            zip.delete();
                        }
                    }
                    if (!got) {
                        throw new IOException(last);
                    }
                    unpack(zip, dir(c));
                    zip.delete();
                    Trace.note("local: the model is on the phone, " + whole + " bytes");
                } catch (Exception e) {
                    why = Net.why(e);
                    Trace.note("local: not fetched, " + why);
                }
                fetching = false;
                final String w = why;
                main.post(new Runnable() {
                    public void run() {
                        heard.done(w);
                    }
                });
            }
        }, "fetch").start();
    }

    /** One source written into the file: a single address, or parts joined in order, each checked as it comes. */
    private static void take(JSONObject source, File into, Heard heard) throws Exception {
        OutputStream out = new FileOutputStream(into);
        fetched = 0;
        try {
            if (source.has("parts")) {
                JSONArray parts = source.getJSONArray("parts");
                for (int i = 0; i < parts.length(); i++) {
                    JSONObject part = parts.getJSONObject(i);
                    MessageDigest d = MessageDigest.getInstance("SHA-256");
                    Net.save(part.getString("url"), out, d, tell(heard));
                    if (!hex(d.digest()).equals(part.getString("sha256"))) {
                        throw new IOException("part " + (i + 1) + " is not the one the package names");
                    }
                }
            } else {
                Net.save(source.getString("url"), out, null, tell(heard));
            }
        } finally {
            out.close();
        }
    }

    private static Net.Flow tell(final Heard heard) {
        return new Net.Flow() {
            long told;

            public void more(int bytes) {
                fetched += bytes;
                if (fetched - told > 1048576 || fetched == whole) {
                    told = fetched;
                    final long have = fetched;
                    main.post(new Runnable() {
                        public void run() {
                            heard.step(have, whole);
                        }
                    });
                }
            }
        };
    }

    private static void unpack(File zip, File to) throws IOException {
        File tmp = new File(to.getPath() + ".tmp");
        File[] old = tmp.listFiles();
        if (old != null) {
            for (File f : old) {
                f.delete();
            }
        }
        tmp.mkdirs();
        ZipInputStream z = new ZipInputStream(new FileInputStream(zip));
        try {
            byte[] buf = new byte[1 << 16];
            for (ZipEntry e = z.getNextEntry(); e != null; e = z.getNextEntry()) {
                String name = new File(e.getName()).getName();
                if (e.isDirectory() || name.length() == 0) {
                    continue;
                }
                OutputStream out = new FileOutputStream(new File(tmp, name));
                for (int n; (n = z.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                }
                out.close();
            }
        } finally {
            z.close();
        }
        new FileOutputStream(new File(tmp, "whole")).close();
        File[] was = to.listFiles();
        if (was != null) {
            for (File f : was) {
                f.delete();
            }
        }
        to.delete();
        if (!tmp.renameTo(to)) {
            throw new IOException("the model could not be put in its place");
        }
    }

    // ------------------------------------------------------------------ the engine

    /** The engine and the model, opened once, the first time a line is asked for. */
    private static void open(Context c) throws Exception {
        if (decoder != null) {
            return;
        }
        if (broken.length() > 0) {
            throw new Exception(broken);
        }
        long t = System.currentTimeMillis();
        File d = dir(c);
        try {
            env = OrtEnvironment.getEnvironment();
            OrtSession.SessionOptions o = new OrtSession.SessionOptions();
            o.setIntraOpNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)));
            encoder = env.createSession(new File(d, ENCODER).getPath(), o);
            decoder = env.createSession(new File(d, DECODER).getPath(), o);
        } catch (Throwable t2) {
            /* An engine that cannot load on this phone will not load the next time either. */
            broken = "the engine does not run on this phone: " + t2.getClass().getSimpleName();
            Trace.note("local: " + broken + ", " + t2.getMessage());
            close();
            throw new Exception(broken);
        }
        cutter = Pieces.read(new FileInputStream(new File(d, CUTTER)));
        JSONObject v = new JSONObject(new String(drain(new FileInputStream(new File(d, WORDS))), "UTF-8"));
        numbers = new HashMap<String, Integer>();
        int most = 0;
        Iterator<String> keys = v.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            int n = v.getInt(k);
            numbers.put(k, n);
            most = Math.max(most, n);
        }
        pieces = new String[most + 1];
        for (Map.Entry<String, Integer> e : numbers.entrySet()) {
            pieces[e.getValue()] = e.getKey();
        }
        Trace.note("local: opened in " + (System.currentTimeMillis() - t) + " ms");
    }

    private static void close() {
        try {
            if (encoder != null) {
                encoder.close();
            }
            if (decoder != null) {
                decoder.close();
            }
        } catch (Throwable none) {
            /* Closing what is already broken. */
        }
        encoder = null;
        decoder = null;
        cutter = null;
        numbers = null;
        pieces = null;
    }

    /** Lines in English, each in Russian; a line that fails comes back as nothing. */
    static synchronized Map<String, String> translate(Context c, List<String> lines) throws Exception {
        open(c);
        Map<String, String> out = new HashMap<String, String>();
        long t = System.currentTimeMillis();
        int words = 0;
        for (String l : lines) {
            String r = line(l);
            if (r.length() > 0) {
                out.put(l, r);
                words += r.length();
            }
        }
        Trace.note("local: " + out.size() + " of " + lines.size() + " lines in "
            + (System.currentTimeMillis() - t) + " ms, " + words + " letters");
        return out;
    }

    /** The cut of a line as the model's numbers, the end mark last. */
    static long[] numbered(Pieces cut, Map<String, Integer> numbers, String text) {
        List<String> ps = cut.cut(text);
        int n = Math.min(ps.size(), MOST_IN);
        long[] ids = new long[n + 1];
        for (int i = 0; i < n; i++) {
            Integer k = numbers.get(ps.get(i));
            ids[i] = k == null ? UNKNOWN : k;
        }
        ids[n] = END;
        return ids;
    }

    private static String line(String text) throws Exception {
        long[] ids = numbered(cutter, numbers, text);
        int n = ids.length;
        long[] ones = new long[n];
        for (int i = 0; i < n; i++) {
            ones[i] = 1;
        }
        OnnxTensor input = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), new long[] {1, n});
        OnnxTensor mask = OnnxTensor.createTensor(env, LongBuffer.wrap(ones), new long[] {1, n});
        OnnxTensor empty = OnnxTensor.createTensor(env, FloatBuffer.allocate(0), new long[] {1, HEADS, 0, HEAD_SIZE});
        OrtSession.Result read = null;
        OrtSession.Result first = null;
        OrtSession.Result last = null;
        List<String> said = new ArrayList<String>();
        try {
            Map<String, OnnxTensor> in = new HashMap<String, OnnxTensor>();
            in.put("input_ids", input);
            in.put("attention_mask", mask);
            read = encoder.run(in);
            OnnxTensor hidden = (OnnxTensor) read.get(0);
            Map<String, OnnxTensor> past = new HashMap<String, OnnxTensor>();
            for (int l = 0; l < LAYERS; l++) {
                past.put("past_key_values." + l + ".decoder.key", empty);
                past.put("past_key_values." + l + ".decoder.value", empty);
                past.put("past_key_values." + l + ".encoder.key", empty);
                past.put("past_key_values." + l + ".encoder.value", empty);
            }
            long word = START;
            boolean cached = false;
            int most = Math.min(511, 2 * n + 16);
            for (int step = 0; step < most; step++) {
                OnnxTensor id = OnnxTensor.createTensor(env, LongBuffer.wrap(new long[] {word}), new long[] {1, 1});
                OnnxTensor branch = OnnxTensor.createTensor(env, new boolean[] {cached});
                Map<String, OnnxTensor> feed = new HashMap<String, OnnxTensor>(past);
                feed.put("encoder_attention_mask", mask);
                feed.put("input_ids", id);
                feed.put("encoder_hidden_states", hidden);
                feed.put("use_cache_branch", branch);
                OrtSession.Result r;
                try {
                    r = decoder.run(feed);
                } finally {
                    id.close();
                    branch.close();
                }
                FloatBuffer scores = ((OnnxTensor) r.get(0)).getFloatBuffer();
                int best = END;
                float top = Float.NEGATIVE_INFINITY;
                int size = scores.remaining();
                for (int k = 0; k < size; k++) {
                    float s = scores.get(k);
                    if (k != START && s > top) {
                        top = s;
                        best = k;
                    }
                }
                for (Map.Entry<String, OnnxValue> e : r) {
                    String name = e.getKey();
                    if (!name.startsWith("present.")) {
                        continue;
                    }
                    /* The encoder's side is filled once, by the first step, and kept; the decoder's side grows each step. */
                    if (!cached || name.contains(".decoder.")) {
                        past.put("past_key_values." + name.substring("present.".length()), (OnnxTensor) e.getValue());
                    }
                }
                if (!cached) {
                    first = r;
                } else if (last != first) {
                    last.close();
                }
                last = r;
                cached = true;
                if (best == END) {
                    break;
                }
                said.add(best < pieces.length && pieces[best] != null ? pieces[best] : "");
                word = best;
            }
        } finally {
            if (last != null && last != first) {
                last.close();
            }
            if (first != null) {
                first.close();
            }
            if (read != null) {
                read.close();
            }
            input.close();
            mask.close();
            empty.close();
        }
        return Pieces.join(said);
    }

    // ------------------------------------------------------------------ small things

    private static String sum(File f) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        InputStream in = new FileInputStream(f);
        byte[] buf = new byte[1 << 16];
        for (int n; (n = in.read(buf)) > 0; ) {
            d.update(buf, 0, n);
        }
        in.close();
        return hex(d.digest());
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) {
            s.append(String.format("%02x", x & 0xff));
        }
        return s.toString();
    }

    private static byte[] drain(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[1 << 16];
        for (int n; (n = in.read(buf)) > 0; ) {
            out.write(buf, 0, n);
        }
        in.close();
        return out.toByteArray();
    }
}
