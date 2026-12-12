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
import android.media.MediaPlayer;
import android.media.MediaRecorder;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// THEME: @android:style/Theme.Material.NoActionBar
public class MainActivity extends Activity {

    private static final int MIN_FULL_TRACK_BYTES = 500 * 1024;

    private EditText editLinks;
    private TextView statusView, logView, nowPlayingView;
    private Button btnPasteClipboard, btnDownloadAll, btnClear, btnPlayPause, btnStop, btnRecordFallback;
    private SeekBar audioSeekBar;
    private ListView filesListView;
    private WebView bgWebView;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean isBusy = false;
    private volatile boolean isRecording = false;
    private MediaRecorder mediaRecorder;
    private File currentRecordFile;

    private String lastPromptedClip = "";

    private final Object streamLock = new Object();
    private final List<String> interceptedAudioUrls = new ArrayList<>();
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
        header.setText("🎵 Suno Direct Track Saver v7");
        header.setTextColor(Color.parseColor("#38BDF8"));
        header.setTextSize(20f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, 0, 0, 6);
        root.addView(header);

        TextView subHeader = new TextView(this);
        subHeader.setText("Created by Dziuba Roman 2026 • Без логина • Проверка аудио и MP3");
        subHeader.setTextColor(Color.parseColor("#94A3B8"));
        subHeader.setTextSize(11f);
        subHeader.setGravity(Gravity.CENTER);
        subHeader.setPadding(0, 0, 0, 14);
        root.addView(subHeader);

        LinearLayout mainCard = createCard();
        root.addView(mainCard);

