package com.soundgen.version1;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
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
import android.provider.OpenableColumns;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;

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
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

// THEME: @android:style/Theme.Material.NoActionBar
public class MainActivity extends Activity {

    private static final String PREFS_NAME = "GitHubVocalStudioV7Prefs";
    private static final String DEFAULT_OWNER = "RomanDziuba";
    private static final String DEFAULT_REPO = "binance-scanner-app";
    private static final String WORKFLOW_FILE = "ai_music_gen.yml";
    private static final int PICK_VOICE_FILE_REQUEST = 2001;
    private static final int REQ_RECORD_AUDIO = 2002;

    private String githubToken = "";
    private String repoOwner = DEFAULT_OWNER;
    private String repoName = DEFAULT_REPO;

    private Spinner spinnerMode, spinnerGenre, spinnerKeyNote, spinnerScaleMode, spinnerVocalStyle, spinnerGender, spinnerTimbre, spinnerLang, spinnerDuration;
    private EditText editSongIdea, editPrompt, editLyrics, editTrackName;
    private LinearLayout vocalSettingsBlock;
    private TextView voiceStatusView, statusView, nowPlayingView;
    private Button btnRecordVoice, btnUploadVoice, btnPreviewVoice, btnClearCustomVoice, btnGenLyrics, btnGenerate, btnPlayPause, btnStop, btnSettings;
    private SeekBar audioSeekBar;
    private ListView tracksListView;

    private MediaRecorder mediaRecorder;
    private boolean isRecording = false;
    private File customVoiceFile = null;
    private String customVoiceExt = "m4a";
    private boolean useCustomVoice = false;

    private MediaPlayer mediaPlayer;
    private File currentAudioFile;
    private final List<File> savedTracks = new ArrayList<>();
    private ArrayAdapter<String> tracksAdapter;
    private final List<String> trackNamesDisplay = new ArrayList<>();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean isGenerating = false;

    private static final String[] MODES = {
        "🎤 Песня с напевом и аранжировкой",
        "🎹 Только живая музыка (Инструментал)"
    };

    private static final String[] GENRES = {
        "Acoustic Chanson",
        "Slap House",
        "Club Pop",
        "Dance EDM",
        "Action Rock",
        "Ambient Chill"
    };

    private static final String[] KEY_NOTES = {"A", "B", "C", "D", "E", "F", "G"};

    private static final String[] SCALE_MODES_UI = {
        "Минор (Minor — лирично/глубоко)",
        "Мажор (Major — светло/открыто)"
    };
    private static final String[] SCALE_MODES_CODE = {"minor", "major"};

    private static final String[] VOCAL_STYLES_UI = {
        "Лирично-эмоциональный",
        "Драйвовый / Энергичный",
        "Бардовский / Душевный",
        "Клубный / Ритмичный",
        "Драматичный / Мощный"
    };

    private static final String[] VOCAL_STYLES_CODE = {
        "lyrical", "energetic", "bard", "club", "dramatic"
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
        "baritone", "bass", "tenor", "soprano", "alto", "whisper"
    };

