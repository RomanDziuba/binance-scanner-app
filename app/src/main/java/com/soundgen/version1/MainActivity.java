package com.soundgen.version1;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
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
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

// THEME: @android:style/Theme.Material.NoActionBar
public class MainActivity extends Activity {

    // ==================== НАСТРОЙКИ ПО УМОЛЧАНИЮ ====================
    private static final String PREFS_NAME = "GitHubVocalStudioPrefs";
    private static final String DEFAULT_OWNER = "RomanDziuba";
    private static final String DEFAULT_REPO = "binance-scanner-app";
    private static final String WORKFLOW_FILE = "ai_music_gen.yml";
    // ================================================================

    private String githubToken = "";
    private String repoOwner = DEFAULT_OWNER;
    private String repoName = DEFAULT_REPO;

    private Spinner spinnerMode, spinnerGenre, spinnerGender, spinnerTimbre, spinnerLang, spinnerDuration;
    private EditText editPrompt, editLyrics, editTrackName;
    private LinearLayout vocalSettingsBlock;
    private Button btnGenerate, btnPlayPause, btnStop, btnSettings;
    private TextView statusView, nowPlayingView;
    private SeekBar audioSeekBar;
    private ListView tracksListView;

    private MediaPlayer mediaPlayer;
    private File currentAudioFile;
    private final List<File> savedTracks = new ArrayList<>();
    private ArrayAdapter<String> tracksAdapter;
    private final List<String> trackNamesDisplay = new ArrayList<>();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean isGenerating = false;

    private static final String[] MODES = {
        "🎤 Песня с текстом и голосом",
        "🎹 Только музыка (Инструментал)"
    };

    private static final String[] GENRES = {
        "Slap House",
        "Club Pop",
        "Dance EDM",
        "Action Rock",
        "Acoustic Chanson",
        "Ambient Chill"
    };

    private static final String[] GENDERS = {
        "Мужской голос",
        "Женский голос"
    };

    private static final String[] TIMBRES_UI = {
        "Баритон (плотный, уверенный)",
        "Бас (глубокий, низкий)",
        "Тенор (высокий, яркий)",
        "Сопрано (высокий, звонкий)",
        "Альт (бархатный, тёплый)",
        "Мягкий / Шёпот"
    };

    private static final String[] TIMBRES_CODE = {
        "baritone",
        "bass",
        "tenor",
        "soprano",
        "alto",
        "whisper"
    };

    private static final String[] LANGS_UI = {
        "Русский (RU)",
        "Українська (UK)",
        "English (EN)"
    };

