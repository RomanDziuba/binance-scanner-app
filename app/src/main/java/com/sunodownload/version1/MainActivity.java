package com.sunodownload.version1;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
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
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// THEME: @android:style/Theme.Material.NoActionBar
public class MainActivity extends Activity {

    private static final int MIN_TRACK_BYTES = 50 * 1024;

    private EditText editLinks;
    private TextView statusView, logView, nowPlayingView;
    private Button btnPasteClipboard, btnDownloadAll, btnClear, btnCopyLog, btnPlayPause, btnStop;
    private SeekBar audioSeekBar;
    private ListView filesListView;
    private WebView bgWebView;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final StringBuilder debugLogBuffer = new StringBuilder();
    private volatile boolean isBusy = false;
    private String lastPromptedClip = "";

    private final Object streamLock = new Object();
    private final List<String> interceptedAudioUrls = new ArrayList<>();
    private final List<String> playerEvents = new ArrayList<>();
    private volatile String lastPageTitle = "";
    private volatile String lastPageUrl = "";
    private volatile boolean pageFinishedFlag = false;

    private MediaPlayer mediaPlayer;
    private File currentAudioFile;
    private final List<File> savedFiles = new ArrayList<>();
    private final List<String> savedNames = new ArrayList<>();
    private ArrayAdapter<String> filesAdapter;

    private static final String USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13; Redmi Note 10 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#0F0F0F"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);
        scroll.addView(root);

        TextView header = new TextView(this);
        header.setText("🎵 Suno MP3 Hunter v13");
        header.setTextColor(Color.parseColor("#38BDF8"));
        header.setTextSize(19f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, 0, 0, 6);
        root.addView(header);

        TextView subHeader = new TextView(this);
        subHeader.setText("sunodownload • 5 новых вариантов поиска и сборки MP3");
        subHeader.setTextColor(Color.parseColor("#94A3B8"));
        subHeader.setTextSize(11f);
        subHeader.setGravity(Gravity.CENTER);
        subHeader.setPadding(0, 0, 0, 14);
        root.addView(subHeader);

        LinearLayout mainCard = createCard();
        root.addView(mainCard);