    private static final String[] LANGS_UI = {
        "Русский (RU)",
        "Українська (UK)",
        "English (EN)"
    };
    private static final String[] LANGS_CODE = {"ru", "uk", "en"};
    private static final String[] DURATIONS = {"30", "45", "60", "90", "120", "180", "240", "300"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadPrefs();
        ensureAudioPermission(false);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#030712"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);
        scroll.addView(root);

        TextView header = new TextView(this);
        header.setText("🎙 GitHub Singing & Live Band Studio");
        header.setTextColor(Color.parseColor("#38BDF8"));
        header.setTextSize(20f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, 0, 0, 6);
        root.addView(header);

        TextView subHeader = new TextView(this);
        subHeader.setText("Created by Dziuba Roman 2026 • Тональность + Нарезка фраз + Пение");
        subHeader.setTextColor(Color.parseColor("#94A3B8"));
        subHeader.setTextSize(11f);
        subHeader.setGravity(Gravity.CENTER);
        subHeader.setPadding(0, 0, 0, 16);
        root.addView(subHeader);

        LinearLayout genCard = createCard();
        root.addView(genCard);

        genCard.addView(createLabel("🎛 Режим создания:"));
        spinnerMode = createSpinner(MODES);
        genCard.addView(spinnerMode);

        genCard.addView(createLabel("🎸 Жанр и состав инструментов:"));
        spinnerGenre = createSpinner(GENRES);
        genCard.addView(spinnerGenre);

        genCard.addView(createLabel("🎼 Тональность (нота):"));
        spinnerKeyNote = createSpinner(KEY_NOTES);
        genCard.addView(spinnerKeyNote);

        genCard.addView(createLabel("🎵 Лад:"));
        spinnerScaleMode = createSpinner(SCALE_MODES_UI);
        genCard.addView(spinnerScaleMode);

        genCard.addView(createLabel("✨ Промпт (настроение, гитары, бас, рояль, струнные, ударные):"));
        editPrompt = createInput("Живая гитара, глубокий бас, рояль и струнные, динамичный припев");
        editPrompt.setMinLines(2);
        editPrompt.setGravity(Gravity.TOP);
        genCard.addView(editPrompt);

        vocalSettingsBlock = new LinearLayout(this);
        vocalSettingsBlock.setOrientation(LinearLayout.VERTICAL);
        genCard.addView(vocalSettingsBlock);

        vocalSettingsBlock.addView(createLabel("🎭 Стиль исполнения вокала:"));
        spinnerVocalStyle = createSpinner(VOCAL_STYLES_UI);
        vocalSettingsBlock.addView(spinnerVocalStyle);

        vocalSettingsBlock.addView(createLabel("🎤 Твой голос (нарезка по паузам + пение по мелодии) или по умолчанию:"));
        voiceStatusView = new TextView(this);
        voiceStatusView.setText("Голос: По умолчанию (мелодический синтез)");
        voiceStatusView.setTextColor(Color.parseColor("#FBBF24"));
        voiceStatusView.setTextSize(12f);
        voiceStatusView.setPadding(0, 4, 0, 8);
        vocalSettingsBlock.addView(voiceStatusView);

        LinearLayout voiceRow1 = new LinearLayout(this);
        voiceRow1.setOrientation(LinearLayout.HORIZONTAL);
        btnRecordVoice = createRoundButton("🎙 Записать голос", "#B91C1C");
        LinearLayout.LayoutParams vlp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        vlp1.setMargins(0, 0, 6, 0);
        btnRecordVoice.setLayoutParams(vlp1);
        btnRecordVoice.setOnClickListener(v -> toggleVoiceRecording());
        voiceRow1.addView(btnRecordVoice);

        btnUploadVoice = createRoundButton("📂 Загрузить голос", "#0F766E");
        LinearLayout.LayoutParams vlp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        vlp2.setMargins(6, 0, 0, 0);
        btnUploadVoice.setLayoutParams(vlp2);
        btnUploadVoice.setOnClickListener(v -> openVoicePicker());
        voiceRow1.addView(btnUploadVoice);
        vocalSettingsBlock.addView(voiceRow1);

        LinearLayout voiceRow2 = new LinearLayout(this);
        voiceRow2.setOrientation(LinearLayout.HORIZONTAL);
        btnPreviewVoice = createRoundButton("▶️ Прослушать дубль", "#334155");
        LinearLayout.LayoutParams vlp3 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        vlp3.setMargins(0, 0, 6, 0);
        btnPreviewVoice.setLayoutParams(vlp3);
        btnPreviewVoice.setOnClickListener(v -> {
            if (customVoiceFile != null && customVoiceFile.exists()) {
                playAudioFile(customVoiceFile);
            } else {
                Toast.makeText(this, "Сначала запишите или загрузите голос", Toast.LENGTH_SHORT).show();
            }
        });
        voiceRow2.addView(btnPreviewVoice);

        btnClearCustomVoice = createRoundButton("↩️ По умолчанию", "#475569");
        LinearLayout.LayoutParams vlp4 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        vlp4.setMargins(6, 0, 0, 0);
        btnClearCustomVoice.setLayoutParams(vlp4);
        btnClearCustomVoice.setOnClickListener(v -> resetToDefaultVoice());
        voiceRow2.addView(btnClearCustomVoice);
        vocalSettingsBlock.addView(voiceRow2);

        vocalSettingsBlock.addView(createLabel("🗣 Пол вокалиста:"));
        spinnerGender = createSpinner(GENDERS);
        vocalSettingsBlock.addView(spinnerGender);

        vocalSettingsBlock.addView(createLabel("🎚 Тембр голоса:"));
        spinnerTimbre = createSpinner(TIMBRES_UI);
        vocalSettingsBlock.addView(spinnerTimbre);

        vocalSettingsBlock.addView(createLabel("🌍 Язык слов и вокала (RU / UK / EN):"));
        spinnerLang = createSpinner(LANGS_UI);
        vocalSettingsBlock.addView(spinnerLang);

        vocalSettingsBlock.addView(createLabel("💡 Описание / тема песни для генерации рифмованных слов:"));
        editSongIdea = createInput("Дорога домой под дождём, свет фар, свобода и верность мечте");
        editSongIdea.setMinLines(2);
        editSongIdea.setGravity(Gravity.TOP);
        vocalSettingsBlock.addView(editSongIdea);

        btnGenLyrics = createRoundButton("✍️ Сгенерировать рифмованный текст (RU / UK / EN)", "#5B21B6");
        btnGenLyrics.setOnClickListener(v -> generateRhymedLyricsFromIdea());
        vocalSettingsBlock.addView(btnGenLyrics);

        vocalSettingsBlock.addView(createLabel("📝 Текст песни (можно править вручную):"));
        editLyrics = createInput("[Куплет 1]\nДорога вьётся сквозь туман и серый дым,\nМы снова дышим этим небом молодым.\nВ твоих глазах горит далёкий маячок,\nИ бьёт в груди живой ритмичный каблучок.\n\n[Припев]\nЛетим вперёд, оставив грусть и тень вдали,\nНам не страшны ни расстоянья, ни мели.\nПоёт душа в такт каждой струне и волне,\nЭтот рассвет принадлежит тебе и мне!");
        editLyrics.setMinLines(7);
        editLyrics.setGravity(Gravity.TOP);
        vocalSettingsBlock.addView(editLyrics);

        spinnerMode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                vocalSettingsBlock.setVisibility(position == 0 ? View.VISIBLE : View.GONE);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        genCard.addView(createLabel("⏱ Длительность трека (сек, до 300с):"));
        spinnerDuration = createSpinner(DURATIONS);
        spinnerDuration.setSelection(2);
        genCard.addView(spinnerDuration);

        genCard.addView(createLabel("🏷 Имя файла (латиницей):"));
        editTrackName = createInput("MyLiveSong");
        genCard.addView(editTrackName);

        btnGenerate = createRoundButton("🚀 Создать песню на GitHub", "#1D4ED8");
        btnGenerate.setOnClickListener(v -> startGitHubSongGeneration());
        genCard.addView(btnGenerate);

        btnSettings = createRoundButton("⚙️ Настройки GitHub Token / Репозиторий", "#334155");
        btnSettings.setOnClickListener(v -> showSettingsDialog());
        genCard.addView(btnSettings);

        statusView = new TextView(this);
        statusView.setText("Статус: Готов к созданию трека 🎧");
        statusView.setTextColor(Color.parseColor("#10B981"));
        statusView.setTextSize(12f);
        statusView.setTypeface(Typeface.DEFAULT_BOLD);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(0, 12, 0, 4);
        genCard.addView(statusView);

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

    private boolean ensureAudioPermission(boolean promptIfMissing) {
        if (Build.VERSION.SDK_INT >= 23) {
            int granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO);
            if (granted != PackageManager.PERMISSION_GRANTED) {
                if (promptIfMissing) {
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD_AUDIO);
                }
                return false;
            }
        }
        return true;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "✅ Доступ к микрофону разрешён! Нажми «Записать голос» ещё раз.", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "⚠️ Разрешение на микрофон не выдано. Можно загрузить готовый файл голоса.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void generateRhymedLyricsFromIdea() {
        String idea = editSongIdea.getText().toString().trim();
        if (idea.isEmpty()) {
            idea = editPrompt.getText().toString().trim();
        }
        String langCode = LANGS_CODE[spinnerLang.getSelectedItemPosition()];
        String keyWord = extractKeyWord(idea, langCode);

