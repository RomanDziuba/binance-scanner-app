package com.sunodownload.version1;

import java.util.*;
import java.util.regex.*;
import java.io.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Html;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.*;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// THEME: @android:style/Theme.Material.NoActionBar
public class MainActivity extends Activity {

    private static final int MIN_TRACK_BYTES = 50 * 1024;

    private FrameLayout rootContainer;
    private View splashView;
    private ScrollView mainScroll;

    private EditText editLinks;
    private TextView statusView, logView, nowPlayingView;
    private Button btnPasteClipboard, btnDownloadAll, btnClear, btnCopyLog, btnInfo, btnPlayPause, btnStop;
    private SeekBar audioSeekBar;
    private ListView filesListView;
    private WebView bgWebView;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final StringBuilder fullDumpBuffer = new StringBuilder();
    private volatile File lastDumpFile;
    private volatile boolean isBusy = false;
    private String lastPromptedClip = "";

    private final Object streamLock = new Object();
    private final List<String> interceptedAudioUrls = new ArrayList<>();
    private final List<String> interceptedMetaDump = new ArrayList<>();
    private final List<String> oembedPayloads = new ArrayList<>();
    private volatile String lastPageTitle = "";
    private volatile String lastPageUrl = "";
    private volatile boolean pageFinishedFlag = false;

    private MediaPlayer mediaPlayer;
    private File currentAudioFile;
    private final List<File> savedFiles = new ArrayList<>();
    private final List<String> savedNames = new ArrayList<>();
    private ArrayAdapter<String> filesAdapter;

    private static final String[] USER_AGENTS = new String[] {
        "Mozilla/5.0 (Linux; Android 13; Redmi Note 10 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        rootContainer = new FrameLayout(this);
        rootContainer.setBackgroundColor(Color.parseColor("#0F0F0F"));

        buildMainScreen();
        buildSplashScreen();

        rootContainer.addView(mainScroll);
        rootContainer.addView(splashView);

        setContentView(rootContainer);
        refreshSavedFiles();
        startSeekBarUpdater();

        handler.postDelayed(this::dismissSplashScreen, 1200);
    }

    private void buildSplashScreen() {
        LinearLayout splash = new LinearLayout(this);
        splash.setOrientation(LinearLayout.VERTICAL);
        splash.setGravity(Gravity.CENTER);
        splash.setBackgroundColor(Color.parseColor("#0A0E17"));
        splash.setPadding(36, 36, 36, 36);
        splash.setLayoutParams(new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ));

        ImageView flagView = new ImageView(this);
        flagView.setImageDrawable(createUkraineFlagDrawable(132, 84));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(264, 168);
        flp.setMargins(0, 0, 0, 24);
        flagView.setLayoutParams(flp);
        splash.addView(flagView);

        TextView title = new TextView(this);
        title.setText("SUNO DOWNLOAD MASTER");
        title.setTextColor(Color.parseColor("#38BDF8"));
        title.setTextSize(24f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        splash.addView(title);

        TextView badge = new TextView(this);
        badge.setText("v19 • FULL FILE DUMP");
        badge.setTextColor(Color.parseColor("#FACC15"));
        badge.setTextSize(12f);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(0, 8, 0, 20);
        splash.addView(badge);

        TextView author = new TextView(this);
        author.setText("Dziuba Roman 2026");
        author.setTextColor(Color.parseColor("#E2E8F0"));
        author.setTextSize(16f);
        author.setTypeface(Typeface.DEFAULT_BOLD);
        author.setGravity(Gravity.CENTER);
        splash.addView(author);

        splashView = splash;
    }

    private void dismissSplashScreen() {
        if (splashView == null || splashView.getVisibility() == View.GONE) return;
        splashView.animate()
            .alpha(0f)
            .setDuration(280)
            .withEndAction(() -> splashView.setVisibility(View.GONE))
            .start();
    }

