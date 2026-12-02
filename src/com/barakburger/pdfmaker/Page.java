package com.barakburger.pdfmaker;

import android.graphics.Bitmap;
import android.net.Uri;

/** One photo queued to become one page of the PDF. */
final class Page {

    final Uri source;
    Bitmap thumbnail;
    boolean broken;

    Page(Uri source) {
        this.source = source;
    }
}
