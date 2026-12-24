package com.sunodownload.version1;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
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
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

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
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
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
    private static final String DIRECT_CLIP_TEMPLATE =
            "https://d2lwuy8qc234o3.cloudfront.net/1/clip/%s.m4a";
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Redmi Note 10 Pro) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36";

    private static final String PUBLIC_SUBDIR = "Suno";
    private static final String OUTPUT_EXT = ".mp4";
    private static final String OUTPUT_MIME = "audio/mp4";
    private static final boolean ALLOW_ZERO_DUR_EXPORT = false;

    private static final long MAX_COLLECT_TIMEOUT_MS = 120_000L;
    private static final long POLL_INTERVAL_MS = 750L;
    private static final long STALL_WINDOW_MS = 6_000L;
    private static final long MIN_EXPECTED_DURATION_MS = 30_000L;
    private static final long MIN_VALID_FILE_BYTES = 512_000L;
    private static final int MIN_CHUNKS_WHEN_FETCH_FAILED = 10;
    private static final int SHORT_MSE_CHUNK_THRESHOLD = 5;
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final int MAX_LOG_CHARS = 150_000;

    private static final String BG_DARK = "#0F131A";
    private static final String PANEL_DARK = "#18202C";
    private static final String ACCENT_TEAL = "#1F8A70";
    private static final String ACCENT_AMBER = "#C97A16";
    private static final String ACCENT_SLATE = "#33475B";
    private static final String ACCENT_BLUE = "#246EB9";
    private static final String TEXT_LIGHT = "#E6EDF3";
    private static final String TEXT_MUTED = "#9FB0C3";
    // ========================================================

    private static final String HOOK_JS =
            "(function(){"
                    + "if(window.__sunoHooksInstalled)return;"
                    + "window.__sunoHooksInstalled=true;"
                    + "function logEv(m){try{if(window.SunoBridge&&window.SunoBridge.onEvent)window.SunoBridge.onEvent(String(m));}catch(_){}}"
                    + "function interestingUrl(u){"
                    + "  if(!u||typeof u!=='string')return false;"
                    + "  return /\\.m3u8|\\.mp3|\\.m4a|\\.mp4|\\.opus|\\.webm|_sw-mango|audiopipe|cloudfront|cdn.*suno|audio/i.test(u);"
                    + "}"
                    + "function hasBox(u8,a,b,c,d){"
                    + "  for(let i=0;i+7<u8.byteLength;i++){"
                    + "    if(u8[i+4]===a&&u8[i+5]===b&&u8[i+6]===c&&u8[i+7]===d)return true;"
                    + "  }"
                    + "  return false;"
                    + "}"
                    + "function sendBytes(u8,isInit,kind,sbId){"
                    + "  const chunkSize=131072;"
                    + "  const idx=window.__sunoSeq=(window.__sunoSeq||0)+1;"
                    + "  const total=u8.byteLength;"
                    + "  const parts=Math.ceil(total/chunkSize);"
                    + "  for(let p=0,off=0;off<total;p++,off+=chunkSize){"
                    + "    const slice=u8.subarray(off,Math.min(off+chunkSize,total));"
                    + "    let bin='';"
                    + "    for(let i=0;i<slice.length;i+=8192){"
                    + "      bin+=String.fromCharCode.apply(null,slice.subarray(i,i+8192));"
                    + "    }"
                    + "    if(window.SunoBridge&&window.SunoBridge.onMseChunk){"
                    + "      window.SunoBridge.onMseChunk(idx,p,parts,total,isInit?1:0,kind+'#'+sbId,btoa(bin));"
                    + "    }"
                    + "  }"
                    + "}"
                    + "if(window.URL&&URL.createObjectURL){"
                    + "  const origCreate=URL.createObjectURL;"
                    + "  URL.createObjectURL=function(obj){"
                    + "    const res=origCreate.apply(this,arguments);"
                    + "    const t=obj&&obj.constructor?obj.constructor.name:typeof obj;"
                    + "    logEv('createObjectURL type='+t+' -> '+res);"
                    + "    return res;"
                    + "  };"
                    + "}"
                    + "if(window.fetch){"
                    + "  const origFetch=window.fetch;"
                    + "  window.fetch=function(input,init){"
                    + "    const u=(typeof input==='string')?input:(input&&input.url?input.url:'');"
                    + "    if(interestingUrl(u))logEv('FETCH: '+u);"
                    + "    return origFetch.apply(this,arguments);"
                    + "  };"
                    + "}"
                    + "if(window.XMLHttpRequest){"
                    + "  const origOpen=XMLHttpRequest.prototype.open;"
                    + "  XMLHttpRequest.prototype.open=function(method,url){"
                    + "    if(interestingUrl(String(url)))logEv('XHR['+method+']: '+url);"
                    + "    return origOpen.apply(this,arguments);"
                    + "  };"
                    + "}"
                    + "if(window.MediaSource){"
                    + "  const origAddSb=MediaSource.prototype.addSourceBuffer;"
                    + "  const origEnd=MediaSource.prototype.endOfStream;"
                    + "  let sbSeq=0;"
                    + "  MediaSource.prototype.addSourceBuffer=function(mime){"
                    + "    const id=++sbSeq;"
                    + "    logEv('MSE addSourceBuffer#'+id+' mime='+mime);"
                    + "    const sb=origAddSb.apply(this,arguments);"
                    + "    sb.__sunoSbId=id; sb.__sunoMime=mime;"
                    + "    return sb;"
                    + "  };"
                    + "  MediaSource.prototype.endOfStream=function(reason){"
                    + "    logEv('MSE endOfStream reason='+reason);"
                    + "    return origEnd.apply(this,arguments);"
                    + "  };"
                    + "}"
                    + "const origAppend=SourceBuffer.prototype.appendBuffer;"
                    + "const origRemove=SourceBuffer.prototype.remove;"
                    + "const origAbort=SourceBuffer.prototype.abort;"
                    + "SourceBuffer.prototype.remove=function(s,e){"
                    + "  logEv('MSE remove#'+(this.__sunoSbId||0)+' '+s+'-'+e);"
                    + "  return origRemove.apply(this,arguments);"
                    + "};"
                    + "SourceBuffer.prototype.abort=function(){"
                    + "  logEv('MSE abort#'+(this.__sunoSbId||0));"
                    + "  return origAbort.apply(this,arguments);"
                    + "};"
                    + "SourceBuffer.prototype.appendBuffer=function(data){"
                    + "  try{"
                    + "    let u8=null;"
                    + "    if(data instanceof ArrayBuffer)u8=new Uint8Array(data);"
                    + "    else if(ArrayBuffer.isView(data))u8=new Uint8Array(data.buffer,data.byteOffset,data.byteLength);"
                    + "    if(u8&&u8.byteLength>0){"
                    + "      const isInit=(u8.byteLength>=8&&u8[4]===0x66&&u8[5]===0x74&&u8[6]===0x79&&u8[7]===0x70);"
                    + "      const hasMoof=hasBox(u8,0x6d,0x6f,0x6f,0x66);"
                    + "      const hasMdat=hasBox(u8,0x6d,0x64,0x61,0x74);"
                    + "      const kind=isInit?'ftyp':(hasMoof?'moof':(hasMdat?'mdat':'raw'));"
                    + "      const sbId=this.__sunoSbId||0;"
                    + "      sendBytes(u8,isInit,kind,sbId);"
                    + "    }"
                    + "  }catch(e){"
                    + "    if(window.SunoBridge&&window.SunoBridge.onEvent)window.SunoBridge.onEvent('MSE hook err: '+e);"
                    + "  }"
                    + "  return origAppend.apply(this,arguments);"
                    + "};"
                    + "logEv('Hooks installed (MSE + createObjectURL + fetch + XHR)');"
                    + "})();";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioExecutor = Executors.newCachedThreadPool();
    private final StringBuilder fullLogBuffer = new StringBuilder();

    private EditText urlInput;
    private TextView statusView;
    private TextView logView;
    private ScrollView logScroll;
    private WebView webView;

    private final CaptureSession currentSession = new CaptureSession();
    private final AtomicBoolean collectInProgress = new AtomicBoolean(false);
    private final AtomicBoolean directDownloadInProgress = new AtomicBoolean(false);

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
        urlInput.setBackground(makeCardDrawable(PANEL_DARK, 18));
        urlInput.setPadding(24, 18, 24, 18);
        LinearLayout.LayoutParams inputParams =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        inputParams.rightMargin = 12;
        topBar.addView(urlInput, inputParams);

        Button btnOpen = makeButton("Открыть", ACCENT_TEAL);
        btnOpen.setOnClickListener(v -> {
            String u = urlInput.getText().toString().trim();
            if (!u.isEmpty()) {
                String newId = extractContentId(u);
                if (newId == null || !newId.equals(currentSession.contentId)) {
                    currentSession.reset(newId);
                }
                loadTargetUrl(u);
            }
        });
        topBar.addView(btnOpen);

        Button btnDirectMp4 = makeButton("Скачать .mp4", ACCENT_BLUE);
        btnDirectMp4.setOnClickListener(v -> downloadDirectMp4());
        LinearLayout.LayoutParams dlParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlParams.leftMargin = 10;
        topBar.addView(btnDirectMp4, dlParams);

        root.addView(topBar);

        HorizontalScrollView actionBar = new HorizontalScrollView(this);
        actionBar.setHorizontalScrollBarEnabled(false);
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setPadding(0, 10, 0, 4);

        Button btnAssemble = makeButton("Собрать MSE", ACCENT_AMBER);
        btnAssemble.setOnClickListener(v -> startFullCollectionAndAssemble());
        actionRow.addView(btnAssemble);

        Button btnCopyLog = makeButton("Копировать лог", ACCENT_SLATE);
        btnCopyLog.setOnClickListener(v -> copyAndExportLog());
        LinearLayout.LayoutParams copyParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        copyParams.leftMargin = 10;
        actionRow.addView(btnCopyLog, copyParams);

        Button btnClearLog = makeButton("Очистить лог", PANEL_DARK);
        btnClearLog.setOnClickListener(v -> clearLog());
        LinearLayout.LayoutParams clearParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clearParams.leftMargin = 10;
        actionRow.addView(btnClearLog, clearParams);

        Button btnProbe = makeButton("Проба медиа", ACCENT_TEAL);
        btnProbe.setOnClickListener(v -> probeAndPlayAudio(webView));
        LinearLayout.LayoutParams probeParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        probeParams.leftMargin = 10;
        actionRow.addView(btnProbe, probeParams);

        actionBar.addView(actionRow);
        root.addView(actionBar);

        statusView = new TextView(this);
        statusView.setTextColor(Color.parseColor(TEXT_LIGHT));
        statusView.setTextSize(13f);
        statusView.setPadding(0, 12, 0, 8);
        statusView.setText("Статус: ожидание");
        root.addView(statusView);

        webView = new WebView(this);
        LinearLayout.LayoutParams webParams =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.15f);
        root.addView(webView, webParams);

        logScroll = new ScrollView(this);
        logScroll.setBackground(makeCardDrawable(PANEL_DARK, 18));
        logScroll.setPadding(16, 12, 16, 12);
        LinearLayout.LayoutParams logParams =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.85f);
        logParams.topMargin = 12;
        root.addView(logScroll, logParams);

        logView = new TextView(this);
        logView.setTextColor(Color.parseColor(TEXT_MUTED));
        logView.setTextSize(11.5f);
        logView.setTextIsSelectable(true);
        logScroll.addView(logView);

        setContentView(root);
    }

    private Button makeButton(String text, String hexColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor(TEXT_LIGHT));
        b.setBackground(makeCardDrawable(hexColor, 28));
        b.setPadding(26, 16, 26, 16);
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        }

        webView.addJavascriptInterface(new SunoBridge(), "SunoBridge");

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
                String msg = consoleMessage.message();
                if (msg != null && (msg.contains("Failed to fetch") || msg.contains("streaming error"))) {
                    currentSession.swFetchFailed.set(true);
                }
                appendLog("JS[" + consoleMessage.messageLevel() + "]: " + msg);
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
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                appendLog("PageStarted: " + url);
                if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                    String id = extractContentId(url);
                    if (id != null && !id.equals(currentSession.contentId)) {
                        currentSession.reset(id);
                    }
                    injectHooks(view);
                }
            }

            @Override
            public void onLoadResource(WebView view, String url) {
                super.onLoadResource(view, url);
                currentSession.tryCaptureDirectUrlFromRequest(url);
                if (isInterestingMediaUrl(url)) {
                    if (url.contains("_sw-mango/manifest.m3u8") || url.contains(".m3u8")) {
                        currentSession.parseManifestUrl(url);
                    }
                    appendLog("NET_RES: " + url);
                } else if (url.contains("image_large_") || url.contains("/image_")) {
                    currentSession.coverUrl = url;
                }
                injectHooks(view);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                appendLog("PageFinished: " + url);
                injectHooks(view);
                probeAndPlayAudio(view);
            }

            @Override
            public void onReceivedError(
                    WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    appendLog("WebErr code=" + error.getErrorCode()
                            + " main=" + request.isForMainFrame()
                            + " url=" + request.getUrl()
                            + " desc=" + error.getDescription());
                }
            }

            @Override
            public void onReceivedHttpError(
                    WebView view, WebResourceRequest request, WebResourceResponse errorResponse) {
                super.onReceivedHttpError(view, request, errorResponse);
                appendLog("HttpErr " + errorResponse.getStatusCode()
                        + " url=" + request.getUrl());
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                appendLog("RenderProcessGone crashed=" + detail.didCrash());
                return true;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                currentSession.tryCaptureDirectUrlFromRequest(url);
                if (url.contains("_sw-mango/manifest.m3u8") || url.contains(".m3u8")) {
                    currentSession.parseManifestUrl(url);
                }
                if (isInterestingMediaUrl(url)) {
                    appendLog("INTERCEPT: " + url);
                }
                return super.shouldInterceptRequest(view, request);
            }
        });
    }

    private void downloadDirectMp4() {
        if (!directDownloadInProgress.compareAndSet(false, true)) {
            appendLog("Скачивание .mp4 уже идёт.");
            return;
        }

        String typedId = extractContentId(urlInput.getText().toString().trim());
        final String contentId = typedId != null
                ? typedId
                : (currentSession.contentId != null ? currentSession.contentId : "unknown");

        String candidate = currentSession.directAudioUrl;
        if (candidate == null || candidate.isEmpty()) {
            candidate = String.format(Locale.US, DIRECT_CLIP_TEMPLATE, contentId);
        }
        final String downloadUrl = candidate;

        setStatus("Прямая загрузка .mp4...");
        appendLog("Direct DL start: " + downloadUrl);

        ioExecutor.execute(() -> {
            HttpURLConnection conn = null;
            File outDir = getSunoDownloadsDir();
            File tempFile = new File(outDir, "direct_" + contentId + ".part");
            File finalMp4 = new File(outDir, "track_" + contentId + OUTPUT_EXT);

            try {
                URL url = new URL(downloadUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setInstanceFollowRedirects(true);
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                conn.setRequestProperty("User-Agent", USER_AGENT);
                conn.setRequestProperty("Referer", "https://suno.com/");
                conn.setRequestProperty("Accept", "*/*");

                int code = conn.getResponseCode();
                String contentType = conn.getContentType();
                long contentLen = conn.getContentLengthLong();
                appendLog("Direct HTTP " + code + " type=" + contentType + " len=" + contentLen);

                if (code != HttpURLConnection.HTTP_OK) {
                    mainHandler.post(() -> setStatus("Ошибка HTTP " + code));
                    return;
                }

                long written = 0L;
                try (InputStream in = conn.getInputStream();
                     FileOutputStream fos = new FileOutputStream(tempFile, false)) {
                    byte[] buf = new byte[32_768];
                    int r;
                    while ((r = in.read(buf)) != -1) {
                        fos.write(buf, 0, r);
                        written += r;
                    }
                    fos.flush();
                }

                final long finalWritten = written;
                if (finalWritten < MIN_VALID_FILE_BYTES) {
                    appendLog("Direct DL слишком мал: " + finalWritten + " Б");
                    mainHandler.post(() -> setStatus("Файл слишком мал (" + finalWritten + " Б)"));
                    return;
                }

                if (finalMp4.exists() && !finalMp4.delete()) {
                    appendLog("Не удалось перезаписать " + finalMp4.getName());
                    return;
                }
                if (!tempFile.renameTo(finalMp4)) {
                    appendLog("Не удалось переименовать temp в " + finalMp4.getName());
                    return;
                }

                String container = detectContainer(finalMp4);
                int tracks = probeTracksCount(finalMp4);
                long durationMs = probeDurationMs(finalMp4);

                downloadCoverIfAvailable(currentSession.coverUrl, outDir);
                String mediaStoreUri = publishToMusicSuno(finalMp4);
                String logPath = writeLogSnapshotToDisk(outDir);

                mainHandler.post(() -> {
                    setStatus("Готово (.mp4): " + finalMp4.getName() + " (" + durationMs + " мс)");
                    appendLog("Direct OK: " + finalMp4.getAbsolutePath()
                            + " [" + container + ", dur=" + durationMs + "ms, tracks=" + tracks + "]");
                    appendLog("Music/Suno: " + mediaStoreUri);
                    if (logPath != null) appendLog("Лог сохранён: " + logPath);
                    Toast.makeText(
                            MainActivity.this,
                            "Скачано: " + finalMp4.getName(),
                            Toast.LENGTH_SHORT
                    ).show();
                });
            } catch (Exception e) {
                final String errMsg = e.getClass().getSimpleName() + ": " + e.getMessage();
                appendLog("Direct DL err: " + errMsg);
                mainHandler.post(() -> setStatus("Ошибка загрузки: " + errMsg));
            } finally {
                if (conn != null) conn.disconnect();
                if (tempFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    tempFile.delete();
                }
                directDownloadInProgress.set(false);
            }
        });
    }

    private boolean isInterestingMediaUrl(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.contains("sil-100.mp3") || lower.contains("facebook.net") || lower.contains("stripe")) {
            return false;
        }
        return lower.contains(".m3u8")
                || lower.contains(".mp3")
                || lower.contains(".m4a")
                || lower.contains(".mp4")
                || lower.contains(".opus")
                || lower.contains(".webm")
                || lower.contains("_sw-mango")
                || lower.contains("cloudfront.net")
                || lower.contains("audiopipe")
                || (lower.contains("cdn") && lower.contains("suno") && lower.contains("audio"));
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

    private void probeAndPlayAudio(WebView view) {
        if (view == null) return;
        view.evaluateJavascript(
                "(function(){"
                        + "const tags=[...document.querySelectorAll('audio,video')];"
                        + "console.log('MEDIA_COUNT='+tags.length);"
                        + "tags.forEach((el,i)=>{"
                        + "  try{"
                        + "    const src=(el.currentSrc||'');"
                        + "    if(src.includes('sil-')||(el.duration&&el.duration<1)){"
                        + "      console.log('MEDIA_SKIP#'+i+' src='+src);"
                        + "      return;"
                        + "    }"
                        + "    el.muted=false; el.volume=1.0;"
                        + "    const r=[];for(let b=0;b<el.buffered.length;b++)r.push(el.buffered.start(b).toFixed(1)+'-'+el.buffered.end(b).toFixed(1));"
                        + "    console.log('MEDIA#'+i+' tag='+el.tagName+' t='+el.currentTime.toFixed(1)+'/'+el.duration+' net='+el.networkState+' ready='+el.readyState+' paused='+el.paused+' buf=['+r.join(',')+'] src='+src);"
                        + "    if(src.startsWith('blob:')&&el.paused){"
                        + "      el.play().then(()=>console.log('PLAY_OK#'+i)).catch(e=>console.log('PLAY_ERR#'+i+':'+e));"
                        + "    }"
                        + "  }catch(e){console.log('MEDIA_ERR#'+i+':'+e);}"
                        + "});"
                        + "})();",
                null
        );
    }

    private void injectHooks(WebView view) {
        if (view == null) return;
        view.evaluateJavascript(HOOK_JS, null);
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
                int poll = 0;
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
                        appendLog("Таймаут ожидания (" + (MAX_COLLECT_TIMEOUT_MS / 1000)
                                + "с). Чанков: " + received
                                + ", moof=" + currentSession.moofChunks.get()
                                + ", dup=" + currentSession.duplicateChunks.get()
                                + ", байт=" + currentSession.totalBytes.get());
                        break;
                    }

                    final String progressText = "Сбор: " + received
                            + (expected > 0 ? ("/" + expected) : "")
                            + " (moof=" + currentSession.moofChunks.get()
                            + ", dup=" + currentSession.duplicateChunks.get() + ")"
                            + (currentSession.swFetchFailed.get() ? " [FETCH_ERR]" : "")
                            + " (" + (elapsed / 1000) + "с)";
                    mainHandler.post(() -> setStatus(progressText));

                    if ((poll++ % 3) == 0) {
                        mainHandler.post(() -> {
                            injectHooks(webView);
                            probeAndPlayAudio(webView);
                        });
                    }

                    Thread.sleep(POLL_INTERVAL_MS);
                }

                AssembleResult result = assembleAndValidateCurrentSession();
                if (result.success) {
                    downloadCoverIfAvailable(currentSession.coverUrl, result.outputFile.getParentFile());
                    String publicLocation = "пропущено (dur=0ms / ALLOW_ZERO_DUR_EXPORT=false)";
                    if (ALLOW_ZERO_DUR_EXPORT || (result.durationMs > 0 && result.durationMs >= MIN_EXPECTED_DURATION_MS)) {
                        publicLocation = publishToMusicSuno(result.outputFile);
                    }
                    String logFilePath = writeLogSnapshotToDisk(result.outputFile.getParentFile());
                    final String pub = publicLocation;
                    mainHandler.post(() -> {
                        setStatus(result.prefix + ": " + result.outputFile.getName()
                                + " (" + result.durationMs + " мс)");
                        appendLog("Сохранено: " + result.outputFile.getAbsolutePath()
                                + " [" + result.containerType + ", dur=" + result.durationMs + "ms, tracks=" + result.tracksCount + "]");
                        appendLog("Music/Suno: " + pub);
                        if (logFilePath != null) {
                            appendLog("Лог сохранён: " + logFilePath);
                        }
                    });
                } else {
                    String logFilePath = writeLogSnapshotToDisk(getSunoDownloadsDir());
                    mainHandler.post(() -> {
                        setStatus("Неполный/битый поток: " + result.reason);
                        appendLog("СБОРКА ОТКЛОНЕНА: " + result.reason);
                        if (logFilePath != null) {
                            appendLog("Лог сохранён: " + logFilePath);
                        }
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

    private File getSunoDownloadsDir() {
        File outDir = new File(getExternalFilesDir(null), "SunoDownloads");
        if (!outDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            outDir.mkdirs();
        }
        return outDir;
    }

    private String publishToMusicSuno(File sourceMp4) {
        if (sourceMp4 == null || !sourceMp4.exists()) {
            return "ошибка (исходный файл не найден)";
        }

        String baseName = sourceMp4.getName().replaceFirst("\\.[^.]+$", "");
        String displayName = baseName + OUTPUT_EXT;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Audio.Media.DISPLAY_NAME, displayName);
            values.put(MediaStore.Audio.Media.MIME_TYPE, OUTPUT_MIME);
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
        File outDir = getSunoDownloadsDir();
        String id = currentSession.contentId != null ? currentSession.contentId : "unknown";
        File tempFile = new File(outDir, "track_" + id + ".part");

        int received = currentSession.completedChunksCount();
        int expected = currentSession.expectedSegmentCount.get();

        if (currentSession.swFetchFailed.get() && received < MIN_CHUNKS_WHEN_FETCH_FAILED) {
            return AssembleResult.fail("SW Failed to fetch, собрано всего " + received + " чанков");
        }
        if (expected > 0 && received < expected) {
            return AssembleResult.fail("Собрано " + received + "/" + expected + " сегментов");
        }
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

        if (!tempFile.exists() || tempFile.length() < MIN_VALID_FILE_BYTES) {
            return AssembleResult.fail("Файл слишком мал для трека (" + tempFile.length() + " Б)");
        }

        String containerType = detectContainer(tempFile);
        if ("UNKNOWN".equals(containerType)) {
            return AssembleResult.fail("Неизвестный заголовок контейнера");
        }

        int tracksCount = probeTracksCount(tempFile);
        if (tracksCount <= 0) {
            return AssembleResult.fail("MediaExtractor не нашёл дорожек в собранном контейнере");
        }

        long durationMs = probeDurationMs(tempFile);
        boolean shortMse = received <= SHORT_MSE_CHUNK_THRESHOLD;
        boolean shortOrZero = durationMs <= 0 || durationMs < MIN_EXPECTED_DURATION_MS;
        String prefix = shortMse
                ? "MSE_SHORT_DUMP"
                : (shortOrZero ? "ОБРЕЗАННЫЙ/DUR0" : "Готово");
        String outName = ((shortMse || shortOrZero) ? "partial_" : "track_") + id + OUTPUT_EXT;
        File finalMp4 = new File(outDir, outName);

        if (finalMp4.exists() && !finalMp4.delete()) {
            return AssembleResult.fail("Не удалось перезаписать " + finalMp4.getName());
        }
        if (!tempFile.renameTo(finalMp4)) {
            return AssembleResult.fail("Не удалось переименовать temp в финальный файл");
        }

        return AssembleResult.ok(finalMp4, containerType, durationMs, tracksCount, prefix);
    }

    private long probeDurationMs(File file) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(file.getAbsolutePath());
            String dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return dur != null ? Long.parseLong(dur) : -1L;
        } catch (Exception e) {
            return -1L;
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

    private void copyAndExportLog() {
        String text = getFullLogText();
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("SunoLog", text));
        }
        String filePath = writeLogSnapshotToDisk(getSunoDownloadsDir());
        Toast.makeText(
                this,
                filePath != null
                        ? ("Лог скопирован и сохранён: " + new File(filePath).getName())
                        : "Лог скопирован в буфер",
                Toast.LENGTH_SHORT
        ).show();
    }

    private String writeLogSnapshotToDisk(File dir) {
        if (dir == null) return null;
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String id = currentSession.contentId != null ? currentSession.contentId : "session";
        File out = new File(dir, "log_" + id + "_" + stamp + ".txt");
        try (FileOutputStream fos = new FileOutputStream(out, false)) {
            fos.write(getFullLogText().getBytes(StandardCharsets.UTF_8));
            fos.flush();
            return out.getAbsolutePath();
        } catch (IOException e) {
            return null;
        }
    }

    private void clearLog() {
        synchronized (fullLogBuffer) {
            fullLogBuffer.setLength(0);
        }
        mainHandler.post(() -> logView.setText(""));
    }

    private String getFullLogText() {
        synchronized (fullLogBuffer) {
            return fullLogBuffer.toString();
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
        String ts = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(new Date());
        String entry = "[" + ts + "] " + line;
        synchronized (fullLogBuffer) {
            if (fullLogBuffer.length() > 0) fullLogBuffer.append('\n');
            fullLogBuffer.append(entry);
            if (fullLogBuffer.length() > MAX_LOG_CHARS) {
                fullLogBuffer.delete(0, fullLogBuffer.length() - MAX_LOG_CHARS);
            }
        }
        mainHandler.post(() -> {
            String shown = getFullLogText();
            if (shown.length() > 24_000) {
                shown = shown.substring(shown.length() - 24_000);
            }
            logView.setText(shown);
            logScroll.post(() -> logScroll.fullScroll(ScrollView.FOCUS_DOWN));
        });
    }

    private static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(data);
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte b : dig) {
                sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(data.length);
        }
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
        public void onEvent(String ev) {
            if (ev != null && ev.startsWith("FETCH: ")) {
                currentSession.tryCaptureDirectUrlFromRequest(ev.substring(7));
            }
            appendLog(ev);
        }
    }

    // ==================== СОСТОЯНИЕ СЕССИИ ====================
    private static final class CaptureSession {
        volatile String contentId;
        volatile String coverUrl;
        volatile String directAudioUrl;
        volatile double durationSec;
        volatile long lastChunkTimeMs;
        volatile byte[] initBytes;

        final AtomicBoolean swFetchFailed = new AtomicBoolean(false);
        final AtomicInteger expectedSegmentCount = new AtomicInteger(0);
        final AtomicInteger moofChunks = new AtomicInteger(0);
        final AtomicInteger duplicateChunks = new AtomicInteger(0);
        final AtomicLong totalBytes = new AtomicLong(0);
        final ConcurrentHashMap<Integer, byte[]> chunks = new ConcurrentHashMap<>();
        private final ConcurrentHashMap<Integer, PartAssembler> pendingParts = new ConcurrentHashMap<>();
        private final Set<String> seenHashes = new HashSet<>();

        void reset(String newContentId) {
            this.contentId = newContentId;
            this.coverUrl = null;
            this.directAudioUrl = null;
            this.durationSec = 0;
            this.lastChunkTimeMs = 0;
            this.initBytes = null;
            this.swFetchFailed.set(false);
            this.expectedSegmentCount.set(0);
            this.moofChunks.set(0);
            this.duplicateChunks.set(0);
            this.totalBytes.set(0);
            this.chunks.clear();
            this.pendingParts.clear();
            synchronized (seenHashes) {
                seenHashes.clear();
            }
        }

        void tryCaptureDirectUrlFromRequest(String url) {
            if (url == null || url.isEmpty()) return;
            Matcher m = Pattern.compile("[?&]src=([^&]+)").matcher(url);
            if (m.find()) {
                try {
                    String decoded = URLDecoder.decode(m.group(1), "UTF-8");
                    if (decoded.startsWith("https://") || decoded.startsWith("http://")) {
                        this.directAudioUrl = decoded;
                        return;
                    }
                } catch (Exception ignored) {
                }
            }
            if (url.contains("cloudfront.net") && (url.endsWith(".m4a") || url.endsWith(".mp3") || url.contains(".m4a?"))) {
                this.directAudioUrl = url;
            }
        }

        void parseManifestUrl(String url) {
            tryCaptureDirectUrlFromRequest(url);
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
            String hash = sha256Hex(data);
            synchronized (seenHashes) {
                if (!seenHashes.add(hash)) {
                    duplicateChunks.incrementAndGet();
                    return;
                }
            }
            if (isInit && this.initBytes == null) {
                this.initBytes = data;
                this.totalBytes.addAndGet(data.length);
                return;
            }
            if (chunks.putIfAbsent(chunkIdx, data) == null) {
                this.totalBytes.addAndGet(data.length);
                if (kind != null && kind.startsWith("moof")) {
                    this.moofChunks.incrementAndGet();
                }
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
        final int tracksCount;
        final String prefix;
        final String reason;

        private AssembleResult(
                boolean success,
                File outputFile,
                String containerType,
                long durationMs,
                int tracksCount,
                String prefix,
                String reason) {
            this.success = success;
            this.outputFile = outputFile;
            this.containerType = containerType;
            this.durationMs = durationMs;
            this.tracksCount = tracksCount;
            this.prefix = prefix;
            this.reason = reason;
        }

        static AssembleResult ok(
                File file, String type, long durationMs, int tracksCount, String prefix) {
            return new AssembleResult(true, file, type, durationMs, tracksCount, prefix, null);
        }

        static AssembleResult fail(String reason) {
            return new AssembleResult(false, null, null, -1L, 0, null, reason);
        }
    }
}