        String generated;
        if ("uk".equals(langCode)) {
            generated =
                "[Куплет 1]\n" +
                "Знову серце кличе в путь, де світло й тінь,\n" +
                "Де про " + keyWord + " шепоче кожен день.\n" +
                "Крок упевнений звучить у тишині,\n" +
                "Залишаються тривоги уві сні.\n\n" +
                "[Припев]\n" +
                "Ми летимо крізь вогні і крізь грозу,\n" +
                "Не спинити нам ні вітер, ні сльозу.\n" +
                "У нас є своя мелодія й політ,\n" +
                "Цей приспів піднімає цілий світ!\n\n" +
                "[Куплет 2]\n" +
                "Струни ніжно обіймають вечір мій,\n" +
                "Кожен рядок наповнюється мрією живою.\n" +
                "Там, де правда не боїться висоти,\n" +
                "Поруч йдемо я і ти.";
        } else if ("en".equals(langCode)) {
            generated =
                "[Verse 1]\n" +
                "Walking out into the night beneath the glow,\n" +
                "Chasing every spark of " + keyWord + " that we know.\n" +
                "Every heartbeat keeps the rhythm strong and clear,\n" +
                "Leaving all the heavy shadows far from here.\n\n" +
                "[Chorus]\n" +
                "We are rising through the thunder and the light,\n" +
                "Turning every fading echo into flight.\n" +
                "With the melody alive inside our chest,\n" +
                "We keep singing till the morning at its best!\n\n" +
                "[Verse 2]\n" +
                "Guitars ring out across the open road,\n" +
                "Every verse lifts up a heavy, quiet load.\n" +
                "Side by side we find the truth we came to see,\n" +
                "Just the music, the horizon, and you and me.";
        } else {
            generated =
                "[Куплет 1]\n" +
                "Снова путь зовёт вперёд сквозь тишину,\n" +
                "Где про " + keyWord + " я песню потяну.\n" +
                "Каждый шаг звучит уверенно и в такт,\n" +
                "В этом ритме каждый миг — живой контакт.\n\n" +
                "[Припев]\n" +
                "Мы летим сквозь ночь навстречу светлым дням,\n" +
                "Не сдаваясь ни сомненьям, ни ветрам.\n" +
                "Пусть звучит наш голос громко в вышине,\n" +
                "Этот припев отзовётся в каждом дне!\n\n" +
                "[Куплет 2]\n" +
                "Льётся тёплый звук гитары и баса,\n" +
                "В каждой строчке — сила, правда и душа.\n" +
                "Мы храним огонь, что не даёт остыть,\n" +
                "Чтобы дальше вместе верить и любить.";
        }

