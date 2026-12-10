package com.cmein.pdfmaker;

import android.graphics.Bitmap;

import java.io.File;

/** One photo queued to become one page of the PDF. */
final class Page {

    /** The stored copy of the photo, or null while it is still being added. */
    File file;
    Bitmap thumbnail;
    boolean broken;

    Page() {
    }

    Page(File file) {
        this.file = file;
    }
}