        mainCard.addView(createLabel("🔗 Ссылки на треки Suno:"));
        editLinks = createInput("");
        editLinks.setHint("https://suno.com/s/...");
        editLinks.setMinLines(3);
        editLinks.setMaxLines(6);
        editLinks.setGravity(Gravity.TOP);
        mainCard.addView(editLinks);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);

        btnPasteClipboard = createRoundButton("📋 Вставить", "#0F766E");
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.1f);
        lp1.setMargins(0, 0, 4, 0);
        btnPasteClipboard.setLayoutParams(lp1);
        btnPasteClipboard.setOnClickListener(v -> pasteFromClipboard(true));
        row1.addView(btnPasteClipboard);

        btnCopyLog = createRoundButton("📄 Копировать лог", "#3730A3");
        LinearLayout.LayoutParams lpMid = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.1f);
        lpMid.setMargins(4, 0, 4, 0);
        btnCopyLog.setLayoutParams(lpMid);
        btnCopyLog.setOnClickListener(v -> copyDebugLogToClipboard());
        row1.addView(btnCopyLog);

        btnClear = createRoundButton("🗑 Очистить", "#334155");
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f);
        lp2.setMargins(4, 0, 0, 0);
        btnClear.setLayoutParams(lp2);
        btnClear.setOnClickListener(v -> {
            editLinks.setText("");
            clearDebugLog();
        });
        row1.addView(btnClear);
        mainCard.addView(row1);

        btnDownloadAll = createRoundButton("⬇️ Запустить 5 вариантов MP3 (v13)", "#1D4ED8");
        btnDownloadAll.setOnClickListener(v -> startBatchDownload());
        mainCard.addView(btnDownloadAll);

        statusView = new TextView(this);
        statusView.setText("Статус: Готов к перебору вариантов 🎧");
        statusView.setTextColor(Color.parseColor("#10B981"));
        statusView.setTextSize(12f);
        statusView.setTypeface(Typeface.DEFAULT_BOLD);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(0, 12, 0, 4);
        mainCard.addView(statusView);

        logView = new TextView(this);
        logView.setText("Лог: пуст");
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
        nowPlayingView.setText("▶️ Нажмите на готовый MP3 в списке ниже");
        nowPlayingView.setTextColor(Color.parseColor("#F8FAFC"));
        nowPlayingView.setTextSize(13f);
        nowPlayingView.setTypeface(Typeface.DEFAULT_BOLD);
        nowPlayingView.setPadding(0, 0, 0, 10);
        playerCard.addView(nowPlayingView);

        audioSeekBar = new SeekBar(this);
        audioSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && mediaPlayer != null) mediaPlayer.seekTo(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        playerCard.addView(audioSeekBar);

        LinearLayout pRow = new LinearLayout(this);
        pRow.setOrientation(LinearLayout.HORIZONTAL);
        pRow.setPadding(0, 10, 0, 10);

        btnPlayPause = createRoundButton("⏯ Играть / Пауза", "#0F766E");
        LinearLayout.LayoutParams plp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        plp1.setMargins(0, 0, 8, 0);
        btnPlayPause.setLayoutParams(plp1);
        btnPlayPause.setOnClickListener(v -> togglePlayPause());
        pRow.addView(btnPlayPause);

        btnStop = createRoundButton("⏹ Стоп", "#991B1B");
        LinearLayout.LayoutParams plp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        plp2.setMargins(8, 0, 0, 0);
        btnStop.setLayoutParams(plp2);
        btnStop.setOnClickListener(v -> stopAudio());
        pRow.addView(btnStop);
        playerCard.addView(pRow);

        playerCard.addView(createLabel("📂 Готовые MP3 (нажмите вручную для запуска):"));
        filesListView = new ListView(this);
        filesListView.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 420
        ));
        filesAdapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, savedNames) {
            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                TextView tv = v.findViewById(android.R.id.text1);
                if (tv != null) {
                    tv.setTextColor(Color.parseColor("#E2E8F0"));
                    tv.setTextSize(12f);
                }
                v.setBackgroundColor(Color.parseColor("#1E1E1E"));
                return v;
            }
        };
        filesListView.setAdapter(filesAdapter);
        filesListView.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < savedFiles.size()) {
                playAudioFile(savedFiles.get(position));
            }
        });
        playerCard.addView(filesListView);

        setContentView(scroll);
        refreshSavedFiles();
        startSeekBarUpdater();
    }

    private void setupBackgroundWebView(WebView wv) {
        WebSettings ws = wv.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        ws.setUserAgentString(USER_AGENT);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);

        wv.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void onAudioFound(String foundUrl) {
                if (foundUrl != null && foundUrl.startsWith("http")) {
                    addAudioCandidate(foundUrl);
                }
            }

            @JavascriptInterface
            public void onPlayerHook(String tag, String detail) {
                synchronized (streamLock) {
                    String line = tag + ":" + (detail != null ? detail : "");
                    if (!playerEvents.contains(line) && playerEvents.size() < 40) {
                        playerEvents.add(line);
                    }
                }
                if (detail != null && detail.startsWith("http")) {
                    inspectPotentialAudioUrl(detail);
                }
            }
        }, "SunoBridge");

        wv.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                view.evaluateJavascript(
                    "(function() { " +
                    "  if (window.__sunoHookV13) return; window.__sunoHookV13 = true; " +
                    "  var origFetch = window.fetch; " +
                    "  if (origFetch) { " +
                    "    window.fetch = function(input, init) { " +
                    "      try { var u = (typeof input === 'string') ? input : (input && input.url ? input.url : ''); " +
                    "        if (u && window.SunoBridge) window.SunoBridge.onPlayerHook('fetch', u); } catch(e) {} " +
                    "      return origFetch.apply(this, arguments); " +
                    "    }; " +
                    "  } " +
                    "})();",
                    null
                );
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (request != null && request.getUrl() != null) {
                    inspectPotentialAudioUrl(request.getUrl().toString());
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public void onLoadResource(WebView view, String url) {
                inspectPotentialAudioUrl(url);
                super.onLoadResource(view, url);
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
                    "  var btns = document.querySelectorAll('button, [role=\"button\"]'); " +
                    "  for (var b=0; b<btns.length; b++) { " +
                    "    var al = (btns[b].getAttribute('aria-label') || '').toLowerCase(); " +
                    "    if (al.indexOf('play') !== -1 || al.indexOf('воспроизв') !== -1) { " +
                    "      try { btns[b].click(); if (window.SunoBridge) window.SunoBridge.onPlayerHook('click', al); } catch(e) {} " +
                    "    } " +
                    "  } " +
                    "  var html = document.documentElement ? document.documentElement.outerHTML : ''; " +
                    "  var m = html.match(/https?:\\/\\/[^\"'\\s<>\\\\]+(?:\\.mp3|\\.m4a|\\.aac|\\.ogg|\\.wav|\\.m3u8|\\/audio)[^\"'\\s<>\\\\]*/gi); " +
                    "  if (m && window.SunoBridge) { for (var j=0; j<m.length; j++) window.SunoBridge.onAudioFound(m[j].replace(/\\\\u002F/g, '/')); } " +
                    "})();",
                    null
                );
            }
        });
    }

    private void inspectPotentialAudioUrl(String url) {
        if (url == null) return;
        String low = url.toLowerCase(Locale.ROOT);
        if (low.endsWith(".css") || low.endsWith(".js") || low.endsWith(".png") || low.endsWith(".jpg")
            || low.endsWith(".jpeg") || low.endsWith(".webp") || low.endsWith(".ico") || low.endsWith(".svg")
            || low.endsWith(".woff") || low.endsWith(".woff2") || low.endsWith(".ttf")) {
            return;
        }
        if (low.contains(".mp3") || low.contains(".m4a") || low.contains(".aac") || low.contains(".ogg")
            || low.contains(".m3u8") || low.contains("cloudfront.net") || low.contains("cdn1.suno.ai")
            || low.contains("cdn2.suno.ai") || low.contains("cdn-o.suno.com") || low.contains("/api/")) {
            addAudioCandidate(url);
        }
    }

    private void addAudioCandidate(String u) {
        synchronized (streamLock) {
            if (u != null && u.startsWith("http") && !interceptedAudioUrls.contains(u)) {
                interceptedAudioUrls.add(u);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.postDelayed(this::checkClipboardAndOfferDownload, 350);
    }

    private void checkClipboardAndOfferDownload() {
        if (isBusy) return;
        List<String> links = extractSunoLinks(getClipboardText());
        if (links.isEmpty()) return;

        String joined = String.join("\n", links);
        if (joined.equals(lastPromptedClip)) return;
        lastPromptedClip = joined;

        new AlertDialog.Builder(this)
            .setTitle("🎵 Найдена ссылка Suno в буфере")
            .setMessage("Обнаружено ссылок: " + links.size() + "\n" + joined + "\n\nВставить и запустить v13?")
            .setPositiveButton("Запустить v13", (d, w) -> {
                editLinks.setText(joined);
                startBatchDownload();
            })
            .setNeutralButton("Только вставить", (d, w) -> editLinks.setText(joined))
            .setNegativeButton("Отмена", null)
            .show();
    }

    private void pasteFromClipboard(boolean askToDownload) {
        String clip = getClipboardText();
        List<String> links = extractSunoLinks(clip);
        if (links.isEmpty()) {
            if (!clip.trim().isEmpty()) {
                editLinks.setText(clip.trim());
                Toast.makeText(this, "Текст вставлен, но ссылок suno.com не распознано", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Буфер обмена пуст", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        String joined = String.join("\n", links);
        editLinks.setText(joined);
        if (askToDownload) {
            new AlertDialog.Builder(this)
                .setTitle("⬇️ Запустить 5 вариантов v13?")
                .setMessage("Найдено ссылок Suno: " + links.size())
                .setPositiveButton("Запустить", (d, w) -> startBatchDownload())
                .setNegativeButton("Позже", null)
                .show();
        }
    }

    private String getClipboardText() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) {
                ClipData clip = cm.getPrimaryClip();
                if (clip != null && clip.getItemCount() > 0) {
                    CharSequence cs = clip.getItemAt(0).coerceToText(this);
                    return cs != null ? cs.toString() : "";
                }
            }
        } catch (Exception ignored) {}
        return "";
    }

    private List<String> extractSunoLinks(String text) {
        Set<String> unique = new LinkedHashSet<>();
        if (text == null) return new ArrayList<>();
        Pattern p = Pattern.compile("https?://(?:www\\.)?suno\\.com/(?:s/[A-Za-z0-9_-]+|song/[0-9a-fA-F-]{36})", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(text);
        while (m.find()) {
            unique.add(m.group(0));
        }
        return new ArrayList<>(unique);
    }

    private void startBatchDownload() {
        if (isBusy) return;
        List<String> links = extractSunoLinks(editLinks.getText().toString());
        if (links.isEmpty()) {
            Toast.makeText(this, "Вставьте хотя бы одну ссылку Suno", Toast.LENGTH_LONG).show();
            return;
        }

        isBusy = true;
        btnDownloadAll.setEnabled(false);
        clearDebugLog();
        appendLog("=== MP3 HUNTER v13 (sunodownload) ===");
        statusView.setText("Статус: ⏳ Перебор 5 вариантов (" + links.size() + ")...");

        new Thread(() -> {
            int okCount = 0;
            String lastSavedInfo = "";

            for (int i = 0; i < links.size(); i++) {
                final int idx = i + 1;
                final String rawUrl = links.get(i);
                appendLog("[" + idx + "/" + links.size() + "] URL: " + rawUrl);
                handler.post(() -> statusView.setText("Статус: 🔍 [" + idx + "/" + links.size() + "] Варианты v13..."));

                String savedPath = resolveAndDownloadSingle(rawUrl);
                if (savedPath != null && !savedPath.isEmpty()) {
                    okCount++;
                    lastSavedInfo = savedPath;
                }
            }

            final int finalOk = okCount;
            final String finalInfo = lastSavedInfo;

            handler.post(() -> {
                isBusy = false;
                btnDownloadAll.setEnabled(true);
                refreshSavedFiles();
                if (finalOk > 0) {
                    statusView.setText("Статус: ✅ Готово " + finalOk + " из " + links.size() + " (" + finalInfo + ")");
                } else {
                    statusView.setText("Статус: ❌ Готовый MP3 не найден по 5 вариантам");
                }
            });
        }).start();
    }

    private static class FetchResult {
        int httpCode;
        String contentType;
        byte[] bytes;
        String error;
    }

    private String resolveAndDownloadSingle(String inputUrl) {
        synchronized (streamLock) {
            interceptedAudioUrls.clear();
            playerEvents.clear();
            lastPageTitle = "";
            lastPageUrl = "";
            pageFinishedFlag = false;
        }

        String resolvedUrl = inputUrl;
        String htmlBody = "";

        try {
            HttpURLConnection conn = openGetConnection(inputUrl, true);
            int httpCode = conn.getResponseCode();
            if (conn.getURL() != null) {
                resolvedUrl = conn.getURL().toString();
            }
            if (httpCode == 200) {
                htmlBody = readStream(conn.getInputStream());
            }
            conn.disconnect();
            appendLog("Page HTTP " + httpCode + " -> " + resolvedUrl);
        } catch (Exception e) {
            appendLog("Page HTTP err: " + e.getMessage());
        }

        final String targetPageUrl = resolvedUrl;
        handler.post(() -> bgWebView.loadUrl(targetPageUrl));

        long deadline = System.currentTimeMillis() + 8000L;
        while (System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(450);
            } catch (InterruptedException ignored) {}
            synchronized (streamLock) {
                if (pageFinishedFlag && !interceptedAudioUrls.isEmpty()) {
                    break;
                }
            }
        }

        // Вариант Д: дополнительный сбор URL со страницы после загрузки
        try {
            Thread.sleep(1500);
        } catch (InterruptedException ignored) {}
        extractUrlsFromText(htmlBody);

        String songId = extractUuid(resolvedUrl);
        if (songId == null) {
            synchronized (streamLock) {
                songId = extractUuid(lastPageUrl);
            }
        }
        if (songId == null) songId = extractUuid(htmlBody);
        if (songId == null) {
            synchronized (streamLock) {
                for (String u : interceptedAudioUrls) {
                    songId = extractUuid(u);
                    if (songId != null) break;
                }
            }
        }

        String title = extractMetaContent(htmlBody, "og:title");
        if ((title == null || title.trim().isEmpty()) && !lastPageTitle.isEmpty()) {
            title = lastPageTitle;
        }
        if (title != null) {
            title = title.replace(" | Suno", "").trim();
        }
        if (title == null || title.isEmpty()) {
            title = (songId != null) ? ("Suno_" + songId.substring(0, 8)) : ("SunoTrack_" + (System.currentTimeMillis() % 100000));
        }

        // Вариант Б: опрос API клипа на предмет скрытых аудио-URL
        if (songId != null) {
            String[] apiEndpoints = new String[] {
                "https://studio-api-prod.suno.com/api/clip/" + songId,
                "https://suno.com/api/clip/" + songId
            };
            for (String apiUrl : apiEndpoints) {
                FetchResult apiRes = fetchBytesWithMeta(apiUrl, resolvedUrl);
                if (apiRes.error == null && apiRes.bytes != null && apiRes.bytes.length > 0 && apiRes.bytes.length < 2_000_000) {
                    String body = new String(apiRes.bytes, StandardCharsets.UTF_8);
                    extractUrlsFromText(body);
                }
            }
        }

        Set<String> candidates = new LinkedHashSet<>();
        synchronized (streamLock) {
            candidates.addAll(interceptedAudioUrls);
        }

        if (songId != null) {
            // Вариант А: альтернативные поддомены аудио/медиа
            candidates.add("https://audiopipe.suno.com/?item_id=" + songId);
            candidates.add("https://cdn.suno.com/" + songId + ".mp3");
            candidates.add("https://media.suno.com/" + songId + ".mp3");
            candidates.add("https://cdn1.suno.ai/" + songId + ".mp3");
            candidates.add("https://cdn2.suno.ai/" + songId + ".mp3");

            // Вариант В: параметризованные CDN-пути
            candidates.add("https://cdn1.suno.ai/" + songId + ".mp3?format=mp3&download=1");
            candidates.add("https://cdn2.suno.ai/" + songId + ".mp3?format=mp3&download=1");
            candidates.add("https://d2lwuy8qc234o3.cloudfront.net/1/clip/" + songId + ".m4a?format=mp3");
        }

        String safeTitle = sanitizeFileName(title);
        String suffix = (songId != null) ? songId.substring(0, 6) : String.valueOf(System.currentTimeMillis() % 10000);
        String mp3FileName = safeTitle + "_" + suffix + ".mp3";

        int attempt = 0;
        for (String audioUrl : candidates) {
            String lowUrl = audioUrl.toLowerCase(Locale.ROOT);
            if (lowUrl.contains("/api/oembed") || lowUrl.endsWith("/")) continue;
            attempt++;

            FetchResult fr = fetchBytesWithMeta(audioUrl, resolvedUrl);
            if (fr.error != null) {
                appendLog("[" + attempt + "] ERR: " + fr.error + " | " + audioUrl);
                continue;
            }

            // Вариант Г: если пришёл m3u8 плейлист, пробуем собрать сегменты
            byte[] payload = fr.bytes;
            if (payload != null && payload.length > 0 && (lowUrl.contains(".m3u8") || isM3u8(payload))) {
                byte[] merged = mergeHlsSegments(new String(payload, StandardCharsets.UTF_8), audioUrl, resolvedUrl);
                if (merged != null && merged.length >= MIN_TRACK_BYTES) {
                    payload = merged;
                    appendLog("  HLS merged: " + payload.length + "B");
                }
            }

            int len = payload != null ? payload.length : 0;
            String hexHead = bytesToHex(payload, 12);
            appendLog("[" + attempt + "] HTTP " + fr.httpCode + " CT=" + fr.contentType + " " + len + "B HEX=" + hexHead);
            appendLog("  URL: " + audioUrl);

            if (payload != null && len >= MIN_TRACK_BYTES && !"text/html".equalsIgnoreCase(fr.contentType)) {
                String savedWhere = writeAudioToDeviceStorage(mp3FileName, payload, "audio/mpeg");
                File appFile = new File(getFilesDir(), "Suno_Songs/" + mp3FileName);
                String diag = inspectWithMediaExtractorAndPlayer(appFile);
                appendLog("  CHECK: " + diag);

                if (savedWhere != null && diag.startsWith("OK")) {
                    appendLog("  SUCCESS MP3 -> " + savedWhere);
                    return mp3FileName;
                } else {
                    if (appFile.exists()) appFile.delete();
                }
            }
        }
        return null;
    }

    private void extractUrlsFromText(String text) {
        if (text == null || text.isEmpty()) return;
        String unescaped = text.replace("\\u002F", "/").replace("\\/", "/");
        Matcher m = Pattern.compile("https?://[^\"'\\s<>\\\\]+(?:\\.mp3|\\.m4a|\\.aac|\\.ogg|\\.wav|\\.m3u8|/audio)[^\"'\\s<>\\\\]*", Pattern.CASE_INSENSITIVE).matcher(unescaped);
        while (m.find()) {
            inspectPotentialAudioUrl(m.group(0));
        }
    }

    private boolean isM3u8(byte[] data) {
        if (data == null || data.length < 7) return false;
        String head = new String(data, 0, Math.min(data.length, 64), StandardCharsets.UTF_8).trim();
        return head.startsWith("#EXTM3U");
    }

    private byte[] mergeHlsSegments(String playlist, String playlistUrl, String refererUrl) {
        try {
            URL base = new URL(playlistUrl);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int count = 0;
            for (String line : playlist.split("\\r?\\n")) {
                String t = line.trim();
                if (t.isEmpty() || t.startsWith("#")) continue;
                URL segUrl = new URL(base, t);
                FetchResult seg = fetchBytesWithMeta(segUrl.toString(), refererUrl);
                if (seg.error == null && seg.bytes != null && seg.bytes.length > 0) {
                    out.write(seg.bytes);
                    count++;
                }
            }
            return count > 0 ? out.toByteArray() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private String inspectWithMediaExtractorAndPlayer(File f) {
        if (f == null || !f.exists()) return "FAIL(no file)";
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(f.getAbsolutePath());
            int trackCount = extractor.getTrackCount();
            List<String> info = new ArrayList<>();

            for (int t = 0; t < trackCount; t++) {
                MediaFormat fmt = extractor.getTrackFormat(t);
                String mime = fmt.containsKey(MediaFormat.KEY_MIME) ? fmt.getString(MediaFormat.KEY_MIME) : "unknown";
                long dur = fmt.containsKey(MediaFormat.KEY_DURATION) ? fmt.getLong(MediaFormat.KEY_DURATION) : 0L;
                info.add("#" + t + ":" + mime + "(" + (dur / 1000) + "ms)");
            }

            if (trackCount == 0) {
                return "FAIL(0 tracks)";
            }

            MediaPlayer mp = null;
            int mpDurMs = -1;
            try {
                mp = new MediaPlayer();
                mp.setDataSource(f.getAbsolutePath());
                mp.prepare();
                mpDurMs = mp.getDuration();
            } catch (Exception pEx) {
                return "FAIL(MP_ERR=" + pEx.getMessage() + ")";
            } finally {
                if (mp != null) {
                    try { mp.release(); } catch (Exception ignored) {}
                }
            }

            if (mpDurMs > 1000) {
                return "OK tracks=" + String.join(",", info) + " dur=" + mpDurMs + "ms";
            } else {
                return "FAIL(short dur=" + mpDurMs + "ms)";
            }
        } catch (Exception e) {
            return "FAIL(err: " + e.getMessage() + ")";
        } finally {
            try { extractor.release(); } catch (Exception ignored) {}
        }
    }

    private FetchResult fetchBytesWithMeta(String fileUrl, String refererUrl) {
        FetchResult res = new FetchResult();
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(fileUrl).openConnection();
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(60000);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Referer", refererUrl != null && !refererUrl.isEmpty() ? refererUrl : "https://suno.com/");
            conn.setRequestProperty("Origin", "https://suno.com");
            conn.setRequestProperty("Accept", "*/*");

            String cookies = CookieManager.getInstance().getCookie(fileUrl);
            if (cookies != null && !cookies.isEmpty()) {
                conn.setRequestProperty("Cookie", cookies);
            }

            res.httpCode = conn.getResponseCode();
            res.contentType = conn.getContentType();

            InputStream in = (res.httpCode >= 200 && res.httpCode < 300) ? conn.getInputStream() : conn.getErrorStream();
            if (in != null) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[32768];
                int len;
                while ((len = in.read(buf)) != -1) {
                    baos.write(buf, 0, len);
                }
                res.bytes = baos.toByteArray();
                in.close();
            }
            conn.disconnect();
        } catch (Exception e) {
            res.error = e.getMessage();
        }
        return res;
    }

    private String bytesToHex(byte[] data, int maxLen) {
        if (data == null || data.length == 0) return "<empty>";
        int n = Math.min(data.length, maxLen);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(String.format(Locale.ROOT, "%02X ", data[i] & 0xFF));
        }
        return sb.toString().trim();
    }

    private String writeAudioToDeviceStorage(String fileName, byte[] data, String mimeType) {
        StringBuilder locations = new StringBuilder();

        try {
            File appDir = new File(getFilesDir(), "Suno_Songs");
            if (!appDir.exists()) appDir.mkdirs();
            File appFile = new File(appDir, fileName);
            try (FileOutputStream fos = new FileOutputStream(appFile, false)) {
                fos.write(data);
            }
            if (appFile.exists() && appFile.length() >= MIN_TRACK_BYTES) {
                locations.append("AppFiles");
            }
        } catch (Exception e) {
            appendLog("AppFiles err: " + e.getMessage());
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = getContentResolver();
                Uri existing = findExistingDownloadUri(resolver, fileName);
                if (existing != null) {
                    resolver.delete(existing, null, null);
                }
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                values.put(MediaStore.Downloads.MIME_TYPE, mimeType);
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Suno_Songs");
                values.put(MediaStore.Downloads.IS_PENDING, 1);

                Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri != null) {
                    try (OutputStream os = resolver.openOutputStream(uri)) {
                        if (os != null) os.write(data);
                    }
                    values.clear();
                    values.put(MediaStore.Downloads.IS_PENDING, 0);
                    resolver.update(uri, values, null, null);
                    if (locations.length() > 0) locations.append(" + ");
                    locations.append("MediaStore");
                }
            } else {
                File pubDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Suno_Songs");
                if (!pubDir.exists()) pubDir.mkdirs();
                File pubFile = new File(pubDir, fileName);
                try (FileOutputStream fos = new FileOutputStream(pubFile, false)) {
                    fos.write(data);
                }
                if (pubFile.exists() && pubFile.length() >= MIN_TRACK_BYTES) {
                    if (locations.length() > 0) locations.append(" + ");
                    locations.append("Download/Suno_Songs");
                }
            }
        } catch (Exception e) {
            appendLog("Download err: " + e.getMessage());
        }

        return locations.length() > 0 ? locations.toString() : null;
    }

    private Uri findExistingDownloadUri(ContentResolver resolver, String fileName) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null;
        try (android.database.Cursor c = resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            new String[]{MediaStore.Downloads._ID},
            MediaStore.Downloads.DISPLAY_NAME + "=?",
            new String[]{fileName},
            null
        )) {
            if (c != null && c.moveToFirst()) {
                long id = c.getLong(0);
                return Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, String.valueOf(id));
            }
        } catch (Exception ignored) {}
        return null;
    }

    private HttpURLConnection openGetConnection(String urlStr, boolean followRedirects) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setInstanceFollowRedirects(followRedirects);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(25000);
        conn.setRequestProperty("User-Agent", USER_AGENT);
        conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        return conn;
    }

    private void appendLog(final String msg) {
        handler.post(() -> {
            debugLogBuffer.append(msg).append('\n');
            String full = debugLogBuffer.toString();
            if (full.length() > 2400) {
                logView.setText("..." + full.substring(full.length() - 2400));
            } else {
                logView.setText(full);
            }
        });
    }

    private void clearDebugLog() {
        debugLogBuffer.setLength(0);
        logView.setText("Лог: пуст");
    }

    private void copyDebugLogToClipboard() {
        String text = debugLogBuffer.toString();
        if (text.trim().isEmpty()) {
            text = logView.getText().toString();
        }
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Suno Debug Log", text));
                Toast.makeText(this, "Лог скопирован в буфер", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Ошибка копирования: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private String extractUuid(String text) {
        if (text == null) return null;
        Matcher m = Pattern.compile("([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})").matcher(text);
        return m.find() ? m.group(1) : null;
    }

    private String extractMetaContent(String html, String propName) {
        if (html == null) return null;
        Pattern p1 = Pattern.compile("<meta[^>]+property=[\"']" + Pattern.quote(propName) + "[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
        Matcher m1 = p1.matcher(html);
        if (m1.find()) return Html.fromHtml(m1.group(1)).toString();

        Pattern p2 = Pattern.compile("<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+property=[\"']" + Pattern.quote(propName) + "[\"']", Pattern.CASE_INSENSITIVE);
        Matcher m2 = p2.matcher(html);
        if (m2.find()) return Html.fromHtml(m2.group(1)).toString();
        return null;
    }

    private String sanitizeFileName(String name) {
        String clean = name.replaceAll("[\\\\/*?:\"<>|\\r\\n]", "_").trim();
        if (clean.length() > 65) clean = clean.substring(0, 65);
        return clean.isEmpty() ? "Suno_Song" : clean;
    }

    private String readStream(InputStream is) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) {
            sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private void playAudioFile(File file) {
        try {
            stopAudio();
            currentAudioFile = file;
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(file.getAbsolutePath());
            mediaPlayer.prepare();
            mediaPlayer.start();
            audioSeekBar.setMax(mediaPlayer.getDuration());
            nowPlayingView.setText("🎶 Играет: " + file.getName());
        } catch (Exception e) {
            Toast.makeText(this, "Ошибка воспроизведения: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void togglePlayPause() {
        if (mediaPlayer == null) {
            if (!savedFiles.isEmpty()) playAudioFile(savedFiles.get(0));
            return;
        }
        if (mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
            nowPlayingView.setText("⏸ Пауза: " + (currentAudioFile != null ? currentAudioFile.getName() : ""));
        } else {
            mediaPlayer.start();
            nowPlayingView.setText("🎶 Играет: " + (currentAudioFile != null ? currentAudioFile.getName() : ""));
        }
    }

    private void stopAudio() {
        if (mediaPlayer != null) {
            try {
                mediaPlayer.stop();
                mediaPlayer.release();
            } catch (Exception ignored) {}
            mediaPlayer = null;
            audioSeekBar.setProgress(0);
        }
    }

    private void startSeekBarUpdater() {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (mediaPlayer != null) {
                    try {
                        if (mediaPlayer.isPlaying()) {
                            audioSeekBar.setProgress(mediaPlayer.getCurrentPosition());
                        }
                    } catch (Exception ignored) {}
                }
                handler.postDelayed(this, 500);
            }
        }, 500);
    }

    private void refreshSavedFiles() {
        savedFiles.clear();
        savedNames.clear();
        Set<String> seenKeys = new LinkedHashSet<>();

        File[] dirs = new File[] {
            new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Suno_Songs"),
            new File(getFilesDir(), "Suno_Songs")
        };

        for (File dir : dirs) {
            if (dir.exists()) {
                File[] files = dir.listFiles();
                if (files != null) {
                    for (File f : files) {
                        String name = f.getName();
                        String n = name.toLowerCase(Locale.ROOT);
                        if (!n.endsWith(".mp3")) continue;
                        if (!inspectWithMediaExtractorAndPlayer(f).startsWith("OK")) continue;

                        String normalized = name.replaceAll("\\s*\\(\\d+\\)(?=\\.[^.]+$)", "");
                        if (seenKeys.contains(normalized)) continue;
                        seenKeys.add(normalized);

                        savedFiles.add(f);
                        savedNames.add("🎵 " + normalized + " (" + (f.length() / 1024) + " KB)");
                    }
                }
            }
        }
        filesAdapter.notifyDataSetChanged();
    }

    private LinearLayout createCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(20, 20, 20, 20);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#161616"));
        bg.setCornerRadius(24f);
        bg.setStroke(2, Color.parseColor("#262626"));
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, 18);
        card.setLayoutParams(lp);
        return card;
    }

    private TextView createLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#94A3B8"));
        tv.setTextSize(12f);
        tv.setPadding(0, 8, 0, 6);
        return tv;
    }

    private EditText createInput(String initialText) {
        EditText et = new EditText(this);
        et.setText(initialText);
        et.setTextColor(Color.parseColor("#F8FAFC"));
        et.setHintTextColor(Color.parseColor("#64748B"));
        et.setBackgroundColor(Color.parseColor("#1E1E1E"));
        et.setPadding(16, 14, 16, 14);
        et.setTextSize(13f);
        return et;
    }

    private Button createRoundButton(String text, String colorHex) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextColor(Color.parseColor("#F8FAFC"));
        btn.setTextSize(11.5f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(colorHex));
        bg.setCornerRadius(28f);
        btn.setBackground(bg);
        btn.setPadding(12, 14, 12, 14);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 10, 0, 0);
        btn.setLayoutParams(lp);
        return btn;
    }

    @Override
    protected void onDestroy() {
        stopAudio();
        if (bgWebView != null) {
            try {
                bgWebView.destroy();
            } catch (Exception ignored) {}
        }
        super.onDestroy();
    }
}