package com.sunodownload.version1;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.Html;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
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

    private EditText editLinks;
    private TextView statusView, nowPlayingView;
    private Button btnPasteClipboard, btnDownloadAll, btnClear, btnPlayPause, btnStop;
    private SeekBar audioSeekBar;
    private ListView filesListView;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean isBusy = false;
    private String lastPromptedClip = "";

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
        header.setText("🎵 Suno Direct Track Saver");
        header.setTextColor(Color.parseColor("#38BDF8"));
        header.setTextSize(20f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, 0, 0, 6);
        root.addView(header);

        TextView subHeader = new TextView(this);
        subHeader.setText("Created by Dziuba Roman 2026 • Поддержка /s/ и /song/ ссылок");
        subHeader.setTextColor(Color.parseColor("#94A3B8"));
        subHeader.setTextSize(11f);
        subHeader.setGravity(Gravity.CENTER);
        subHeader.setPadding(0, 0, 0, 16);
        root.addView(subHeader);

        LinearLayout mainCard = createCard();
        root.addView(mainCard);

        mainCard.addView(createLabel("🔗 Ссылки на треки Suno (по одной в строке или списком):"));
        editLinks = createInput("");
        editLinks.setHint("https://suno.com/s/zTgCH5XWEiZy7Yip");
        editLinks.setMinLines(4);
        editLinks.setMaxLines(8);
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

        btnDownloadAll = createRoundButton("⬇️ Скачать песни в Загрузки", "#1D4ED8");
        btnDownloadAll.setOnClickListener(v -> startBatchDownload());
        mainCard.addView(btnDownloadAll);

        statusView = new TextView(this);
        statusView.setText("Статус: Ожидание ссылки из Suno 🎧");
        statusView.setTextColor(Color.parseColor("#10B981"));
        statusView.setTextSize(12f);
        statusView.setTypeface(Typeface.DEFAULT_BOLD);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(0, 12, 0, 4);
        mainCard.addView(statusView);

        LinearLayout playerCard = createCard();
        root.addView(playerCard);

        nowPlayingView = new TextView(this);
        nowPlayingView.setText("▶️ Нажмите на скачанный трек для прослушивания");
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

        playerCard.addView(createLabel("📂 Скачанные треки (Download/Suno_Songs):"));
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
                .setMessage("Найдено ссылок Suno: " + links.size() + "\nСкачать в папку Download/Suno_Songs?")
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
        statusView.setText("Статус: ⏳ Обработка (" + links.size() + " треков)...");

        new Thread(() -> {
            File outDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Suno_Songs");
            if (!outDir.exists()) outDir.mkdirs();

            int okCount = 0;
            File lastDownloaded = null;

            for (int i = 0; i < links.size(); i++) {
                final int idx = i + 1;
                final String rawUrl = links.get(i);
                handler.post(() -> statusView.setText("Статус: 🔍 [" + idx + "/" + links.size() + "] Получение потока..."));

                File downloaded = resolveAndDownloadSingle(rawUrl, outDir);
                if (downloaded != null && downloaded.exists() && downloaded.length() > 10000) {
                    okCount++;
                    lastDownloaded = downloaded;
                }
            }

            final int finalOk = okCount;
            final int total = links.size();
            final File toPlay = lastDownloaded;

            handler.post(() -> {
                isBusy = false;
                btnDownloadAll.setEnabled(true);
                refreshSavedFiles();
                if (finalOk > 0) {
                    statusView.setText("Статус: ✅ Скачано " + finalOk + " из " + total + " в Download/Suno_Songs");
                    if (toPlay != null) playAudioFile(toPlay);
                } else {
                    statusView.setText("Статус: ❌ Не удалось скачать (проверьте сеть или публичность трека)");
                }
            });
        }).start();
    }

    private File resolveAndDownloadSingle(String inputUrl, File outDir) {
        try {
            String resolvedUrl = inputUrl;
            String htmlBody = "";

            // 1. Разворачиваем короткую ссылку /s/... и читаем HTML страницы трека
            HttpURLConnection conn = openGetConnection(inputUrl, true);
            int code = conn.getResponseCode();
            if (conn.getURL() != null) {
                resolvedUrl = conn.getURL().toString();
            }
            if (code == 200) {
                htmlBody = readStream(conn.getInputStream());
            }
            conn.disconnect();

            // 2. Извлекаем UUID песни из финального URL или из тела страницы
            String songId = extractUuid(resolvedUrl);
            if (songId == null) {
                songId = extractUuid(htmlBody);
            }

            // Если редирект не отдал HTML полноценной страницы /song/<uuid>, запрашиваем её напрямую
            if (songId != null && (htmlBody.isEmpty() || !htmlBody.contains("og:audio"))) {
                try {
                    HttpURLConnection songConn = openGetConnection("https://suno.com/song/" + songId, true);
                    if (songConn.getResponseCode() == 200) {
                        htmlBody = readStream(songConn.getInputStream());
                    }
                    songConn.disconnect();
                } catch (Exception ignored) {}
            }

            // 3. Определяем название песни
            String title = extractMetaContent(htmlBody, "og:title");
            if (title != null) {
                title = title.replace(" | Suno", "").trim();
            }
            if (title == null || title.isEmpty()) {
                title = (songId != null) ? ("Suno_" + songId.substring(0, 8)) : ("SunoTrack_" + (System.currentTimeMillis() % 100000));
            }
            String safeTitle = sanitizeFileName(title);

            // 4. Собираем кандидатов прямых ссылок на MP3
            List<String> audioCandidates = new ArrayList<>();
            String ogAudio = extractMetaContent(htmlBody, "og:audio");
            if (ogAudio != null && ogAudio.startsWith("http")) {
                audioCandidates.add(ogAudio);
            }

            Matcher cdnMatcher = Pattern.compile("https://cdn[0-9]*\\.suno\\.ai/[0-9a-fA-F-]{36}\\.mp3").matcher(htmlBody);
            while (cdnMatcher.find()) {
                String found = cdnMatcher.group(0);
                if (!audioCandidates.contains(found)) audioCandidates.add(found);
            }

            if (songId != null) {
                String c1 = "https://cdn1.suno.ai/" + songId + ".mp3";
                String c2 = "https://cdn2.suno.ai/" + songId + ".mp3";
                if (!audioCandidates.contains(c1)) audioCandidates.add(c1);
                if (!audioCandidates.contains(c2)) audioCandidates.add(c2);
            }

            String suffix = (songId != null) ? songId.substring(0, 6) : String.valueOf(System.currentTimeMillis() % 10000);
            File targetFile = new File(outDir, safeTitle + "_" + suffix + ".mp3");
            if (targetFile.exists() && targetFile.length() > 15000) {
                return targetFile;
            }

            for (String mp3Url : audioCandidates) {
                if (downloadBinary(mp3Url, targetFile)) {
                    return targetFile;
                }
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

    private boolean downloadBinary(String fileUrl, File dest) {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(fileUrl).openConnection();
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(45000);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Referer", "https://suno.com/");

            if (conn.getResponseCode() == 200) {
                try (InputStream in = conn.getInputStream();
                     FileOutputStream out = new FileOutputStream(dest)) {
                    byte[] buf = new byte[16384];
                    int len;
                    while ((len = in.read(buf)) != -1) {
                        out.write(buf, 0, len);
                    }
                }
                conn.disconnect();
                if (dest.exists() && dest.length() > 15000) {
                    return true;
                }
            }
            conn.disconnect();
        } catch (Exception ignored) {}
        if (dest.exists()) dest.delete();
        return false;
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
        File outDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Suno_Songs");
        if (outDir.exists()) {
            File[] files = outDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f.getName().toLowerCase(Locale.ROOT).endsWith(".mp3")) {
                        savedFiles.add(f);
                        savedNames.add("🎵 " + f.getName() + " (" + (f.length() / 1024) + " KB)");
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
        super.onDestroy();
    }
}