    private Drawable createUkraineFlagDrawable(int widthPx, int heightPx) {
        return new Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override
            public void draw(Canvas canvas) {
                Rect b = getBounds();
                int w = b.width() > 0 ? b.width() : widthPx;
                int h = b.height() > 0 ? b.height() : heightPx;
                int halfH = h / 2;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.parseColor("#0057B7"));
                canvas.drawRect(b.left, b.top, b.left + w, b.top + halfH, paint);
                paint.setColor(Color.parseColor("#FFD700"));
                canvas.drawRect(b.left, b.top + halfH, b.left + w, b.top + h, paint);
            }
            @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
            @Override public void setColorFilter(ColorFilter colorFilter) { paint.setColorFilter(colorFilter); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    private void buildMainScreen() {
        mainScroll = new ScrollView(this);
        mainScroll.setBackgroundColor(Color.parseColor("#0F0F0F"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);
        mainScroll.addView(root);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(0, 0, 0, 6);

        ImageView miniFlag = new ImageView(this);
        miniFlag.setImageDrawable(createUkraineFlagDrawable(54, 36));
        LinearLayout.LayoutParams mflp = new LinearLayout.LayoutParams(68, 44);
        mflp.setMargins(0, 0, 12, 0);
        miniFlag.setLayoutParams(mflp);
        titleRow.addView(miniFlag);

        TextView header = new TextView(this);
        header.setText("Suno Download Master v19");
        header.setTextColor(Color.parseColor("#38BDF8"));
        header.setTextSize(19f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        titleRow.addView(header);
        root.addView(titleRow);

        LinearLayout mainCard = createCard();
        root.addView(mainCard);

        mainCard.addView(createLabel("🔗 Ссылки на треки Suno:"));
        editLinks = createInput("");
        editLinks.setHint("https://suno.com/s/...");
        editLinks.setMinLines(2);
        editLinks.setMaxLines(5);
        mainCard.addView(editLinks);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);

        btnPasteClipboard = createRoundButton("📋 Вставить", "#0F766E");
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.05f);
        lp1.setMargins(0, 0, 4, 0);
        btnPasteClipboard.setLayoutParams(lp1);
        btnPasteClipboard.setOnClickListener(v -> pasteFromClipboard(true));
        row1.addView(btnPasteClipboard);

        btnCopyLog = createRoundButton("📄 Дамп", "#3730A3");
        LinearLayout.LayoutParams lpMid = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f);
        lpMid.setMargins(4, 0, 4, 0);
        btnCopyLog.setLayoutParams(lpMid);
        btnCopyLog.setOnClickListener(v -> copyFullDumpToClipboard());
        row1.addView(btnCopyLog);

        btnInfo = createRoundButton("ℹ️ Инфо", "#0369A1");
        LinearLayout.LayoutParams lpInfo = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f);
        lpInfo.setMargins(4, 0, 4, 0);
        btnInfo.setLayoutParams(lpInfo);
        btnInfo.setOnClickListener(v -> showInfoDialog());
        row1.addView(btnInfo);

