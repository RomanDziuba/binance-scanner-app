package com.sunodownload.version1;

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
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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
    private final StringBuilder debugLogBuffer = new StringBuilder();
    private volatile boolean isBusy = false;
    private String lastPromptedClip = "";

    private final Object streamLock = new Object();
    private final List<String> interceptedAudioUrls = new ArrayList<>();
    private final List<String> interceptedMetaDump = new ArrayList<>();
    private final List<String> playerEvents = new ArrayList<>();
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
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
        "SunoAndroid/1.0 (Linux; Android 13)"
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

        handler.postDelayed(this::dismissSplashScreen, 1500);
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
        badge.setText("v18 • FULL INTERCEPT & BRUTE MATRIX");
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

        TextView loading = new TextView(this);
        loading.setText("Завантаження...");
        loading.setTextColor(Color.parseColor("#94A3B8"));
        loading.setTextSize(12f);
        loading.setGravity(Gravity.CENTER);
        loading.setPadding(0, 28, 0, 0);
        splash.addView(loading);

        splashView = splash;
    }

    private void dismissSplashScreen() {
        if (splashView == null || splashView.getVisibility() == View.GONE) return;
        splashView.animate()
            .alpha(0f)
            .setDuration(320)
            .withEndAction(() -> {
                splashView.setVisibility(View.GONE);
                handler.postDelayed(this::checkClipboardAndOfferDownload, 250);
            })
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

                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3f);
                paint.setColor(Color.parseColor("#334155"));
                canvas.drawRect(b.left + 1.5f, b.top + 1.5f, b.left + w - 1.5f, b.top + h - 1.5f, paint);
            }

            @Override
            public void setAlpha(int alpha) {
                paint.setAlpha(alpha);
            }

            @Override
            public void setColorFilter(ColorFilter colorFilter) {
                paint.setColorFilter(colorFilter);
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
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
        header.setText("Suno Download Master v18");
        header.setTextColor(Color.parseColor("#38BDF8"));
        header.setTextSize(19f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        titleRow.addView(header);

        root.addView(titleRow);

        TextView subHeader = new TextView(this);
        subHeader.setText("Dziuba Roman 2026 • sunodownload");
        subHeader.setTextColor(Color.parseColor("#94A3B8"));
        subHeader.setTextSize(11.5f);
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
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.05f);
        lp1.setMargins(0, 0, 4, 0);
        btnPasteClipboard.setLayoutParams(lp1);
        btnPasteClipboard.setOnClickListener(v -> pasteFromClipboard(true));
        row1.addView(btnPasteClipboard);

        btnCopyLog = createRoundButton("📄 Лог", "#3730A3");
        LinearLayout.LayoutParams lpMid = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f);
        lpMid.setMargins(4, 0, 4, 0);
        btnCopyLog.setLayoutParams(lpMid);
        btnCopyLog.setOnClickListener(v -> copyDebugLogToClipboard());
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
            clearDebugLog();
        });
        row1.addView(btnClear);
        mainCard.addView(row1);

        btnDownloadAll = createRoundButton("⬇️ Полный перехват и матрица (v18)", "#1D4ED8");
        btnDownloadAll.setOnClickListener(v -> startBatchDownload());
        mainCard.addView(btnDownloadAll);

        statusView = new TextView(this);
        statusView.setText("Статус: Готов к полному перехвату 🎧");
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
        nowPlayingView.setText("▶️ Нажмите на сохранённый трек в списке ниже");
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

        playerCard.addView(createLabel("📂 Проверенные файлы (нажмите вручную для запуска):"));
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
    }

    private void showInfoDialog() {
        ScrollView infoScroll = new ScrollView(this);
        infoScroll.setBackgroundColor(Color.parseColor("#141414"));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(28, 24, 28, 24);
        infoScroll.addView(box);

        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        headRow.setPadding(0, 0, 0, 14);

        ImageView flag = new ImageView(this);
        flag.setImageDrawable(createUkraineFlagDrawable(60, 40));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(78, 52);
        flp.setMargins(0, 0, 12, 0);
        flag.setLayoutParams(flp);
        headRow.addView(flag);

        TextView title = new TextView(this);
        title.setText("Suno download master\nDziuba Roman • 2026");
        title.setTextColor(Color.parseColor("#38BDF8"));
        title.setTextSize(16f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        headRow.addView(title);
        box.addView(headRow);

        TextView uaText = new TextView(this);
        uaText.setText(
            "Suno download master, розробник Дзюба Роман, 2026.\n" +
            "Сподіваюсь Вам сподобався цей додаток! Він абсолютно безкоштовний!\n" +
            "Якщо є бажання, то ви завжди можете подякувати!)))"
        );
        uaText.setTextColor(Color.parseColor("#F8FAFC"));
        uaText.setTextSize(13f);
        uaText.setPadding(0, 0, 0, 14);
        box.addView(uaText);

        TextView enText = new TextView(this);
        enText.setText(
            "Suno download master, developer Dziuba Roman, 2026.\n" +
            "I hope you liked this app! It is completely free!\n" +
            "If you wish, you can always say thank you!)))"
        );
        enText.setTextColor(Color.parseColor("#CBD5E1"));
        enText.setTextSize(12.5f);
        enText.setPadding(0, 0, 0, 16);
        box.addView(enText);

        TextView monoLabel = new TextView(this);
        monoLabel.setText("💳 Monobank — натисніть, щоб скопіювати номер картки:");
        monoLabel.setTextColor(Color.parseColor("#FACC15"));
        monoLabel.setTextSize(13f);
        monoLabel.setTypeface(Typeface.DEFAULT_BOLD);
        monoLabel.setPadding(0, 0, 0, 8);
        box.addView(monoLabel);

        box.addView(createCardCopyButton("4441111079514034   ₴ (ГРН)", "4441111079514034", "#0F766E"));
        box.addView(createCardCopyButton("4874100087586429   $ (USD)", "4874100087586429", "#1D4ED8"));
        box.addView(createCardCopyButton("4874100087586429   € (EUR)", "4874100087586429", "#3730A3"));

        new AlertDialog.Builder(this)
            .setView(infoScroll)
            .setPositiveButton("Закрити", null)
            .show();
    }

    private Button createCardCopyButton(String label, String cardNumber, String colorHex) {
        Button b = createRoundButton("📋 " + label, colorHex);
        b.setOnClickListener(v -> {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Monobank Card", cardNumber));
                    Toast.makeText(this, "Скопійовано: " + cardNumber, Toast.LENGTH_SHORT).show();
                }
            } catch (Exception e) {
                Toast.makeText(this, "Помилка копіювання", Toast.LENGTH_SHORT).show();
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
        ws.setUserAgentString(USER_AGENT_0());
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
            public void onInterceptField(String fieldName, String detail) {
                synchronized (streamLock) {
                    String line = fieldName + "=" + (detail != null ? detail : "");
                    if (!interceptedMetaDump.contains(line) && interceptedMetaDump.size() < 120) {
                        interceptedMetaDump.add(line);
                    }
                }
                if (detail != null) {
                    extractUrlsFromText(detail);
                }
            }
        }, "SunoBridge");

        wv.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                view.evaluateJavascript(
                    "(function() { " +
                    "  if (window.__sunoDeepHookV18) return; window.__sunoDeepHookV18 = true; " +
                    "  function send(k, v) { try { if (window.SunoBridge) window.SunoBridge.onInterceptField(k, String(v||'')); } catch(e) {} } " +
                    "  if (window.URL && window.URL.createObjectURL) { " +
                    "    var origU = window.URL.createObjectURL; " +
                    "    window.URL.createObjectURL = function(obj) { " +
                    "      var r = origU.call(this, obj); " +
                    "      send('blob_url', (obj && obj.type ? obj.type + ':' : '') + r); return r; " +
                    "    }; " +
                    "  } " +
                    "  var origFetch = window.fetch; " +
                    "  if (origFetch) { " +
                    "    window.fetch = function(input, init) { " +
                    "      var u = typeof input === 'string' ? input : (input && input.url ? input.url : ''); " +
                    "      send('fetch_req', u); " +
                    "      return origFetch.apply(this, arguments).then(function(resp) { " +
                    "        try { " +
                    "          var hdrs = []; resp.headers.forEach(function(val, key){ hdrs.push(key+'='+val); }); " +
                    "          send('fetch_hdr[' + resp.status + ']', u + ' | ' + hdrs.join(';')); " +
                    "          var ct = resp.headers.get('content-type') || ''; " +
                    "          if (ct.indexOf('json') !== -1 || ct.indexOf('text') !== -1 || ct.indexOf('mpegurl') !== -1) { " +
                    "            resp.clone().text().then(function(t){ if (t && t.length < 250000) send('fetch_body', u + ' :: ' + t); }).catch(function(){}); " +
                    "          } " +
                    "        } catch(e) {} " +
                    "        return resp; " +
                    "      }); " +
                    "    }; " +
                    "  } " +
                    "  var origOpen = XMLHttpRequest.prototype.open; " +
                    "  XMLHttpRequest.prototype.open = function(m, u) { send('xhr_open', m + ' ' + u); return origOpen.apply(this, arguments); }; " +
                    "  var origSend = XMLHttpRequest.prototype.send; " +
                    "  XMLHttpRequest.prototype.send = function() { " +
                    "    this.addEventListener('readystatechange', function() { " +
                    "      if (this.readyState === 4) { " +
                    "        try { send('xhr_hdr[' + this.status + ']', (this.responseURL||'') + ' | ' + this.getAllResponseHeaders()); } catch(e) {} " +
                    "      } " +
                    "    }); " +
                    "    return origSend.apply(this, arguments); " +
                    "  }; " +
                    "  if (window.MediaSource && MediaSource.prototype.addSourceBuffer) { " +
                    "    var origSB = MediaSource.prototype.addSourceBuffer; " +
                    "    MediaSource.prototype.addSourceBuffer = function(mime) { send('mse_mime', mime); return origSB.apply(this, arguments); }; " +
                    "  } " +
                    "  if (window.AudioContext && AudioContext.prototype.decodeAudioData) { " +
                    "    var origDec = AudioContext.prototype.decodeAudioData; " +
                    "    AudioContext.prototype.decodeAudioData = function(buf) { send('audio_decode_bytes', buf ? buf.byteLength : 0); return origDec.apply(this, arguments); }; " +
                    "  } " +
                    "})();",
                    null
                );
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (request != null && request.getUrl() != null) {
                    String u = request.getUrl().toString();
                    Map<String, String> rh = request.getRequestHeaders();
                    StringBuilder sb = new StringBuilder(u);
                    if (rh != null && !rh.isEmpty()) {
                        sb.append(" | reqHdr=").append(rh.toString());
                    }
                    synchronized (streamLock) {
                        if (interceptedMetaDump.size() < 120) {
                            interceptedMetaDump.add("req: " + sb.toString());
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
                    "  if (nd && window.SunoBridge) window.SunoBridge.onInterceptField('__NEXT_DATA__', nd.textContent.slice(0, 4000)); " +
                    "  var scripts = document.querySelectorAll('script[type=\"application/json\"], script[type=\"application/ld+json\"]'); " +
                    "  for (var i=0; i<scripts.length; i++) { " +
                    "    if (window.SunoBridge) window.SunoBridge.onInterceptField('json_script_' + i, scripts[i].textContent.slice(0, 2000)); " +
                    "  } " +
                    "  var html = document.documentElement ? document.documentElement.outerHTML : ''; " +
                    "  var m = html.match(/https?:\\/\\/[^\"'\\s<>\\\\]+/gi); " +
                    "  if (m && window.SunoBridge) { for (var j=0; j<Math.min(m.length, 150); j++) window.SunoBridge.onAudioFound(m[j].replace(/\\\\u002F/g, '/')); } " +
                    "})();",
                    null
                );
            }
        });
    }

    private String USER_AGENT_0() {
        return USER_AGENTS[0];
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
            || low.contains(".m3u8") || low.contains(".mpd") || low.contains("cloudfront.net")
            || low.contains("suno.ai") || low.contains("suno.com") || low.contains("audio") || low.contains("clip")) {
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
        if (splashView == null || splashView.getVisibility() == View.GONE) {
            handler.postDelayed(this::checkClipboardAndOfferDownload, 350);
        }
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
            .setMessage("Обнаружено ссылок: " + links.size() + "\n" + joined + "\n\nВставить и запустить v18?")
            .setPositiveButton("Запустить v18", (d, w) -> {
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
                .setTitle("⬇️ Запустить v18?")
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
        appendLog("=== SUNO DOWNLOAD MASTER v18 (ALL FIELDS & VARIANTS) ===");
        statusView.setText("Статус: ⏳ Полный перехват и перебор...");

        new Thread(() -> {
            int okCount = 0;
            String lastSavedInfo = "";

            for (int i = 0; i < links.size(); i++) {
                final int idx = i + 1;
                final String rawUrl = links.get(i);
                appendLog("[" + idx + "/" + links.size() + "] URL: " + rawUrl);
                handler.post(() -> statusView.setText("Статус: 🔍 [" + idx + "/" + links.size() + "] Матрица v18..."));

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
                    statusView.setText("Статус: 🔒 Открытый поток не найден (лог скопируй через 📄 Лог)");
                }
            });
        }).start();
    }

    private static class FetchResult {
        int httpCode;
        String contentType;
        String headersSummary;
        byte[] bytes;
        String error;
    }

    private String resolveAndDownloadSingle(String inputUrl) {
        synchronized (streamLock) {
            interceptedAudioUrls.clear();
            interceptedMetaDump.clear();
            playerEvents.clear();
            lastPageTitle = "";
            lastPageUrl = "";
            pageFinishedFlag = false;
        }

        String resolvedUrl = inputUrl;
        String htmlBody = "";

        try {
            HttpURLConnection conn = openGetConnection(inputUrl, true, USER_AGENTS[0], null);
            int httpCode = conn.getResponseCode();
            if (conn.getURL() != null) resolvedUrl = conn.getURL().toString();
            if (httpCode == 200) htmlBody = readStream(conn.getInputStream());
            conn.disconnect();
            appendLog("Page HTTP " + httpCode + " -> " + resolvedUrl);
        } catch (Exception e) {
            appendLog("Page HTTP err: " + e.getMessage());
        }

        final String targetPageUrl = resolvedUrl;
        handler.post(() -> bgWebView.loadUrl(targetPageUrl));

        long deadline = System.currentTimeMillis() + 8500L;
        while (System.currentTimeMillis() < deadline) {
            try { Thread.sleep(500); } catch (InterruptedException ignored) {}
            synchronized (streamLock) {
                if (pageFinishedFlag && interceptedMetaDump.size() >= 12) break;
            }
        }

        extractUrlsFromText(htmlBody);
        extractJsonAudioKeys(htmlBody);

        synchronized (streamLock) {
            appendLog("META_COUNT=" + interceptedMetaDump.size());
            int dumpLimit = Math.min(interceptedMetaDump.size(), 15);
            for (int k = 0; k < dumpLimit; k++) {
                String line = interceptedMetaDump.get(k);
                appendLog("  M[" + k + "] " + (line.length() > 140 ? line.substring(0, 140) + "..." : line));
            }
        }

        String songId = extractUuid(resolvedUrl);
        if (songId == null) synchronized (streamLock) { songId = extractUuid(lastPageUrl); }
        if (songId == null) songId = extractUuid(htmlBody);

        String title = extractMetaContent(htmlBody, "og:title");
        if ((title == null || title.trim().isEmpty()) && !lastPageTitle.isEmpty()) title = lastPageTitle;
        if (title != null) title = title.replace(" | Suno", "").trim();
        if (title == null || title.isEmpty()) {
            title = (songId != null) ? ("Suno_" + songId.substring(0, 8)) : ("SunoTrack_" + (System.currentTimeMillis() % 100000));
        }

        Set<String> candidates = new LinkedHashSet<>();
        synchronized (streamLock) {
            for (String u : interceptedAudioUrls) {
                String low = u.toLowerCase(Locale.ROOT);
                if (low.contains("sil-100.mp3") || low.contains("song-showcase")) continue;
                if (songId == null || low.contains(songId.toLowerCase(Locale.ROOT)) || low.contains("audio") || low.contains("m3u8")) {
                    candidates.add(u);
                }
            }
        }

        // Реалистичные + «невозможные»/экзотические варианты
        if (songId != null) {
            String[] hosts = new String[] {
                "https://cdn1.suno.ai", "https://cdn2.suno.ai", "https://cdn3.suno.ai",
                "https://cdn-o.suno.com", "https://cdn.suno.com", "https://media.suno.com",
                "https://d2lwuy8qc234o3.cloudfront.net"
            };
            String[] paths = new String[] {
                "/" + songId + ".mp3", "/" + songId + ".m4a", "/" + songId + ".aac", "/" + songId + ".ogg",
                "/1/clip/" + songId + ".mp3", "/1/clip/" + songId + ".m4a", "/2/clip/" + songId + ".m4a", "/3/clip/" + songId + ".m4a",
                "/1/clip/" + songId + "/master.m3u8", "/1/clip/" + songId + "/index.m3u8", "/1/clip/" + songId + "/audio.mp3",
                "/api/v1/clips/" + songId + "/audio", "/api/v2/external/clips/" + songId + "/audio", "/api/clip/" + songId + "/raw"
            };
            String[] suffixes = new String[] {
                "", "?format=mp3", "?download=1", "?raw=1", "?codec=mp3&bitrate=320", "?range=0-"
            };

            for (String h : hosts) {
                for (String p : paths) {
                    if (h.contains("cloudfront.net") && !p.contains("/clip/")) continue;
                    candidates.add(h + p);
                    for (String s : suffixes) {
                        if (!s.isEmpty() && (p.endsWith(".mp3") || p.endsWith(".m4a"))) {
                            candidates.add(h + p + s);
                        }
                    }
                }
            }
        }

        String safeTitle = sanitizeFileName(title);
        String suffix = (songId != null) ? songId.substring(0, 6) : String.valueOf(System.currentTimeMillis() % 10000);
        String mp3FileName = safeTitle + "_" + suffix + ".mp3";

        int attempt = 0;
        for (String audioUrl : candidates) {
            attempt++;
            FetchResult fr = fetchBytesWithAllHeaders(audioUrl, resolvedUrl, USER_AGENTS[attempt % USER_AGENTS.length], attempt % 2 == 0 ? "bytes=0-" : null);
            if (fr.error != null) {
                if (attempt <= 12 || audioUrl.contains(songId != null ? songId : "")) {
                    appendLog("[" + attempt + "] ERR: " + fr.error + " | " + audioUrl);
                }
                continue;
            }

            byte[] payload = fr.bytes;
            int len = payload != null ? payload.length : 0;
            if (fr.httpCode == 200 || fr.httpCode == 206 || len >= MIN_TRACK_BYTES) {
                appendLog("[" + attempt + "] HTTP " + fr.httpCode + " CT=" + fr.contentType + " " + len + "B HEX=" + bytesToHex(payload, 10));
                appendLog("  HDR: " + fr.headersSummary);
                appendLog("  URL: " + audioUrl);
            }

            if (payload != null && len >= MIN_TRACK_BYTES && !"text/html".equalsIgnoreCase(fr.contentType)) {
                File appFile = writeToAppTempFile(mp3FileName, payload);
                String diag = inspectWithMediaExtractorAndPlayer(appFile);
                appendLog("  CHECK: " + diag);

                if (diag.startsWith("OK")) {
                    String savedWhere = publishVerifiedAudio(mp3FileName, payload, "audio/mpeg");
                    if (savedWhere != null) {
                        appendLog("  SAVED OK -> " + savedWhere);
                        return mp3FileName;
                    }
                } else {
                    deleteFileEverywhere(mp3FileName);
                }
            }
        }
        return null;
    }

    private void extractJsonAudioKeys(String text) {
        if (text == null || text.isEmpty()) return;
        Matcher m = Pattern.compile("\"(?:audio_url|stream_url|mp3_url|hls_url|media_url|cdn_url|signed_url|url)\"\\s*:\\s*\"(https?://[^\"]+)\"", Pattern.CASE_INSENSITIVE).matcher(text);
        while (m.find()) {
            String u = m.group(1).replace("\\u002F", "/").replace("\\/", "/");
            addAudioCandidate(u);
            synchronized (streamLock) {
                if (interceptedMetaDump.size() < 120) {
                    interceptedMetaDump.add("json_key_url: " + u);
                }
            }
        }
    }

    private void extractUrlsFromText(String text) {
        if (text == null || text.isEmpty()) return;
        String unescaped = text.replace("\\u002F", "/").replace("\\/", "/");
        Matcher m = Pattern.compile("https?://[^\"'\\s<>\\\\]+", Pattern.CASE_INSENSITIVE).matcher(unescaped);
        while (m.find()) {
            inspectPotentialAudioUrl(m.group(0));
        }
    }

    private FetchResult fetchBytesWithAllHeaders(String fileUrl, String refererUrl, String ua, String rangeHeader) {
        FetchResult res = new FetchResult();
        try {
            HttpURLConnection conn = openGetConnection(fileUrl, true, ua, rangeHeader);
            conn.setReadTimeout(45000);
            conn.setRequestProperty("Referer", refererUrl != null && !refererUrl.isEmpty() ? refererUrl : "https://suno.com/");
            conn.setRequestProperty("Origin", "https://suno.com");
            conn.setRequestProperty("Accept", "*/*");

            String cookies = CookieManager.getInstance().getCookie(fileUrl);
            if (cookies != null && !cookies.isEmpty()) {
                conn.setRequestProperty("Cookie", cookies);
            }

            res.httpCode = conn.getResponseCode();
            res.contentType = conn.getContentType();

            Map<String, List<String>> hdrMap = conn.getHeaderFields();
            Map<String, String> flat = new LinkedHashMap<>();
            if (hdrMap != null) {
                for (Map.Entry<String, List<String>> e : hdrMap.entrySet()) {
                    String k = e.getKey() != null ? e.getKey() : "status";
                    String kl = k.toLowerCase(Locale.ROOT);
                    if (kl.equals("content-type") || kl.equals("content-range") || kl.equals("accept-ranges")
                        || kl.equals("content-length") || kl.equals("content-disposition") || kl.startsWith("x-")
                        || kl.equals("via") || kl.equals("etag")) {
                        flat.put(k, String.join(",", e.getValue()));
                    }
                }
            }
            res.headersSummary = flat.toString();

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

    private File writeToAppTempFile(String fileName, byte[] data) {
        try {
            File appDir = new File(getFilesDir(), "Suno_Songs");
            if (!appDir.exists()) appDir.mkdirs();
            File appFile = new File(appDir, fileName);
            try (FileOutputStream fos = new FileOutputStream(appFile, false)) {
                fos.write(data);
            }
            return appFile;
        } catch (Exception e) {
            return null;
        }
    }

    private void deleteFileEverywhere(String fileName) {
        try {
            File appFile = new File(new File(getFilesDir(), "Suno_Songs"), fileName);
            if (appFile.exists()) appFile.delete();
        } catch (Exception ignored) {}

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = getContentResolver();
                Uri existing = findExistingDownloadUri(resolver, fileName);
                if (existing != null) resolver.delete(existing, null, null);
            }
        } catch (Exception ignored) {}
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
            if (trackCount == 0) return "FAIL(0 tracks)";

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
            return mpDurMs > 1000 ? ("OK tracks=" + String.join(",", info) + " dur=" + mpDurMs + "ms") : ("FAIL(short dur=" + mpDurMs + "ms)");
        } catch (Exception e) {
            return "FAIL(err: " + e.getMessage() + ")";
        } finally {
            try { extractor.release(); } catch (Exception ignored) {}
        }
    }

    private String bytesToHex(byte[] data, int maxLen) {
        if (data == null || data.length == 0) return "<empty>";
        int n = Math.min(data.length, maxLen);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(String.format(Locale.ROOT, "%02X ", data[i] & 0xFF));
        return sb.toString().trim();
    }

    private String publishVerifiedAudio(String fileName, byte[] data, String mimeType) {
        StringBuilder locations = new StringBuilder();
        try {
            File appDir = new File(getFilesDir(), "Suno_Songs");
            if (!appDir.exists()) appDir.mkdirs();
            File appFile = new File(appDir, fileName);
            try (FileOutputStream fos = new FileOutputStream(appFile, false)) { fos.write(data); }
            if (appFile.exists() && appFile.length() >= MIN_TRACK_BYTES) locations.append("AppFiles");
        } catch (Exception e) { appendLog("AppFiles err: " + e.getMessage()); }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = getContentResolver();
                Uri existing = findExistingDownloadUri(resolver, fileName);
                if (existing != null) resolver.delete(existing, null, null);
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                values.put(MediaStore.Downloads.MIME_TYPE, mimeType);
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Suno_Songs");
                values.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri != null) {
                    try (OutputStream os = resolver.openOutputStream(uri)) { if (os != null) os.write(data); }
                    values.clear();
                    values.put(MediaStore.Downloads.IS_PENDING, 0);
                    resolver.update(uri, values, null, null);
                    if (locations.length() > 0) locations.append(" + ");
                    locations.append("MediaStore");
                }
            }
        } catch (Exception e) { appendLog("Download err: " + e.getMessage()); }
        return locations.length() > 0 ? locations.toString() : null;
    }

    private Uri findExistingDownloadUri(ContentResolver resolver, String fileName) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null;
        try (android.database.Cursor c = resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            new String[]{MediaStore.Downloads._ID},
            MediaStore.Downloads.DISPLAY_NAME + "=?",
            new String[]{fileName}, null
        )) {
            if (c != null && c.moveToFirst()) {
                return Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, String.valueOf(c.getLong(0)));
            }
        } catch (Exception ignored) {}
        return null;
    }

    private HttpURLConnection openGetConnection(String urlStr, boolean followRedirects, String ua, String rangeHeader) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setInstanceFollowRedirects(followRedirects);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(25000);
        conn.setRequestProperty("User-Agent", ua);
        conn.setRequestProperty("Accept", "*/*");
        if (rangeHeader != null) conn.setRequestProperty("Range", rangeHeader);
        return conn;
    }

    private void appendLog(final String msg) {
        handler.post(() -> {
            debugLogBuffer.append(msg).append('\n');
            String full = debugLogBuffer.toString();
            if (full.length() > 2800) {
                logView.setText("..." + full.substring(full.length() - 2800));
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
        if (text.trim().isEmpty()) text = logView.getText().toString();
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
        while ((line = br.readLine()) != null) sb.append(line).append('\n');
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
            try { mediaPlayer.stop(); mediaPlayer.release(); } catch (Exception ignored) {}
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
                        if (mediaPlayer.isPlaying()) audioSeekBar.setProgress(mediaPlayer.getCurrentPosition());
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
                        if (!name.toLowerCase(Locale.ROOT).endsWith(".mp3")) continue;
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
            try { bgWebView.destroy(); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }
}