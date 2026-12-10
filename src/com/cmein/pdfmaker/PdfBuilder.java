package com.cmein.pdfmaker;

import android.content.Context;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Turns the stored pages into a one-photo-per-page PDF, on A4 pages.
 *
 * <p>The PDF is written by hand rather than through {@link android.graphics.pdf.PdfDocument}
 * because that one draws the photo onto a canvas, which costs it the JPEG: what lands in
 * the file is every pixel, deflated, and a handful of phone photos came out at tens of
 * megabytes. Here the stored JPEG is embedded as it is, with /DCTDecode, so a page of the
 * PDF weighs what the JPEG weighs.
 */
final class PdfBuilder {

    /** A4 at 72 points per inch. */
    private static final int A4_SHORT_EDGE = 595;
    private static final int A4_LONG_EDGE = 842;
    private static final int MARGIN = 24;

    private static final String ASCII = "ISO-8859-1";

    interface Progress {
        void onPage(int page, int total);
    }

    private PdfBuilder() {
    }

    static File build(Context ctx, List<File> photos, Progress progress) throws IOException {
        if (photos.isEmpty()) {
            throw new IOException("no pages to write");
        }
        File out = new File(FilesProvider.dir(ctx), fileName());
        Counting stream = new Counting(new java.io.BufferedOutputStream(new FileOutputStream(out)));
        try {
            write(stream, photos, progress);
        } finally {
            stream.close();
        }
        return out;
    }

    private static void write(Counting out, List<File> photos, Progress progress)
            throws IOException {
        int count = photos.size();
        // 1 catalog, 2 page tree, 3 document info, then three objects per page.
        int objects = 3 + 3 * count;
        long[] offset = new long[objects + 1];

        // The binary comment on the second line tells anything handling this file
        // that it is not plain text and must not be line-ending converted.
        out.text("%PDF-1.4\n");
        out.bytes(new byte[]{'%', (byte) 0xE2, (byte) 0xE3, (byte) 0xCF, (byte) 0xD3, '\n'});

        offset[1] = out.at();
        out.text("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

        offset[2] = out.at();
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < count; i++) {
            kids.append(pageObject(i)).append(" 0 R ");
        }
        out.text("2 0 obj\n<< /Type /Pages /Kids [" + kids.toString().trim()
                + "] /Count " + count + " >>\nendobj\n");

        offset[3] = out.at();
        out.text("3 0 obj\n<< /Producer (Free PDF Maker) /CreationDate (D:"
                + new SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(new Date())
                + ") >>\nendobj\n");

        for (int i = 0; i < count; i++) {
            progress.onPage(i + 1, count);
            File photo = photos.get(i);
            int[] size = sizeOf(photo);
            boolean landscape = size[0] > size[1];
            int pageWidth = landscape ? A4_LONG_EDGE : A4_SHORT_EDGE;
            int pageHeight = landscape ? A4_SHORT_EDGE : A4_LONG_EDGE;
            float[] box = fit(size[0], size[1], pageWidth, pageHeight);

            int pageObject = pageObject(i);
            int contentObject = pageObject + 1;
            int imageObject = pageObject + 2;

            offset[pageObject] = out.at();
            out.text(pageObject + " 0 obj\n"
                    + "<< /Type /Page /Parent 2 0 R"
                    + " /MediaBox [0 0 " + pageWidth + " " + pageHeight + "]"
                    + " /Resources << /XObject << /Im0 " + imageObject + " 0 R >> >>"
                    + " /Contents " + contentObject + " 0 R >>\nendobj\n");

            // The transform maps the image's own 1x1 unit square onto the box on the page.
            String content = "q\n"
                    + number(box[2]) + " 0 0 " + number(box[3]) + " "
                    + number(box[0]) + " " + number(box[1]) + " cm\n"
                    + "/Im0 Do\n"
                    + "Q\n";
            byte[] contentBytes = content.getBytes(ASCII);
            offset[contentObject] = out.at();
            out.text(contentObject + " 0 obj\n<< /Length " + contentBytes.length + " >>\nstream\n");
            out.bytes(contentBytes);
            out.text("endstream\nendobj\n");

            offset[imageObject] = out.at();
            out.text(imageObject + " 0 obj\n"
                    + "<< /Type /XObject /Subtype /Image"
                    + " /Width " + size[0] + " /Height " + size[1]
                    + " /ColorSpace /DeviceRGB /BitsPerComponent 8"
                    + " /Filter /DCTDecode /Length " + photo.length() + " >>\nstream\n");
            copy(photo, out);
            out.text("\nendstream\nendobj\n");
        }

        long xref = out.at();
        out.text("xref\n0 " + (objects + 1) + "\n");
        out.text("0000000000 65535 f \n");
        for (int i = 1; i <= objects; i++) {
            out.text(String.format(Locale.US, "%010d 00000 n \n", offset[i]));
        }
        out.text("trailer\n<< /Size " + (objects + 1) + " /Root 1 0 R /Info 3 0 R >>\n"
                + "startxref\n" + xref + "\n%%EOF\n");
    }

    private static int pageObject(int index) {
        return 4 + 3 * index;
    }

    private static int[] sizeOf(File photo) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        InputStream in = new FileInputStream(photo);
        try {
            BitmapFactory.decodeStream(in, null, bounds);
        } finally {
            in.close();
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new IOException("unreadable page: " + photo.getName());
        }
        return new int[]{bounds.outWidth, bounds.outHeight};
    }

    private static void copy(File photo, OutputStream out) throws IOException {
        InputStream in = new FileInputStream(photo);
        try {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        } finally {
            in.close();
        }
    }

    /**
     * The largest centred rectangle inside the page margins that keeps the photo's
     * aspect ratio, as {left, bottom, width, height} in PDF coordinates, whose origin
     * is the bottom left corner of the page.
     */
    private static float[] fit(int imageWidth, int imageHeight, int pageWidth, int pageHeight) {
        float boxWidth = pageWidth - 2f * MARGIN;
        float boxHeight = pageHeight - 2f * MARGIN;
        float scale = Math.min(boxWidth / imageWidth, boxHeight / imageHeight);
        float width = imageWidth * scale;
        float height = imageHeight * scale;
        return new float[]{(pageWidth - width) / 2f, (pageHeight - height) / 2f, width, height};
    }

    private static String number(float value) {
        return String.format(Locale.US, "%.3f", value);
    }

    static String fileName() {
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        return "PDF-Maker-" + stamp + ".pdf";
    }

    /** An output stream that remembers how far into the file it is, for the xref table. */
    private static final class Counting extends OutputStream {

        private final OutputStream target;
        private long written;

        Counting(OutputStream target) {
            this.target = target;
        }

        long at() {
            return written;
        }

        void text(String value) throws IOException {
            bytes(value.getBytes(ASCII));
        }

        void bytes(byte[] value) throws IOException {
            target.write(value);
            written += value.length;
        }

        @Override
        public void write(int b) throws IOException {
            target.write(b);
            written++;
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            target.write(b, off, len);
            written += len;
        }

        @Override
        public void flush() throws IOException {
            target.flush();
        }

        @Override
        public void close() throws IOException {
            target.close();
        }
    }
}
