package io.github.shumtugle.magpie;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * The window through which a file made here is handed to another
 * application: a piece as markdown, a document, an archive. Only files in
 * the one folder kept for handing out can be opened through it, only for
 * reading, and only by an application this one has given the link to.
 */
public final class Handout extends ContentProvider {

    static String authority(Context c) {
        return c.getPackageName() + ".handout";
    }

    /** The folder of files made for handing out; emptied of the old ones each time a new one is made. */
    static File dir(Context c) {
        File d = new File(c.getCacheDir(), "handout");
        if (!d.isDirectory() && !d.mkdirs()) {
            Trace.note("handout: no room");
        }
        File[] old = d.listFiles();
        long now = System.currentTimeMillis();
        if (old != null) {
            for (File f : old) {
                if (now - f.lastModified() > 6L * 3600L * 1000L && !f.delete()) {
                    Trace.note("handout: an old file stays");
                }
            }
        }
        return d;
    }

    static Uri uri(Context c, File f) {
        return new Uri.Builder().scheme("content").authority(authority(c)).appendPath(f.getName()).build();
    }

    private File fileOf(Uri uri) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("/") || name.startsWith(".")) {
            throw new FileNotFoundException("not handed out");
        }
        File f = new File(new File(getContext().getCacheDir(), "handout"), name);
        if (!f.exists()) {
            throw new FileNotFoundException("gone");
        }
        return f;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && mode.contains("w")) {
            throw new FileNotFoundException("read only");
        }
        return ParcelFileDescriptor.open(fileOf(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        try {
            File f = fileOf(uri);
            String[] columns = projection != null ? projection
                : new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
            MatrixCursor c = new MatrixCursor(columns, 1);
            Object[] row = new Object[columns.length];
            for (int i = 0; i < columns.length; i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(columns[i])) {
                    row[i] = f.getName();
                } else if (OpenableColumns.SIZE.equals(columns[i])) {
                    row[i] = f.length();
                }
            }
            c.addRow(row);
            return c;
        } catch (FileNotFoundException gone) {
            return null;
        }
    }

    @Override
    public String getType(Uri uri) {
        String n = uri.getLastPathSegment() == null ? "" : uri.getLastPathSegment();
        return n.endsWith(".pdf") ? Export.PDF : n.endsWith(".zip") ? Export.ZIP : Export.MD;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        return 0;
    }
}
