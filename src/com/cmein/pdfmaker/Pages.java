package com.cmein.pdfmaker;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The page store: every photo added to the document is copied into this app's own
 * storage as a page-sized JPEG, and the order is kept in a manifest beside them.
 *
 * <p>Two reasons it is a copy and not the original URI. The photo picker hands out a
 * read grant that is not ours to keep, so after the process is killed the original
 * URI can no longer be opened and the document would come back empty. And the PDF
 * writer embeds these exact JPEG bytes, so the work of decoding and re-encoding is
 * done once, when the photo is added, rather than again on every build.
 */
final class Pages {

    /** Longest edge of a stored page, in pixels. About 170 dpi across an A4 page. */
    static final int MAX_EDGE = 2000;
    /** JPEG quality of a stored page. */
    static final int QUALITY = 82;

    private static final String DIR = "pages";
    private static final String MANIFEST = "order.txt";

    private Pages() {
    }

    static File dir(Context ctx) {
        File d = new File(ctx.getFilesDir(), DIR);
        if (!d.isDirectory() && !d.mkdirs()) {
            throw new IllegalStateException("cannot create " + d);
        }
        return d;
    }

    /** Reads a photo, turns it upright, shrinks it to page size and stores it as a JPEG. */
    static File importPhoto(Context ctx, Uri source) throws IOException {
        Bitmap photo = Images.decode(ctx, source, MAX_EDGE);
        try {
            Bitmap opaque = flatten(photo);
            try {
                File file = new File(dir(ctx), "p-" + System.currentTimeMillis()
                        + "-" + SEQUENCE.getAndIncrement() + ".jpg");
                OutputStream out = new FileOutputStream(file);
                try {
                    if (!opaque.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)) {
                        throw new IOException("could not encode " + source);
                    }
                    out.flush();
                } finally {
                    out.close();
                }
                return file;
            } finally {
                if (opaque != photo) {
                    opaque.recycle();
                }
            }
        } finally {
            photo.recycle();
        }
    }

    /**
     * JPEG has no transparency: a PNG with a see-through background would come out
     * black. Paint it onto white first so it looks the way it did in the picker.
     */
    private static Bitmap flatten(Bitmap photo) {
        if (!photo.hasAlpha()) {
            return photo;
        }
        Bitmap opaque = Bitmap.createBitmap(
                photo.getWidth(), photo.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(opaque);
        canvas.drawColor(Color.WHITE);
        canvas.drawBitmap(photo, 0, 0, null);
        return opaque;
    }

    /**
     * Writes the order of the document, so the next launch can rebuild it.
     *
     * <p>One line per page, the stored file name and then the URI it was added from,
     * separated by a tab. A line written before the source was recorded has the name
     * alone, and still reads correctly.
     */
    static void save(Context ctx, List<Page> pages) {
        File manifest = new File(dir(ctx), MANIFEST);
        try {
            Writer writer = new OutputStreamWriter(new FileOutputStream(manifest), "UTF-8");
            try {
                for (Page page : pages) {
                    if (page.file == null) {
                        continue;
                    }
                    writer.write(page.file.getName());
                    if (page.source != null && !page.source.isEmpty()) {
                        writer.write("\t");
                        writer.write(page.source);
                    }
                    writer.write("\n");
                }
                writer.flush();
            } finally {
                writer.close();
            }
        } catch (IOException e) {
            // The document is still on screen and still buildable; only the next
            // launch loses it. Not worth interrupting the person over.
            android.util.Log.w("PdfMaker", "could not save the page order", e);
        }
    }

    /** The document as it was left, in order. Pages whose file has gone are dropped. */
    static List<Page> restore(Context ctx) {
        List<Page> pages = new ArrayList<Page>();
        File manifest = new File(dir(ctx), MANIFEST);
        if (!manifest.isFile()) {
            return pages;
        }
        try {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(new java.io.FileInputStream(manifest), "UTF-8"));
            try {
                String line;
                while ((line = reader.readLine()) != null) {
                    int tab = line.indexOf('\t');
                    String name = (tab < 0 ? line : line.substring(0, tab)).trim();
                    String source = tab < 0 ? null : line.substring(tab + 1).trim();
                    if (name.isEmpty() || name.contains("/") || name.equals(MANIFEST)) {
                        continue;
                    }
                    File file = new File(dir(ctx), name);
                    if (file.isFile()) {
                        Page page = new Page(file);
                        page.source = source == null || source.isEmpty() ? null : source;
                        pages.add(page);
                    }
                }
            } finally {
                reader.close();
            }
        } catch (IOException e) {
            android.util.Log.w("PdfMaker", "could not read the page order", e);
        }
        return pages;
    }

    /** Deletes stored pages that the document no longer refers to. */
    static void sweep(Context ctx, List<File> keep) {
        File[] stored = dir(ctx).listFiles();
        if (stored == null) {
            return;
        }
        for (File file : stored) {
            if (file.getName().equals(MANIFEST) || keep.contains(file)) {
                continue;
            }
            if (!file.delete()) {
                android.util.Log.w("PdfMaker", "could not delete " + file);
            }
        }
    }

    /** Keeps two photos added inside the same millisecond from colliding. */
    private static final AtomicInteger SEQUENCE = new AtomicInteger();
}
