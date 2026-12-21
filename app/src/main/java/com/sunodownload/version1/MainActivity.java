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
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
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
    private final StringBuilder uiLogBuffer = new StringBuilder();
    private volatile File lastDumpFile;
    private volatile boolean isBusy = false;
    private String lastPromptedClip = "";

    private final Object streamLock = new Object();
    private final List<String> interceptedAudioUrls = new ArrayList<>();
    private final List<String> interceptedMetaDump = new ArrayList<>();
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
        badge.setText("v19 • FULL DUMP & EME/MSE PROBE");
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

        TextView subHeader = new TextView(this);
        subHeader.setText("Dziuba Roman 2026 • Full Dump Mode");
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

        btnCopyLog = createRoundButton("📄 Дамп/Лог", "#3730A3");
        LinearLayout.LayoutParams lpMid = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.95f);
        lpMid.setMargins(4, 0, 4, 0);
        btnCopyLog.setLayoutParams(lpMid);
        btnCopyLog.setOnClickListener(v -> copyDumpOrPathToClipboard());
        row1.addView(btnCopyLog);

        btnInfo = createRoundButton("ℹ️ Инфо", "#0369A1");
        LinearLayout.LayoutParams lpInfo = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f);
        lpInfo.setMargins(4, 0, 4, 0);
        btnInfo.setLayoutParams(lpInfo);
        btnInfo.setOnClickListener(v -> showInfoDialog());
        row1.addView(btnInfo);

        btnClear = createRoundButton("🗑 Очистить", "#334155");
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f);
        lp2.setMargins(4, 0, 0, 0);
        btnClear.setLayoutParams(lp2);
        btnClear.setOnClickListener(v -> {
            editLinks.setText("");
            clearDump();
        });
        row1.addView(btnClear);
        mainCard.addView(row1);

        btnDownloadAll = createRoundButton("🕵️ Вытянуть полный дамп (v19)", "#1D4ED8");
        btnDownloadAll.setOnClickListener(v -> startBatchDownload());
        mainCard.addView(btnDownloadAll);

        statusView = new TextView(this);
        statusView.setText("Статус: Готов к полному дампу 🕵️");
        statusView.setTextColor(Color.parseColor("#10B981"));
        statusView.setTextSize(12f);
        statusView.setTypeface(Typeface.DEFAULT_BOLD);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(0, 12, 0, 4);
        mainCard.addView(statusView);

        logView = new TextView(this);
        logView.setText("Лог: пуст (полный дамп сохраняется в Download/Suno_Songs/dump_*.txt)");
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
        nowPlayingView.setText("▶️ Проверенные открытые треки");
        nowPlayingView.setTextColor(Color.parseColor("#F8FAFC"));
        nowPlayingView.setTextSize(13f);
        nowPlayingView.setTypeface(Typeface.DEFAULT_BOLD);
        nowPlayingView.setPadding(0, 0, 0, 10);
        playerCard.addView(nowPlayingView);

        audioSeekBar = new SeekBar(this);
        audioSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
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

        filesListView = new ListView(this);
        filesListView.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 360));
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
            if (position >= 0 && position < savedFiles.size()) playAudioFile(savedFiles.get(position));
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
        ws.setUserAgentString(USER_AGENT);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);

        wv.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void onDumpLine(String tag, String detail) {
                synchronized (streamLock) {
                    String line = "[" + tag + "] " + (detail != null ? detail : "");
                    if (interceptedMetaDump.size() < 400) {
                        interceptedMetaDump.add(line);
                    }
                }
                if (detail != null) {
                    Matcher m = Pattern.compile("https?://[^\"'\\s<>\\\\]+").matcher(detail);
                    while (m.find()) {
                        inspectPotentialAudioUrl(m.group(0));
                    }
                }
            }
        }, "SunoDump");

        wv.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                view.evaluateJavascript(
                    "(function() { " +
                    "  if (window.__sunoDumpV19) return; window.__sunoDumpV19 = true; " +
                    "  function log(k, v) { try { if (window.SunoDump) window.SunoDump.onDumpLine(k, String(v||'')); } catch(e) {} } " +
                    "  log('cookie_js', document.cookie || ''); " +
                    "  if (window.URL && window.URL.createObjectURL) { " +
                    "    var origU = window.URL.createObjectURL; " +
                    "    window.URL.createObjectURL = function(obj) { var r = origU.call(this, obj); log('blob_create', (obj && obj.type ? obj.type : '') + ' -> ' + r); return r; }; " +
                    "  } " +
                    "  var origFetch = window.fetch; " +
                    "  if (origFetch) { " +
                    "    window.fetch = function(input, init) { " +
                    "      var u = typeof input === 'string' ? input : (input && input.url ? input.url : ''); " +
                    "      log('fetch_url', u); " +
                    "      return origFetch.apply(this, arguments).then(function(resp) { " +
                    "        try { " +
                    "          var h = []; resp.headers.forEach(function(val, key){ h.push(key+'='+val); }); " +
                    "          log('fetch_resp['+resp.status+']', u + ' | ' + h.join('; ')); " +
                    "          if (u.indexOf('oembed') !== -1 || u.indexOf('/api/') !== -1 || u.indexOf('m3u8') !== -1 || u.indexOf('mpd') !== -1) { " +
                    "            resp.clone().text().then(function(t){ log('fetch_body', u + ' => ' + t.slice(0, 6000)); }).catch(function(){}); " +
                    "          } " +
                    "        } catch(e) {} " +
                    "        return resp; " +
                    "      }); " +
                    "    }; " +
                    "  } " +
                    "  var origOpen = XMLHttpRequest.prototype.open; " +
                    "  XMLHttpRequest.prototype.open = function(m, u) { this.__u = u; log('xhr_open', m + ' ' + u); return origOpen.apply(this, arguments); }; " +
                    "  var origSend = XMLHttpRequest.prototype.send; " +
                    "  XMLHttpRequest.prototype.send = function() { " +
                    "    this.addEventListener('loadend', function() { " +
                    "      try { " +
                    "        var u = this.responseURL || this.__u || ''; " +
                    "        log('xhr_end['+this.status+']', u + ' | ' + this.getAllResponseHeaders()); " +
                    "        if (u.indexOf('oembed') !== -1 || u.indexOf('/api/') !== -1 || u.indexOf('m3u8') !== -1) { " +
                    "          log('xhr_body', u + ' => ' + String(this.responseText||'').slice(0, 6000)); " +
                    "        } " +
                    "      } catch(e) {} " +
                    "    }); " +
                    "    return origSend.apply(this, arguments); " +
                    "  }; " +
                    "  if (window.MediaSource && MediaSource.prototype.addSourceBuffer) { " +
                    "    var origSB = MediaSource.prototype.addSourceBuffer; " +
                    "    MediaSource.prototype.addSourceBuffer = function(mime) { log('mse_addSB', mime); var sb = origSB.apply(this, arguments); " +
                    "      var origAB = sb.appendBuffer; sb.appendBuffer = function(buf){ log('mse_append', mime + ' bytes=' + (buf && buf.byteLength ? buf.byteLength : 0)); return origAB.apply(this, arguments); }; return sb; }; " +
                    "  } " +
                    "  if (navigator.requestMediaKeySystemAccess) { " +
                    "    var origMK = navigator.requestMediaKeySystemAccess.bind(navigator); " +
                    "    navigator.requestMediaKeySystemAccess = function(ks, cfg) { log('eme_key_system', ks + ' | ' + JSON.stringify(cfg||[])); return origMK(ks, cfg); }; " +
                    "  } " +
                    "  document.addEventListener('encrypted', function(e){ log('media_encrypted', e.initDataType || 'unknown'); }, true); " +
                    "  document.addEventListener('waitingforkey', function(){ log('media_waitingforkey', '1'); }, true); " +
                    "  var origPlay = HTMLMediaElement.prototype.play; " +
                    "  HTMLMediaElement.prototype.play = function() { log('media_play', 'src=' + (this.currentSrc || this.src || '') + ' encrypted=' + !!this.mediaKeys); return origPlay.apply(this, arguments); }; " +
                    "})();",
                    null
                );
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (request != null && request.getUrl() != null) {
                    String u = request.getUrl().toString();
                    Map<String, String> rh = request.getRequestHeaders();
                    synchronized (streamLock) {
                        if (interceptedMetaDump.size() < 400) {
                            interceptedMetaDump.add("[req] " + request.getMethod() + " " + u + " | hdr=" + (rh != null ? rh.toString() : "{}"));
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
                    "  function log(k, v) { try { if (window.SunoDump) window.SunoDump.onDumpLine(k, String(v||'')); } catch(e) {} } " +
                    "  var media = document.querySelectorAll('audio, video, source'); " +
                    "  for (var i=0; i<media.length; i++) log('dom_media_'+i, media[i].tagName + ' src=' + (media[i].currentSrc || media[i].src || '')); " +
                    "  var nd = document.getElementById('__NEXT_DATA__'); " +
                    "  if (nd) log('next_data', nd.textContent.slice(0, 8000)); " +
                    "  var html = document.documentElement ? document.documentElement.outerHTML : ''; " +
                    "  var urls = html.match(/https?:\\/\\/[^\"'\\s<>\\\\]+/gi) || []; " +
                    "  var uniq = Array.from(new Set(urls)).slice(0, 200); " +
                    "  log('html_urls', uniq.join(' ; ')); " +
                    "  var btns = document.querySelectorAll('button, [role=\"button\"]'); " +
                    "  for (var b=0; b<btns.length; b++) { " +
                    "    var al = (btns[b].getAttribute('aria-label') || '').toLowerCase(); " +
                    "    if (al.indexOf('play') !== -1 || al.indexOf('воспроизв') !== -1) { try { btns[b].click(); log('auto_click', al); } catch(e) {} } " +
                    "  } " +
                    "})();",
                    null
                );
            }
        });
    }

    private void inspectPotentialAudioUrl(String url) {
        if (url == null) return;
        String low = url.toLowerCase(Locale.ROOT);
        if (low.endsWith(".css") || low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg")
            || low.endsWith(".webp") || low.endsWith(".woff2")) return;
        if (low.contains(".mp3") || low.contains(".m4a") || low.contains(".m3u8") || low.contains(".mpd")
            || low.contains("cloudfront.net") || low.contains("suno.ai") || low.contains("oembed") || low.contains("clip")) {
            addAudioCandidate(url);
        }
    }

    private void addAudioCandidate(String u) {
        synchronized (streamLock) {
            if (u != null && u.startsWith("http") && !interceptedAudioUrls.contains(u)) interceptedAudioUrls.add(u);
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
            .setTitle("🎵 Найдена ссылка Suno")
            .setMessage(joined + "\n\nСнять полный дамп v19?")
            .setPositiveButton("Дамп", (d, w) -> { editLinks.setText(joined); startBatchDownload(); })
            .setNeutralButton("Только вставить", (d, w) -> editLinks.setText(joined))
            .setNegativeButton("Отмена", null)
            .show();
    }

    private void pasteFromClipboard(boolean ask) {
        List<String> links = extractSunoLinks(getClipboardText());
        if (links.isEmpty()) { Toast.makeText(this, "Ссылок suno.com не найдено", Toast.LENGTH_SHORT).show(); return; }
        String joined = String.join("\n", links);
        editLinks.setText(joined);
        if (ask) startBatchDownload();
    }

    private String getClipboardText() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                return cs != null ? cs.toString() : "";
            }
        } catch (Exception ignored) {}
        return "";
    }

    private List<String> extractSunoLinks(String text) {
        Set<String> unique = new LinkedHashSet<>();
        if (text == null) return new ArrayList<>();
        Matcher m = Pattern.compile("https?://(?:www\\.)?suno\\.com/(?:s/[A-Za-z0-9_-]+|song/[0-9a-fA-F-]{36})", Pattern.CASE_INSENSITIVE).matcher(text);
        while (m.find()) unique.add(m.group(0));
        return new ArrayList<>(unique);
    }

    private void startBatchDownload() {
        if (isBusy) return;
        List<String> links = extractSunoLinks(editLinks.getText().toString());
        if (links.isEmpty()) { Toast.makeText(this, "Вставьте ссылку Suno", Toast.LENGTH_LONG).show(); return; }

        isBusy = true;
        btnDownloadAll.setEnabled(false);
        clearDump();
        appendDump("=== SUNO DOWNLOAD MASTER v19 FULL DUMP ===");
        statusView.setText("Статус: 🕵️ Сбор полного дампа...");

        new Thread(() -> {
            Set<String> deadHosts = new HashSet<>();
            Set<String> seenSignatures = new HashSet<>();
            int okCount = 0;

            for (String rawUrl : links) {
                if (collectFullDumpForUrl(rawUrl, deadHosts, seenSignatures)) okCount++;
            }

            File dumpFile = writeDumpFile(links.get(0));
            lastDumpFile = dumpFile;
            final int finalOk = okCount;
            final String pathMsg = dumpFile != null ? dumpFile.getAbsolutePath() : "не записан";

            handler.post(() -> {
                isBusy = false;
                btnDownloadAll.setEnabled(true);
                refreshSavedFiles();
                statusView.setText(finalOk > 0
                    ? ("Статус: ✅ Открытый трек сохранён | Дамп: " + pathMsg)
                    : ("Статус: 🔒 Прямого открытого потока нет | Дамп: " + pathMsg));
            });
        }).start();
    }

    private boolean collectFullDumpForUrl(String inputUrl, Set<String> deadHosts, Set<String> seenSignatures) {
        synchronized (streamLock) {
            interceptedAudioUrls.clear();
            interceptedMetaDump.clear();
            lastPageTitle = "";
            lastPageUrl = "";
            pageFinishedFlag = false;
        }

        String resolvedUrl = inputUrl;
        String htmlBody = "";
        try {
            HttpURLConnection conn = openGet(inputUrl, null);
            int code = conn.getResponseCode();
            if (conn.getURL() != null) resolvedUrl = conn.getURL().toString();
            if (code == 200) htmlBody = readStream(conn.getInputStream());
            conn.disconnect();
            appendDump("PAGE HTTP " + code + " -> " + resolvedUrl);
        } catch (Exception e) {
            appendDump("PAGE ERR: " + e.getMessage());
        }

        final String target = resolvedUrl;
        handler.post(() -> bgWebView.loadUrl(target));

        long deadline = System.currentTimeMillis() + 9000L;
        while (System.currentTimeMillis() < deadline) {
            try { Thread.sleep(500); } catch (InterruptedException ignored) {}
        }

        String songId = extractUuid(resolvedUrl);
        if (songId == null) songId = extractUuid(htmlBody);
        appendDump("SONG_ID=" + songId);

        if (songId != null) {
            String oembedUrl = "https://studio-api-prod.suno.com/api/oembed?url=https%3A%2F%2Fsuno.com%2Fsong%2F" + songId;
            probeAndDump(oembedUrl, resolvedUrl, null, deadHosts, seenSignatures, true);
        }

        synchronized (streamLock) {
            appendDump("--- WEBVIEW / INTERCEPT DUMP (" + interceptedMetaDump.size() + ") ---");
            for (String line : interceptedMetaDump) appendDump(line);
        }

        Set<String> candidates = new LinkedHashSet<>();
        if (songId != null) {
            candidates.add("https://d2lwuy8qc234o3.cloudfront.net/1/clip/" + songId + ".m4a");
            candidates.add("https://d2lwuy8qc234o3.cloudfront.net/2/clip/" + songId + ".m4a");
            candidates.add("https://d2lwuy8qc234o3.cloudfront.net/3/clip/" + songId + ".m4a");
            candidates.add("https://cdn1.suno.ai/" + songId + ".mp3");
            candidates.add("https://cdn2.suno.ai/" + songId + ".mp3");
        }
        synchronized (streamLock) {
            for (String u : interceptedAudioUrls) {
                String low = u.toLowerCase(Locale.ROOT);
                if (low.contains("song-showcase") || low.contains("sil-100.mp3")) continue;
                if (low.contains(".m3u8") || low.contains(".mpd") || low.contains("clip") || low.contains("audio")) {
                    candidates.add(u);
                }
            }
        }

        String safeTitle = sanitizeFileName(extractMetaContent(htmlBody, "og:title"));
        String mp3Name = safeTitle + "_" + (songId != null ? songId.substring(0, 6) : "track") + ".mp3";

        for (String u : candidates) {
            if (probeAndDump(u, resolvedUrl, mp3Name, deadHosts, seenSignatures, false)) {
                return true;
            }
        }
        return false;
    }

    private boolean probeAndDump(String urlStr, String referer, String outMp3Name,
                                 Set<String> deadHosts, Set<String> seenSignatures, boolean dumpBodyText) {
        try {
            URL u = new URL(urlStr);
            String host = u.getHost();
            if (deadHosts.contains(host)) return false;

            HttpURLConnection conn = openGet(urlStr, referer);
            int code = conn.getResponseCode();
            String ct = conn.getContentType();
            Map<String, List<String>> hdrs = conn.getHeaderFields();
            Map<String, String> flat = new LinkedHashMap<>();
            if (hdrs != null) {
                for (Map.Entry<String, List<String>> e : hdrs.entrySet()) {
                    flat.put(e.getKey() != null ? e.getKey() : "status", String.join(",", e.getValue()));
                }
            }

            InputStream in = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            byte[] data = new byte[0];
            if (in != null) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) != -1) baos.write(buf, 0, n);
                data = baos.toByteArray();
                in.close();
            }
            conn.disconnect();

            String etag = flat.get("ETag") != null ? flat.get("ETag") : "";
            String sig = host + "|" + code + "|" + data.length + "|" + etag;
            if (!dumpBodyText && seenSignatures.contains(sig)) return false;
            seenSignatures.add(sig);

            appendDump("PROBE HTTP " + code + " CT=" + ct + " LEN=" + data.length + " HEX32=" + bytesToHex(data, 32));
            appendDump("  URL: " + urlStr);
            appendDump("  HDR: " + flat);

            if (dumpBodyText && data.length > 0 && data.length < 120000) {
                appendDump("  BODY: " + new String(data, StandardCharsets.UTF_8));
            }

            if (outMp3Name != null && data.length >= MIN_TRACK_BYTES && !"text/html".equalsIgnoreCase(ct)) {
                File tmp = new File(new File(getFilesDir(), "Suno_Songs"), outMp3Name);
                tmp.getParentFile().mkdirs();
                try (FileOutputStream fos = new FileOutputStream(tmp, false)) { fos.write(data); }
                if (inspectWithMediaExtractorAndPlayer(tmp).startsWith("OK")) {
                    publishVerifiedAudio(outMp3Name, data, "audio/mpeg");
                    appendDump("  SAVED VERIFIED OPEN AUDIO -> " + outMp3Name);
                    return true;
                } else {
                    tmp.delete();
                }
            }
        } catch (Exception e) {
            String msg = e.getMessage() != null ? e.getMessage() : "";
            if (msg.contains("No address associated with hostname")) {
                try {
                    String h = new URL(urlStr).getHost();
                    if (deadHosts.add(h)) appendDump("DEAD_HOST " + h);
                } catch (Exception ignored) {}
            } else {
                appendDump("PROBE_ERR " + urlStr + " => " + msg);
            }
        }
        return false;
    }

    private File writeDumpFile(String rawUrl) {
        String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String id = extractUuid(rawUrl);
        String name = "dump_" + (id != null ? id.substring(0, 8) : "suno") + "_" + ts + ".txt";
        byte[] bytes = fullDumpBuffer.toString().getBytes(StandardCharsets.UTF_8);

        File appDump = new File(new File(getFilesDir(), "Suno_Songs"), name);
        appDump.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(appDump, false)) { fos.write(bytes); } catch (Exception ignored) {}

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, name);
                values.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Suno_Songs");
                values.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri != null) {
                    try (OutputStream os = resolver.openOutputStream(uri)) { if (os != null) os.write(bytes); }
                    values.clear();
                    values.put(MediaStore.Downloads.IS_PENDING, 0);
                    resolver.update(uri, values, null, null);
                }
            }
        } catch (Exception ignored) {}
        return appDump;
    }

    private HttpURLConnection openGet(String urlStr, String referer) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("User-Agent", USER_AGENT);
        conn.setRequestProperty("Accept", "*/*");
        if (referer != null) conn.setRequestProperty("Referer", referer);
        String cookies = CookieManager.getInstance().getCookie(urlStr);
        if (cookies != null && !cookies.isEmpty()) conn.setRequestProperty("Cookie", cookies);
        return conn;
    }

    private void appendDump(final String msg) {
        synchronized (fullDumpBuffer) { fullDumpBuffer.append(msg).append('\n'); }
        handler.post(() -> {
            uiLogBuffer.append(msg).append('\n');
            String s = uiLogBuffer.toString();
            logView.setText(s.length() > 2600 ? ("..." + s.substring(s.length() - 2600)) : s);
        });
    }

    private void clearDump() {
        synchronized (fullDumpBuffer) { fullDumpBuffer.setLength(0); }
        uiLogBuffer.setLength(0);
        logView.setText("Лог: пуст");
    }

    private void copyDumpOrPathToClipboard() {
        String text = lastDumpFile != null
            ? ("Dump file: " + lastDumpFile.getAbsolutePath() + "\n\n" + uiLogBuffer.toString())
            : uiLogBuffer.toString();
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Suno v19 Dump", text));
            Toast.makeText(this, "Путь и сводка дампа скопированы", Toast.LENGTH_SHORT).show();
        }
    }

    private String inspectWithMediaExtractorAndPlayer(File f) {
        if (f == null || !f.exists()) return "FAIL";
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(f.getAbsolutePath());
            if (ex.getTrackCount() == 0) return "FAIL";
            MediaPlayer mp = new MediaPlayer();
            try {
                mp.setDataSource(f.getAbsolutePath());
                mp.prepare();
                return mp.getDuration() > 1000 ? "OK" : "FAIL";
            } finally {
                try { mp.release(); } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            return "FAIL";
        } finally {
            try { ex.release(); } catch (Exception ignored) {}
        }
    }

    private void publishVerifiedAudio(String fileName, byte[] data, String mime) {
        try {
            File appFile = new File(new File(getFilesDir(), "Suno_Songs"), fileName);
            try (FileOutputStream fos = new FileOutputStream(appFile, false)) { fos.write(data); }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                values.put(MediaStore.Downloads.MIME_TYPE, mime);
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Suno_Songs");
                values.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri != null) {
                    try (OutputStream os = resolver.openOutputStream(uri)) { if (os != null) os.write(data); }
                    values.clear();
                    values.put(MediaStore.Downloads.IS_PENDING, 0);
                    resolver.update(uri, values, null, null);
                }
            }
        } catch (Exception ignored) {}
    }

    private String bytesToHex(byte[] data, int maxLen) {
        if (data == null || data.length == 0) return "<empty>";
        int n = Math.min(data.length, maxLen);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(String.format(Locale.ROOT, "%02X ", data[i] & 0xFF));
        return sb.toString().trim();
    }

    private String extractUuid(String text) {
        if (text == null) return null;
        Matcher m = Pattern.compile("([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})").matcher(text);
        return m.find() ? m.group(1) : null;
    }

    private String extractMetaContent(String html, String propName) {
        if (html == null) return "Suno_Song";
        Matcher m = Pattern.compile("<meta[^>]+property=[\"']" + Pattern.quote(propName) + "[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        return m.find() ? Html.fromHtml(m.group(1)).toString().replace(" | Suno", "").trim() : "Suno_Song";
    }

    private String sanitizeFileName(String name) {
        String clean = name.replaceAll("[\\\\/*?:\"<>|\\r\\n]", "_").trim();
        return clean.isEmpty() ? "Suno_Song" : (clean.length() > 60 ? clean.substring(0, 60) : clean);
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
            nowPlayingView.setText("🎶 " + file.getName());
        } catch (Exception ignored) {}
    }

    private void togglePlayPause() {
        if (mediaPlayer == null) { if (!savedFiles.isEmpty()) playAudioFile(savedFiles.get(0)); return; }
        if (mediaPlayer.isPlaying()) mediaPlayer.pause(); else mediaPlayer.start();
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
                if (f.getName().endsWith(".mp3") && inspectWithMediaExtractorAndPlayer(f).startsWith("OK")) {
                    savedFiles.add(f);
                    savedNames.add("🎵 " + f.getName() + " (" + (f.length() / 1024) + " KB)");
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
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, 18);
        card.setLayoutParams(lp);
        return card;
    }

    private TextView createLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#94A3B8"));
        tv.setTextSize(12f);
        return tv;
    }

    private EditText createInput(String s) {
        EditText et = new EditText(this);
        et.setText(s);
        et.setTextColor(Color.parseColor("#F8FAFC"));
        et.setHintTextColor(Color.parseColor("#64748B"));
        et.setBackgroundColor(Color.parseColor("#1E1E1E"));
        et.setPadding(16, 14, 16, 14);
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
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 10, 0, 0);
        btn.setLayoutParams(lp);
        return btn;
    }

    @Override
    protected void onDestroy() {
        stopAudio();
        if (bgWebView != null) { try { bgWebView.destroy(); } catch (Exception ignored) {} }
        super.onDestroy();
    }
}