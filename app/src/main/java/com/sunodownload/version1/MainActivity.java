package com.sunodownload.version1;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaExtractor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    // ==================== КОНФИГУРАЦИЯ ====================
    private static final String DEFAULT_URL =
            "https://suno.com/song/8cb59226-269d-418d-ba38-b5c316f3b032";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Redmi Note 10 Pro) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36";

    private static final String PUBLIC_SUBDIR = "Suno";
    private static final long MAX_COLLECT_TIMEOUT_MS = 120_000L;
    private static final long POLL_INTERVAL_MS = 700L;
    private static final long STALL_WINDOW_MS = 5_000L;
    private static final int MIN_CHUNKS_WHEN_FETCH_FAILED = 10;
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 20_000;

    private static final String BG_DARK = "#0F131A";
    private static final String PANEL_DARK = "#18202C";
    private static final String ACCENT_TEAL = "#1F8A70";
    private static final String ACCENT_AMBER = "#C97A16";
    private static final String TEXT_LIGHT = "#E6EDF3";
    private static final String TEXT_MUTED = "#9FB0C3";
    // ========================================================

    private static final String MSE_HOOK_JS =
            "(function(){"
                    + "if(window.__sunoMseHookInstalled)return;"
                    + "window.__sunoMseHookInstalled=true;"
                    + "const origAppend=SourceBuffer.prototype.appendBuffer;"
                    + "const origRemove=SourceBuffer.prototype.remove;"
                    + "const origAbort=SourceBuffer.prototype.abort;"
                    + "let seq=0;"
                    + "function hasBox(u8,a,b,c,d){"
                    + "  for(let i=0;i+7<u8.byteLength;i++){"
                    + "    if(u8[i+4]===a&&u8[i+5]===b&&u8[i+6]===c&&u8[i+7]===d)return true;"
                    + "  }"
                    + "  return false;"
                    + "}"
                    + "function sendBytes(u8,isInit,kind){"
                    + "  const chunkSize=131072;"
                    + "  const idx=seq++;"
                    + "  const total=u8.byteLength;"
                    + "  const parts=Math.ceil(total/chunkSize);"
                    + "  for(let p=0,off=0;off<total;p++,off+=chunkSize){"
                    + "    const slice=u8.subarray(off,Math.min(off+chunkSize,total));"
                    + "    let bin='';"
                    + "    for(let i=0;i<slice.length;i+=8192){"
                    + "      bin+=String.fromCharCode.apply(null,slice.subarray(i,i+8192));"
                    + "    }"
                    + "    if(window.SunoBridge&&window.SunoBridge.onMseChunk){"
                    + "      window.SunoBridge.onMseChunk(idx,p,parts,total,isInit?1:0,kind,btoa(bin));"
                    + "    }"
                    + "  }"
                    + "}"
                    + "SourceBuffer.prototype.remove=function(s,e){"
                    + "  if(window.SunoBridge&&window.SunoBridge.onMseEvent)window.SunoBridge.onMseEvent('remove '+s+'-'+e);"
                    + "  return origRemove.apply(this,arguments);"
                    + "};"
                    + "SourceBuffer.prototype.abort=function(){"
                    + "  if(window.SunoBridge&&window.SunoBridge.onMseEvent)window.SunoBridge.onMseEvent('abort');"
                    + "  return origAbort.apply(this,arguments);"
                    + "};"
                    + "SourceBuffer.prototype.appendBuffer=function(data){"
                    + "  try{"
                    + "    let u8=null;"
                    + "    if(data instanceof ArrayBuffer)u8=new Uint8Array(data);"
                    + "    else if(ArrayBuffer.isView(data))u8=new Uint8Array(data.buffer,data.byteOffset,data.byteLength);"
                    + "    if(u8&&u8.byteLength>0){"
                    + "      const isInit=(u8.byteLength>=8&&u8[4]===0x66&&u8[5]===0x74&&u8[6]===0x79&&u8[7]===0x70);"
                    + "      const kind=isInit?'ftyp':(hasBox(u8,0x6d,0x6f,0x6f,0x66)?'moof':'raw');"
                    + "      sendBytes(u8,isInit,kind);"
                    + "    }"
                    + "  }catch(e){"
                    + "    if(window.SunoBridge&&window.SunoBridge.onMseError)window.SunoBridge.onMseError(String(e));"
                    + "  }"
                    + "  return origAppend.apply(this,arguments);"
                    + "};"
                    + "})();";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioExecutor = Executors.newCachedThreadPool();

    private EditText urlInput;
    private TextView statusView;
    private TextView logView;
    private WebView webView;

    private final CaptureSession currentSession = new CaptureSession();
    private final AtomicBoolean collectInProgress = new AtomicBoolean(false);

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        setupWebView();

        urlInput.setText(DEFAULT_URL);
        currentSession.reset(extractContentId(DEFAULT_URL));
        loadTargetUrl(DEFAULT_URL);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor(BG_DARK));
        root.setPadding(24, 24, 24, 24);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setTextColor(Color.parseColor(TEXT_LIGHT));
        urlInput.setHintTextColor(Color.parseColor(TEXT_MUTED));
        urlInput.setHint("URL трека Suno");
        urlInput.setBackground(makeCardDrawable(PANEL_DARK, 16));
        urlInput.setPadding(24, 18, 24, 18);
        LinearLayout.LayoutParams inputParams =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        inputParams.rightMargin = 12;
        topBar.addView(urlInput, inputParams);

        Button btnOpen = makeButton("Открыть", ACCENT_TEAL);
        btnOpen.setOnClickListener(v -> {
            String u = urlInput.getText().toString().trim();
            if (!u.isEmpty()) {
                currentSession.reset(extractContentId(u));
                loadTargetUrl(u);
            }
        });
        topBar.addView(btnOpen);

        Button btnAssemble = makeButton("Собрать", ACCENT_AMBER);
        btnAssemble.setOnClickListener(v -> startFullCollectionAndAssemble());
        LinearLayout.LayoutParams assembleParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        assembleParams.leftMargin = 10;
        topBar.addView(btnAssemble, assembleParams);

        root.addView(topBar);

        statusView = new TextView(this);
        statusView.setTextColor(Color.parseColor(TEXT_LIGHT));
        statusView.setTextSize(13f);
        statusView.setPadding(0, 14, 0, 8);
        statusView.setText("Статус: ожидание");
        root.addView(statusView);

        webView = new WebView(this);
        LinearLayout.LayoutParams webParams =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.3f);
        root.addView(webView, webParams);

        ScrollView logScroll = new ScrollView(this);
        logScroll.setBackground(makeCardDrawable(PANEL_DARK, 16));
        logScroll.setPadding(16, 12, 16, 12);
        LinearLayout.LayoutParams logParams =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.7f);
        logParams.topMargin = 12;
        root.addView(logScroll, logParams);

        logView = new TextView(this);
        logView.setTextColor(Color.parseColor(TEXT_MUTED));
        logView.setTextSize(11.5f);
        logScroll.addView(logView);

        setContentView(root);
    }

    private Button makeButton(String text, String hexColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor(TEXT_LIGHT));
        b.setBackground(makeCardDrawable(hexColor, 16));
        b.setPadding(26, 18, 26, 18);
        return b;
    }

    private GradientDrawable makeCardDrawable(String hexColor, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.parseColor(hexColor));
        d.setCornerRadius(radiusPx);
        return d;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setUserAgentString(USER_AGENT);

        webView.addJavascriptInterface(new SunoBridge(), "SunoBridge");

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
                String msg = consoleMessage.message();
                if (msg != null && (msg.contains("Failed to fetch") || msg.contains("streaming error"))) {
                    currentSession.swFetchFailed.set(true);
                }
                appendLog("JS: " + msg);
                return super.onConsoleMessage(consoleMessage);
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleUrlOverride(view, request.getUrl().toString());
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrlOverride(view, url);
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                    String id = extractContentId(url);
                    if (id != null && !id.equals(currentSession.contentId)) {
                        currentSession.reset(id);
                    }
                    injectMseHook(view);
                }
            }

            @Override
            public void onLoadResource(WebView view, String url) {
                super.onLoadResource(view, url);
                if (url.contains("_sw-mango/manifest.m3u8")) {
                    currentSession.parseManifestUrl(url);
                } else if (url.contains("image_large_") || url.contains("/image_")) {
                    currentSession.coverUrl = url;
                }
                injectMseHook(view);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                injectMseHook(view);
                probeAudio(view, false);
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (url.contains("_sw-mango/manifest.m3u8")) {
                    currentSession.parseManifestUrl(url);
                }
                return super.shouldInterceptRequest(view, request);
            }
        });
    }

    private boolean handleUrlOverride(WebView view, String url) {
        if (url == null) return true;
        if (url.startsWith("http://") || url.startsWith("https://")) {
            return false;
        }
        appendLog("Blocked scheme: " + url);
        String fallback = extractFallbackHttpsUrl(url);
        if (fallback != null) {
            appendLog("Redirect back to: " + fallback);
            view.loadUrl(fallback);
        } else if (currentSession.contentId != null) {
            String songUrl = "https://suno.com/song/" + currentSession.contentId;
            appendLog("Fallback song URL: " + songUrl);
            view.loadUrl(songUrl);
        }
        return true;
    }

    private String extractFallbackHttpsUrl(String url) {
        try {
            Matcher m = Pattern.compile("(?:_ddl|_dl)=([^&]+)").matcher(url);
            if (m.find()) {
                String decoded = URLDecoder.decode(m.group(1), "UTF-8");
                decoded = decoded.replaceFirst("^suno://", "https://");
                if (decoded.startsWith("https://") || decoded.startsWith("http://")) {
                    return decoded;
                }
            }
            Uri uri = Uri.parse(url);
            for (String key : new String[]{"_ddl", "_dl", "url", "redirect"}) {
                String val = uri.getQueryParameter(key);
                if (val != null) {
                    val = val.replaceFirst("^suno://", "https://");
                    if (val.startsWith("https://") || val.startsWith("http://")) {
                        return val;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void probeAudio(WebView view, boolean tryPlayIfReady) {
        if (view == null) return;
        String playSnippet = tryPlayIfReady
                ? "if(a.readyState>=2&&a.paused){a.play().catch(e=>console.log('PLAY_ERR:'+e));}"
                : "";
        view.evaluateJavascript(
                "(function(){"
                        + "const a=document.querySelector('audio');"
                        + "if(!a){console.log('AUDIO_PROBE: none');return;}"
                        + "a.muted=false;"
                        + "console.log('AUDIO_PROBE t='+a.currentTime.toFixed(1)+'/'+a.duration+' net='+a.networkState+' ready='+a.readyState+' err='+(a.error?a.error.code:0));"
                        + playSnippet
                        + "})();",
                null
        );
    }

    private void injectMseHook(WebView view) {
        if (view == null) return;
        view.evaluateJavascript(MSE_HOOK_JS, null);
    }

    private void loadTargetUrl(String url) {
        setStatus("Загрузка страницы...");
        appendLog("Открытие: " + url);
        webView.loadUrl(url);
    }

    private void startFullCollectionAndAssemble() {
        if (!collectInProgress.compareAndSet(false, true)) {
            appendLog("Сборка уже выполняется.");
            return;
        }

        final long startMs = System.currentTimeMillis();
        setStatus("Сбор MSE-сегментов...");
        appendLog("Старт сбора для ID=" + currentSession.contentId
                + ", ожидаемо сегментов=" + currentSession.expectedSegmentCount.get());

        ioExecutor.execute(() -> {
            try {
                while (true) {
                    long elapsed = System.currentTimeMillis() - startMs;
                    int expected = currentSession.expectedSegmentCount.get();
                    int received = currentSession.completedChunksCount();
                    boolean hasInit = currentSession.initBytes != null && currentSession.initBytes.length > 0;

                    boolean enoughByManifest = expected > 0 && hasInit && received >= expected;
                    boolean enoughByHeuristic = expected <= 0 && hasInit && received >= 24
                            && (elapsed > 35_000L && !currentSession.hasRecentChunk(STALL_WINDOW_MS));

                    if (enoughByManifest || enoughByHeuristic) {
                        break;
                    }
                    if (elapsed >= MAX_COLLECT_TIMEOUT_MS) {
                        appendLog("Таймаут ожидания. Собрано чанков: " + received
                                + ", moof=" + currentSession.moofChunks.get()
                                + ", байт=" + currentSession.totalBytes.get());
                        break;
                    }

                    final String progressText = "Сбор: " + received
                            + (expected > 0 ? ("/" + expected) : "")
                            + " (moof=" + currentSession.moofChunks.get() + ")"
                            + (currentSession.swFetchFailed.get() ? " [FETCH_ERR]" : "")
                            + " (" + (elapsed / 1000) + "с)";
                    mainHandler.post(() -> setStatus(progressText));

                    mainHandler.post(() -> {
                        injectMseHook(webView);
                        probeAudio(webView, true);
                    });

                    Thread.sleep(POLL_INTERVAL_MS);
                }

                AssembleResult result = assembleAndValidateCurrentSession();
                if (result.success) {
                    downloadCoverIfAvailable(currentSession.coverUrl, result.outputFile.getParentFile());
                    String publicLocation = publishMp4ToMusicSuno(result.outputFile);
                    mainHandler.post(() -> {
                        setStatus("Готово: " + result.outputFile.getName()
                                + " (" + result.outputFile.length() + " Б)");
                        appendLog("Сохранено: " + result.outputFile.getAbsolutePath()
                                + " [" + result.containerType + ", dur=" + result.durationMs + "ms]");
                        appendLog("Music/Suno: " + publicLocation);
                    });
                } else {
                    mainHandler.post(() -> {
                        setStatus("Неполный/битый поток: " + result.reason);
                        appendLog("СБОРКА ОТКЛОНЕНА: " + result.reason);
                    });
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                mainHandler.post(() -> setStatus("Прервано"));
            } finally {
                collectInProgress.set(false);
            }
        });
    }

    private String publishMp4ToMusicSuno(File sourceMp4) {
        if (sourceMp4 == null || !sourceMp4.exists()) {
            return "ошибка (исходный файл не найден)";
        }

        String displayName = sourceMp4.getName();
        if (!displayName.toLowerCase(Locale.ROOT).endsWith(".mp4")) {
            displayName = displayName + ".mp4";
        }
        String mimeType = "audio/mp4";

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Audio.Media.DISPLAY_NAME, displayName);
            values.put(MediaStore.Audio.Media.MIME_TYPE, mimeType);
            values.put(MediaStore.Audio.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_MUSIC + "/" + PUBLIC_SUBDIR);
            values.put(MediaStore.Audio.Media.IS_PENDING, 1);

            Uri uri = null;
            try {
                uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values);
                if (uri == null) {
                    return "ошибка MediaStore.insert";
                }
                try (InputStream in = new FileInputStream(sourceMp4);
                     OutputStream out = resolver.openOutputStream(uri)) {
                    if (out == null) {
                        resolver.delete(uri, null, null);
                        return "ошибка открытия потока MediaStore";
                    }
                    copyStream(in, out);
                    out.flush();
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.Audio.Media.IS_PENDING, 0);
                resolver.update(uri, done, null, null);
                return uri.toString();
            } catch (Exception e) {
                if (uri != null) {
                    try {
                        resolver.delete(uri, null, null);
                    } catch (Exception ignored) {
                    }
                }
                return "ошибка MediaStore: " + e.getClass().getSimpleName() + ": " + e.getMessage();
            }
        } else {
            @SuppressWarnings("deprecation")
            File publicDir = new File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                    PUBLIC_SUBDIR);
            if (!publicDir.exists() && !publicDir.mkdirs()) {
                return "ошибка создания " + publicDir.getAbsolutePath();
            }
            File dest = new File(publicDir, displayName);
            try (InputStream in = new FileInputStream(sourceMp4);
                 OutputStream out = new FileOutputStream(dest, false)) {
                copyStream(in, out);
                out.flush();
                return dest.getAbsolutePath();
            } catch (IOException e) {
                return "ошибка копирования: " + e.getMessage();
            }
        }
    }

    private void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[16_384];
        int r;
        while ((r = in.read(buf)) != -1) {
            out.write(buf, 0, r);
        }
    }

    private AssembleResult assembleAndValidateCurrentSession() {
        int received = currentSession.completedChunksCount();
        int expected = currentSession.expectedSegmentCount.get();

        if (currentSession.swFetchFailed.get() && received < MIN_CHUNKS_WHEN_FETCH_FAILED) {
            return AssembleResult.fail("SW Failed to fetch, собрано всего " + received + " чанков");
        }
        if (expected > 0 && received < expected) {
            return AssembleResult.fail("Собрано " + received + "/" + expected + " сегментов");
        }

        File outDir = new File(getExternalFilesDir(null), "SunoDownloads");
        if (!outDir.exists() && !outDir.mkdirs()) {
            return AssembleResult.fail("Не удалось создать директорию вывода");
        }

        String id = currentSession.contentId != null ? currentSession.contentId : "unknown";
        File tempFile = new File(outDir, "track_" + id + ".part");
        File finalMp4 = new File(outDir, "track_" + id + ".mp4");

        if (received == 0 && currentSession.initBytes == null) {
            return AssembleResult.fail("Нет перехваченных MSE-буферов");
        }

        try (FileOutputStream fos = new FileOutputStream(tempFile, false)) {
            if (currentSession.initBytes != null && currentSession.initBytes.length > 0) {
                fos.write(currentSession.initBytes);
            }
            TreeMap<Integer, byte[]> ordered = new TreeMap<>(currentSession.chunks);
            for (Map.Entry<Integer, byte[]> entry : ordered.entrySet()) {
                byte[] data = entry.getValue();
                if (data != null && data.length > 0) {
                    fos.write(data);
                }
            }
            fos.flush();
        } catch (IOException e) {
            return AssembleResult.fail("Ошибка записи temp-файла: " + e.getMessage());
        }

        if (!tempFile.exists() || tempFile.length() < 512_000L) {
            return AssembleResult.fail("Файл слишком мал для трека (" + tempFile.length() + " Б)");
        }

        String containerType = detectContainer(tempFile);
        if ("UNKNOWN".equals(containerType)) {
            return AssembleResult.fail("Неизвестный заголовок контейнера");
        }

        int tracksCount = probeTracksCount(tempFile);
        if (tracksCount <= 0 && !"OGG_OPUS".equals(containerType)) {
            return AssembleResult.fail("MediaExtractor не нашёл дорожек в собранном контейнере");
        }

        long durationMs = probeDurationMs(tempFile);
        if (finalMp4.exists() && !finalMp4.delete()) {
            return AssembleResult.fail("Не удалось перезаписать " + finalMp4.getName());
        }
        if (!tempFile.renameTo(finalMp4)) {
            return AssembleResult.fail("Не удалось переименовать temp в финальный файл");
        }

        return AssembleResult.ok(finalMp4, containerType, durationMs);
    }

    private long probeDurationMs(File file) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(file.getAbsolutePath());
            String dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return dur != null ? Long.parseLong(dur) : 0L;
        } catch (Exception e) {
            return 0L;
        } finally {
            try {
                mmr.release();
            } catch (Exception ignored) {
            }
        }
    }

    private String detectContainer(File file) {
        byte[] head = new byte[16];
        try (FileInputStream fis = new FileInputStream(file)) {
            int n = fis.read(head);
            if (n < 8) return "UNKNOWN";
        } catch (IOException e) {
            return "UNKNOWN";
        }

        String box = new String(head, 4, 4, StandardCharsets.US_ASCII);
        if ("ftyp".equals(box) || "moof".equals(box) || "mdat".equals(box) || "styp".equals(box)) {
            return "ISOBMFF_" + box;
        }
        if (head[0] == 'O' && head[1] == 'g' && head[2] == 'g' && head[3] == 'S') {
            return "OGG_OPUS";
        }
        return "UNKNOWN";
    }

    private int probeTracksCount(File file) {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(file.getAbsolutePath());
            return extractor.getTrackCount();
        } catch (Exception e) {
            return -1;
        } finally {
            extractor.release();
        }
    }

    private void downloadCoverIfAvailable(String coverUrl, File outDir) {
        if (coverUrl == null || coverUrl.isEmpty() || outDir == null) return;
        HttpURLConnection conn = null;
        try {
            URL url = new URL(coverUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            if (conn.getResponseCode() == HttpURLConnection.HTTP_OK) {
                String id = currentSession.contentId != null ? currentSession.contentId : "cover";
                File coverFile = new File(outDir, "cover_" + id + ".jpg");
                try (InputStream in = conn.getInputStream();
                     FileOutputStream out = new FileOutputStream(coverFile)) {
                    copyStream(in, out);
                }
                appendLog("Обложка сохранена: " + coverFile.getName());
            }
        } catch (Exception ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private String extractContentId(String url) {
        if (url == null) return null;
        Matcher m = Pattern.compile(
                "([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})")
                .matcher(url);
        return m.find() ? m.group(1).toLowerCase(Locale.ROOT) : null;
    }

    private void setStatus(String text) {
        statusView.setText("Статус: " + text);
    }

    private void appendLog(String line) {
        mainHandler.post(() -> {
            String prev = logView.getText().toString();
            String next = prev.isEmpty() ? line : (prev + "\n" + line);
            if (next.length() > 12_000) {
                next = next.substring(next.length() - 12_000);
            }
            logView.setText(next);
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ioExecutor.shutdownNow();
        if (webView != null) {
            webView.destroy();
        }
    }

    // ==================== JS BRIDGE ====================
    public final class SunoBridge {

        @JavascriptInterface
        public void onMseChunk(
                int chunkIdx, int partIdx, int totalParts, int totalLen, int isInit, String kind, String b64) {
            try {
                byte[] decoded = Base64.decode(b64, Base64.DEFAULT);
                currentSession.acceptPart(
                        chunkIdx, partIdx, totalParts, totalLen, isInit == 1, kind, decoded);
            } catch (Exception e) {
                appendLog("Bridge decode err: " + e.getMessage());
            }
        }

        @JavascriptInterface
        public void onMseEvent(String ev) {
            appendLog("MSE: " + ev);
        }

        @JavascriptInterface
        public void onMseError(String err) {
            appendLog("MSE hook err: " + err);
        }
    }

    // ==================== СОСТОЯНИЕ СЕССИИ ====================
    private static final class CaptureSession {
        volatile String contentId;
        volatile String coverUrl;
        volatile double durationSec;
        volatile long lastChunkTimeMs;
        volatile byte[] initBytes;

        final AtomicBoolean swFetchFailed = new AtomicBoolean(false);
        final AtomicInteger expectedSegmentCount = new AtomicInteger(0);
        final AtomicInteger moofChunks = new AtomicInteger(0);
        final AtomicLong totalBytes = new AtomicLong(0);
        final ConcurrentHashMap<Integer, byte[]> chunks = new ConcurrentHashMap<>();
        private final Set<String> seenChunkHashes = ConcurrentHashMap.newKeySet();
        private final ConcurrentHashMap<Integer, PartAssembler> pendingParts = new ConcurrentHashMap<>();

        void reset(String newContentId) {
            this.contentId = newContentId;
            this.coverUrl = null;
            this.durationSec = 0;
            this.lastChunkTimeMs = 0;
            this.initBytes = null;
            this.swFetchFailed.set(false);
            this.expectedSegmentCount.set(0);
            this.moofChunks.set(0);
            this.totalBytes.set(0);
            this.chunks.clear();
            this.seenChunkHashes.clear();
            this.pendingParts.clear();
        }

        void parseManifestUrl(String url) {
            Matcher cid = Pattern.compile("contentId=([0-9a-fA-F-]+)").matcher(url);
            if (cid.find() && this.contentId == null) {
                this.contentId = cid.group(1).toLowerCase(Locale.ROOT);
            }
            Matcher seg = Pattern.compile("(?:x-segment-count|segmentCount|segments)=(\\d+)").matcher(url);
            if (seg.find()) {
                int count = Integer.parseInt(seg.group(1));
                if (count > 0) expectedSegmentCount.set(count);
            }
            Matcher dur = Pattern.compile("(?:x-audio-duration|duration)=([0-9.]+)").matcher(url);
            if (dur.find()) {
                try {
                    this.durationSec = Double.parseDouble(dur.group(1));
                } catch (NumberFormatException ignored) {
                }
            }
        }

        void acceptPart(
                int chunkIdx,
                int partIdx,
                int totalParts,
                int totalLen,
                boolean isInit,
                String kind,
                byte[] partBytes) {
            lastChunkTimeMs = System.currentTimeMillis();
            if (totalParts <= 1) {
                storeCompletedChunk(chunkIdx, isInit, kind, partBytes);
                return;
            }
            PartAssembler asm =
                    pendingParts.computeIfAbsent(chunkIdx, k -> new PartAssembler(totalParts, totalLen));
            asm.put(partIdx, partBytes);
            if (asm.isComplete()) {
                pendingParts.remove(chunkIdx);
                storeCompletedChunk(chunkIdx, isInit, kind, asm.assemble());
            }
        }

        private void storeCompletedChunk(int chunkIdx, boolean isInit, String kind, byte[] data) {
            if (data == null || data.length == 0) return;
            String digest = sha256Hex(data);
            if (!seenChunkHashes.add(digest)) {
                return;
            }
            if (isInit && this.initBytes == null) {
                this.initBytes = data;
                this.totalBytes.addAndGet(data.length);
                return;
            }
            if (chunks.putIfAbsent(chunkIdx, data) == null) {
                this.totalBytes.addAndGet(data.length);
                if ("moof".equals(kind)) {
                    this.moofChunks.incrementAndGet();
                }
            }
        }

        private static String sha256Hex(byte[] data) {
            try {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                byte[] out = md.digest(data);
                StringBuilder sb = new StringBuilder(out.length * 2);
                for (byte b : out) {
                    sb.append(String.format(Locale.ROOT, "%02x", b));
                }
                return sb.toString();
            } catch (Exception e) {
                return Integer.toHexString(data.length);
            }
        }

        int completedChunksCount() {
            return chunks.size();
        }

        boolean hasRecentChunk(long windowMs) {
            return lastChunkTimeMs > 0 && (System.currentTimeMillis() - lastChunkTimeMs) <= windowMs;
        }
    }

    private static final class PartAssembler {
        private final int totalParts;
        private final int expectedTotalLen;
        private final TreeMap<Integer, byte[]> parts = new TreeMap<>();
        private int currentLen = 0;

        PartAssembler(int totalParts, int expectedTotalLen) {
            this.totalParts = totalParts;
            this.expectedTotalLen = expectedTotalLen;
        }

        synchronized void put(int partIdx, byte[] data) {
            if (!parts.containsKey(partIdx) && data != null) {
                parts.put(partIdx, data);
                currentLen += data.length;
            }
        }

        synchronized boolean isComplete() {
            return parts.size() >= totalParts;
        }

        synchronized byte[] assemble() {
            ByteArrayOutputStream baos =
                    new ByteArrayOutputStream(Math.max(currentLen, expectedTotalLen));
            for (byte[] p : parts.values()) {
                baos.write(p, 0, p.length);
            }
            return baos.toByteArray();
        }
    }

    private static final class AssembleResult {
        final boolean success;
        final File outputFile;
        final String containerType;
        final long durationMs;
        final String reason;

        private AssembleResult(
                boolean success, File outputFile, String containerType, long durationMs, String reason) {
            this.success = success;
            this.outputFile = outputFile;
            this.containerType = containerType;
            this.durationMs = durationMs;
            this.reason = reason;
        }

        static AssembleResult ok(File file, String type, long durationMs) {
            return new AssembleResult(true, file, type, durationMs, null);
        }

        static AssembleResult fail(String reason) {
            return new AssembleResult(false, null, null, 0L, reason);
        }
    }
}