        btnClear = createRoundButton("🗑 Очистить", "#334155");
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f);
        lp2.setMargins(4, 0, 0, 0);
        btnClear.setLayoutParams(lp2);
        btnClear.setOnClickListener(v -> {
            editLinks.setText("");
            clearDump();
        });
        row1.addView(btnClear);
        mainCard.addView(row1);

        btnDownloadAll = createRoundButton("⬇️ Вытянуть полный дамп (v19)", "#1D4ED8");
        btnDownloadAll.setOnClickListener(v -> startBatchDownload());
        mainCard.addView(btnDownloadAll);

        statusView = new TextView(this);
        statusView.setText("Статус: Готов к полному дампу");
        statusView.setTextColor(Color.parseColor("#10B981"));
        statusView.setTextSize(12f);
        statusView.setTypeface(Typeface.DEFAULT_BOLD);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(0, 12, 0, 4);
        mainCard.addView(statusView);

        logView = new TextView(this);
        logView.setText("Сводка: пусто");
        logView.setTextColor(Color.parseColor("#CBD5E1"));
        logView.setTextSize(10.5f);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setPadding(8, 8, 8, 8);
        logView.setBackgroundColor(Color.parseColor("#121212"));
        mainCard.addView(logView);

        bgWebView = new WebView(this);
        bgWebView.setLayoutParams(new LinearLayout.LayoutParams(1, 1));
        bgWebView.setVisibility(View.GONE);
        setupBackgroundWebView(bgWebView);
        mainCard.addView(bgWebView);

        LinearLayout playerCard = createCard();
        root.addView(playerCard);

        nowPlayingView = new TextView(this);
        nowPlayingView.setText("▶️ Нажмите на сохранённый трек в списке ниже");
        nowPlayingView.setTextColor(Color.parseColor("#F8FAFC"));
        nowPlayingView.setTextSize(13f);
        playerCard.addView(nowPlayingView);

        audioSeekBar = new SeekBar(this);
        playerCard.addView(audioSeekBar);

        LinearLayout pRow = new LinearLayout(this);
        pRow.setOrientation(LinearLayout.HORIZONTAL);
        btnPlayPause = createRoundButton("⏯ Играть / Пауза", "#0F766E");
        btnStop = createRoundButton("⏹ Стоп", "#991B1B");
        pRow.addView(btnPlayPause);
        pRow.addView(btnStop);
        playerCard.addView(pRow);

        filesListView = new ListView(this);
        filesListView.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 360));
        filesAdapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, savedNames);
        filesListView.setAdapter(filesAdapter);
        filesListView.setOnItemClickListener((p, v, pos, id) -> {
            if (pos >= 0 && pos < savedFiles.size()) playAudioFile(savedFiles.get(pos));
        });
        playerCard.addView(filesListView);
    }

    private void showInfoDialog() {
        ScrollView infoScroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(24, 20, 24, 20);
        infoScroll.addView(box);

        TextView t = new TextView(this);
        t.setText(
            "Suno download master, розробник Дзюба Роман, 2026.\n" +
            "Сподіваюсь Вам сподобався цей додаток! Він абсолютно безкоштовний!\n" +
            "Якщо є бажання, то ви завжди можете подякувати!)))\n\n" +
            "Suno download master, developer Dziuba Roman, 2026."
        );
        t.setTextColor(Color.parseColor("#F8FAFC"));
        box.addView(t);

        box.addView(createCardCopyButton("4441111079514034   ₴ (ГРН)", "4441111079514034", "#0F766E"));
        box.addView(createCardCopyButton("4874100087586429   $ (USD)", "4874100087586429", "#1D4ED8"));
        box.addView(createCardCopyButton("4874100087586429   € (EUR)", "4874100087586429", "#3730A3"));

        new AlertDialog.Builder(this).setView(infoScroll).setPositiveButton("Закрити", null).show();
    }

    private Button createCardCopyButton(String label, String cardNumber, String colorHex) {
        Button b = createRoundButton("📋 " + label, colorHex);
        b.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Monobank Card", cardNumber));
                Toast.makeText(this, "Скопійовано: " + cardNumber, Toast.LENGTH_SHORT).show();
            }
        });
        return b;
    }

    private void setupBackgroundWebView(WebView wv) {
        WebSettings ws = wv.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        ws.setUserAgentString(USER_AGENTS[0]);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);

        wv.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void onAudioFound(String foundUrl) {
                if (foundUrl != null && foundUrl.startsWith("http")) addAudioCandidate(foundUrl);
            }

            @JavascriptInterface
            public void onInterceptField(String fieldName, String detail) {
                synchronized (streamLock) {
                    String line = fieldName + "=" + (detail != null ? detail : "");
                    if (interceptedMetaDump.size() < 400) interceptedMetaDump.add(line);
                    if ("oembed_body".equals(fieldName) && detail != null) oembedPayloads.add(detail);
                }
                if (detail != null) extractUrlsFromText(detail);
            }
        }, "SunoBridge");

        wv.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                view.evaluateJavascript(
                    "(function() { " +
                    "  if (window.__sunoHookV19) return; window.__sunoHookV19 = true; " +
                    "  function send(k, v) { try { if (window.SunoBridge) window.SunoBridge.onInterceptField(k, String(v||'')); } catch(e) {} } " +
                    "  var origFetch = window.fetch; " +
                    "  if (origFetch) { " +
                    "    window.fetch = function(input, init) { " +
                    "      var u = typeof input === 'string' ? input : (input && input.url ? input.url : ''); " +
                    "      return origFetch.apply(this, arguments).then(function(resp) { " +
                    "        try { " +
                    "          var hdrs = []; resp.headers.forEach(function(val, key){ hdrs.push(key+'='+val); }); " +
                    "          send('fetch_hdr[' + resp.status + ']', u + ' | ' + hdrs.join(';')); " +
                    "          if (u.indexOf('oembed') !== -1 || u.indexOf('/api/') !== -1) { " +
                    "            resp.clone().text().then(function(t){ if (t) send('oembed_body', u + ' :: ' + t.slice(0, 8000)); }).catch(function(){}); " +
                    "          } " +
                    "        } catch(e) {} " +
                    "        return resp; " +
                    "      }); " +
                    "    }; " +
                    "  } " +
                    "  if (window.MediaSource && MediaSource.prototype.addSourceBuffer) { " +
                    "    var origSB = MediaSource.prototype.addSourceBuffer; " +
                    "    MediaSource.prototype.addSourceBuffer = function(mime) { send('mse_mime', mime); return origSB.apply(this, arguments); }; " +
                    "  } " +
                    "})();",
                    null
                );
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (request != null && request.getUrl() != null) {
                    String u = request.getUrl().toString();
                    synchronized (streamLock) {
                        if (interceptedMetaDump.size() < 400) {
                            interceptedMetaDump.add("req: " + u + " | hdr=" + request.getRequestHeaders());
                        }
                    }
                    inspectPotentialAudioUrl(u);
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                synchronized (streamLock) {
                    lastPageUrl = url != null ? url : "";
                    lastPageTitle = view.getTitle() != null ? view.getTitle() : "";
                    pageFinishedFlag = true;
                }
                view.evaluateJavascript(
                    "(function() { " +
                    "  var nd = document.getElementById('__NEXT_DATA__'); " +
                    "  if (nd && window.SunoBridge) window.SunoBridge.onInterceptField('__NEXT_DATA__', nd.textContent.slice(0, 12000)); " +
                    "  var html = document.documentElement ? document.documentElement.outerHTML : ''; " +
                    "  var m = html.match(/https?:\\/\\/[^\"'\\s<>\\\\]+/gi); " +
                    "  if (m && window.SunoBridge) { for (var j=0; j<Math.min(m.length, 300); j++) window.SunoBridge.onAudioFound(m[j].replace(/\\\\u002F/g, '/')); } " +
                    "})();",
                    null
                );
            }
        });
    }

    private void inspectPotentialAudioUrl(String url) {
        if (url == null) return;
        String low = url.toLowerCase(Locale.ROOT);
        if (low.endsWith(".css") || low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".webp") || low.endsWith(".woff2")) return;
        if (low.contains(".mp3") || low.contains(".m4a") || low.contains(".m3u8") || low.contains("cloudfront.net") || low.contains("suno.ai") || low.contains("oembed")) {
            addAudioCandidate(url);
        }
    }

    private void addAudioCandidate(String u) {
        synchronized (streamLock) {
            if (u != null && u.startsWith("http") && !interceptedAudioUrls.contains(u)) interceptedAudioUrls.add(u);
        }
    }

    private void pasteFromClipboard(boolean ask) {
        List<String> links = extractSunoLinks(getClipboardText());
        if (!links.isEmpty()) {
            editLinks.setText(String.join("\n", links));
            if (ask) startBatchDownload();
        }
    }

    private String getClipboardText() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) {
                CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                return cs != null ? cs.toString() : "";
            }
        } catch (Exception ignored) {}
        return "";
    }

    private List<String> extractSunoLinks(String text) {
        Set<String> out = new LinkedHashSet<>();
        if (text == null) return new ArrayList<>();
        Matcher m = Pattern.compile("https?://(?:www\\.)?suno\\.com/(?:s/[A-Za-z0-9_-]+|song/[0-9a-fA-F-]{36})", Pattern.CASE_INSENSITIVE).matcher(text);
        while (m.find()) out.add(m.group(0));
        return new ArrayList<>(out);
    }

    private void startBatchDownload() {
        if (isBusy) return;
        List<String> links = extractSunoLinks(editLinks.getText().toString());
        if (links.isEmpty()) {
            Toast.makeText(this, "Вставьте ссылку Suno", Toast.LENGTH_SHORT).show();
            return;
        }
        isBusy = true;
        btnDownloadAll.setEnabled(false);
        clearDump();
        appendDump("=== SUNO DOWNLOAD MASTER v19 FULL DUMP ===");

        new Thread(() -> {
            int ok = 0;
            for (String link : links) {
                if (resolveAndDumpSingle(link)) ok++;
            }
            File dumpFile = writeFullDumpToDisk();
            final int finalOk = ok;
            final File finalDump = dumpFile;
            handler.post(() -> {
                isBusy = false;
                btnDownloadAll.setEnabled(true);
                refreshSavedFiles();
                statusView.setText(finalOk > 0 ? "Статус: ✅ Готово (" + finalOk + ")" : "Статус: 🔒 Поток закрыт, дамп сохранён");
                logView.setText("Дамп: " + (finalDump != null ? finalDump.getAbsolutePath() : "ошибка записи") + "\nНажмите «📄 Дамп» для копирования.");
            });
        }).start();
    }

    private boolean resolveAndDumpSingle(String inputUrl) {
        synchronized (streamLock) {
            interceptedAudioUrls.clear();
            interceptedMetaDump.clear();
            oembedPayloads.clear();
            lastPageTitle = "";
            lastPageUrl = "";
            pageFinishedFlag = false;
        }

        String resolvedUrl = inputUrl;
        String htmlBody = "";
        try {
            HttpURLConnection conn = openGet(inputUrl, USER_AGENTS[0], null);
            int code = conn.getResponseCode();
            if (conn.getURL() != null) resolvedUrl = conn.getURL().toString();
            if (code == 200) htmlBody = readStream(conn.getInputStream());
            conn.disconnect();
            appendDump("Page HTTP " + code + " -> " + resolvedUrl);
        } catch (Exception e) {
            appendDump("Page err: " + e.getMessage());
        }

        final String pageUrl = resolvedUrl;
        handler.post(() -> bgWebView.loadUrl(pageUrl));

        long deadline = System.currentTimeMillis() + 8500L;
        while (System.currentTimeMillis() < deadline) {
            try { Thread.sleep(500); } catch (InterruptedException ignored) {}
            synchronized (streamLock) {
                if (pageFinishedFlag && !oembedPayloads.isEmpty()) break;
            }
        }

        String songId = extractUuid(resolvedUrl);
        if (songId == null) songId = extractUuid(htmlBody);
        String title = extractMetaContent(htmlBody, "og:title");
        if (title == null) title = "Suno_" + (songId != null ? songId.substring(0, 8) : "track");

        synchronized (streamLock) {
            appendDump("META_COUNT=" + interceptedMetaDump.size());
            for (int i = 0; i < interceptedMetaDump.size(); i++) {
                appendDump("  M[" + i + "] " + interceptedMetaDump.get(i));
            }
            appendDump("OEMBED_COUNT=" + oembedPayloads.size());
            for (String p : oembedPayloads) appendDump("  OEMBED: " + p);
        }

        // Прямой запрос oEmbed для фиксации полного ответа API
        if (songId != null) {
            String oembedUrl = "https://studio-api-prod.suno.com/api/oembed?url=https%3A%2F%2Fsuno.com%2Fsong%2F" + songId;
            try {
                HttpURLConnection c = openGet(oembedUrl, USER_AGENTS[0], null);
                int code = c.getResponseCode();
                String body = readStream(code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream());
                c.disconnect();
                appendDump("DIRECT_OEMBED HTTP " + code + ": " + body);
            } catch (Exception e) {
                appendDump("DIRECT_OEMBED ERR: " + e.getMessage());
            }
        }

        Set<String> deadHosts = new HashSet<>();
        Set<String> seenEtags = new HashSet<>();
        Set<String> candidates = new LinkedHashSet<>();
        if (songId != null) {
            candidates.add("https://cdn1.suno.ai/" + songId + ".mp3");
            candidates.add("https://cdn2.suno.ai/" + songId + ".mp3");
            candidates.add("https://d2lwuy8qc234o3.cloudfront.net/1/clip/" + songId + ".m4a");
            candidates.add("https://d2lwuy8qc234o3.cloudfront.net/2/clip/" + songId + ".m4a");
            candidates.add("https://d2lwuy8qc234o3.cloudfront.net/3/clip/" + songId + ".m4a");
        }

        String mp3Name = sanitizeFileName(title) + "_" + (songId != null ? songId.substring(0, 6) : "dump") + ".mp3";
        int idx = 0;
        for (String u : candidates) {
            idx++;
            String host = new URL(u).getHost();
            if (deadHosts.contains(host)) continue;
            try {
                HttpURLConnection conn = openGet(u, USER_AGENTS[idx % USER_AGENTS.length], null);
                conn.setRequestProperty("Referer", resolvedUrl);
                int code = conn.getResponseCode();
                String ct = conn.getContentType();
                String etag = conn.getHeaderField("ETag");
                String key = (etag != null ? etag : "") + ":" + conn.getContentLengthLong();
                byte[] bytes = readAllBytes(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
                conn.disconnect();

                appendDump("[" + idx + "] HTTP " + code + " CT=" + ct + " " + bytes.length + "B HEX64=" + bytesToHex(bytes, 64) + " URL=" + u);
                if (etag != null && seenEtags.contains(key)) {
                    appendDump("  DUP_ETAG_SKIP");
                    continue;
                }
                if (etag != null) seenEtags.add(key);

                if (bytes.length >= MIN_TRACK_BYTES && !"text/html".equalsIgnoreCase(ct)) {
                    File tmp = writeTemp(mp3Name, bytes);
                    String chk = checkAudio(tmp);
                    appendDump("  CHECK: " + chk);
                    if (chk.startsWith("OK")) {
                        publishVerifiedAudio(mp3Name, bytes, "audio/mpeg");
                        return true;
                    } else if (tmp != null) {
                        tmp.delete();
                    }
                }
            } catch (Exception e) {
                if (String.valueOf(e.getMessage()).contains("No address associated with hostname")) {
                    deadHosts.add(host);
                }
                appendDump("[" + idx + "] ERR " + e.getMessage() + " | " + u);
            }
        }
        return false;
    }

    private File writeFullDumpToDisk() {
        try {
            File dir = new File(getFilesDir(), "Suno_Songs");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, "dump_v19_" + System.currentTimeMillis() + ".txt");
            try (FileOutputStream fos = new FileOutputStream(f, false)) {
                fos.write(fullDumpBuffer.toString().getBytes(StandardCharsets.UTF_8));
            }
            lastDumpFile = f;
            return f;
        } catch (Exception e) {
            return null;
        }
    }

    private void copyFullDumpToClipboard() {
        String text = fullDumpBuffer.toString();
        if (lastDumpFile != null && lastDumpFile.exists()) {
            try (InputStream is = new FileInputStream(lastDumpFile)) {
                text = new String(readAllBytes(is), StandardCharsets.UTF_8);
            } catch (Exception ignored) {}
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null && !text.isEmpty()) {
            cm.setPrimaryClip(ClipData.newPlainText("Suno v19 Full Dump", text));
            Toast.makeText(this, "Полный дамп скопирован (" + text.length() + " симв.)", Toast.LENGTH_SHORT).show();
        }
    }

    private void appendDump(String line) {
        fullDumpBuffer.append(line).append('\n');
    }

    private void clearDump() {
        fullDumpBuffer.setLength(0);
        logView.setText("Сводка: пусто");
    }

    private HttpURLConnection openGet(String urlStr, String ua, String range) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(35000);
        conn.setRequestProperty("User-Agent", ua);
        conn.setRequestProperty("Accept", "*/*");
        if (range != null) conn.setRequestProperty("Range", range);
        return conn;
    }

    private byte[] readAllBytes(InputStream in) throws Exception {
        if (in == null) return new byte[0];
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[32768];
        int n;
        while ((n = in.read(buf)) != -1) baos.write(buf, 0, n);
        in.close();
        return baos.toByteArray();
    }

    private String readStream(InputStream in) throws Exception {
        if (in == null) return "";
        BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line).append('\n');
        return sb.toString();
    }

    private String bytesToHex(byte[] data, int maxLen) {
        if (data == null || data.length == 0) return "<empty>";
        int n = Math.min(data.length, maxLen);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(String.format(Locale.ROOT, "%02X ", data[i] & 0xFF));
        return sb.toString().trim();
    }

    private File writeTemp(String name, byte[] data) {
        try {
            File dir = new File(getFilesDir(), "Suno_Songs");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, name);
            try (FileOutputStream fos = new FileOutputStream(f, false)) { fos.write(data); }
            return f;
        } catch (Exception e) { return null; }
    }

    private String checkAudio(File f) {
        if (f == null || !f.exists()) return "FAIL(no file)";
        MediaExtractor ex = new MediaExtractor();
        MediaPlayer mp = null;
        try {
            ex.setDataSource(f.getAbsolutePath());
            if (ex.getTrackCount() == 0) return "FAIL(0 tracks)";
            mp = new MediaPlayer();
            mp.setDataSource(f.getAbsolutePath());
            mp.prepare();
            int dur = mp.getDuration();
            return dur > 1000 ? "OK dur=" + dur + "ms" : "FAIL(short)";
        } catch (Exception e) {
            return "FAIL(err: " + e.getMessage() + ")";
        } finally {
            try { ex.release(); } catch (Exception ignored) {}
            if (mp != null) try { mp.release(); } catch (Exception ignored) {}
        }
    }

    private void publishVerifiedAudio(String fileName, byte[] data, String mime) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver r = getContentResolver();
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                v.put(MediaStore.Downloads.MIME_TYPE, mime);
                v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Suno_Songs");
                v.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri u = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (u != null) {
                    try (OutputStream os = r.openOutputStream(u)) { if (os != null) os.write(data); }
                    v.clear();
                    v.put(MediaStore.Downloads.IS_PENDING, 0);
                    r.update(u, v, null, null);
                }
            }
        } catch (Exception ignored) {}
    }

    private String extractUuid(String text) {
        if (text == null) return null;
        Matcher m = Pattern.compile("([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})").matcher(text);
        return m.find() ? m.group(1) : null;
    }

    private String extractMetaContent(String html, String prop) {
        if (html == null) return null;
        Matcher m = Pattern.compile("<meta[^>]+property=[\"']" + Pattern.quote(prop) + "[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        return m.find() ? Html.fromHtml(m.group(1)).toString() : null;
    }

    private String sanitizeFileName(String s) {
        return s.replaceAll("[\\\\/*?:\"<>|\\r\\n]", "_").trim();
    }

    private void playAudioFile(File f) {
        try {
            stopAudio();
            currentAudioFile = f;
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(f.getAbsolutePath());
            mediaPlayer.prepare();
            mediaPlayer.start();
            audioSeekBar.setMax(mediaPlayer.getDuration());
            nowPlayingView.setText("🎶 " + f.getName());
        } catch (Exception ignored) {}
    }

    private void togglePlayPause() {
        if (mediaPlayer == null && !savedFiles.isEmpty()) { playAudioFile(savedFiles.get(0)); return; }
        if (mediaPlayer != null) {
            if (mediaPlayer.isPlaying()) mediaPlayer.pause(); else mediaPlayer.start();
        }
    }

    private void stopAudio() {
        if (mediaPlayer != null) {
            try { mediaPlayer.stop(); mediaPlayer.release(); } catch (Exception ignored) {}
            mediaPlayer = null;
            audioSeekBar.setProgress(0);
        }
    }

    private void startSeekBarUpdater() {
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (mediaPlayer != null) {
                    try { if (mediaPlayer.isPlaying()) audioSeekBar.setProgress(mediaPlayer.getCurrentPosition()); } catch (Exception ignored) {}
                }
                handler.postDelayed(this, 500);
            }
        }, 500);
    }

    private void refreshSavedFiles() {
        savedFiles.clear();
        savedNames.clear();
        File dir = new File(getFilesDir(), "Suno_Songs");
        if (dir.exists() && dir.listFiles() != null) {
            for (File f : dir.listFiles()) {
                if (f.getName().endsWith(".mp3") && checkAudio(f).startsWith("OK")) {
                    savedFiles.add(f);
                    savedNames.add("🎵 " + f.getName() + " (" + (f.length() / 1024) + " KB)");
                }
            }
        }
        filesAdapter.notifyDataSetChanged();
    }

    private LinearLayout createCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(20, 20, 20, 20);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#161616"));
        bg.setCornerRadius(24f);
        c.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, 16);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView createLabel(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextColor(Color.parseColor("#94A3B8"));
        return tv;
    }

    private EditText createInput(String s) {
        EditText et = new EditText(this);
        et.setText(s);
        et.setTextColor(Color.parseColor("#F8FAFC"));
        et.setBackgroundColor(Color.parseColor("#1E1E1E"));
        et.setPadding(14, 12, 14, 12);
        return et;
    }

    private Button createRoundButton(String text, String colorHex) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.parseColor("#F8FAFC"));
        b.setTextSize(11.5f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(colorHex));
        bg.setCornerRadius(28f);
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 8, 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    @Override
    protected void onDestroy() {
        stopAudio();
        if (bgWebView != null) try { bgWebView.destroy(); } catch (Exception ignored) {}
        super.onDestroy();
    }
}