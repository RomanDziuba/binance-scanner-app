package com.roman.version1;

import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.app.NotificationCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

// THEME: @android:style/Theme.Material.NoActionBar
public class MainActivity extends Activity {

    private static final String CHANNEL_ID = "seal_pro_downloads";

    private static final String[] PIPED_INSTANCES = {
            "https://pipedapi.kavin.rocks",
            "https://piped-api.garudalinux.org",
            "https://piped-api.lunar.icu",
            "https://api-piped.mha.fi",
            "https://pipedapi.adminforge.de",
            "https://api.piped.private.coffee",
            "https://pipedapi.leptons.xyz"
    };

    private static final String[] INVIDIOUS_INSTANCES = {
            "https://yewtu.be",
            "https://inv.nadeko.net",
            "https://invidious.nerdvpn.de",
            "https://yt.artemislena.eu",
            "https://invidious.flokinet.to"
    };

    private static final String[][] INNERTUBE_CLIENTS = {
            {"ANDROID", "19.29.37", "33", "3", "com.google.android.youtube/19.29.37 (Linux; U; Android 13)"},
            {"ANDROID_VR", "1.56.21", "32", "28", "com.google.android.apps.youtube.vr.oculus/1.56.21 (Linux; U; Android 12L)"},
            {"IOS", "19.29.1", "0", "5", "com.google.ios.youtube/19.29.1 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X)"},
            {"WEB_EMBEDDED_PLAYER", "1.20240724.01.00", "0", "56", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"}
    };

    private static class MediaFormatItem {
        final String label;
        final String quality;
        final String mimeType;
        final String ext;
        final String url;
        final boolean isAudioOnly;

        MediaFormatItem(String label, String quality, String mimeType, String ext,
                        String url, boolean isAudioOnly) {
            this.label = label;
            this.quality = quality;
            this.mimeType = mimeType;
            this.ext = ext;
            this.url = url;
            this.isAudioOnly = isAudioOnly;
        }
    }

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private OkHttpClient httpClient;

    private EditText etUrl;
    private Button btnModeVideo, btnModeAudio;
    private LinearLayout formatContainer;
    private TextView tvVideoTitle, tvStatus, tvProgressPercent, tvDiag;
    private ProgressBar progressBar;
    private Button btnDownload;

    private boolean isAudioMode = false;
    private String lastVideoId = null;
    private String currentVideoTitle = "YouTube Media";
    private final List<MediaFormatItem> videoFormats = new ArrayList<>();
    private final List<MediaFormatItem> audioFormats = new ArrayList<>();
    private MediaFormatItem selectedFormat = null;
    private volatile boolean isDownloading = false;
    private boolean suppressAutoFetch = false;

    private final Runnable autoFetchRunnable = () -> {
        String raw = etUrl != null ? etUrl.getText().toString().trim() : "";
        String vid = extractYouTubeId(raw);
        if (vid != null && !vid.equals(lastVideoId)) {
            startFetchFormats(vid);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        httpClient = new OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build();

        buildUi();
        refreshFormatChips();
        autoPasteAndFetchIfYouTubeLink();
    }

    private void buildUi() {
        ScrollView scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(Color.parseColor("#070B14"));
        scrollView.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 28, 24, 24);

        TextView tvHeader = new TextView(this);
        tvHeader.setText("🤵 ROMKA STUDIO");
        tvHeader.setTextColor(Color.parseColor("#E2E8F0"));
        tvHeader.setTextSize(24f);
        tvHeader.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(tvHeader);

        TextView tvSubHeader = new TextView(this);
        tvSubHeader.setText("Video resolutions & audio-only extractor");
        tvSubHeader.setTextColor(Color.parseColor("#64748B"));
        tvSubHeader.setTextSize(12f);
        tvSubHeader.setPadding(0, 2, 0, 18);
        root.addView(tvSubHeader);

        // Карточка ссылки (автопоиск при вставке/вводе)
        LinearLayout inputCard = createCard("#0F172A", "#1E293B", 20f);
        inputCard.setPadding(18, 18, 18, 18);

        etUrl = new EditText(this);
        etUrl.setHint("Paste YouTube video or Shorts URL...");
        etUrl.setHintTextColor(Color.parseColor("#475569"));
        etUrl.setTextColor(Color.parseColor("#F8FAFC"));
        etUrl.setTextSize(13f);
        etUrl.setSingleLine(true);
        etUrl.setBackground(createInputBg());
        etUrl.setPadding(16, 14, 16, 14);
        etUrl.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (suppressAutoFetch) return;
                uiHandler.removeCallbacks(autoFetchRunnable);
                String text = s != null ? s.toString().trim() : "";
                String vid = extractYouTubeId(text);
                if (vid != null) {
                    uiHandler.postDelayed(autoFetchRunnable, 350);
                } else if (text.isEmpty()) {
                    lastVideoId = null;
                    videoFormats.clear();
                    audioFormats.clear();
                    tvVideoTitle.setText("No media loaded yet");
                    refreshFormatChips();
                    setStatus("Ready", 0);
                    setDiag("");
                }
            }
        });
        inputCard.addView(etUrl);

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setPadding(0, 12, 0, 0);

        Button btnPaste = createPillButton("📋 Paste & Scan", "#2563EB", "#FFFFFF");
        LinearLayout.LayoutParams pasteParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pasteParams.setMargins(0, 0, 6, 0);
        btnPaste.setLayoutParams(pasteParams);
        btnPaste.setOnClickListener(v -> pasteFromClipboardAndFetch());
        actionRow.addView(btnPaste);

        Button btnClear = createPillButton("✕ Clear", "#1E293B", "#94A3B8");
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.55f);
        clearParams.setMargins(6, 0, 0, 0);
        btnClear.setLayoutParams(clearParams);
        btnClear.setOnClickListener(v -> {
            suppressAutoFetch = true;
            etUrl.setText("");
            suppressAutoFetch = false;
            lastVideoId = null;
            videoFormats.clear();
            audioFormats.clear();
            tvVideoTitle.setText("No media loaded yet");
            refreshFormatChips();
            setStatus("Ready", 0);
            setDiag("");
        });
        actionRow.addView(btnClear);

        inputCard.addView(actionRow);
        root.addView(inputCard);

        addSpacer(root, 14);

        // Карточка режима и качества
        LinearLayout mediaCard = createCard("#0F172A", "#1E293B", 20f);
        mediaCard.setPadding(18, 18, 18, 18);

        tvVideoTitle = new TextView(this);
        tvVideoTitle.setText("No media loaded yet");
        tvVideoTitle.setTextColor(Color.parseColor("#F1F5F9"));
        tvVideoTitle.setTextSize(15f);
        tvVideoTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvVideoTitle.setMaxLines(2);
        tvVideoTitle.setEllipsize(TextUtils.TruncateAt.END);
        mediaCard.addView(tvVideoTitle);

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.setPadding(0, 14, 0, 12);

        btnModeVideo = createPillButton("🎬 Video", "#38BDF8", "#070B14");
        LinearLayout.LayoutParams mVidParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mVidParams.setMargins(0, 0, 6, 0);
        btnModeVideo.setLayoutParams(mVidParams);
        btnModeVideo.setOnClickListener(v -> setAudioMode(false));
        modeRow.addView(btnModeVideo);

        btnModeAudio = createPillButton("🎵 Music / Audio", "#1E293B", "#CBD5E1");
        LinearLayout.LayoutParams mAudParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mAudParams.setMargins(6, 0, 0, 0);
        btnModeAudio.setLayoutParams(mAudParams);
        btnModeAudio.setOnClickListener(v -> setAudioMode(true));
        modeRow.addView(btnModeAudio);

        mediaCard.addView(modeRow);

        TextView tvFormatLabel = new TextView(this);
        tvFormatLabel.setText("Select resolution / stream:");
        tvFormatLabel.setTextColor(Color.parseColor("#94A3B8"));
        tvFormatLabel.setTextSize(12f);
        tvFormatLabel.setPadding(0, 0, 0, 8);
        mediaCard.addView(tvFormatLabel);

        HorizontalScrollView formatScroll = new HorizontalScrollView(this);
        formatScroll.setHorizontalScrollBarEnabled(false);

        formatContainer = new LinearLayout(this);
        formatContainer.setOrientation(LinearLayout.HORIZONTAL);
        formatScroll.addView(formatContainer);
        mediaCard.addView(formatScroll);

        root.addView(mediaCard);

        addSpacer(root, 14);

        // Карточка загрузки
        LinearLayout dlCard = createCard("#0F172A", "#1E293B", 20f);
        dlCard.setPadding(18, 18, 18, 18);

        btnDownload = createPillButton("⬇️ Download to Downloads", "#059669", "#FFFFFF");
        btnDownload.setEnabled(false);
        btnDownload.setAlpha(0.5f);
        btnDownload.setOnClickListener(v -> startMediaDownload());
        dlCard.addView(btnDownload);

        LinearLayout progHeader = new LinearLayout(this);
        progHeader.setOrientation(LinearLayout.HORIZONTAL);
        progHeader.setPadding(0, 14, 0, 6);

        tvStatus = new TextView(this);
        tvStatus.setText("Ready");
        tvStatus.setTextColor(Color.parseColor("#94A3B8"));
        tvStatus.setTextSize(12f);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tvStatus.setLayoutParams(statusParams);
        progHeader.addView(tvStatus);

        tvProgressPercent = new TextView(this);
        tvProgressPercent.setText("0%");
        tvProgressPercent.setTextColor(Color.parseColor("#38BDF8"));
        tvProgressPercent.setTextSize(12f);
        tvProgressPercent.setTypeface(Typeface.DEFAULT_BOLD);
        progHeader.addView(tvProgressPercent);

        dlCard.addView(progHeader);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        progressBar.getProgressDrawable().setColorFilter(
                Color.parseColor("#10B981"), android.graphics.PorterDuff.Mode.SRC_IN);
        dlCard.addView(progressBar);

        tvDiag = new TextView(this);
        tvDiag.setText("");
        tvDiag.setTextColor(Color.parseColor("#64748B"));
        tvDiag.setTextSize(10.5f);
        tvDiag.setPadding(0, 8, 0, 0);
        dlCard.addView(tvDiag);

        root.addView(dlCard);

        TextView tvSignature = new TextView(this);
        tvSignature.setText("Engineered & designed • Created by Dziuba Roman 2026");
        tvSignature.setTextColor(Color.parseColor("#263248"));
        tvSignature.setTextSize(9.5f);
        tvSignature.setTypeface(Typeface.create("sans-serif-light", Typeface.ITALIC));
        tvSignature.setGravity(Gravity.CENTER);
        tvSignature.setPadding(0, 36, 0, 6);
        root.addView(tvSignature);

        scrollView.addView(root);
        setContentView(scrollView);
    }

    private void setAudioMode(boolean audio) {
        isAudioMode = audio;
        updateModeButtonStyles();
        refreshFormatChips();
        if (videoFormats.isEmpty() && audioFormats.isEmpty()) {
            String vid = extractYouTubeId(etUrl.getText().toString().trim());
            if (vid != null) {
                startFetchFormats(vid);
            }
        }
    }

    private void updateModeButtonStyles() {
        styleChip(btnModeVideo, !isAudioMode);
        styleChip(btnModeAudio, isAudioMode);
    }

    private LinearLayout createCard(String bgHex, String strokeHex, float radius) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(bgHex));
        gd.setCornerRadius(radius);
        gd.setStroke(2, Color.parseColor(strokeHex));
        card.setBackground(gd);
        return card;
    }

    private GradientDrawable createInputBg() {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#070B14"));
        gd.setCornerRadius(14f);
        gd.setStroke(2, Color.parseColor("#1E293B"));
        return gd;
    }

    private Button createPillButton(String text, String bgHex, String textHex) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextColor(Color.parseColor(textHex));
        btn.setTextSize(13f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setAllCaps(false);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(bgHex));
        gd.setCornerRadius(28f);
        btn.setBackground(gd);
        btn.setPadding(20, 14, 20, 14);
        return btn;
    }

    private void addSpacer(LinearLayout parent, int dp) {
        View v = new View(this);
        float density = getResources().getDisplayMetrics().density;
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (dp * density)));
        parent.addView(v);
    }

    private void autoPasteAndFetchIfYouTubeLink() {
        String clip = getClipboardText();
        if (clip != null) {
            String vid = extractYouTubeId(clip);
            if (vid != null) {
                suppressAutoFetch = true;
                etUrl.setText(clip.trim());
                suppressAutoFetch = false;
                startFetchFormats(vid);
            }
        }
    }

    private void pasteFromClipboardAndFetch() {
        String clip = getClipboardText();
        if (clip != null && !clip.trim().isEmpty()) {
            String trimmed = clip.trim();
            suppressAutoFetch = true;
            etUrl.setText(trimmed);
            suppressAutoFetch = false;
            String vid = extractYouTubeId(trimmed);
            if (vid != null) {
                startFetchFormats(vid);
            } else {
                Toast.makeText(this, "Clipboard does not contain a YouTube link", Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show();
        }
    }

    private String getClipboardText() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence cs = cm.getPrimaryClip().getItemAt(0).getText();
                return cs != null ? cs.toString() : null;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String extractYouTubeId(String input) {
        if (input == null) return null;
        String[] patterns = {
                "(?:v=|/v/|/e/|/vi/|/u/\\w+/)([A-Za-z0-9_-]{11})",
                "(?:youtu\\.be/)([A-Za-z0-9_-]{11})",
                "(?:shorts/)([A-Za-z0-9_-]{11})",
                "(?:live/)([A-Za-z0-9_-]{11})",
                "(?:embed/)([A-Za-z0-9_-]{11})"
        };
        for (String p : patterns) {
            Matcher m = Pattern.compile(p).matcher(input);
            if (m.find()) return m.group(1);
        }
        String trimmed = input.trim();
        if (trimmed.matches("[A-Za-z0-9_-]{11}")) {
            return trimmed;
        }
        return null;
    }

    private void startFetchFormats(String videoId) {
        if (videoId == null) return;
        lastVideoId = videoId;
        videoFormats.clear();
        audioFormats.clear();
        refreshFormatChips();

        btnDownload.setEnabled(false);
        btnDownload.setAlpha(0.5f);
        setStatus("Auto-scanning stream sources...", 15);
        setDiag("ID: " + videoId);

        new Thread(() -> {
            String[] sourceUsed = {"none"};
            boolean ok = resolveStreamsAutomatically(videoId, sourceUsed);
            if (!ok) {
                fetchOEmbedTitleIfPossible(videoId);
            }

            final boolean success = ok && (!videoFormats.isEmpty() || !audioFormats.isEmpty());
            final String srcName = sourceUsed[0];
            uiHandler.post(() -> {
                if (success) {
                    tvVideoTitle.setText(currentVideoTitle);
                    refreshFormatChips();
                    setStatus("Ready (" + videoFormats.size() + " video / " + audioFormats.size() + " audio)", 0);
                    setDiag("Source: " + srcName);
                } else {
                    tvVideoTitle.setText(currentVideoTitle);
                    refreshFormatChips();
                    setStatus("No direct media streams returned", 0);
                    setDiag("Tried Piped, Invidious & YouTube clients");
                }
            });
        }).start();
    }

    private boolean resolveStreamsAutomatically(String videoId, String[] sourceUsed) {
        if (fetchFromPipedInstances(videoId, sourceUsed)) return true;
        if (fetchFromInvidiousInstances(videoId, sourceUsed)) return true;
        for (String[] clientCfg : INNERTUBE_CLIENTS) {
            if (fetchFromInnertubeClient(videoId, clientCfg, sourceUsed)) {
                return true;
            }
        }
        return false;
    }

    private boolean fetchFromPipedInstances(String videoId, String[] sourceUsed) {
        for (String base : PIPED_INSTANCES) {
            try {
                uiHandler.post(() -> setDiag("Trying Piped: " + base));
                Request req = new Request.Builder()
                        .url(base + "/streams/" + videoId)
                        .header("User-Agent", "Mozilla/5.0")
                        .build();
                try (Response resp = httpClient.newCall(req).execute()) {
                    if (!resp.isSuccessful() || resp.body() == null) continue;
                    JSONObject json = new JSONObject(resp.body().string());
                    if (json.has("error") && json.optJSONArray("videoStreams") == null) continue;

                    String title = json.optString("title", "YouTube_" + videoId);
                    currentVideoTitle = sanitizeFileName(title);

                    List<MediaFormatItem> vList = new ArrayList<>();
                    List<MediaFormatItem> aList = new ArrayList<>();

                    JSONArray vStreams = json.optJSONArray("videoStreams");
                    if (vStreams != null) {
                        for (int i = 0; i < vStreams.length(); i++) {
                            JSONObject s = vStreams.optJSONObject(i);
                            if (s == null) continue;
                            String url = s.optString("url", "");
                            if (!isValidMediaUrl(url)) continue;
                            String quality = s.optString("quality", "Video");
                            String mime = s.optString("mimeType", "video/mp4");
                            String ext = mime.contains("webm") ? "webm" : "mp4";
                            boolean videoOnly = s.optBoolean("videoOnly", true);
                            String tag = quality + (videoOnly ? "" : " +Audio");
                            vList.add(new MediaFormatItem(tag, quality, mime, ext, url, false));
                        }
                    }

                    JSONArray aStreams = json.optJSONArray("audioStreams");
                    if (aStreams != null) {
                        for (int i = 0; i < aStreams.length(); i++) {
                            JSONObject s = aStreams.optJSONObject(i);
                            if (s == null) continue;
                            String url = s.optString("url", "");
                            if (!isValidMediaUrl(url)) continue;
                            String quality = s.optString("quality", "Audio");
                            String mime = s.optString("mimeType", "audio/mp4");
                            long bitrate = s.optLong("bitrate", 0);
                            int kbps = bitrate > 0 ? (int) (bitrate / 1000) : 0;
                            String label = kbps > 0 ? (kbps + "kbps • M4A") : (quality + " • M4A");
                            aList.add(new MediaFormatItem(label, quality, mime, "m4a", url, true));
                        }
                    }

                    if (!vList.isEmpty() || !aList.isEmpty()) {
                        videoFormats.clear();
                        audioFormats.clear();
                        videoFormats.addAll(vList);
                        audioFormats.addAll(aList);
                        sourceUsed[0] = "Piped (" + base + ")";
                        return true;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    private boolean fetchFromInvidiousInstances(String videoId, String[] sourceUsed) {
        for (String base : INVIDIOUS_INSTANCES) {
            try {
                uiHandler.post(() -> setDiag("Trying Invidious: " + base));
                Request req = new Request.Builder()
                        .url(base + "/api/v1/videos/" + videoId)
                        .header("User-Agent", "Mozilla/5.0")
                        .build();
                try (Response resp = httpClient.newCall(req).execute()) {
                    if (!resp.isSuccessful() || resp.body() == null) continue;
                    JSONObject json = new JSONObject(resp.body().string());
                    String title = json.optString("title", "YouTube_" + videoId);
                    currentVideoTitle = sanitizeFileName(title);

                    List<MediaFormatItem> vList = new ArrayList<>();
                    List<MediaFormatItem> aList = new ArrayList<>();

                    JSONArray formatStreams = json.optJSONArray("formatStreams");
                    if (formatStreams != null) {
                        for (int i = 0; i < formatStreams.length(); i++) {
                            JSONObject f = formatStreams.optJSONObject(i);
                            if (f == null) continue;
                            String url = f.optString("url", "");
                            if (!isValidMediaUrl(url)) continue;
                            String quality = f.optString("qualityLabel", f.optString("quality", "MP4"));
                            String mime = f.optString("type", "video/mp4");
                            String ext = mime.contains("webm") ? "webm" : "mp4";
                            vList.add(new MediaFormatItem(quality + " +Audio", quality, mime, ext, url, false));
                        }
                    }

                    JSONArray adaptiveFormats = json.optJSONArray("adaptiveFormats");
                    if (adaptiveFormats != null) {
                        for (int i = 0; i < adaptiveFormats.length(); i++) {
                            JSONObject f = adaptiveFormats.optJSONObject(i);
                            if (f == null) continue;
                            String url = f.optString("url", "");
                            if (!isValidMediaUrl(url)) continue;
                            String mime = f.optString("type", "");
                            long bitrate = f.optLong("bitrate", 0);
                            if (mime.startsWith("audio/")) {
                                int kbps = bitrate > 0 ? (int) (bitrate / 1000) : 128;
                                aList.add(new MediaFormatItem(kbps + "kbps • M4A", kbps + "kbps", mime, "m4a", url, true));
                            } else if (mime.startsWith("video/")) {
                                String q = f.optString("qualityLabel", "");
                                if (!q.isEmpty()) {
                                    String ext = mime.contains("webm") ? "webm" : "mp4";
                                    vList.add(new MediaFormatItem(q, q, mime, ext, url, false));
                                }
                            }
                        }
                    }

                    if (!vList.isEmpty() || !aList.isEmpty()) {
                        videoFormats.clear();
                        audioFormats.clear();
                        videoFormats.addAll(vList);
                        audioFormats.addAll(aList);
                        sourceUsed[0] = "Invidious (" + base + ")";
                        return true;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    private boolean fetchFromInnertubeClient(String videoId, String[] cfg, String[] sourceUsed) {
        try {
            String clientName = cfg[0];
            String clientVersion = cfg[1];
            String androidSdk = cfg[2];
            String clientIdHeader = cfg[3];
            String userAgent = cfg[4];

            uiHandler.post(() -> setDiag("Trying client: " + clientName));

            JSONObject client = new JSONObject();
            client.put("clientName", clientName);
            client.put("clientVersion", clientVersion);
            if (!"0".equals(androidSdk)) {
                client.put("androidSdkVersion", Integer.parseInt(androidSdk));
            }
            client.put("hl", "en");

            JSONObject context = new JSONObject();
            context.put("client", client);

            JSONObject bodyJson = new JSONObject();
            bodyJson.put("videoId", videoId);
            bodyJson.put("context", context);
            bodyJson.put("contentCheckOk", true);
            bodyJson.put("racyCheckOk", true);

            RequestBody reqBody = RequestBody.create(
                    MediaType.parse("application/json; charset=utf-8"),
                    bodyJson.toString()
            );

            Request req = new Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                    .header("User-Agent", userAgent)
                    .header("X-YouTube-Client-Name", clientIdHeader)
                    .header("X-YouTube-Client-Version", clientVersion)
                    .post(reqBody)
                    .build();

            try (Response resp = httpClient.newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) return false;
                JSONObject root = new JSONObject(resp.body().string());

                JSONObject videoDetails = root.optJSONObject("videoDetails");
                if (videoDetails != null) {
                    String t = videoDetails.optString("title", "");
                    if (!t.isEmpty()) currentVideoTitle = sanitizeFileName(t);
                }

                JSONObject streamingData = root.optJSONObject("streamingData");
                if (streamingData == null) return false;

                List<MediaFormatItem> vList = new ArrayList<>();
                List<MediaFormatItem> aList = new ArrayList<>();

                JSONArray formats = streamingData.optJSONArray("formats");
                if (formats != null) {
                    for (int i = 0; i < formats.length(); i++) {
                        JSONObject f = formats.optJSONObject(i);
                        if (f == null) continue;
                        String url = f.optString("url", "");
                        if (!isValidMediaUrl(url)) continue;
                        String quality = f.optString("qualityLabel", "MP4");
                        String mime = f.optString("mimeType", "video/mp4");
                        vList.add(new MediaFormatItem(quality + " +Audio", quality, mime, "mp4", url, false));
                    }
                }

                JSONArray adaptive = streamingData.optJSONArray("adaptiveFormats");
                if (adaptive != null) {
                    for (int i = 0; i < adaptive.length(); i++) {
                        JSONObject f = adaptive.optJSONObject(i);
                        if (f == null) continue;
                        String url = f.optString("url", "");
                        if (!isValidMediaUrl(url)) continue;
                        String mime = f.optString("mimeType", "");
                        long bitrate = f.optLong("bitrate", 0);
                        if (mime.startsWith("audio/")) {
                            int kbps = bitrate > 0 ? (int) (bitrate / 1000) : 128;
                            aList.add(new MediaFormatItem(kbps + "kbps • M4A", kbps + "kbps", mime, "m4a", url, true));
                        } else if (mime.startsWith("video/")) {
                            String q = f.optString("qualityLabel", "");
                            if (!q.isEmpty()) {
                                String ext = mime.contains("webm") ? "webm" : "mp4";
                                vList.add(new MediaFormatItem(q, q, mime, ext, url, false));
                            }
                        }
                    }
                }

                if (!vList.isEmpty() || !aList.isEmpty()) {
                    videoFormats.clear();
                    audioFormats.clear();
                    videoFormats.addAll(vList);
                    audioFormats.addAll(aList);
                    sourceUsed[0] = "YouTube (" + clientName + ")";
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private boolean isValidMediaUrl(String url) {
        if (url == null || url.trim().isEmpty()) return false;
        String lower = url.toLowerCase();
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false;
        if (lower.contains("i.ytimg.com") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp")) {
            return false;
        }
        return true;
    }

    private void fetchOEmbedTitleIfPossible(String videoId) {
        try {
            String watchUrl = URLEncoder.encode("https://www.youtube.com/watch?v=" + videoId, "UTF-8");
            Request req = new Request.Builder()
                    .url("https://www.youtube.com/oembed?url=" + watchUrl + "&format=json")
                    .header("User-Agent", "Mozilla/5.0")
                    .build();
            try (Response resp = httpClient.newCall(req).execute()) {
                if (resp.isSuccessful() && resp.body() != null) {
                    JSONObject obj = new JSONObject(resp.body().string());
                    String title = obj.optString("title", "");
                    if (!title.isEmpty()) {
                        currentVideoTitle = sanitizeFileName(title);
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void refreshFormatChips() {
        formatContainer.removeAllViews();
        List<MediaFormatItem> list = isAudioMode ? audioFormats : videoFormats;

        if (list.isEmpty()) {
            selectedFormat = null;
            btnDownload.setEnabled(false);
            btnDownload.setAlpha(0.5f);
            TextView emptyTv = new TextView(this);
            emptyTv.setText(isAudioMode ? "No direct audio streams available" : "No direct video streams available");
            emptyTv.setTextColor(Color.parseColor("#64748B"));
            emptyTv.setTextSize(12f);
            formatContainer.addView(emptyTv);
            return;
        }

        selectedFormat = list.get(0);
        btnDownload.setEnabled(true);
        btnDownload.setAlpha(1.0f);

        final List<Button> chipButtons = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            final MediaFormatItem item = list.get(i);
            Button chip = new Button(this);
            chip.setText(item.label);
            chip.setTextSize(12f);
            chip.setAllCaps(false);
            chip.setSingleLine(true);

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, 0, 10, 0);
            chip.setLayoutParams(params);
            chip.setPadding(24, 12, 24, 12);

            styleChip(chip, i == 0);
            chip.setOnClickListener(v -> {
                selectedFormat = item;
                for (Button b : chipButtons) {
                    styleChip(b, b == chip);
                }
            });

            chipButtons.add(chip);
            formatContainer.addView(chip);
        }
    }

    private void styleChip(Button chip, boolean selected) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(24f);
        if (selected) {
            gd.setColor(Color.parseColor("#38BDF8"));
            chip.setTextColor(Color.parseColor("#070B14"));
            chip.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            gd.setColor(Color.parseColor("#1E293B"));
            chip.setTextColor(Color.parseColor("#CBD5E1"));
            chip.setTypeface(Typeface.DEFAULT);
        }
        chip.setBackground(gd);
    }

    private void startMediaDownload() {
        if (selectedFormat == null || isDownloading) return;
        isDownloading = true;
        btnDownload.setEnabled(false);
        btnDownload.setAlpha(0.5f);
        setStatus("Starting download...", 1);

        final boolean wantAudio = isAudioMode;
        final List<MediaFormatItem> candidates = new ArrayList<>();
        candidates.add(selectedFormat);
        for (MediaFormatItem item : (wantAudio ? audioFormats : videoFormats)) {
            if (!item.url.equals(selectedFormat.url)) {
                candidates.add(item);
            }
        }

        new Thread(() -> {
            boolean saved = tryDownloadCandidates(candidates);
            if (!saved && lastVideoId != null) {
                uiHandler.post(() -> setStatus("Refreshing stream tokens automatically...", 5));
                String[] src = {"auto"};
                if (resolveStreamsAutomatically(lastVideoId, src)) {
                    List<MediaFormatItem> fresh = new ArrayList<>(wantAudio ? audioFormats : videoFormats);
                    saved = tryDownloadCandidates(fresh);
                }
            }

            final boolean success = saved;
            uiHandler.post(() -> {
                isDownloading = false;
                btnDownload.setEnabled(true);
                btnDownload.setAlpha(1.0f);
                if (!success) {
                    setStatus("Stream blocked or expired on server", 0);
                    Toast.makeText(MainActivity.this, "Could not download valid media stream", Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private boolean tryDownloadCandidates(List<MediaFormatItem> candidates) {
        for (MediaFormatItem target : candidates) {
            if (!isValidMediaUrl(target.url)) continue;

            final String fileName = currentVideoTitle + "_" + sanitizeFileName(target.quality) + "." + target.ext;
            Request req = new Request.Builder()
                    .url(target.url)
                    .header("User-Agent", "com.google.android.youtube/19.29.37 (Linux; U; Android 13)")
                    .header("Referer", "https://www.youtube.com/")
                    .header("Origin", "https://www.youtube.com")
                    .build();

            File tempFile = new File(getCacheDir(), "dl_check_" + System.currentTimeMillis() + "." + target.ext);
            try (Response response = httpClient.newCall(req).execute()) {
                if (!response.isSuccessful() || response.body() == null) continue;

                String contentType = response.header("Content-Type", "");
                if (contentType != null && contentType.toLowerCase().contains("text/html")) {
                    continue;
                }

                ResponseBody body = response.body();
                long totalBytes = body.contentLength();
                byte[] buffer = new byte[16384];
                long downloaded = 0;
                int lastPercent = -1;

                try (InputStream in = body.byteStream();
                     FileOutputStream tmpOut = new FileOutputStream(tempFile)) {
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        tmpOut.write(buffer, 0, read);
                        downloaded += read;
                        if (totalBytes > 0) {
                            int pct = (int) ((downloaded * 100L) / totalBytes);
                            if (pct != lastPercent) {
                                lastPercent = pct;
                                final int p = pct;
                                uiHandler.post(() -> setStatus("Downloading " + fileName, p));
                            }
                        } else {
                            uiHandler.post(() -> setStatus("Downloading " + fileName + " (" + (downloaded / 1024) + " KB)", 50));
                        }
                    }
                    tmpOut.flush();
                }

                // Отсекаем мелкие заглушки/ошибки (настоящее видео/аудио обычно заметно больше 32 КБ)
                if (!tempFile.exists() || tempFile.length() < 32768L) {
                    tempFile.delete();
                    continue;
                }

                copyTempToDownloads(tempFile, fileName, target.mimeType);
                tempFile.delete();

                uiHandler.post(() -> {
                    setStatus("Saved to Downloads: " + fileName, 100);
                    showDoneNotification(fileName);
                    Toast.makeText(MainActivity.this, "Saved to Downloads", Toast.LENGTH_LONG).show();
                });
                return true;
            } catch (Exception ignored) {
                if (tempFile.exists()) tempFile.delete();
            }
        }
        return false;
    }

    private void copyTempToDownloads(File srcFile, String fileName, String mimeType) throws IOException {
        try (InputStream in = new java.io.FileInputStream(srcFile);
             OutputStream out = openDownloadOutputStream(fileName, mimeType)) {
            byte[] buf = new byte[16384];
            int len;
            while ((len = in.read(buf)) != -1) {
                out.write(buf, 0, len);
            }
            out.flush();
        }
    }

    private OutputStream openDownloadOutputStream(String fileName, String mimeType) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            values.put(MediaStore.Downloads.MIME_TYPE, mimeType != null && !mimeType.isEmpty() ? mimeType : "*/*");
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);

            Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IOException("MediaStore insert failed");
            OutputStream os = getContentResolver().openOutputStream(uri);
            if (os == null) throw new IOException("Cannot open output stream");
            return os;
        } else {
            File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (!dir.exists() && !dir.mkdirs()) {
                throw new IOException("Cannot create Downloads directory");
            }
            return new FileOutputStream(new File(dir, fileName));
        }
    }

    private void showDoneNotification(String fileName) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID, "Seal Downloads", NotificationManager.IMPORTANCE_DEFAULT);
                nm.createNotificationChannel(ch);
            }
            NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Download completed")
                    .setContentText(fileName)
                    .setAutoCancel(true);
            nm.notify((int) (System.currentTimeMillis() & 0x7FFFFFFF), builder.build());
        } catch (Exception ignored) {
        }
    }

    private void setStatus(String text, int percent) {
        tvStatus.setText(text);
        int clamped = Math.max(0, Math.min(100, percent));
        progressBar.setProgress(clamped);
        tvProgressPercent.setText(clamped + "%");
    }

    private void setDiag(String text) {
        tvDiag.setText(text);
    }

    private String sanitizeFileName(String name) {
        if (name == null || name.trim().isEmpty()) return "media_file";
        String cleaned = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (cleaned.length() > 64) cleaned = cleaned.substring(0, 64);
        return cleaned.isEmpty() ? "media_file" : cleaned;
    }
}