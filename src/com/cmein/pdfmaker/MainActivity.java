package com.cmein.pdfmaker;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final String TAG = "PdfMaker";
    private static final int REQUEST_GALLERY = 11;
    private static final int REQUEST_CAMERA = 12;
    private static final int REQUEST_SAVE_COPY = 13;
    private static final int THUMBNAIL_EDGE = 400;
    private static final int MAX_FROM_GALLERY = 100;
    private static final String STATE_PENDING_PHOTO = "pendingPhoto";

    private final List<Page> pages = new ArrayList<Page>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService workers = Executors.newFixedThreadPool(2);

    private PageAdapter adapter;
    private TextView subtitle;
    private View emptyState;
    private Button buildButton;
    private Button clearButton;
    private Uri pendingPhoto;
    private File savedPdf;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);

        subtitle = findViewById(R.id.subtitle);
        emptyState = findViewById(R.id.empty);
        buildButton = findViewById(R.id.btn_build);
        clearButton = findViewById(R.id.btn_clear);

        adapter = new PageAdapter(this, pages, new PageAdapter.Listener() {
            @Override
            public void onRemove(int position) {
                removePage(position);
            }
        });

        GridView grid = findViewById(R.id.grid);
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                showPageOptions(position);
            }
        });

        findViewById(R.id.btn_gallery).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickFromGallery();
            }
        });
        findViewById(R.id.btn_camera).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                takePhoto();
            }
        });
        buildButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                buildPdf();
            }
        });
        clearButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmClearAll();
            }
        });

        if (state != null) {
            String photo = state.getString(STATE_PENDING_PHOTO);
            if (photo != null) {
                pendingPhoto = Uri.parse(photo);
            }
        }
        restoreDocument();
        refresh();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        // The document itself lives in the page store, not in this bundle, so that it
        // also survives the process being killed while the app sits in the background.
        if (pendingPhoto != null) {
            out.putString(STATE_PENDING_PHOTO, pendingPhoto.toString());
        }
    }

    /** Brings back the document exactly as it was left, however the app was last closed. */
    private void restoreDocument() {
        List<Page> stored = Pages.restore(this);
        List<File> files = new ArrayList<File>(stored.size());
        for (Page page : stored) {
            files.add(page.file);
        }
        Pages.sweep(this, files);
        for (Page page : stored) {
            pages.add(page);
            loadThumbnail(page);
        }
    }

    private void saveOrder() {
        Pages.save(this, pages);
    }

    private List<File> storedFiles() {
        List<File> files = new ArrayList<File>(pages.size());
        for (Page page : pages) {
            if (page.file != null) {
                files.add(page.file);
            }
        }
        return files;
    }

    @Override
    protected void onDestroy() {
        workers.shutdownNow();
        super.onDestroy();
    }

    // --- adding pages -------------------------------------------------------

    private void pickFromGallery() {
        Intent intent;
        if (Build.VERSION.SDK_INT >= 33) {
            intent = new Intent(MediaStore.ACTION_PICK_IMAGES);
            // Without this the photo picker offers videos too, and a video
            // decodes to nothing and lands as a broken page.
            intent.setType("image/*");
            intent.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX,
                    Math.min(MAX_FROM_GALLERY, MediaStore.getPickImagesMaxLimit()));
        } else {
            intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        }
        start(intent, REQUEST_GALLERY, "No gallery app found on this device.");
    }

    private void takePhoto() {
        File file = new File(FilesProvider.dir(this), "shot-" + System.currentTimeMillis() + ".jpg");
        pendingPhoto = FilesProvider.uriFor(file);
        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        intent.putExtra(MediaStore.EXTRA_OUTPUT, pendingPhoto);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        start(intent, REQUEST_CAMERA, "No camera app found on this device.");
    }

    private void start(Intent intent, int requestCode, String whenMissing) {
        try {
            startActivityForResult(intent, requestCode);
        } catch (ActivityNotFoundException e) {
            toast(whenMissing);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK) {
            if (requestCode == REQUEST_CAMERA) {
                pendingPhoto = null;
            }
            return;
        }
        switch (requestCode) {
            case REQUEST_GALLERY:
                addPhotos(urisFrom(data), null);
                break;
            case REQUEST_CAMERA:
                if (pendingPhoto != null) {
                    // The camera wrote a full-size shot into the shared directory. Once it
                    // has been copied into the page store that original is dead weight.
                    File shot = new File(FilesProvider.dir(this), pendingPhoto.getLastPathSegment());
                    addPhotos(java.util.Collections.singletonList(pendingPhoto), shot);
                    pendingPhoto = null;
                }
                break;
            case REQUEST_SAVE_COPY:
                if (data != null && data.getData() != null) {
                    saveCopyTo(data.getData());
                }
                break;
            default:
                break;
        }
    }

    private List<Uri> urisFrom(Intent data) {
        List<Uri> uris = new ArrayList<Uri>();
        if (data == null) {
            return uris;
        }
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null) {
                    uris.add(uri);
                }
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        return uris;
    }

    /**
     * Each photo gets a cell straight away and is copied into the page store in the
     * background, so a long selection fills in one by one instead of freezing the grid.
     */
    private void addPhotos(List<Uri> sources, File discardAfter) {
        if (sources.isEmpty()) {
            return;
        }
        int skipped = 0;
        int added = 0;
        for (Uri source : sources) {
            if (alreadyInDocument(source.toString())) {
                skipped++;
                continue;
            }
            Page page = new Page();
            page.source = source.toString();
            pages.add(page);
            importPhoto(page, source, discardAfter);
            added++;
        }
        if (added == 0 && discardAfter != null && discardAfter.isFile()
                && !discardAfter.delete()) {
            // Nothing was imported, so no worker will clean this up.
            Log.w(TAG, "could not delete " + discardAfter);
        }
        if (skipped > 0) {
            toast(skipped == 1
                    ? "That photo is already in the document."
                    : skipped + " of those photos are already in the document.");
        }
        refresh();
    }

    /**
     * A photo picked a second time used to land as another page with no notice, and a
     * doubled page is easy to miss in the grid. The picker can hand out a different URI
     * for the same photo in a later session, so this catches the repeat it can see and
     * does not claim to catch every one.
     */
    private boolean alreadyInDocument(String source) {
        for (Page page : pages) {
            if (source.equals(page.source)) {
                return true;
            }
        }
        return false;
    }

    private void importPhoto(final Page page, final Uri source, final File discardAfter) {
        workers.execute(new Runnable() {
            @Override
            public void run() {
                File stored = null;
                Bitmap thumbnail = null;
                try {
                    stored = Pages.importPhoto(MainActivity.this, source);
                    thumbnail = Images.decode(
                            MainActivity.this, Uri.fromFile(stored), THUMBNAIL_EDGE);
                } catch (IOException | RuntimeException e) {
                    Log.w(TAG, "could not add " + source, e);
                } finally {
                    if (discardAfter != null && discardAfter.isFile() && !discardAfter.delete()) {
                        Log.w(TAG, "could not delete " + discardAfter);
                    }
                }
                final File file = stored;
                final Bitmap loaded = thumbnail;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        page.file = file;
                        page.thumbnail = loaded;
                        page.broken = file == null;
                        saveOrder();
                        refresh();
                    }
                });
            }
        });
    }

    private void loadThumbnail(final Page page) {
        workers.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap thumbnail = null;
                try {
                    thumbnail = Images.decode(
                            MainActivity.this, Uri.fromFile(page.file), THUMBNAIL_EDGE);
                } catch (IOException | RuntimeException e) {
                    Log.w(TAG, "thumbnail failed for " + page.file, e);
                }
                final Bitmap loaded = thumbnail;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        page.thumbnail = loaded;
                        page.broken = loaded == null;
                        adapter.notifyDataSetChanged();
                    }
                });
            }
        });
    }

    // --- reordering ---------------------------------------------------------

    private void showPageOptions(final int position) {
        final List<String> labels = new ArrayList<String>();
        final List<Integer> moves = new ArrayList<Integer>();
        if (position > 0) {
            labels.add("Move earlier");
            moves.add(-1);
        }
        if (position < pages.size() - 1) {
            labels.add("Move later");
            moves.add(1);
        }
        labels.add("Remove");
        moves.add(0);

        new AlertDialog.Builder(this)
                .setTitle("Page " + (position + 1))
                .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        int move = moves.get(which);
                        if (move == 0) {
                            removePage(position);
                        } else {
                            swapPages(position, position + move);
                        }
                    }
                })
                .show();
    }

    private void swapPages(int from, int to) {
        if (to < 0 || to >= pages.size()) {
            return;
        }
        Page moved = pages.remove(from);
        pages.add(to, moved);
        saveOrder();
        adapter.notifyDataSetChanged();
    }

    private void removePage(int position) {
        if (position < 0 || position >= pages.size()) {
            return;
        }
        Page removed = pages.remove(position);
        if (removed.thumbnail != null) {
            removed.thumbnail.recycle();
        }
        if (removed.file != null && !removed.file.delete()) {
            Log.w(TAG, "could not delete " + removed.file);
        }
        saveOrder();
        refresh();
    }

    /**
     * Starting the next document. Without this the only way to empty the grid is to
     * tap the X on every page in turn, which is a chore after a long document.
     */
    private void confirmClearAll() {
        final int count = pages.size();
        if (count == 0) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Start a new PDF?")
                .setMessage("This removes " + count + (count == 1 ? " page" : " pages")
                        + " from the document. Any PDF you already saved or shared is kept.")
                .setPositiveButton("Clear all", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        clearAll();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void clearAll() {
        for (Page page : pages) {
            if (page.thumbnail != null) {
                page.thumbnail.recycle();
            }
            if (page.file != null && !page.file.delete()) {
                Log.w(TAG, "could not delete " + page.file);
            }
        }
        pages.clear();
        saveOrder();
        refresh();
    }

    private void refresh() {
        adapter.notifyDataSetChanged();
        int count = pages.size();
        subtitle.setText(count == 0
                ? "Add photos to begin"
                : count + (count == 1 ? " page" : " pages") + " ready");
        emptyState.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        clearButton.setVisibility(count == 0 ? View.GONE : View.VISIBLE);
        buildButton.setEnabled(count > 0);
        buildButton.setAlpha(count > 0 ? 1f : 0.5f);
    }

    // --- building -----------------------------------------------------------

    private void buildPdf() {
        if (pages.isEmpty()) {
            return;
        }
        final List<File> sources = storedFiles();
        if (sources.isEmpty()) {
            toast("These pages could not be read.");
            return;
        }
        final Dialog progress = showProgress();
        final TextView message = progress.findViewById(android.R.id.text1);

        workers.execute(new Runnable() {
            @Override
            public void run() {
                File result = null;
                String error = null;
                try {
                    result = PdfBuilder.build(MainActivity.this, sources, new PdfBuilder.Progress() {
                        @Override
                        public void onPage(final int page, final int total) {
                            ui.post(new Runnable() {
                                @Override
                                public void run() {
                                    message.setText("Writing page " + page + " of " + total + "...");
                                }
                            });
                        }
                    });
                } catch (IOException | RuntimeException e) {
                    Log.e(TAG, "build failed", e);
                    error = e.getMessage();
                }
                final File built = result;
                final String failure = error;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        progress.dismiss();
                        if (built != null) {
                            showResult(built, sources.size());
                        } else {
                            toast("Could not create the PDF: " + failure);
                        }
                    }
                });
            }
        });
    }

    private Dialog showProgress() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(24);
        box.setPadding(pad, pad, pad, pad);

        ProgressBar spinner = new ProgressBar(this);
        box.addView(spinner, new LinearLayout.LayoutParams(dp(36), dp(36)));

        TextView message = new TextView(this);
        message.setId(android.R.id.text1);
        message.setText("Preparing...");
        message.setTextSize(16);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = dp(16);
        box.addView(message, params);

        Dialog dialog = new AlertDialog.Builder(this).setView(box).setCancelable(false).create();
        dialog.show();
        return dialog;
    }

    private void showResult(final File pdf, final int count) {
        new AlertDialog.Builder(this)
                .setTitle("PDF ready")
                .setMessage(pdf.getName() + "\n" + count
                        + (count == 1 ? " page" : " pages") + ", " + readableSize(pdf.length()))
                .setPositiveButton("Share", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        share(pdf);
                    }
                })
                .setNeutralButton("Open", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        open(pdf);
                    }
                })
                .setNegativeButton("Save as...", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        saveCopy(pdf);
                    }
                })
                .show();
    }

    // --- sharing ------------------------------------------------------------

    private void share(File pdf) {
        Uri uri = FilesProvider.uriFor(pdf);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("application/pdf");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.putExtra(Intent.EXTRA_SUBJECT, pdf.getName());
        intent.setClipData(ClipData.newRawUri(pdf.getName(), uri));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        start(Intent.createChooser(intent, "Share PDF"), -1, "Nothing here can share a PDF.");
    }

    private void open(File pdf) {
        Uri uri = FilesProvider.uriFor(pdf);
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/pdf");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_ACTIVITY_NEW_TASK);
        start(intent, -1, "No PDF viewer installed.");
    }

    private void saveCopy(File pdf) {
        savedPdf = pdf;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/pdf");
        intent.putExtra(Intent.EXTRA_TITLE, pdf.getName());
        start(intent, REQUEST_SAVE_COPY, "No file manager available to save with.");
    }

    private void saveCopyTo(Uri destination) {
        if (savedPdf == null) {
            return;
        }
        try {
            InputStream in = new FileInputStream(savedPdf);
            try {
                OutputStream out = getContentResolver().openOutputStream(destination);
                if (out == null) {
                    throw new IOException("cannot write to " + destination);
                }
                try {
                    byte[] buffer = new byte[16 * 1024];
                    int read;
                    while ((read = in.read(buffer)) > 0) {
                        out.write(buffer, 0, read);
                    }
                    out.flush();
                } finally {
                    out.close();
                }
            } finally {
                in.close();
            }
            toast("Saved");
        } catch (IOException e) {
            Log.e(TAG, "save failed", e);
            toast("Could not save the file: " + e.getMessage());
        }
    }

    // --- small helpers ------------------------------------------------------

    private static String readableSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return Math.round(bytes / 1024f) + " KB";
        }
        return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
