package io.github.shumtugle.magpie;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;

/**
 * The one way out to the network. Every request goes through here, so every
 * one introduces itself the same way, gives up after the same wait, and is
 * capped at the same size; and every one leaves a line in the journal when it
 * fails, with the host and the answer, so a source that stopped answering is
 * found by reading, not by guessing.
 */
final class Net {

    private static final int MOST_BYTES = 6 * 1024 * 1024;

    private Net() {
    }

    /** An answer as it came: its bytes, what the header said they are, and where it came from in the end. */
    static final class Got {
        byte[] bytes = new byte[0];
        String type = "";
        String address = "";
        int code;

        String text() {
            return Feed.text(bytes, type);
        }
    }

    static Got get(String address) throws IOException {
        return call("GET", address, null, null);
    }

    /** No more than the first bytes of an answer: the head of a page, where it names its picture. */
    static Got head(String address, int most) throws IOException {
        return call("GET", address, null, null, most);
    }

    /**
     * A request with a method, headers of its own and a body, for the one
     * service that is written to rather than only read. The answer comes back
     * whatever its code; the caller decides what a refusal means.
     */
    static Got call(String method, String address, Map<String, String> headers, byte[] body) throws IOException {
        return call(method, address, headers, body, MOST_BYTES);
    }

    private static Got call(String method, String address, Map<String, String> headers, byte[] body, int most)
        throws IOException {
        if (address == null || address.length() == 0) {
            throw new IOException("no address");
        }
        String at = address;
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection line = (HttpURLConnection) new URL(at).openConnection();
            line.setConnectTimeout(12000);
            line.setReadTimeout(25000);
            line.setInstanceFollowRedirects(false);
            line.setRequestMethod(method);
            String agent = Ways.get("agent");
            if (agent.length() > 0) {
                line.setRequestProperty("User-Agent", agent);
            }
            line.setRequestProperty("Accept-Language", "ru, en;q=0.8");
            if (headers != null) {
                for (Map.Entry<String, String> h : headers.entrySet()) {
                    line.setRequestProperty(h.getKey(), h.getValue());
                }
            }
            try {
                if (body != null) {
                    line.setDoOutput(true);
                    OutputStream out = line.getOutputStream();
                    out.write(body);
                    out.close();
                }
                int code = line.getResponseCode();
                /* Moves are followed by hand, so a site that moves from one scheme to the other is followed too. */
                if (code >= 300 && code < 400 && body == null) {
                    String to = line.getHeaderField("Location");
                    if (to != null && to.length() > 0) {
                        at = Feed.resolve(at, to);
                        continue;
                    }
                }
                Got g = new Got();
                g.code = code;
                g.type = line.getContentType() == null ? "" : line.getContentType();
                g.address = at;
                InputStream in = code >= 400 ? line.getErrorStream() : line.getInputStream();
                g.bytes = in == null ? new byte[0] : drain(in, most);
                if (code < 200 || code >= 300) {
                    if (body == null) {
                        throw new IOException("answered " + code);
                    }
                }
                return g;
            } finally {
                line.disconnect();
            }
        }
        throw new IOException("moved too many times");
    }

    /** Told of every block a long fetch brings. */
    interface Flow {
        void more(int bytes);
    }

    /**
     * A large file written straight into a stream, not held in memory, its
     * sum taken on the way when a digest is given. Moves are followed as in
     * call; any answer but a plain success is a failure.
     */
    static void save(String address, OutputStream out, java.security.MessageDigest digest, Flow flow) throws IOException {
        String at = address;
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection line = (HttpURLConnection) new URL(at).openConnection();
            line.setConnectTimeout(15000);
            line.setReadTimeout(60000);
            line.setInstanceFollowRedirects(false);
            try {
                int code = line.getResponseCode();
                if (code >= 300 && code < 400) {
                    String to = line.getHeaderField("Location");
                    if (to != null && to.length() > 0) {
                        at = Feed.resolve(at, to);
                        continue;
                    }
                }
                if (code != 200) {
                    throw new IOException("answered " + code);
                }
                InputStream in = line.getInputStream();
                byte[] chunk = new byte[1 << 16];
                for (int got; (got = in.read(chunk)) > 0; ) {
                    out.write(chunk, 0, got);
                    if (digest != null) {
                        digest.update(chunk, 0, got);
                    }
                    if (flow != null) {
                        flow.more(got);
                    }
                }
                in.close();
                return;
            } finally {
                line.disconnect();
            }
        }
        throw new IOException("moved too many times");
    }

    private static byte[] drain(InputStream in, int most) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] chunk = new byte[16384];
        int got;
        while ((got = in.read(chunk)) > 0) {
            all.write(chunk, 0, got);
            if (all.size() > most) {
                break;
            }
        }
        in.close();
        return all.toByteArray();
    }

    /** Why a request failed, in a few words for the journal and the screen. */
    static String why(Throwable t) {
        String m = t.getMessage();
        if (t instanceof java.net.UnknownHostException) {
            return "no network";
        }
        if (t instanceof java.net.SocketTimeoutException) {
            return "no answer in time";
        }
        return m == null || m.length() == 0 ? t.getClass().getSimpleName() : m;
    }
}
