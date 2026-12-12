package com.cmein.pdfmaker;

import android.graphics.Bitmap;

import java.io.File;

/** One photo queued to become one page of the PDF. */
final class Page {

    /** The stored copy of the photo, or null while it is still being added. */
    File file;
    /**
     * The URI this page was added from, kept so the same photo is not added twice.
     * Null for a page restored from a manifest written before this was recorded.
     */
    String source;
    Bitmap thumbnail;
    boolean broken;

    Page() {
    }

    Page(File file) {
        this.file = file;
    }
}
