package com.galvas.olheiro;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;

/** Entrega somente arquivos da galeria do app para o app que o usuario escolheu ao compartilhar. */
public class MediaProvider extends ContentProvider {
    private File file(Uri u) throws FileNotFoundException {
        String n = u.getLastPathSegment();
        if (n == null || !n.matches("[A-Za-z0-9_.-]+") || n.startsWith(".")) throw new FileNotFoundException();
        File f = new File(new File(getContext().getFilesDir(), "media"), n);
        if (!f.isFile()) throw new FileNotFoundException(n);
        return f;
    }
    @Override public boolean onCreate() { return true; }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public String getType(Uri u) { return MainActivity.mime(String.valueOf(u.getLastPathSegment())); }
    @Override public Cursor query(Uri u, String[] proj, String s, String[] a, String o) {
        String[] cols = proj != null ? proj : new String[]{"_display_name", "_size"};
        MatrixCursor c = new MatrixCursor(cols);
        try {
            File f = file(u);
            Object[] row = new Object[cols.length];
            for (int i = 0; i < cols.length; i++) {
                if ("_display_name".equals(cols[i])) row[i] = f.getName();
                else if ("_size".equals(cols[i])) row[i] = f.length();
                else if ("mime_type".equals(cols[i])) row[i] = getType(u);
            }
            c.addRow(row);
        } catch (FileNotFoundException e) { /* cursor vazio */ }
        return c;
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
