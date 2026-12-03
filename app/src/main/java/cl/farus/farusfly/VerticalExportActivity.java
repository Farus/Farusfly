package cl.farus.farusfly;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.OptIn;
import androidx.core.content.FileProvider;
import androidx.media3.common.MediaItem;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.Crop;
import androidx.media3.effect.Presentation;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;

/** Post-flight crop of a downloaded Mini 2 video into a portrait 9:16 file. */
@OptIn(markerClass = UnstableApi.class)
public final class VerticalExportActivity extends Activity {
    public static final String EXTRA_VIDEO_URI = "cl.farus.farusfly.VERTICAL_SOURCE_URI";
    private static final int OUTPUT_WIDTH_4K = 2160;
    private static final int OUTPUT_HEIGHT_4K = 3840;
    private static final int OUTPUT_WIDTH_HD = 1080;
    private static final int OUTPUT_HEIGHT_HD = 1920;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Uri sourceUri;
    private ImageView preview;
    private SeekBar cropSeek;
    private TextView status;
    private TextView exportButton;
    private Bitmap previewBitmap;
    private int sourceWidth = 3840;
    private int sourceHeight = 2160;
    private float centerFraction = 0.5f;
    private int outputWidth = OUTPUT_WIDTH_4K;
    private int outputHeight = OUTPUT_HEIGHT_4K;
    private File outputFile;
    private Transformer transformer;
    private boolean exporting;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xFF071018);
        getWindow().setNavigationBarColor(0xFF071018);
        String uri = getIntent().getStringExtra(EXTRA_VIDEO_URI);
        if (uri == null || uri.isEmpty()) {
            finish();
            return;
        }
        sourceUri = Uri.parse(uri);
        buildUi();
        loadPreview();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF071018);
        root.setPadding(dp(18), dp(14), dp(18), dp(14));

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, new android.widget.ScrollView.LayoutParams(-1, -2));

        TextView heading = text("CREAR VIDEO VERTICAL", 19, 0xFFFFFFFF, true);
        heading.setGravity(Gravity.CENTER);
        content.addView(heading, spaced(-1, 0, 0, dp(4)));

        TextView subheading = text("Revisa el encuadre 9:16 antes de exportar", 13, 0xFFA9BBC3, false);
        subheading.setGravity(Gravity.CENTER);
        content.addView(subheading, spaced(-1, 0, 0, dp(12)));

        FrameLayout previewFrame = new FrameLayout(this);
        previewFrame.setBackground(roundRect(0xFF111C24, dp(12), 0xFF73E3C6));
        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.MATRIX);
        previewFrame.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        TextView previewLabel = text("VISTA 9:16", 10, 0xFFFFFFFF, true);
        previewLabel.setGravity(Gravity.CENTER);
        previewLabel.setBackgroundColor(0xAA071018);
        FrameLayout.LayoutParams labelParams = new FrameLayout.LayoutParams(-1, dp(28), Gravity.BOTTOM);
        previewFrame.addView(previewLabel, labelParams);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(dp(216), dp(384));
        previewParams.setMargins(0, dp(4), 0, dp(10));
        content.addView(previewFrame, previewParams);

        TextView adjustLabel = text("ENCUADRE", 11, 0xFF73E3C6, true);
        adjustLabel.setGravity(Gravity.CENTER);
        content.addView(adjustLabel, spaced(-1, 0, 0, dp(2)));

        cropSeek = new SeekBar(this);
        cropSeek.setMax(1000);
        cropSeek.setProgress(500);
        cropSeek.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF73E3C6));
        cropSeek.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFF73E3C6));
        cropSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                centerFraction = progress / 1000f;
                updatePreviewMatrix();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        content.addView(cropSeek, spaced(-1, 0, 0, dp(2)));

        TextView sliderHint = text("Desliza para centrar a la persona o bicicleta", 11, 0xFFA9BBC3, false);
        sliderHint.setGravity(Gravity.CENTER);
        content.addView(sliderHint, spaced(-1, 0, 0, dp(12)));

        TextView cropHint = text("El encuadre elegido queda fijo durante todo el video.", 11, 0xFFA9BBC3, false);
        cropHint.setGravity(Gravity.CENTER);
        content.addView(cropHint, spaced(-1, 0, 0, dp(8)));

        TextView qualityNote = text("El Mini 2 graba 4K horizontal. El archivo vertical será 2160 × 3840, reescalado desde el recorte 9:16. Conserva 30 fps si el original se grabó a 30; no agrega detalle 4K nativo.",
                12, 0xFFE1E8EB, false);
        qualityNote.setGravity(Gravity.CENTER);
        qualityNote.setPadding(dp(10), dp(9), dp(10), dp(9));
        qualityNote.setBackground(roundRect(0xFF14232C, dp(10), 0));
        content.addView(qualityNote, spaced(-1, 0, 0, dp(10)));

        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        status = text("Original 4K DJI · listo para encuadrar", 12, 0xFFA9BBC3, false);
        status.setGravity(Gravity.CENTER);
        root.addView(status, spaced(-1, dp(4), 0, dp(6)));

        exportButton = text("EXPORTAR 9:16 · 4K REESCALADO", 14, 0xFF071018, true);
        exportButton.setGravity(Gravity.CENTER);
        exportButton.setPadding(dp(10), dp(15), dp(10), dp(15));
        exportButton.setBackground(roundRect(0xFF73E3C6, dp(12), 0));
        exportButton.setOnClickListener(view -> {
            if (exporting) cancelExport();
            else startExport(OUTPUT_WIDTH_4K, OUTPUT_HEIGHT_4K);
        });
        root.addView(exportButton, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
    }

    private void loadPreview() {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(this, sourceUri);
            String width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            if (width != null) sourceWidth = Integer.parseInt(width);
            if (height != null) sourceHeight = Integer.parseInt(height);
            if (Build.VERSION.SDK_INT >= 27) {
                previewBitmap = retriever.getScaledFrameAtTime(0,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 960, 540);
            }
            if (previewBitmap == null) {
                Bitmap original = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (original != null) {
                    float scale = Math.min(960f / original.getWidth(), 540f / original.getHeight());
                    previewBitmap = Bitmap.createScaledBitmap(original,
                            Math.max(1, Math.round(original.getWidth() * scale)),
                            Math.max(1, Math.round(original.getHeight() * scale)), true);
                    if (previewBitmap != original) original.recycle();
                }
            }
            if (previewBitmap == null) {
                status.setText("No se pudo generar la vista previa; puedes exportar el video igualmente.");
            } else {
                preview.setImageBitmap(previewBitmap);
                preview.post(this::updatePreviewMatrix);
            }
        } catch (RuntimeException failure) {
            status.setText("No se pudo leer la vista previa. Revisa que el video siga disponible.");
        } finally {
            try { retriever.release(); } catch (IOException | RuntimeException ignored) { }
        }
    }

    private void updatePreviewMatrix() {
        if (preview == null || previewBitmap == null || preview.getWidth() <= 0 || preview.getHeight() <= 0) return;
        float scale = Math.max(preview.getWidth() / (float) previewBitmap.getWidth(),
                preview.getHeight() / (float) previewBitmap.getHeight());
        float renderedWidth = previewBitmap.getWidth() * scale;
        float maxOffset = Math.max(0f, renderedWidth - preview.getWidth());
        Matrix matrix = new Matrix();
        matrix.setScale(scale, scale);
        matrix.postTranslate(-maxOffset * centerFraction, (preview.getHeight() - previewBitmap.getHeight() * scale) / 2f);
        preview.setImageMatrix(matrix);
    }

    private void startExport(int width, int height) {
        if (exporting) return;
        outputWidth = width;
        outputHeight = height;
        File tempDir = new File(getCacheDir(), "vertical-export");
        if (!tempDir.exists() && !tempDir.mkdirs()) {
            status.setText("No se pudo preparar el almacenamiento temporal del teléfono.");
            return;
        }
        outputFile = new File(tempDir, "farusfly_vertical_" + width + "x" + height + ".mp4");
        if (outputFile.exists()) outputFile.delete();
        try {
        float[] rect = VerticalCropMath.toNdc(sourceWidth, sourceHeight, centerFraction);
        Crop crop = new Crop(rect[0], rect[1], rect[2], rect[3]);
        Presentation presentation = Presentation.createForWidthAndHeight(width, height,
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP);
        Effects effects = new Effects(Collections.emptyList(), Arrays.asList(crop, presentation));
        EditedMediaItem editedItem = new EditedMediaItem.Builder(MediaItem.fromUri(sourceUri))
                .setEffects(effects)
                .build();
        exporting = true;
        exportButton.setText("CANCELAR EXPORTACIÓN");
        exportButton.setTextColor(0xFFFFFFFF);
        exportButton.setBackground(roundRect(0xFF8B3438, dp(12), 0));
        cropSeek.setEnabled(false);
        status.setText(String.format(Locale.ROOT, "Preparando video vertical %d × %d…", width, height));
            transformer = new Transformer.Builder(this)
                    .addListener(new Transformer.Listener() {
                        @Override public void onCompleted(Composition composition, ExportResult result) {
                            publishExport();
                        }

                        @Override public void onError(Composition composition, ExportResult result,
                                                      ExportException exception) {
                            handleExportError(exception);
                        }
                    })
                    .build();
            transformer.start(editedItem, outputFile.getAbsolutePath());
            updateProgress();
        } catch (RuntimeException | LinkageError failure) {
            exporting = false;
            if (outputFile != null) outputFile.delete();
            restoreExportButton();
            status.setText("No se pudo iniciar la exportación: " + failure.getClass().getSimpleName());
        }
    }

    private void updateProgress() {
        if (!exporting || transformer == null) return;
        ProgressHolder progress = new ProgressHolder();
        int state = transformer.getProgress(progress);
        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
            status.setText(String.format(Locale.ROOT, "Exportando %d × %d · %d%%",
                    outputWidth, outputHeight, progress.progress));
        } else {
            status.setText(String.format(Locale.ROOT, "Exportando 9:16 · %d × %d…", outputWidth, outputHeight));
        }
        handler.postDelayed(this::updateProgress, 500);
    }

    private void cancelExport() {
        if (transformer != null) {
            try { transformer.cancel(); } catch (RuntimeException ignored) { }
        }
        handler.removeCallbacksAndMessages(null);
        exporting = false;
        if (outputFile != null) outputFile.delete();
        restoreExportButton();
        status.setText("Exportación cancelada. El original 4K sigue guardado.");
    }

    private void handleExportError(ExportException error) {
        exporting = false;
        handler.removeCallbacksAndMessages(null);
        if (outputFile != null) outputFile.delete();
        restoreExportButton();
        String reason = error == null || error.getMessage() == null
                ? "No se pudo procesar el video." : error.getMessage();
        status.setText("Falló la exportación 4K: " + reason);
        if (outputWidth == OUTPUT_WIDTH_4K && !isFinishing()) {
            new AlertDialog.Builder(this)
                    .setTitle("El teléfono no pudo exportar 4K vertical")
                    .setMessage("Puedes conservar el original y probar 1080 × 1920, con menos carga de procesamiento.")
                    .setNegativeButton("CERRAR", null)
                    .setPositiveButton("PROBAR 1080p", (dialog, which) ->
                            startExport(OUTPUT_WIDTH_HD, OUTPUT_HEIGHT_HD))
                    .show();
        }
    }

    private void publishExport() {
        exporting = false;
        handler.removeCallbacksAndMessages(null);
        status.setText("Exportación terminada. Guardando en Galería → FarusFly…");
        new Thread(() -> {
            Uri saved = null;
            String failure = null;
            try {
                if (outputFile == null || !outputFile.isFile() || outputFile.length() == 0) {
                    throw new IOException("El archivo exportado está vacío.");
                }
                saved = saveToGallery(outputFile);
            } catch (IOException | RuntimeException error) {
                failure = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
            }
            Uri result = saved;
            String message = failure;
            runOnUiThread(() -> {
                restoreExportButton();
                if (result == null) {
                    status.setText("No se pudo guardar el video vertical: " + message);
                    return;
                }
                outputFile.delete();
                status.setText("Video vertical guardado en Galería → FarusFly.");
                new AlertDialog.Builder(this)
                        .setTitle("Video vertical listo")
                        .setMessage(outputWidth + " × " + outputHeight + " píxeles. El archivo original DJI permanece intacto.")
                        .setNegativeButton("LISTO", (dialog, which) -> finish())
                        .setPositiveButton("ABRIR VIDEO", (dialog, which) -> openVideo(result))
                        .show();
            });
        }, "FarusFly-vertical-save").start();
    }

    private Uri saveToGallery(File source) throws IOException {
        String name = "FarusFly_vertical_" + outputWidth + "x" + outputHeight + "_" + System.currentTimeMillis() + ".mp4";
        if (Build.VERSION.SDK_INT < 29) {
            File folder = new File(getFilesDir(), "FarusFly");
            if (!folder.exists() && !folder.mkdirs()) throw new IOException("No se pudo crear la carpeta FarusFly.");
            File destination = new File(folder, name);
            copyFile(source, destination);
            return FileProvider.getUriForFile(this, getPackageName() + ".provider", destination);
        }
        ContentResolver resolver = getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME, name);
        values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        values.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/FarusFly");
        values.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("Galería no disponible.");
        boolean published = false;
        try {
            try (FileInputStream input = new FileInputStream(source);
                 OutputStream output = resolver.openOutputStream(uri)) {
                if (output == null) throw new IOException("No se pudo abrir el destino de Galería.");
                byte[] buffer = new byte[128 * 1024];
                for (int count; (count = input.read(buffer)) != -1; ) output.write(buffer, 0, count);
            }
            values.clear();
            values.put(MediaStore.Video.Media.IS_PENDING, 0);
            if (resolver.update(uri, values, null, null) != 1) throw new IOException("No se publicó el video en Galería.");
            published = true;
            return uri;
        } finally {
            if (!published) resolver.delete(uri, null, null);
        }
    }

    private void copyFile(File source, File destination) throws IOException {
        try (FileInputStream input = new FileInputStream(source); FileOutputStream output = new FileOutputStream(destination)) {
            byte[] buffer = new byte[128 * 1024];
            for (int count; (count = input.read(buffer)) != -1; ) output.write(buffer, 0, count);
        }
    }

    private void openVideo(Uri uri) {
        Intent intent = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(intent); }
        catch (RuntimeException noPlayer) { status.setText("El video está disponible en Galería → FarusFly."); }
    }

    private void restoreExportButton() {
        exportButton.setText("EXPORTAR 9:16 · 4K REESCALADO");
        exportButton.setTextColor(0xFF071018);
        exportButton.setBackground(roundRect(0xFF73E3C6, dp(12), 0));
        cropSeek.setEnabled(true);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        return view;
    }

    private android.graphics.drawable.GradientDrawable roundRect(int fill, int radius, int stroke) {
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(radius);
        if (stroke != 0) background.setStroke(dp(1), stroke);
        return background;
    }

    private LinearLayout.LayoutParams spaced(int width, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, -2);
        params.setMargins(0, top, right, bottom);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (exporting && transformer != null) {
            try { transformer.cancel(); } catch (RuntimeException ignored) { }
        }
        if (previewBitmap != null && !previewBitmap.isRecycled()) previewBitmap.recycle();
        super.onDestroy();
    }
}