        editLyrics.setText(generated);
        Toast.makeText(this, "Рифмованный текст готов (" + langCode.toUpperCase(Locale.ROOT) + ")!", Toast.LENGTH_SHORT).show();
    }

    private String extractKeyWord(String text, String langCode) {
        if (text == null || text.trim().isEmpty()) {
            if ("uk".equals(langCode)) return "мрію";
            if ("en".equals(langCode)) return "fire";
            return "мечту";
        }
        String[] words = text.replaceAll("[^\\p{L}0-9 ]", " ").trim().split("\\s+");
        String best = words[0];
        for (String w : words) {
            if (w.length() > best.length()) {
                best = w;
            }
        }
        return best.toLowerCase(Locale.ROOT);
    }

    private void toggleVoiceRecording() {
        if (!isRecording) {
            if (!ensureAudioPermission(true)) {
                return;
            }
            try {
                stopAudio();
                customVoiceExt = "m4a";
                customVoiceFile = new File(getCacheDir(), "recorded_vocal.m4a");
                if (customVoiceFile.exists()) customVoiceFile.delete();

                mediaRecorder = new MediaRecorder();
                mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
                mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                mediaRecorder.setAudioEncodingBitRate(128000);
                mediaRecorder.setAudioSamplingRate(44100);
                mediaRecorder.setOutputFile(customVoiceFile.getAbsolutePath());
                mediaRecorder.prepare();
                mediaRecorder.start();

                isRecording = true;
                btnRecordVoice.setText("⏹ Стоп запись");
                voiceStatusView.setText("🔴 Идёт запись твоего голоса...");
                voiceStatusView.setTextColor(Color.parseColor("#EF4444"));
            } catch (Exception e) {
                Toast.makeText(this, "Ошибка микрофона: " + e.getMessage(), Toast.LENGTH_LONG).show();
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
            useCustomVoice = true;
            btnRecordVoice.setText("🎙 Записать голос");
            voiceStatusView.setText("✅ Записан свой голос (будет нарезан по паузам и пропет)");
            voiceStatusView.setTextColor(Color.parseColor("#10B981"));
        }
    }

    private void openVoicePicker() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("audio/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(intent, "Выберите аудиофайл с голосом"), PICK_VOICE_FILE_REQUEST);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_VOICE_FILE_REQUEST && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            String displayName = getFileNameFromUri(uri);
            String ext = "mp3";
            if (displayName != null && displayName.contains(".")) {
                ext = displayName.substring(displayName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
                if (!ext.matches("[a-z0-9]+")) ext = "mp3";
            }
            try {
                File dest = new File(getCacheDir(), "uploaded_vocal." + ext);
                try (InputStream in = getContentResolver().openInputStream(uri);
                     FileOutputStream out = new FileOutputStream(dest)) {
                    byte[] buf = new byte[8192];
                    int len;
                    while ((len = in.read(buf)) != -1) out.write(buf, 0, len);
                }
                customVoiceFile = dest;
                customVoiceExt = ext;
                useCustomVoice = true;
                voiceStatusView.setText("✅ Загружен голос: " + (displayName != null ? displayName : dest.getName()));
                voiceStatusView.setTextColor(Color.parseColor("#10B981"));
            } catch (Exception e) {
                Toast.makeText(this, "Ошибка загрузки файла голоса: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    private void resetToDefaultVoice() {
        useCustomVoice = false;
        customVoiceFile = null;
        voiceStatusView.setText("Голос: По умолчанию (мелодический синтез)");
        voiceStatusView.setTextColor(Color.parseColor("#FBBF24"));
        Toast.makeText(this, "Возвращён голос по умолчанию", Toast.LENGTH_SHORT).show();
    }

    private void startGitHubSongGeneration() {
        if (githubToken.isEmpty()) {
            Toast.makeText(this, "⚠️ Введите GitHub Token в настройках!", Toast.LENGTH_LONG).show();
            showSettingsDialog();
            return;
        }
        if (isGenerating) return;
        if (isRecording) toggleVoiceRecording();

        final String mode = spinnerMode.getSelectedItemPosition() == 0 ? "vocal" : "instrumental";
        final String genre = spinnerGenre.getSelectedItem().toString();
        final String keyNote = KEY_NOTES[spinnerKeyNote.getSelectedItemPosition()];
        final String scaleMode = SCALE_MODES_CODE[spinnerScaleMode.getSelectedItemPosition()];
        final String vocalStyle = VOCAL_STYLES_CODE[spinnerVocalStyle.getSelectedItemPosition()];
        final String prompt = editPrompt.getText().toString().trim();
        final String gender = spinnerGender.getSelectedItemPosition() == 0 ? "male" : "female";
        final String timbre = TIMBRES_CODE[spinnerTimbre.getSelectedItemPosition()];
        final String lang = LANGS_CODE[spinnerLang.getSelectedItemPosition()];
        final String lyrics = editLyrics.getText().toString().trim();
        final String duration = spinnerDuration.getSelectedItem().toString();
        final boolean sendUserVoice = mode.equals("vocal") && useCustomVoice && customVoiceFile != null && customVoiceFile.exists();

        String rawTitle = editTrackName.getText().toString().trim().replaceAll("[^a-zA-Z0-9_-]", "_");
        if (rawTitle.isEmpty()) rawTitle = "MyLiveSong";
        final String trackTitle = rawTitle + "_" + (System.currentTimeMillis() % 10000);

        isGenerating = true;
        btnGenerate.setEnabled(false);
        statusView.setText("Статус: 🚀 Подготовка и отправка на GitHub...");

        new Thread(() -> {
            try {
                if (sendUserVoice) {
                    handler.post(() -> statusView.setText("Статус: 📤 Загрузка твоего голоса в репозиторий..."));
                    byte[] vBytes = readFileBytes(customVoiceFile);
                    String remoteVoicePath = "samples/user_vocal." + customVoiceExt;
                    boolean uploaded = pushBytesToRepo(remoteVoicePath, vBytes, "Upload user vocal take");
                    if (!uploaded) {
                        handler.post(() -> {
                            isGenerating = false;
                            btnGenerate.setEnabled(true);
                            statusView.setText("Статус: ❌ Не удалось выгрузить файл голоса на GitHub");
                        });
                        return;
                    }
                }

                String dispatchUrl = "https://api.github.com/repos/" + repoOwner + "/" + repoName
                    + "/actions/workflows/" + WORKFLOW_FILE + "/dispatches";

                JSONObject inputs = new JSONObject();
                inputs.put("mode", mode);
                inputs.put("vocal_source", sendUserVoice ? "user_voice" : "default");
                inputs.put("vocal_style", vocalStyle);
                inputs.put("key_note", keyNote);
                inputs.put("scale_mode", scaleMode);
                inputs.put("prompt", prompt.isEmpty() ? "Live acoustic and electric guitar, warm bass" : prompt);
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
                    handler.post(() -> statusView.setText("Статус: 🎼 Тональность " + keyNote + " " + scaleMode + " • вокализация..."));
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

    private boolean pushBytesToRepo(String path, byte[] bytes, String commitMsg) {
        try {
            String urlStr = "https://api.github.com/repos/" + repoOwner + "/" + repoName + "/contents/" + path;
            URL url = new URL(urlStr);
            HttpURLConnection getConn = (HttpURLConnection) url.openConnection();
            getConn.setRequestMethod("GET");
            getConn.setRequestProperty("Authorization", "Bearer " + githubToken);
            getConn.setRequestProperty("Accept", "application/vnd.github+json");

            String sha = null;
            if (getConn.getResponseCode() == 200) {
                JSONObject existing = new JSONObject(readStream(getConn.getInputStream()));
                sha = existing.optString("sha", null);
            }

            HttpURLConnection putConn = (HttpURLConnection) url.openConnection();
            putConn.setRequestMethod("PUT");
            putConn.setRequestProperty("Authorization", "Bearer " + githubToken);
            putConn.setRequestProperty("Accept", "application/vnd.github+json");
            putConn.setRequestProperty("Content-Type", "application/json; utf-8");
            putConn.setDoOutput(true);

            JSONObject payload = new JSONObject();
            payload.put("message", commitMsg);
            payload.put("content", Base64.encodeToString(bytes, Base64.NO_WRAP));
            payload.put("branch", "main");
            if (sha != null && !sha.isEmpty()) {
                payload.put("sha", sha);
            }

            try (OutputStream os = putConn.getOutputStream()) {
                os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            int rc = putConn.getResponseCode();
            return rc == 200 || rc == 201;
        } catch (Exception e) {
            return false;
        }
    }

    private void pollAndDownloadTrack() {
        long start = System.currentTimeMillis();
        try {
            Thread.sleep(5000);
            while (isGenerating) {
                if ((System.currentTimeMillis() - start) > 1500000L) {
                    handler.post(() -> {
                        isGenerating = false;
                        btnGenerate.setEnabled(true);
                        statusView.setText("Статус: ⚠️ Превышено время ожидания (25 мин)");
                    });
                    return;
                }
                Thread.sleep(6000);
                try {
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
                                        handler.post(() -> statusView.setText("Статус: 📥 Скачивание готового трека..."));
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
                                    handler.post(() -> statusView.setText("Статус: 🎙 Рендер живой песни (" + sec + "с)..."));
                                }
                                break;
                            }
                        }
                    }
                } catch (Exception ignoredPollErr) {}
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
                            statusView.setText("Статус: ✅ Готово и сохранено в Загрузки!");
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

    private byte[] readFileBytes(File f) throws Exception {
        try (InputStream in = new FileInputStream(f);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) != -1) out.write(buf, 0, len);
            return out.toByteArray();
        }
    }

    private String getFileNameFromUri(Uri uri) {
        String res = null;
        if ("content".equals(uri.getScheme())) {
            try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (idx != -1) res = c.getString(idx);
                }
            } catch (Exception ignored) {}
        }
        if (res == null && uri.getPath() != null) {
            res = uri.getPath();
            int cut = res.lastIndexOf('/');
            if (cut != -1) res = res.substring(cut + 1);
        }
        return res;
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
                    String n = f.getName().toLowerCase(Locale.ROOT);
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
            mediaRecorder = null;
        }
        super.onDestroy();
    }
}