        mainCard.addView(createLabel("🔗 Ссылки на треки Suno (по одной в строке или списком):"));
        editLinks = createInput("");
        editLinks.setHint("https://suno.com/s/...");
        editLinks.setMinLines(3);
        editLinks.setMaxLines(6);
        editLinks.setGravity(Gravity.TOP);
        mainCard.addView(editLinks);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);

        btnPasteClipboard = createRoundButton("📋 Вставить из буфера", "#0F766E");
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f);
        lp1.setMargins(0, 0, 6, 0);
        btnPasteClipboard.setLayoutParams(lp1);
        btnPasteClipboard.setOnClickListener(v -> pasteFromClipboard(true));
        row1.addView(btnPasteClipboard);

        btnClear = createRoundButton("🗑 Очистить", "#334155");
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f);
        lp2.setMargins(6, 0, 0, 0);
        btnClear.setLayoutParams(lp2);
        btnClear.setOnClickListener(v -> editLinks.setText(""));
        row1.addView(btnClear);
        mainCard.addView(row1);

        btnDownloadAll = createRoundButton("⬇️ Скачать MP3 в Загрузки", "#1D4ED8");
        btnDownloadAll.setOnClickListener(v -> startBatchDownload());
        mainCard.addView(btnDownloadAll);

        btnRecordFallback = createRoundButton("🎙 Записать звук с динамика (резерв)", "#7C2D12");
        btnRecordFallback.setOnClickListener(v -> toggleFallbackRecording());
        mainCard.addView(btnRecordFallback);

        statusView = new TextView(this);
        statusView.setText("Статус: Ожидание ссылки из Suno 🎧");
        statusView.setTextColor(Color.parseColor("#10B981"));
        statusView.setTextSize(12f);
        statusView.setTypeface(Typeface.DEFAULT_BOLD);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(0, 12, 0, 4);
        mainCard.addView(statusView);

        logView = new TextView(this);
        logView.setText("Лог: готов");
        logView.setTextColor(Color.parseColor("#94A3B8"));
        logView.setTextSize(11f);
        logView.setPadding(0, 4, 0, 6);
        mainCard.addView(logView);

        bgWebView = new WebView(this);
        bgWebView.setLayoutParams(new LinearLayout.LayoutParams(1, 1));
        bgWebView.setVisibility(View.GONE);
        setupBackgroundWebView(bgWebView);
        mainCard.addView(bgWebView);

        LinearLayout playerCard = createCard();
        root.addView(playerCard);

        nowPlayingView = new TextView(this);
        nowPlayingView.setText("▶️ Нажмите на рабочий трек в списке ниже");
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

        playerCard.addView(createLabel("📂 Рабочие треки (нажмите вручную для запуска):"));
        filesListView = new ListView(this);
        filesListView.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 460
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
        }, "SunoBridge");

        wv.setWebViewClient(new WebViewClient() {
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
                    "  var audios = document.querySelectorAll('audio, source'); " +
                    "  for (var i=0; i<audios.length; i++) { " +
                    "    if (audios[i].src && window.SunoBridge) window.SunoBridge.onAudioFound(audios[i].src); " +
                    "    try { if (audios[i].play) audios[i].play(); } catch(e) {} " +
                    "  } " +
                    "  var html = document.documentElement ? document.documentElement.outerHTML : ''; " +
                    "  var m = html.match(/https?:\\/\\/[^\"'\\s<>]+\\.(?:mp3|m4a|aac|ogg|wav|m3u8)(?:\\?[^\"'\\s<>]*)?/gi); " +
                    "  if (m && window.SunoBridge) { for (var j=0; j<m.length; j++) window.SunoBridge.onAudioFound(m[j]); } " +
                    "})();",
                    null
                );
            }
        });
    }

    private void inspectPotentialAudioUrl(String url) {
        if (url == null) return;
        String low = url.toLowerCase(Locale.ROOT);
        if (low.contains(".mp3") || low.contains(".m4a") || low.contains(".aac") || low.contains(".ogg") || low.contains(".m3u8")
            || (low.contains("cloudfront.net") && (low.contains("clip") || low.contains("audio")))
            || (low.contains("cdn") && low.contains("suno"))) {
            if (!low.endsWith(".js") && !low.endsWith(".css") && !low.endsWith(".png") && !low.endsWith(".jpg") && !low.endsWith(".svg")) {
                addAudioCandidate(url);
            }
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
            .setMessage("Обнаружено ссылок: " + links.size() + "\n" + joined + "\n\nВставить и скачать трек?")
            .setPositiveButton("Скачать сейчас", (d, w) -> {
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
                .setTitle("⬇️ Скачать найденные треки?")
                .setMessage("Найдено ссылок Suno: " + links.size() + "\nСкачать в память телефона?")
                .setPositiveButton("Скачать", (d, w) -> startBatchDownload())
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
            Toast.makeText(this, "Вставьте хотя бы одну ссылку Suno (/s/... или /song/...)", Toast.LENGTH_LONG).show();
            return;
        }

        isBusy = true;
        btnDownloadAll.setEnabled(false);
        statusView.setText("Статус: ⏳ Загрузка MP3 (" + links.size() + ")...");

        new Thread(() -> {
            int okCount = 0;
            String lastSavedInfo = "";

            for (int i = 0; i < links.size(); i++) {
                final int idx = i + 1;
                final String rawUrl = links.get(i);
                setLog("[" + idx + "/" + links.size() + "] Поиск потока " + rawUrl);
                handler.post(() -> statusView.setText("Статус: 🔍 [" + idx + "/" + links.size() + "] Загрузка..."));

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
                    statusView.setText("Статус: ✅ Сохранено " + finalOk + " из " + links.size() + " (" + finalInfo + ")");
                } else {
                    statusView.setText("Статус: ❌ CDN 403 / формат не воспроизводится — нажмите «Записать звук»");
                }
            });
        }).start();
    }

    private String resolveAndDownloadSingle(String inputUrl) {
        synchronized (streamLock) {
            interceptedAudioUrls.clear();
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
            setLog("HTTP " + httpCode + " -> " + resolvedUrl);
        } catch (Exception e) {
            setLog("HTTP ошибка: " + e.getMessage());
        }

        final String targetPageUrl = resolvedUrl;
        handler.post(() -> bgWebView.loadUrl(targetPageUrl));

        long deadline = System.currentTimeMillis() + 8000L;
        while (System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(500);
            } catch (InterruptedException ignored) {}
            synchronized (streamLock) {
                if (pageFinishedFlag && !interceptedAudioUrls.isEmpty()) {
                    break;
                }
            }
        }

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

        List<String> finalCandidates;
        synchronized (streamLock) {
            finalCandidates = new ArrayList<>(interceptedAudioUrls);
        }
        if (songId != null) {
            String c1 = "https://cdn1.suno.ai/" + songId + ".mp3";
            String c2 = "https://cdn2.suno.ai/" + songId + ".mp3";
            if (!finalCandidates.contains(c1)) finalCandidates.add(c1);
            if (!finalCandidates.contains(c2)) finalCandidates.add(c2);
        }

        String safeTitle = sanitizeFileName(title);
        String suffix = (songId != null) ? songId.substring(0, 6) : String.valueOf(System.currentTimeMillis() % 10000);
        String fileName = safeTitle + "_" + suffix + ".mp3";

        for (String audioUrl : finalCandidates) {
            byte[] data = fetchAudioPayload(audioUrl, resolvedUrl);
            if (data != null && data.length >= MIN_FULL_TRACK_BYTES && looksLikeValidAudio(data)) {
                String savedWhere = writeAudioToDeviceStorage(fileName, data, "audio/mpeg");
                File checkFile = new File(getFilesDir(), "Suno_Songs/" + fileName);
                if (savedWhere != null && verifyFilePlayable(checkFile)) {
                    setLog("РАБОЧИЙ MP3 (" + (data.length / 1024) + " KB): " + savedWhere);
                    return fileName;
                } else {
                    if (checkFile.exists()) checkFile.delete();
                    setLog("Файл не прошёл проверку воспроизведения: " + audioUrl);
                }
            }
        }
        return null;
    }

    private byte[] fetchAudioPayload(String fileUrl, String refererUrl) {
        try {
            byte[] raw = fetchBytes(fileUrl, refererUrl);
            if (raw == null || raw.length == 0) return null;

            if (fileUrl.toLowerCase(Locale.ROOT).contains(".m3u8") || isM3u8Text(raw)) {
                String playlist = new String(raw, StandardCharsets.UTF_8);
                List<String> segUrls = parseM3u8Segments(playlist, fileUrl);
                if (!segUrls.isEmpty()) {
                    ByteArrayOutputStream combined = new ByteArrayOutputStream();
                    for (String seg : segUrls) {
                        byte[] part = fetchBytes(seg, refererUrl);
                        if (part != null && part.length > 0) {
                            combined.write(part);
                        }
                    }
                    return combined.toByteArray();
                }
                return null;
            }
            return raw;
        } catch (Exception e) {
            setLog("Ошибка обработки потока: " + e.getMessage());
            return null;
        }
    }

    private boolean isM3u8Text(byte[] data) {
        if (data.length < 7) return false;
        String head = new String(data, 0, Math.min(data.length, 64), StandardCharsets.UTF_8).trim();
        return head.startsWith("#EXTM3U");
    }

    private List<String> parseM3u8Segments(String playlist, String baseUrl) {
        List<String> out = new ArrayList<>();
        try {
            URL base = new URL(baseUrl);
            for (String line : playlist.split("\\r?\\n")) {
                String t = line.trim();
                if (t.isEmpty() || t.startsWith("#")) continue;
                URL segUrl = new URL(base, t);
                out.add(segUrl.toString());
            }
        } catch (Exception ignored) {}
        return out;
    }

    private boolean looksLikeValidAudio(byte[] data) {
        if (data == null || data.length < 16) return false;
        String head = new String(data, 0, Math.min(data.length, 64), StandardCharsets.UTF_8).trim().toLowerCase(Locale.ROOT);
        if (head.startsWith("<!doctype") || head.startsWith("<html") || head.startsWith("<?xml") || head.startsWith("{")) {
            return false;
        }
        return true;
    }

    private boolean verifyFilePlayable(File f) {
        if (f == null || !f.exists() || f.length() < MIN_FULL_TRACK_BYTES) return false;
        MediaPlayer mp = null;
        try {
            mp = new MediaPlayer();
            mp.setDataSource(f.getAbsolutePath());
            mp.prepare();
            int dur = mp.getDuration();
            return dur > 1000;
        } catch (Exception e) {
            return false;
        } finally {
            if (mp != null) {
                try { mp.release(); } catch (Exception ignored) {}
            }
        }
    }

    private byte[] fetchBytes(String fileUrl, String refererUrl) {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(fileUrl).openConnection();
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(60000);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Referer", refererUrl != null && !refererUrl.isEmpty() ? refererUrl : "https://suno.com/");
            conn.setRequestProperty("Origin", "https://suno.com");

            String cookies = CookieManager.getInstance().getCookie(fileUrl);
            if (cookies != null && !cookies.isEmpty()) {
                conn.setRequestProperty("Cookie", cookies);
            }

            int rc = conn.getResponseCode();
            if (rc == 200 || rc == 206) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                try (InputStream in = conn.getInputStream()) {
                    byte[] buf = new byte[32768];
                    int len;
                    while ((len = in.read(buf)) != -1) {
                        baos.write(buf, 0, len);
                    }
                }
                conn.disconnect();
                return baos.toByteArray();
            } else {
                setLog("HTTP " + rc + " <- " + fileUrl);
                conn.disconnect();
            }
        } catch (Exception e) {
            setLog("Ошибка чтения потока: " + e.getMessage());
        }
        return null;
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
            if (appFile.exists() && appFile.length() >= MIN_FULL_TRACK_BYTES) {
                locations.append("AppFiles");
            }
        } catch (Exception e) {
            setLog("AppFiles err: " + e.getMessage());
        }

        try {
            File pubDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Suno_Songs");
            if (!pubDir.exists()) pubDir.mkdirs();
            File pubFile = new File(pubDir, fileName);
            try (FileOutputStream fos = new FileOutputStream(pubFile, false)) {
                fos.write(data);
            }
            if (pubFile.exists() && pubFile.length() >= MIN_FULL_TRACK_BYTES) {
                if (locations.length() > 0) locations.append(" + ");
                locations.append("Download/Suno_Songs");
            }
        } catch (Exception e) {
            setLog("Download dir err: " + e.getMessage());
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
            }
        } catch (Exception e) {
            setLog("MediaStore err: " + e.getMessage());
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

    private void toggleFallbackRecording() {
        if (!isRecording) {
            try {
                File outDir = new File(getFilesDir(), "Suno_Songs");
                if (!outDir.exists()) outDir.mkdirs();
                currentRecordFile = new File(outDir, "Suno_Rec_" + (System.currentTimeMillis() % 100000) + ".m4a");

                mediaRecorder = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                    ? new MediaRecorder(this) : new MediaRecorder();
                mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
                mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                mediaRecorder.setAudioEncodingBitRate(192000);
                mediaRecorder.setAudioSamplingRate(44100);
                mediaRecorder.setOutputFile(currentRecordFile.getAbsolutePath());
                mediaRecorder.prepare();
                mediaRecorder.start();

                isRecording = true;
                btnRecordFallback.setText("⏹ Остановить запись трека");
                statusView.setText("Статус: 🎙 Идёт запись песни...");
            } catch (Exception e) {
                Toast.makeText(this, "Ошибка записи: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        } else {
            try {
                if (mediaRecorder != null) {
                    mediaRecorder.stop();
                    mediaRecorder.release();
                    mediaRecorder = null;
                }
            } catch (Exception ignored) {}
            isRecording = false;
            btnRecordFallback.setText("🎙 Записать звук с динамика (резерв)");
            if (currentRecordFile != null && currentRecordFile.exists() && currentRecordFile.length() > 1000) {
                try {
                    byte[] recBytes = readFileToBytes(currentRecordFile);
                    File pubDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Suno_Songs");
                    if (!pubDir.exists()) pubDir.mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(new File(pubDir, currentRecordFile.getName()), false)) {
                        fos.write(recBytes);
                    }
                } catch (Exception ignored) {}
            }
            refreshSavedFiles();
            statusView.setText("Статус: ✅ Запись сохранена: " + (currentRecordFile != null ? currentRecordFile.getName() : ""));
        }
    }

    private byte[] readFileToBytes(File f) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] buf = new byte[16384];
            int len;
            while ((len = fis.read(buf)) != -1) {
                baos.write(buf, 0, len);
            }
        }
        return baos.toByteArray();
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

    private void setLog(final String msg) {
        handler.post(() -> logView.setText("Лог: " + msg));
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
                        if (!(n.endsWith(".mp3") || n.endsWith(".m4a"))) continue;

                        // Пропускаем файлы, которые не воспроизводятся MediaPlayer (кроме свежих записей)
                        if (!n.startsWith("suno_rec_") && !verifyFilePlayable(f)) continue;

                        // Убираем дубли вида "name (1).mp3" из отображения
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
        btn.setTextSize(12f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(colorHex));
        bg.setCornerRadius(28f);
        btn.setBackground(bg);
        btn.setPadding(14, 14, 14, 14);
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
        if (mediaRecorder != null) {
            try {
                mediaRecorder.release();
            } catch (Exception ignored) {}
        }
        if (bgWebView != null) {
            try {
                bgWebView.destroy();
            } catch (Exception ignored) {}
        }
        super.onDestroy();
    }
}