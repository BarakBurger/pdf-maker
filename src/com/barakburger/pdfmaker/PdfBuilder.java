package com.barakburger.pdfmaker;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Turns a list of photos into a one-photo-per-page PDF, on A4 pages. */
final class PdfBuilder {

    /** A4 at 72 points per inch. */
    private static final int A4_SHORT_EDGE = 595;
    private static final int A4_LONG_EDGE = 842;
    private static final int MARGIN = 24;
    private static final int MAX_IMAGE_EDGE = 2200;

    interface Progress {
        void onPage(int page, int total);
    }

    private PdfBuilder() {
    }

    static File build(Context ctx, List<Uri> sources, Progress progress) throws IOException {
        if (sources.isEmpty()) {
            throw new IOException("no pages to write");
        }
        PdfDocument document = new PdfDocument();
        try {
            for (int index = 0; index < sources.size(); index++) {
                progress.onPage(index + 1, sources.size());
                writePage(ctx, document, sources.get(index), index + 1);
            }
            File out = new File(FilesProvider.dir(ctx), fileName());
            OutputStream stream = new FileOutputStream(out);
            try {
                document.writeTo(stream);
            } finally {
                stream.close();
            }
            return out;
        } finally {
            document.close();
        }
    }

    private static void writePage(Context ctx, PdfDocument document, Uri source, int number)
            throws IOException {
        Bitmap photo = Images.decode(ctx, source, MAX_IMAGE_EDGE);
        try {
            boolean landscape = photo.getWidth() > photo.getHeight();
            int pageWidth = landscape ? A4_LONG_EDGE : A4_SHORT_EDGE;
            int pageHeight = landscape ? A4_SHORT_EDGE : A4_LONG_EDGE;

            PdfDocument.Page page = document.startPage(
                    new PdfDocument.PageInfo.Builder(pageWidth, pageHeight, number).create());
            try {
                Canvas canvas = page.getCanvas();
                canvas.drawColor(Color.WHITE);
                Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
                paint.setAntiAlias(true);
                canvas.drawBitmap(photo, null,
                        fit(photo.getWidth(), photo.getHeight(), pageWidth, pageHeight), paint);
            } finally {
                document.finishPage(page);
            }
        } finally {
            photo.recycle();
        }
    }

    /** The largest centred rectangle inside the page margins that keeps the photo's aspect ratio. */
    private static RectF fit(int imageWidth, int imageHeight, int pageWidth, int pageHeight) {
        float boxWidth = pageWidth - 2f * MARGIN;
        float boxHeight = pageHeight - 2f * MARGIN;
        float scale = Math.min(boxWidth / imageWidth, boxHeight / imageHeight);
        float width = imageWidth * scale;
        float height = imageHeight * scale;
        float left = (pageWidth - width) / 2f;
        float top = (pageHeight - height) / 2f;
        return new RectF(left, top, left + width, top + height);
    }

    static String fileName() {
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        return "PDF-Maker-" + stamp + ".pdf";
    }
}
