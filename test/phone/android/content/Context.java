package android.content;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/** The little of a phone the door stands on, for the stand: folders on disk, settings in memory, the tree's assets. */
public class Context {
    public static final int MODE_PRIVATE = 0;
    private final File home;
    private final String assets;
    private final Map<String, SharedPreferences> kept = new HashMap<String, SharedPreferences>();

    public Context(File home, String assets) {
        this.home = home;
        this.assets = assets;
    }

    private File folder(String name) {
        File d = new File(home, name);
        d.mkdirs();
        return d;
    }

    public Context getApplicationContext() { return this; }
    public File getFilesDir() { return folder("files"); }
    public File getCacheDir() { return folder("cache"); }
    public static final String AUDIO_SERVICE = "audio";
    public Object getSystemService(String name) { return null; }
    public Intent registerReceiver(BroadcastReceiver r, IntentFilter f) { return null; }
    public void unregisterReceiver(BroadcastReceiver r) { }
    public String getPackageName() { return "io.github.shumtugle.magpie"; }
    public android.content.res.AssetManager getAssets() { return new android.content.res.AssetManager(assets); }
    public android.content.res.Resources getResources() { return null; }
    public int getColor(int id) { return 0; }

    public synchronized SharedPreferences getSharedPreferences(String name, int mode) {
        SharedPreferences p = kept.get(name);
        if (p == null) {
            p = new Settings();
            kept.put(name, p);
        }
        return p;
    }

    private static final class Settings implements SharedPreferences, SharedPreferences.Editor {
        private final Map<String, Object> all = new java.util.concurrent.ConcurrentHashMap<String, Object>();
        private Object get(String k, Object d) { Object v = all.get(k); return v == null ? d : v; }
        private Editor put(String k, Object v) { if (v == null) all.remove(k); else all.put(k, v); return this; }
        public Map<String, ?> getAll() { return all; }
        public String getString(String k, String d) { return (String) get(k, d); }
        @SuppressWarnings("unchecked")
        public java.util.Set<String> getStringSet(String k, java.util.Set<String> d) { return (java.util.Set<String>) get(k, d); }
        public int getInt(String k, int d) { return (Integer) get(k, d); }
        public long getLong(String k, long d) { return (Long) get(k, d); }
        public float getFloat(String k, float d) { return (Float) get(k, d); }
        public boolean getBoolean(String k, boolean d) { return (Boolean) get(k, d); }
        public boolean contains(String k) { return all.containsKey(k); }
        public Editor edit() { return this; }
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
        public Editor putString(String k, String v) { return put(k, v); }
        public Editor putStringSet(String k, java.util.Set<String> v) { return put(k, v); }
        public Editor putInt(String k, int v) { return put(k, v); }
        public Editor putLong(String k, long v) { return put(k, v); }
        public Editor putFloat(String k, float v) { return put(k, v); }
        public Editor putBoolean(String k, boolean v) { return put(k, v); }
        public Editor remove(String k) { return put(k, null); }
        public Editor clear() { all.clear(); return this; }
        public boolean commit() { return true; }
        public void apply() { }
    }
}
