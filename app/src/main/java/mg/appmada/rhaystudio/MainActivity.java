package mg.appmada.rhaystudio;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int REQUEST_FILE = 4101;
    private static final int REQUEST_MICROPHONE = 4102;
    private static final int REQUEST_STORAGE = 4103;

    private WebView webView;
    private ValueCallback<Uri[]> pendingFileCallback;
    private RhayBridge rhayBridge;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        webView = new WebView(this);
        webView.setBackgroundColor(0xff07111f);
        webView.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setSupportZoom(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.setSafeBrowsingEnabled(true);
        }

        rhayBridge = new RhayBridge(this);
        webView.addJavascriptInterface(rhayBridge, "RhayAndroid");
        webView.addJavascriptInterface(new PermissionBridge(), "android");
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new RhayChromeClient());
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_FILE || pendingFileCallback == null) {
            return;
        }

        Uri[] result = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
        pendingFileCallback.onReceiveValue(result);
        pendingFileCallback = null;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQUEST_MICROPHONE) {
            boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            evaluateJavascript("window.__rhayMicPermission&&window.__rhayMicPermission(" + granted + ")");
        } else if (requestCode == REQUEST_STORAGE) {
            boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            evaluateJavascript("window.__rhayStoragePermission&&window.__rhayStoragePermission(" + granted + ")");
        }
    }

    private void evaluateJavascript(final String script) {
        if (webView != null) {
            webView.post(() -> webView.evaluateJavascript(script, null));
        }
    }

    @Override
    protected void onDestroy() {
        if (rhayBridge != null) {
            rhayBridge.close();
        }
        if (webView != null) {
            webView.removeJavascriptInterface("RhayAndroid");
            webView.removeJavascriptInterface("android");
            webView.destroy();
        }
        super.onDestroy();
    }

    private final class RhayChromeClient extends WebChromeClient {
        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                         FileChooserParams params) {
            if (pendingFileCallback != null) {
                pendingFileCallback.onReceiveValue(null);
            }
            pendingFileCallback = callback;

            Intent intent;
            try {
                intent = params.createIntent();
            } catch (RuntimeException ignored) {
                intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
            }
            intent.addCategory(Intent.CATEGORY_OPENABLE);

            try {
                startActivityForResult(intent, REQUEST_FILE);
                return true;
            } catch (RuntimeException error) {
                pendingFileCallback.onReceiveValue(null);
                pendingFileCallback = null;
                Toast.makeText(MainActivity.this,
                        "Aucun gestionnaire de fichiers disponible", Toast.LENGTH_LONG).show();
                return false;
            }
        }

        @Override
        public void onPermissionRequest(final PermissionRequest request) {
            runOnUiThread(() -> {
                for (String resource : request.getResources()) {
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)
                            && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                            != PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},
                                REQUEST_MICROPHONE);
                        request.deny();
                        return;
                    }
                }
                request.grant(request.getResources());
            });
        }
    }

    public final class PermissionBridge {
        @JavascriptInterface
        public void requestPermission(String permission) {
            requestNamedPermission(permission);
        }

        @JavascriptInterface
        public void requestNamedPermission(String permission) {
            if (permission == null) {
                return;
            }
            String normalized = permission.toLowerCase(Locale.ROOT);
            if (normalized.contains("audio") || normalized.contains("microphone")) {
                runOnUiThread(() -> requestPermissions(
                        new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MICROPHONE));
            } else if (normalized.contains("storage") && Build.VERSION.SDK_INT <= 28) {
                runOnUiThread(() -> requestPermissions(
                        new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_STORAGE));
            }
        }
    }

    public static final class RhayBridge {
        private static final String PREFS = "rhay_studio";
        private static final int[] SAMPLE_RATES = {48000, 44100, 32000, 22050};

        private final Activity activity;
        private final SharedPreferences preferences;
        private final Object micLock = new Object();
        private final Object saveLock = new Object();
        private final ByteArrayOutputStream micQueue = new ByteArrayOutputStream();

        private volatile boolean micRunning;
        private volatile boolean monitorEnabled;
        private volatile float monitorGain = 0.90f;
        private AudioRecord audioRecord;
        private AudioTrack monitorTrack;
        private Thread micThread;
        private int sampleRate = 48000;

        private OutputStream saveStream;
        private Uri saveUri;
        private File saveFile;
        private String exportFolder = "Rhay Studio";

        RhayBridge(Activity activity) {
            this.activity = activity;
            this.preferences = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        }

        @JavascriptInterface
        public String prefGet(String key) {
            return preferences.getString(safeKey(key), "");
        }

        @JavascriptInterface
        public void prefSet(String key, String value) {
            preferences.edit().putString(safeKey(key), value == null ? "" : value).apply();
        }

        @JavascriptInterface
        public boolean micGranted() {
            return activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public void askMic() {
            activity.runOnUiThread(() -> activity.requestPermissions(
                    new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MICROPHONE));
        }

        /**
         * Native direct monitoring switch. This is intentionally independent from WebAudio:
         * the exact PCM bytes read by AudioRecord are sent to AudioTrack in the same native loop.
         */
        @JavascriptInterface
        public void monitorSet(boolean enabled) {
            synchronized (micLock) {
                monitorEnabled = enabled;
                if (!micRunning) {
                    if (!enabled) {
                        stopMonitorTrackLocked();
                    }
                    return;
                }
                if (enabled) {
                    ensureMonitorTrackLocked();
                } else {
                    stopMonitorTrackLocked();
                }
            }
        }

        @JavascriptInterface
        public void monitorGain(float gain) {
            float safe = Math.max(0f, Math.min(1f, gain));
            monitorGain = safe;
            AudioTrack track = monitorTrack;
            if (track != null) {
                try {
                    track.setVolume(safe);
                } catch (RuntimeException ignored) {
                }
            }
        }

        @JavascriptInterface
        public String monitorStatus() {
            AudioTrack track = monitorTrack;
            if (!monitorEnabled) {
                return "off";
            }
            if (track == null) {
                return "pending";
            }
            try {
                return track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING ? "active" : "inactive";
            } catch (RuntimeException ignored) {
                return "inactive";
            }
        }

        @JavascriptInterface
        public String micStart() {
            synchronized (micLock) {
                if (!micGranted()) {
                    askMic();
                    return "ERR:permission_microphone";
                }
                stopMicLocked();

                int bufferSize = 0;
                for (int rate : SAMPLE_RATES) {
                    int candidate = AudioRecord.getMinBufferSize(rate,
                            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                    if (candidate > 0) {
                        sampleRate = rate;
                        bufferSize = Math.max(candidate * 2, 8192);
                        break;
                    }
                }
                if (bufferSize == 0) {
                    return "ERR:microphone_non_disponible";
                }

                try {
                    audioRecord = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                            sampleRate, AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT, bufferSize);
                    if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                        audioRecord.release();
                        audioRecord = null;
                        return "ERR:initialisation_microphone";
                    }
                    micQueue.reset();
                    audioRecord.startRecording();
                    micRunning = true;
                    if (monitorEnabled) {
                        ensureMonitorTrackLocked();
                    }
                    // 10 ms PCM blocks at the active sample rate. The recorder keeps its larger
                    // internal buffer, while the monitor path stays responsive.
                    final int chunkSize = Math.max(640,
                            Math.min(1920, Math.max(1, sampleRate / 100) * 2));
                    micThread = new Thread(() -> readMicrophone(chunkSize), "RhayMicrophone");
                    micThread.setPriority(Thread.MAX_PRIORITY);
                    micThread.start();
                    return "";
                } catch (RuntimeException error) {
                    stopMicLocked();
                    return errorMessage(error);
                }
            }
        }

        private void ensureMonitorTrackLocked() {
            if (!monitorEnabled || monitorTrack != null) {
                return;
            }
            try {
                int minOutput = AudioTrack.getMinBufferSize(sampleRate,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                if (minOutput <= 0) {
                    return;
                }
                int twentyMs = Math.max(1024, (sampleRate / 50) * 2);
                int outputBuffer = Math.max(minOutput, twentyMs);

                AudioFormat format = new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build();
                AudioAttributes attributes = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build();
                AudioTrack.Builder builder = new AudioTrack.Builder()
                        .setAudioAttributes(attributes)
                        .setAudioFormat(format)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .setBufferSizeInBytes(outputBuffer);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY);
                }
                AudioTrack track = builder.build();
                if (track.getState() != AudioTrack.STATE_INITIALIZED) {
                    track.release();
                    return;
                }
                track.setVolume(monitorGain);
                track.play();
                monitorTrack = track;
            } catch (RuntimeException ignored) {
                stopMonitorTrackLocked();
            }
        }

        private void readMicrophone(int chunkSize) {
            byte[] buffer = new byte[chunkSize];
            while (micRunning) {
                AudioRecord recorder = audioRecord;
                if (recorder == null) {
                    break;
                }
                int count;
                try {
                    count = recorder.read(buffer, 0, buffer.length);
                } catch (RuntimeException error) {
                    break;
                }
                if (count > 0) {
                    synchronized (micQueue) {
                        micQueue.write(buffer, 0, count);
                    }
                    if (monitorEnabled) {
                        AudioTrack track = monitorTrack;
                        if (track == null) {
                            synchronized (micLock) {
                                ensureMonitorTrackLocked();
                                track = monitorTrack;
                            }
                        }
                        if (track != null) {
                            try {
                                int offset = 0;
                                while (offset < count && micRunning && monitorEnabled) {
                                    int written = track.write(buffer, offset, count - offset,
                                            AudioTrack.WRITE_BLOCKING);
                                    if (written <= 0) {
                                        break;
                                    }
                                    offset += written;
                                }
                            } catch (RuntimeException ignored) {
                                synchronized (micLock) {
                                    stopMonitorTrackLocked();
                                }
                            }
                        }
                    }
                }
            }
        }

        @JavascriptInterface
        public String micPull() {
            synchronized (micQueue) {
                byte[] bytes = micQueue.toByteArray();
                micQueue.reset();
                return Base64.encodeToString(bytes, Base64.NO_WRAP);
            }
        }

        @JavascriptInterface
        public String micStop() {
            synchronized (micLock) {
                stopMicLocked();
            }
            return micPull();
        }

        @JavascriptInterface
        public int micRate() {
            return sampleRate;
        }

        private void stopMonitorTrackLocked() {
            AudioTrack track = monitorTrack;
            monitorTrack = null;
            if (track != null) {
                try {
                    track.pause();
                } catch (RuntimeException ignored) {
                }
                try {
                    track.flush();
                } catch (RuntimeException ignored) {
                }
                try {
                    track.stop();
                } catch (RuntimeException ignored) {
                }
                try {
                    track.release();
                } catch (RuntimeException ignored) {
                }
            }
        }

        private void stopMicLocked() {
            micRunning = false;
            stopMonitorTrackLocked();
            AudioRecord recorder = audioRecord;
            audioRecord = null;
            if (recorder != null) {
                try {
                    recorder.stop();
                } catch (RuntimeException ignored) {
                }
                recorder.release();
            }
            Thread thread = micThread;
            micThread = null;
            if (thread != null && thread != Thread.currentThread()) {
                try {
                    thread.join(300);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        @JavascriptInterface
        public String setExportFolder(String folder) {
            exportFolder = sanitizeFolder(folder);
            return "";
        }

        @JavascriptInterface
        public String saveStart(String filename, String mimeType) {
            synchronized (saveLock) {
                discardOpenExport();
                String safeName = sanitizeFilename(filename);
                String safeMime = sanitizeMime(mimeType);
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ContentValues values = new ContentValues();
                        values.put(MediaStore.MediaColumns.DISPLAY_NAME, safeName);
                        values.put(MediaStore.MediaColumns.MIME_TYPE, safeMime);
                        values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                                Environment.DIRECTORY_MUSIC + "/" + exportFolder);
                        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                        ContentResolver resolver = activity.getContentResolver();
                        Uri collection = safeMime.startsWith("audio/")
                                ? MediaStore.Audio.Media.getContentUri(
                                        MediaStore.VOLUME_EXTERNAL_PRIMARY)
                                : MediaStore.Files.getContentUri(
                                        MediaStore.VOLUME_EXTERNAL_PRIMARY);
                        saveUri = resolver.insert(collection, values);
                        if (saveUri == null) {
                            return "ERR:creation_export";
                        }
                        saveStream = resolver.openOutputStream(saveUri, "w");
                    } else {
                        if (activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                != PackageManager.PERMISSION_GRANTED) {
                            activity.runOnUiThread(() -> activity.requestPermissions(
                                    new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                                    REQUEST_STORAGE));
                            return "ERR:permission_stockage";
                        }
                        File music = Environment.getExternalStoragePublicDirectory(
                                Environment.DIRECTORY_MUSIC);
                        File directory = new File(music, exportFolder);
                        if (!directory.exists() && !directory.mkdirs()) {
                            return "ERR:dossier_export";
                        }
                        saveFile = new File(directory, safeName);
                        saveStream = new FileOutputStream(saveFile, false);
                    }
                    if (saveStream == null) {
                        discardOpenExport();
                        return "ERR:ouverture_export";
                    }
                    return "";
                } catch (Exception error) {
                    discardOpenExport();
                    return errorMessage(error);
                }
            }
        }

        @JavascriptInterface
        public String saveChunk(String base64) {
            synchronized (saveLock) {
                if (saveStream == null) {
                    return "ERR:aucun_export_ouvert";
                }
                try {
                    byte[] bytes = Base64.decode(base64 == null ? "" : base64, Base64.DEFAULT);
                    saveStream.write(bytes);
                    return "";
                } catch (Exception error) {
                    discardOpenExport();
                    return errorMessage(error);
                }
            }
        }

        @JavascriptInterface
        public String saveEnd() {
            synchronized (saveLock) {
                if (saveStream == null) {
                    return "ERR:aucun_export_ouvert";
                }
                try {
                    saveStream.flush();
                    saveStream.close();
                    saveStream = null;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && saveUri != null) {
                        ContentValues values = new ContentValues();
                        values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                        activity.getContentResolver().update(saveUri, values, null, null);
                    }
                    saveUri = null;
                    saveFile = null;
                    return "";
                } catch (Exception error) {
                    discardOpenExport();
                    return errorMessage(error);
                }
            }
        }

        @JavascriptInterface
        public void copyText(String text) {
            final String content = text == null ? "" : text;
            activity.runOnUiThread(() -> {
                ClipboardManager clipboard = (ClipboardManager)
                        activity.getSystemService(Context.CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(ClipData.newPlainText("Rhay Studio", content));
                Toast.makeText(activity, "Copié", Toast.LENGTH_SHORT).show();
            });
        }

        void close() {
            synchronized (micLock) {
                stopMicLocked();
            }
            synchronized (saveLock) {
                discardOpenExport();
            }
        }

        private void discardOpenExport() {
            if (saveStream != null) {
                try {
                    saveStream.close();
                } catch (IOException ignored) {
                }
                saveStream = null;
            }
            if (saveUri != null) {
                try {
                    activity.getContentResolver().delete(saveUri, null, null);
                } catch (RuntimeException ignored) {
                }
                saveUri = null;
            }
            if (saveFile != null && saveFile.exists()) {
                // A failed partial file is not a valid user export.
                //noinspection ResultOfMethodCallIgnored
                saveFile.delete();
                saveFile = null;
            }
        }

        private static String safeKey(String key) {
            return key == null || key.trim().isEmpty() ? "default" : key;
        }

        private static String sanitizeFilename(String value) {
            String cleaned = value == null ? "export.wav" : value.trim();
            cleaned = cleaned.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
            if (cleaned.isEmpty() || ".".equals(cleaned) || "..".equals(cleaned)) {
                cleaned = "export.wav";
            }
            return cleaned.length() > 120 ? cleaned.substring(0, 120) : cleaned;
        }

        private static String sanitizeFolder(String value) {
            String cleaned = value == null ? "Rhay Studio" : value.trim();
            cleaned = cleaned.replace('\\', '/').replaceAll("/{2,}", "/");
            StringBuilder safe = new StringBuilder();
            for (String part : cleaned.split("/")) {
                String segment = part.trim().replaceAll("[:*?\"<>|\\p{Cntrl}]", "_");
                if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                    continue;
                }
                if (safe.length() > 0) {
                    safe.append('/');
                }
                safe.append(segment);
            }
            cleaned = safe.length() == 0 ? "Rhay Studio" : safe.toString();
            return cleaned.length() > 120 ? cleaned.substring(0, 120) : cleaned;
        }

        private static String sanitizeMime(String value) {
            if (value == null || !value.matches("[a-zA-Z0-9.+-]+/[a-zA-Z0-9.+-]+")) {
                return "application/octet-stream";
            }
            return value;
        }

        private static String errorMessage(Throwable error) {
            String message = error.getMessage();
            if (message == null || message.trim().isEmpty()) {
                message = error.getClass().getSimpleName();
            }
            return "ERR:" + message.replace('\n', ' ').replace('\r', ' ');
        }
    }
}