    private static final String[] LANGS_CODE = {"ru", "uk", "en"};
    private static final String[] DURATIONS = {"20", "30", "45", "60", "90"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadPrefs();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#030712"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);
        scroll.addView(root);

        TextView header = new TextView(this);
        header.setText("🎙 GitHub AI Vocal & Music Studio");
        header.setTextColor(Color.parseColor("#38BDF8"));
        header.setTextSize(20f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, 0, 0, 6);
        root.addView(header);

        TextView subHeader = new TextView(this);
        subHeader.setText("Created by Dziuba Roman 2026 • Neural Voice + Studio Synth");
        subHeader.setTextColor(Color.parseColor("#94A3B8"));
        subHeader.setTextSize(11f);
        subHeader.setGravity(Gravity.CENTER);
        subHeader.setPadding(0, 0, 0, 18);
        root.addView(subHeader);

        LinearLayout genCard = createCard();
        root.addView(genCard);

        genCard.addView(createLabel("🎛 Режим создания:"));
        spinnerMode = createSpinner(MODES);
        genCard.addView(spinnerMode);

        genCard.addView(createLabel("🎸 Жанр аранжировки:"));
        spinnerGenre = createSpinner(GENRES);
        genCard.addView(spinnerGenre);

        genCard.addView(createLabel("✨ Промпт (настроение, стиль, инструменты, подсказки по голосу):"));
        editPrompt = createInput("Ночной город, плотный клубный бас, атмосферные синты, глубокий мужской баритон");
        editPrompt.setMinLines(2);
        editPrompt.setGravity(Gravity.TOP);
        genCard.addView(editPrompt);

        // Блок настроек вокала и текста
        vocalSettingsBlock = new LinearLayout(this);
        vocalSettingsBlock.setOrientation(LinearLayout.VERTICAL);
        genCard.addView(vocalSettingsBlock);

        vocalSettingsBlock.addView(createLabel("🗣 Пол вокалиста:"));
        spinnerGender = createSpinner(GENDERS);
        vocalSettingsBlock.addView(spinnerGender);

        vocalSettingsBlock.addView(createLabel("🎚 Тембр и окраска голоса:"));
        spinnerTimbre = createSpinner(TIMBRES_UI);
        vocalSettingsBlock.addView(spinnerTimbre);

        vocalSettingsBlock.addView(createLabel("🌍 Язык исполнения:"));
        spinnerLang = createSpinner(LANGS_UI);
        vocalSettingsBlock.addView(spinnerLang);

        vocalSettingsBlock.addView(createLabel("📝 Текст песни (куплет / припев):"));
        editLyrics = createInput("[Куплет]\nНочные огни лежат на стекле,\nМы едем вперёд по пустой полосе.\n[Припев]\nРитм бьёт в груди, музыка ведёт,\nЭта ночь только для нас поёт!");
        editLyrics.setMinLines(5);
        editLyrics.setGravity(Gravity.TOP);
        vocalSettingsBlock.addView(editLyrics);

        spinnerMode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                vocalSettingsBlock.setVisibility(position == 0 ? View.VISIBLE : View.GONE);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        genCard.addView(createLabel("⏱ Минимальная длительность (сек):"));
        spinnerDuration = createSpinner(DURATIONS);
        spinnerDuration.setSelection(1);
        genCard.addView(spinnerDuration);

        genCard.addView(createLabel("🏷 Имя файла (латиницей):"));
        editTrackName = createInput("MyVocalTrack");
        genCard.addView(editTrackName);

        btnGenerate = createRoundButton("🚀 Создать песню на GitHub", "#1D4ED8");
        btnGenerate.setOnClickListener(v -> startGitHubSongGeneration());
        genCard.addView(btnGenerate);

        btnSettings = createRoundButton("⚙️ Настройки GitHub Token / Репозиторий", "#334155");
        btnSettings.setOnClickListener(v -> showSettingsDialog());
        genCard.addView(btnSettings);

        statusView = new TextView(this);
        statusView.setText("Статус: Готов к записи вокала и музыки 🎙");
        statusView.setTextColor(Color.parseColor("#10B981"));
        statusView.setTextSize(12f);
        statusView.setTypeface(Typeface.DEFAULT_BOLD);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(0, 12, 0, 4);
        genCard.addView(statusView);

        // Карточка плеера
        LinearLayout playerCard = createCard();
        root.addView(playerCard);

        nowPlayingView = new TextView(this);
        nowPlayingView.setText("▶️ Выберите трек из списка ниже");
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

        LinearLayout controlsRow = new LinearLayout(this);
        controlsRow.setOrientation(LinearLayout.HORIZONTAL);
        controlsRow.setPadding(0, 10, 0, 10);

        btnPlayPause = createRoundButton("⏯ Играть / Пауза", "#0F766E");
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp1.setMargins(0, 0, 8, 0);
        btnPlayPause.setLayoutParams(lp1);
        btnPlayPause.setOnClickListener(v -> togglePlayPause());
        controlsRow.addView(btnPlayPause);

        btnStop = createRoundButton("⏹ Стоп", "#991B1B");
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp2.setMargins(8, 0, 0, 0);
        btnStop.setLayoutParams(lp2);
        btnStop.setOnClickListener(v -> stopAudio());
        controlsRow.addView(btnStop);

        playerCard.addView(controlsRow);

        playerCard.addView(createLabel("📂 Готовые треки (папка Загрузки):"));
        tracksListView = new ListView(this);
        tracksListView.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 420
        ));
        tracksAdapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, trackNamesDisplay) {
            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                TextView tv = v.findViewById(android.R.id.text1);
                if (tv != null) {
                    tv.setTextColor(Color.parseColor("#E2E8F0"));
                    tv.setTextSize(12f);
                }
                v.setBackgroundColor(Color.parseColor("#1E293B"));
                return v;
            }
        };
        tracksListView.setAdapter(tracksAdapter);
        tracksListView.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < savedTracks.size()) {
                playAudioFile(savedTracks.get(position));
            }
        });
        playerCard.addView(tracksListView);

        setContentView(scroll);
        refreshLocalTracksList();
        startSeekBarUpdater();
    }

    private void applyPromptVoiceHints(String promptLower) {
        if (promptLower.contains("женск") || promptLower.contains("девушк") || promptLower.contains("female") || promptLower.contains("сопрано") || promptLower.contains("альт")) {
            spinnerGender.setSelection(1);
        } else if (promptLower.contains("мужск") || promptLower.contains("парен") || promptLower.contains("male") || promptLower.contains("баритон") || promptLower.contains("бас") || promptLower.contains("тенор")) {
            spinnerGender.setSelection(0);
        }

        if (promptLower.contains("глубок") || promptLower.contains("низк") || promptLower.contains("bass")) {
            spinnerTimbre.setSelection(1);
        } else if (promptLower.contains("тенор") || promptLower.contains("tenor")) {
            spinnerTimbre.setSelection(2);
        } else if (promptLower.contains("сопрано") || promptLower.contains("soprano") || promptLower.contains("высок")) {
            spinnerTimbre.setSelection(3);
        } else if (promptLower.contains("альт") || promptLower.contains("alto") || promptLower.contains("бархат")) {
            spinnerTimbre.setSelection(4);
        } else if (promptLower.contains("шёпот") || promptLower.contains("шепот") || promptLower.contains("whisper") || promptLower.contains("мягк")) {
            spinnerTimbre.setSelection(5);
        }
    }

    private void startGitHubSongGeneration() {
        if (githubToken.isEmpty()) {
            Toast.makeText(this, "⚠️ Введите GitHub Token в настройках!", Toast.LENGTH_LONG).show();
            showSettingsDialog();
            return;
        }
        if (isGenerating) return;

        final String prompt = editPrompt.getText().toString().trim();
        applyPromptVoiceHints(prompt.toLowerCase());

        final String mode = spinnerMode.getSelectedItemPosition() == 0 ? "vocal" : "instrumental";
        final String genre = spinnerGenre.getSelectedItem().toString();
        final String gender = spinnerGender.getSelectedItemPosition() == 0 ? "male" : "female";
        final String timbre = TIMBRES_CODE[spinnerTimbre.getSelectedItemPosition()];
        final String lang = LANGS_CODE[spinnerLang.getSelectedItemPosition()];
        final String lyrics = editLyrics.getText().toString().trim();
        final String duration = spinnerDuration.getSelectedItem().toString();

        String rawTitle = editTrackName.getText().toString().trim().replaceAll("[^a-zA-Z0-9_-]", "_");
        if (rawTitle.isEmpty()) rawTitle = "AI_Song";
        final String trackTitle = rawTitle + "_" + (System.currentTimeMillis() % 10000);

        isGenerating = true;
        btnGenerate.setEnabled(false);
        statusView.setText("Статус: 🚀 Отправка текста, голоса и промпта на GitHub...");

        new Thread(() -> {
            try {
                String dispatchUrl = "https://api.github.com/repos/" + repoOwner + "/" + repoName
                    + "/actions/workflows/" + WORKFLOW_FILE + "/dispatches";

                JSONObject inputs = new JSONObject();
                inputs.put("mode", mode);
                inputs.put("prompt", prompt.isEmpty() ? "Modern electronic track" : prompt);
                inputs.put("lyrics", mode.equals("vocal") ? lyrics : "");
                inputs.put("voice_gender", gender);
                inputs.put("voice_timbre", timbre);
                inputs.put("language", lang);
                inputs.put("genre", genre);
                inputs.put("duration", duration);
                inputs.put("track_name", trackTitle);

                JSONObject body = new JSONObject();
                body.put("ref", "main");
                body.put("inputs", inputs);

                HttpURLConnection conn = (HttpURLConnection) new URL(dispatchUrl).openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Authorization", "Bearer " + githubToken);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("Content-Type", "application/json; utf-8");
                conn.setDoOutput(true);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }

                int code = conn.getResponseCode();
                if (code == 204 || code == 201) {
                    handler.post(() -> statusView.setText("Статус: 🎙 GitHub синтезирует голос (" + timbre + ") и музыку..."));
                    pollAndDownloadTrack();
                } else {
                    handler.post(() -> {
                        isGenerating = false;
                        btnGenerate.setEnabled(true);
                        statusView.setText("Статус: ❌ Ошибка запуска workflow (HTTP " + code + ")");
                    });
                }
            } catch (Exception e) {
                handler.post(() -> {
                    isGenerating = false;
                    btnGenerate.setEnabled(true);
                    statusView.setText("Статус: ❌ Ошибка сети: " + e.getMessage());
                });
            }
        }).start();
    }

    private void pollAndDownloadTrack() {
        long start = System.currentTimeMillis();
        try {
            Thread.sleep(5000);
            while (isGenerating) {
                Thread.sleep(6000);
                String runsUrl = "https://api.github.com/repos/" + repoOwner + "/" + repoName + "/actions/runs?per_page=3";
                HttpURLConnection conn = (HttpURLConnection) new URL(runsUrl).openConnection();
                conn.setRequestMethod("GET");
                conn.setRequestProperty("Authorization", "Bearer " + githubToken);
                conn.setRequestProperty("Accept", "application/vnd.github+json");

                if (conn.getResponseCode() == 200) {
                    JSONArray runs = new JSONObject(readStream(conn.getInputStream())).getJSONArray("workflow_runs");
                    for (int i = 0; i < runs.length(); i++) {
                        JSONObject run = runs.getJSONObject(i);
                        if (run.optString("name", "").contains("AI Music Generator")) {
                            long runId = run.getLong("id");
                            String status = run.getString("status");
                            String conclusion = run.optString("conclusion", "");
                            long sec = (System.currentTimeMillis() - start) / 1000;

                            if ("completed".equals(status)) {
                                if ("success".equals(conclusion)) {
                                    handler.post(() -> statusView.setText("Статус: 📥 Скачивание готовой песни..."));
                                    downloadTrackArtifact(runId);
                                } else {
                                    handler.post(() -> {
                                        isGenerating = false;
                                        btnGenerate.setEnabled(true);
                                        statusView.setText("Статус: ❌ Ошибка на сервере (" + conclusion + ")");
                                    });
                                }
                                return;
                            } else {
                                handler.post(() -> statusView.setText("Статус: 🎼 Сведение вокала и музыки (" + sec + "с)..."));
                            }
                            break;
                        }
                    }
                }
            }
        } catch (Exception e) {
            handler.post(() -> {
                isGenerating = false;
                btnGenerate.setEnabled(true);
                statusView.setText("Статус: ❌ Сбой ожидания: " + e.getMessage());
            });
        }
    }

    private void downloadTrackArtifact(long runId) {
        try {
            String artUrl = "https://api.github.com/repos/" + repoOwner + "/" + repoName + "/actions/runs/" + runId + "/artifacts";
            HttpURLConnection conn = (HttpURLConnection) new URL(artUrl).openConnection();
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Authorization", "Bearer " + githubToken);
            conn.setRequestProperty("Accept", "application/vnd.github+json");

            if (conn.getResponseCode() == 200) {
                JSONArray artifacts = new JSONObject(readStream(conn.getInputStream())).optJSONArray("artifacts");
                if (artifacts != null && artifacts.length() > 0) {
                    String dlUrl = artifacts.getJSONObject(0).getString("archive_download_url");
                    HttpURLConnection dlConn = (HttpURLConnection) new URL(dlUrl).openConnection();
                    dlConn.setRequestMethod("GET");
                    dlConn.setRequestProperty("Authorization", "Bearer " + githubToken);

                    if (dlConn.getResponseCode() == 200) {
                        File tempZip = new File(getCacheDir(), "song_artifact.zip");
                        try (InputStream in = dlConn.getInputStream();
                             FileOutputStream out = new FileOutputStream(tempZip)) {
                            byte[] buf = new byte[8192];
                            int len;
                            while ((len = in.read(buf)) != -1) out.write(buf, 0, len);
                        }

                        File downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                        if (!downloadsDir.exists()) downloadsDir.mkdirs();

                        File firstMp3 = null;
                        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(tempZip))) {
                            ZipEntry entry;
                            while ((entry = zis.getNextEntry()) != null) {
                                if (!entry.isDirectory()) {
                                    File outFile = new File(downloadsDir, new File(entry.getName()).getName());
                                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                                        byte[] buf = new byte[8192];
                                        int len;
                                        while ((len = zis.read(buf)) != -1) fos.write(buf, 0, len);
                                    }
                                    if (outFile.getName().endsWith(".mp3") && firstMp3 == null) {
                                        firstMp3 = outFile;
                                    }
                                }
                                zis.closeEntry();
                            }
                        }
                        tempZip.delete();

                        final File playReady = firstMp3;
                        handler.post(() -> {
                            isGenerating = false;
                            btnGenerate.setEnabled(true);
                            statusView.setText("Статус: ✅ Песня готова и сохранена в Загрузки!");
                            refreshLocalTracksList();
                            if (playReady != null) playAudioFile(playReady);
                        });
                        return;
                    }
                }
            }
            handler.post(() -> {
                isGenerating = false;
                btnGenerate.setEnabled(true);
                statusView.setText("Статус: ⚠️ Артефакт не найден");
            });
        } catch (Exception e) {
            handler.post(() -> {
                isGenerating = false;
                btnGenerate.setEnabled(true);
                statusView.setText("Статус: ❌ Ошибка скачивания: " + e.getMessage());
            });
        }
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
            if (!savedTracks.isEmpty()) playAudioFile(savedTracks.get(0));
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

    private void refreshLocalTracksList() {
        savedTracks.clear();
        trackNamesDisplay.clear();
        File downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (downloadsDir != null && downloadsDir.exists()) {
            File[] files = downloadsDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    String n = f.getName().toLowerCase();
                    if (n.endsWith(".mp3") || n.endsWith(".wav")) {
                        savedTracks.add(f);
                        trackNamesDisplay.add("🎵 " + f.getName() + " (" + (f.length() / 1024) + " KB)");
                    }
                }
            }
        }
        tracksAdapter.notifyDataSetChanged();
    }

    private void showSettingsDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(24, 20, 24, 20);

        final EditText inToken = createInput(githubToken);
        inToken.setHint("GitHub Personal Access Token");
        layout.addView(inToken);

        final EditText inOwner = createInput(repoOwner);
        inOwner.setHint("Владелец репозитория");
        layout.addView(inOwner);

        final EditText inRepo = createInput(repoName);
        inRepo.setHint("Имя репозитория");
        layout.addView(inRepo);

        new AlertDialog.Builder(this)
            .setTitle("⚙️ Настройки GitHub")
            .setView(layout)
            .setPositiveButton("Сохранить", (d, w) -> {
                githubToken = inToken.getText().toString().trim();
                repoOwner = inOwner.getText().toString().trim();
                repoName = inRepo.getText().toString().trim();
                savePrefs();
                Toast.makeText(this, "Настройки сохранены!", Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("Отмена", null)
            .show();
    }

    private void loadPrefs() {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        githubToken = sp.getString("githubToken", "");
        repoOwner = sp.getString("repoOwner", DEFAULT_OWNER);
        repoName = sp.getString("repoName", DEFAULT_REPO);
    }

    private void savePrefs() {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("githubToken", githubToken)
            .putString("repoOwner", repoOwner)
            .putString("repoName", repoName)
            .apply();
    }

    private String readStream(InputStream is) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        return sb.toString();
    }

    private Spinner createSpinner(String[] items) {
        Spinner sp = new Spinner(this);
        sp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        sp.setBackgroundColor(Color.parseColor("#1E293B"));
        return sp;
    }

    private LinearLayout createCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(20, 20, 20, 20);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#0F172A"));
        bg.setCornerRadius(24f);
        bg.setStroke(2, Color.parseColor("#1E293B"));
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
        tv.setPadding(0, 10, 0, 6);
        return tv;
    }

    private EditText createInput(String initialText) {
        EditText et = new EditText(this);
        et.setText(initialText);
        et.setTextColor(Color.parseColor("#F8FAFC"));
        et.setHintTextColor(Color.parseColor("#64748B"));
        et.setBackgroundColor(Color.parseColor("#1E293B"));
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
        btn.setPadding(16, 16, 16, 16);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 12, 0, 0);
        btn.setLayoutParams(lp);
        return btn;
    }

    @Override
    protected void onDestroy() {
        stopAudio();
        super.onDestroy();
    }
}