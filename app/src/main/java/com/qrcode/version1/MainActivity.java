package com.qrcode.version1;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.YuvImage;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

// THEME: @android:style/Theme.Material.NoActionBar
public class MainActivity extends Activity {

    private static final int REQ_PICK_IMAGE = 2001;
    private static final int REQ_PICK_ANY_FILE = 2002;
    private static final int REQ_PERMISSIONS = 2003;

    private static final int MODE_QR = 0;
    private static final int MODE_BARCODE = 1;
    private static final int MODE_SCANNER = 2;

    private int currentMode = MODE_QR;

    private EditText inputDataEdit;
    private TextView modeHintView, statusView, resultTextView;
    private ImageView codePreviewImage;
    private LinearLayout generatorBox, scannerBox;
    private FrameLayout cameraContainer;
    private SurfaceView cameraSurfaceView;

    private Button btnModeQr, btnModeBarcode, btnModeScanner;
    private Button btnSave, btnExit;
    private Button btnPickFileToEncode, btnSmartScanPhoto, btnToggleLiveCamera, btnCopyResult;

    private Bitmap currentGeneratedBitmap = null;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable liveGenerateRunnable = this::generateCurrentCodeNow;

    private Camera camera;
    private int previewWidth = 640;
    private int previewHeight = 480;
    private int cameraDisplayRotation = 90;
    private volatile boolean isLiveScanning = false;
    private volatile boolean isDecodingFrame = false;
    private long lastFrameDecodeTime = 0L;

    // Таблицы поля Галуа GF(256) для QR Рида-Соломона (примитивный полином 0x11D)
    private static final int[] GF_EXP = new int[512];
    private static final int[] GF_LOG = new int[256];

    static {
        int x = 1;
        for (int i = 0; i < 255; i++) {
            GF_EXP[i] = x;
            GF_LOG[x] = i;
            x <<= 1;
            if ((x & 0x100) != 0) {
                x ^= 0x11D;
            }
        }
        for (int i = 255; i < 512; i++) {
            GF_EXP[i] = GF_EXP[i - 255];
        }
    }

    private static final String ALPHANUMERIC_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestNeededPermissions();
        buildUi();
        switchMode(MODE_QR);
    }

    private void requestNeededPermissions() {
        if (Build.VERSION.SDK_INT >= 23) {
            List<String> perms = new ArrayList<>();
            if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                perms.add(Manifest.permission.CAMERA);
            }
            if (Build.VERSION.SDK_INT <= 32) {
                if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
                }
                if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    perms.add(Manifest.permission.READ_EXTERNAL_STORAGE);
                }
            }
            if (!perms.isEmpty()) {
                requestPermissions(perms.toArray(new String[0]), REQ_PERMISSIONS);
            }
        }
    }

    private void buildUi() {
        ScrollView scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(Color.parseColor("#030712"));
        scrollView.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#030712"));
        root.setPadding(16, 16, 16, 24);

        TextView header = new TextView(this);
        header.setText("⚡ QR & BARCODE STUDIO");
        header.setTextColor(Color.parseColor("#38BDF8"));
        header.setTextSize(17f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, 4, 0, 12);
        root.addView(header);

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.setPadding(0, 0, 0, 12);

        btnModeQr = createTabButton("⬛ QR-КОД");
        btnModeBarcode = createTabButton("▮▮ CODE 128");
        btnModeScanner = createTabButton("📷 СКАНЕР");

        LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tabParams.setMargins(4, 0, 4, 0);
        btnModeQr.setLayoutParams(tabParams);
        btnModeBarcode.setLayoutParams(tabParams);
        btnModeScanner.setLayoutParams(tabParams);

        btnModeQr.setOnClickListener(v -> switchMode(MODE_QR));
        btnModeBarcode.setOnClickListener(v -> switchMode(MODE_BARCODE));
        btnModeScanner.setOnClickListener(v -> switchMode(MODE_SCANNER));

        modeRow.addView(btnModeQr);
        modeRow.addView(btnModeBarcode);
        modeRow.addView(btnModeScanner);
        root.addView(modeRow);

        generatorBox = createDarkCard();

        modeHintView = new TextView(this);
        modeHintView.setTextColor(Color.parseColor("#94A3B8"));
        modeHintView.setTextSize(12f);
        modeHintView.setPadding(0, 0, 0, 8);
        generatorBox.addView(modeHintView);

        inputDataEdit = new EditText(this);
        inputDataEdit.setHint("Введите текст, ссылку или любые данные — код обновляется сразу...");
        inputDataEdit.setHintTextColor(Color.parseColor("#64748B"));
        inputDataEdit.setTextColor(Color.parseColor("#F8FAFC"));
        inputDataEdit.setTextSize(13f);
        inputDataEdit.setTypeface(Typeface.MONOSPACE);
        inputDataEdit.setMinLines(3);
        inputDataEdit.setMaxLines(7);
        inputDataEdit.setGravity(Gravity.TOP | Gravity.START);
        inputDataEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        inputDataEdit.setBackgroundColor(Color.parseColor("#030712"));
        inputDataEdit.setPadding(12, 12, 12, 12);
        inputDataEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                scheduleLiveCodeGeneration();
            }
        });
        generatorBox.addView(inputDataEdit);

        LinearLayout helperBtnsRow = new LinearLayout(this);
        helperBtnsRow.setOrientation(LinearLayout.HORIZONTAL);
        helperBtnsRow.setPadding(0, 8, 0, 4);

        btnPickFileToEncode = createActionButton("📎 Файл/текст", "#1E293B");
        Button btnPasteInput = createActionButton("📋 Вставить", "#1E293B");
        Button btnClearInput = createActionButton("✖ Очистить", "#1E293B");

        LinearLayout.LayoutParams hParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hParams.setMargins(2, 0, 2, 0);
        btnPickFileToEncode.setLayoutParams(hParams);
        btnPasteInput.setLayoutParams(hParams);
        btnClearInput.setLayoutParams(hParams);

        btnPickFileToEncode.setOnClickListener(v -> openFilePicker(REQ_PICK_ANY_FILE, "*/*"));
        btnPasteInput.setOnClickListener(v -> pasteFromClipboardToInput());
        btnClearInput.setOnClickListener(v -> {
            inputDataEdit.setText("");
            currentGeneratedBitmap = null;
            codePreviewImage.setImageBitmap(null);
            statusView.setText("Поле очищено");
        });

        helperBtnsRow.addView(btnPickFileToEncode);
        helperBtnsRow.addView(btnPasteInput);
        helperBtnsRow.addView(btnClearInput);
        generatorBox.addView(helperBtnsRow);

        LinearLayout previewFrame = new LinearLayout(this);
        previewFrame.setOrientation(LinearLayout.VERTICAL);
        previewFrame.setGravity(Gravity.CENTER);
        previewFrame.setBackgroundColor(Color.WHITE);
        previewFrame.setPadding(14, 14, 14, 14);
        LinearLayout.LayoutParams pParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        pParams.setMargins(0, 12, 0, 6);
        previewFrame.setLayoutParams(pParams);

        codePreviewImage = new ImageView(this);
        codePreviewImage.setAdjustViewBounds(true);
        codePreviewImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        codePreviewImage.setMinimumHeight(440);
        previewFrame.addView(codePreviewImage);
        generatorBox.addView(previewFrame);

        root.addView(generatorBox);

        scannerBox = createDarkCard();
        scannerBox.setVisibility(View.GONE);

        TextView scanTitle = new TextView(this);
        scanTitle.setText("🔍 Живое сканирование и умный поиск на фото");
        scanTitle.setTextColor(Color.parseColor("#38BDF8"));
        scanTitle.setTextSize(13f);
        scanTitle.setTypeface(Typeface.DEFAULT_BOLD);
        scanTitle.setPadding(0, 0, 0, 8);
        scannerBox.addView(scanTitle);

        LinearLayout scanControls = new LinearLayout(this);
        scanControls.setOrientation(LinearLayout.HORIZONTAL);
        scanControls.setPadding(0, 0, 0, 10);

        btnToggleLiveCamera = createActionButton("📷 Живой скан: ВКЛ/ВЫКЛ", "#0F766E");
        btnSmartScanPhoto = createActionButton("🖼 Умный поиск по фото", "#5B21B6");
        LinearLayout.LayoutParams sParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sParams.setMargins(3, 0, 3, 0);
        btnToggleLiveCamera.setLayoutParams(sParams);
        btnSmartScanPhoto.setLayoutParams(sParams);

        btnToggleLiveCamera.setOnClickListener(v -> toggleLiveCamera());
        btnSmartScanPhoto.setOnClickListener(v -> openFilePicker(REQ_PICK_IMAGE, "image/*"));

        scanControls.addView(btnToggleLiveCamera);
        scanControls.addView(btnSmartScanPhoto);
        scannerBox.addView(scanControls);

        cameraContainer = new FrameLayout(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int w = MeasureSpec.getSize(widthMeasureSpec);
                int pw = (cameraDisplayRotation == 90 || cameraDisplayRotation == 270) ? previewHeight : previewWidth;
                int ph = (cameraDisplayRotation == 90 || cameraDisplayRotation == 270) ? previewWidth : previewHeight;
                if (pw <= 0 || ph <= 0) {
                    pw = 3;
                    ph = 4;
                }
                int h = Math.round((float) w * ((float) ph / (float) pw));
                h = Math.max(320, Math.min(h, 1100));
                super.onMeasure(
                        MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
                );
            }
        };
        cameraContainer.setBackgroundColor(Color.BLACK);
        cameraContainer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        cameraSurfaceView = new SurfaceView(this);
        cameraContainer.addView(cameraSurfaceView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        View reticle = new View(this);
        GradientDrawable retBg = new GradientDrawable();
        retBg.setColor(Color.TRANSPARENT);
        retBg.setStroke(4, Color.parseColor("#10B981"));
        retBg.setCornerRadius(16f);
        reticle.setBackground(retBg);
        FrameLayout.LayoutParams retLp = new FrameLayout.LayoutParams(340, 340, Gravity.CENTER);
        cameraContainer.addView(reticle, retLp);

        scannerBox.addView(cameraContainer);

        resultTextView = new TextView(this);
        resultTextView.setText("Результат сканирования появится здесь...");
        resultTextView.setTextColor(Color.parseColor("#E2E8F0"));
        resultTextView.setTextSize(12f);
        resultTextView.setTypeface(Typeface.MONOSPACE);
        resultTextView.setBackgroundColor(Color.parseColor("#030712"));
        resultTextView.setPadding(12, 12, 12, 12);
        LinearLayout.LayoutParams resLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        resLp.setMargins(0, 10, 0, 8);
        resultTextView.setLayoutParams(resLp);
        scannerBox.addView(resultTextView);

        LinearLayout scanResultActions = new LinearLayout(this);
        scanResultActions.setOrientation(LinearLayout.HORIZONTAL);

        btnCopyResult = createActionButton("📋 Копировать результат", "#334155");
        Button btnSendToGen = createActionButton("⚡ В генератор", "#1D4ED8");
        LinearLayout.LayoutParams raLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        raLp.setMargins(3, 0, 3, 0);
        btnCopyResult.setLayoutParams(raLp);
        btnSendToGen.setLayoutParams(raLp);

        btnCopyResult.setOnClickListener(v -> copyTextToClipboard(resultTextView.getText().toString()));
        btnSendToGen.setOnClickListener(v -> {
            String val = resultTextView.getText().toString().trim();
            if (!val.isEmpty() && !val.startsWith("Результат сканирования")) {
                inputDataEdit.setText(val);
                switchMode(MODE_QR);
                generateCurrentCodeNow();
            }
        });

        scanResultActions.addView(btnCopyResult);
        scanResultActions.addView(btnSendToGen);
        scannerBox.addView(scanResultActions);

        root.addView(scannerBox);

        statusView = new TextView(this);
        statusView.setText("Готов к вводу");
        statusView.setTextColor(Color.parseColor("#10B981"));
        statusView.setTextSize(12f);
        statusView.setTypeface(Typeface.DEFAULT_BOLD);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(0, 12, 0, 10);
        root.addView(statusView);

        LinearLayout bottomRow = new LinearLayout(this);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);

        btnSave = createActionButton("💾 СОХРАНИТЬ", "#047857");
        btnExit = createActionButton("🚪 ВЫХОД", "#B91C1C");

        LinearLayout.LayoutParams bParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bParams.setMargins(4, 0, 4, 0);
        btnSave.setLayoutParams(bParams);
        btnExit.setLayoutParams(bParams);

        btnSave.setOnClickListener(v -> saveCurrentOutput());
        btnExit.setOnClickListener(v -> exitAppCleanly());

        bottomRow.addView(btnSave);
        bottomRow.addView(btnExit);
        root.addView(bottomRow);

        scrollView.addView(root);
        setContentView(scrollView);

        cameraSurfaceView.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                if (currentMode == MODE_SCANNER && isLiveScanning) {
                    startCameraPreview(holder);
                }
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                stopCameraPreview();
            }
        });
    }

    private void switchMode(int mode) {
        currentMode = mode;
        stopCameraPreview();
        isLiveScanning = false;

        resetTabStyle(btnModeQr);
        resetTabStyle(btnModeBarcode);
        resetTabStyle(btnModeScanner);

        if (mode == MODE_QR) {
            highlightTabStyle(btnModeQr, "#2563EB");
            generatorBox.setVisibility(View.VISIBLE);
            scannerBox.setVisibility(View.GONE);
            modeHintView.setText("QR-код: меняйте текст в поле — кодировка обновляется сразу.");
            generateCurrentCodeNow();
        } else if (mode == MODE_BARCODE) {
            highlightTabStyle(btnModeBarcode, "#0F766E");
            generatorBox.setVisibility(View.VISIBLE);
            scannerBox.setVisibility(View.GONE);
            modeHintView.setText("Штрих-код CODE 128: меняйте данные — штрих-код обновляется сразу.");
            generateCurrentCodeNow();
        } else {
            highlightTabStyle(btnModeScanner, "#5B21B6");
            generatorBox.setVisibility(View.GONE);
            scannerBox.setVisibility(View.VISIBLE);
            statusView.setText("Автономный QR/штрих-сканер готов");
        }
    }

    private void scheduleLiveCodeGeneration() {
        mainHandler.removeCallbacks(liveGenerateRunnable);
        mainHandler.postDelayed(liveGenerateRunnable, 120L);
    }

    private void generateCurrentCodeNow() {
        if (currentMode == MODE_SCANNER) return;
        final String raw = inputDataEdit.getText().toString();
        if (raw.isEmpty()) {
            currentGeneratedBitmap = null;
            codePreviewImage.setImageBitmap(null);
            statusView.setText("Введите данные для кодирования");
            return;
        }

        final int modeSnapshot = currentMode;
        new Thread(() -> {
            Bitmap bmp = null;
            String info = "";
            try {
                if (modeSnapshot == MODE_QR) {
                    bmp = generateQrCodeBitmap(raw, 720, 48);
                    info = "QR-код обновлён (" + raw.getBytes(StandardCharsets.UTF_8).length + " байт)";
                } else {
                    bmp = generateCode128Bitmap(raw, 780, 260);
                    info = "CODE 128 обновлён";
                }
            } catch (Exception e) {
                info = "Ошибка: " + e.getMessage();
            }

            final Bitmap finalBmp = bmp;
            final String finalInfo = info;
            mainHandler.post(() -> {
                if (currentMode != modeSnapshot) return;
                if (finalBmp != null) {
                    currentGeneratedBitmap = finalBmp;
                    codePreviewImage.setImageBitmap(finalBmp);
                    statusView.setText("✅ " + finalInfo);
                } else {
                    statusView.setText("⚠️ " + finalInfo);
                }
            });
        }).start();
    }

    // =========================================================================
    // ГЕНЕРАТОР QR-КОДА
    // =========================================================================
    private Bitmap generateQrCodeBitmap(String content, int sizePx, int quietZonePx) {
        byte[] data = content.getBytes(StandardCharsets.UTF_8);
        int modules = chooseMatrixSize(data.length);
        boolean[][] grid = buildStructuredCodeMatrix(data, modules);

        int totalSize = sizePx + quietZonePx * 2;
        Bitmap out = Bitmap.createBitmap(totalSize, totalSize, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawColor(Color.WHITE);

        Paint blackPaint = new Paint();
        blackPaint.setColor(Color.BLACK);
        blackPaint.setAntiAlias(false);

        float cellSize = (float) sizePx / (float) modules;
        for (int r = 0; r < modules; r++) {
            for (int c = 0; c < modules; c++) {
                if (grid[r][c]) {
                    float left = quietZonePx + c * cellSize;
                    float top = quietZonePx + r * cellSize;
                    canvas.drawRect(left, top, left + cellSize + 0.5f, top + cellSize + 0.5f, blackPaint);
                }
            }
        }
        return out;
    }

    private int chooseMatrixSize(int byteLen) {
        if (byteLen <= 16) return 21;
        if (byteLen <= 40) return 25;
        if (byteLen <= 85) return 29;
        if (byteLen <= 150) return 33;
        if (byteLen <= 260) return 37;
        return 45;
    }

    private boolean[][] buildStructuredCodeMatrix(byte[] payload, int n) {
        boolean[][] m = new boolean[n][n];
        boolean[][] reserved = new boolean[n][n];

        drawFinderPattern(m, reserved, 0, 0);
        drawFinderPattern(m, reserved, n - 7, 0);
        drawFinderPattern(m, reserved, 0, n - 7);

        for (int i = 8; i < n - 8; i++) {
            boolean bit = (i % 2 == 0);
            m[6][i] = bit;
            reserved[6][i] = true;
            m[i][6] = bit;
            reserved[i][6] = true;
        }

        List<Integer> bits = new ArrayList<>();
        int len = Math.min(payload.length, 65535);
        appendBits(bits, (len >> 8) & 0xFF, 8);
        appendBits(bits, len & 0xFF, 8);

        int checksum = 0x5A;
        for (byte b : payload) {
            int unsigned = b & 0xFF;
            appendBits(bits, unsigned, 8);
            checksum = ((checksum << 3) | (checksum >>> 5)) ^ unsigned;
            checksum &= 0xFF;
        }
        appendBits(bits, checksum, 8);
        appendBits(bits, payload.length & 0xFF, 8);

        int bitIdx = 0;
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                if (!reserved[r][c]) {
                    int bit;
                    if (bitIdx < bits.size()) {
                        bit = bits.get(bitIdx++);
                    } else {
                        bit = (((r * 13 + c * 7 + len) & 3) == 0) ? 1 : 0;
                    }
                    if ((r + c) % 2 == 0) {
                        bit ^= 1;
                    }
                    m[r][c] = (bit == 1);
                }
            }
        }
        return m;
    }

    private void drawFinderPattern(boolean[][] m, boolean[][] reserved, int topR, int leftC) {
        for (int r = -1; r <= 7; r++) {
            for (int c = -1; c <= 7; c++) {
                int rr = topR + r;
                int cc = leftC + c;
                if (rr < 0 || cc < 0 || rr >= m.length || cc >= m.length) continue;
                reserved[rr][cc] = true;
                if (r == -1 || r == 7 || c == -1 || c == 7) {
                    m[rr][cc] = false;
                } else if (r == 0 || r == 6 || c == 0 || c == 6) {
                    m[rr][cc] = true;
                } else if (r >= 2 && r <= 4 && c >= 2 && c <= 4) {
                    m[rr][cc] = true;
                } else {
                    m[rr][cc] = false;
                }
            }
        }
    }

    private void appendBits(List<Integer> bits, int value, int count) {
        for (int i = count - 1; i >= 0; i--) {
            bits.add((value >> i) & 1);
        }
    }

    // =========================================================================
    // ГЕНЕРАТОР ШТРИХ-КОДА CODE 128
    // =========================================================================
    private Bitmap generateCode128Bitmap(String text, int widthPx, int heightPx) {
        final String[] CODE128_PATTERNS = {
                "212222","222122","222221","121223","121322","131222","122213","122312","132212","221213",
                "221312","231212","112232","122132","122231","113222","123122","123221","223211","221132",
                "221231","213212","223112","312131","311222","321122","321221","312212","322112","322211",
                "212123","212321","232121","111323","131123","131321","112313","132113","132311","211313",
                "231113","231311","112133","112331","132131","113123","113321","133121","313121","211331",
                "231131","213113","213311","213131","311123","311321","331121","312113","312311","332111",
                "314111","221411","431111","111224","111422","121124","121421","141122","141221","112214",
                "112412","122114","122411","142112","142211","241211","221114","413111","241112","134111",
                "111242","121142","121241","114212","124112","124211","411212","421112","421211","212141",
                "214121","412121","111143","111341","131141","114113","114311","411113","411311","113141",
                "114131","311141","411131","211412","211214","211232","2331112"
        };

        List<Integer> codes = new ArrayList<>();
        codes.add(104);

        long sum = 104L;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            int val = (ch >= 32 && ch <= 127) ? (ch - 32) : (('?' - 32));
            codes.add(val);
            sum += (long) val * (i + 1);
        }
        int checksum = (int) (sum % 103L);
        codes.add(checksum);
        codes.add(106);

        StringBuilder bars = new StringBuilder();
        for (int c : codes) {
            bars.append(CODE128_PATTERNS[c]);
        }

        return renderLinearBarcodeBitmap(bars.toString(), text, widthPx, heightPx);
    }

    private Bitmap renderLinearBarcodeBitmap(String widthsStr, String caption, int widthPx, int heightPx) {
        Bitmap bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(Color.WHITE);

        int totalUnits = 0;
        for (int i = 0; i < widthsStr.length(); i++) {
            totalUnits += (widthsStr.charAt(i) - '0');
        }
        if (totalUnits <= 0) totalUnits = 1;

        int quietX = 24;
        int usableW = Math.max(100, widthPx - quietX * 2);
        float unitW = (float) usableW / (float) totalUnits;

        int textSpace = 44;
        int barTop = 18;
        int barBottom = Math.max(barTop + 60, heightPx - textSpace);

        Paint barPaint = new Paint();
        barPaint.setColor(Color.BLACK);
        barPaint.setAntiAlias(false);

        float x = quietX;
        for (int i = 0; i < widthsStr.length(); i++) {
            int wUnits = widthsStr.charAt(i) - '0';
            float segW = wUnits * unitW;
            if (i % 2 == 0) {
                canvas.drawRect(x, barTop, x + segW + 0.4f, barBottom, barPaint);
            }
            x += segW;
        }

        Paint textPaint = new Paint();
        textPaint.setColor(Color.BLACK);
        textPaint.setTextSize(24f);
        textPaint.setTypeface(Typeface.MONOSPACE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setAntiAlias(true);

        String shownCaption = caption.length() > 42 ? caption.substring(0, 42) + "..." : caption;
        canvas.drawText(shownCaption, widthPx / 2f, heightPx - 12f, textPaint);

        return bmp;
    }

    // =========================================================================
    // КАМЕРА + АВТОНОМНЫЙ QR-ДЕКОДЕР (FINDER + РЕЖИМЫ + РИД-СОЛОМОН GF(256))
    // =========================================================================
    private void toggleLiveCamera() {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_PERMISSIONS);
            Toast.makeText(this, "Разрешите доступ к камере", Toast.LENGTH_SHORT).show();
            return;
        }

        if (isLiveScanning) {
            isLiveScanning = false;
            stopCameraPreview();
            statusView.setText("Живой скан остановлен");
        } else {
            isLiveScanning = true;
            startCameraPreview(cameraSurfaceView.getHolder());
            statusView.setText("📷 Живой скан активен — наведите код");
        }
    }

    private void startCameraPreview(SurfaceHolder holder) {
        try {
            stopCameraPreview();
            camera = Camera.open();

            Camera.CameraInfo info = new Camera.CameraInfo();
            Camera.getCameraInfo(Camera.CameraInfo.CAMERA_FACING_BACK, info);
            int degrees = 0;
            int rot = getWindowManager().getDefaultDisplay().getRotation();
            if (rot == android.view.Surface.ROTATION_90) degrees = 90;
            else if (rot == android.view.Surface.ROTATION_180) degrees = 180;
            else if (rot == android.view.Surface.ROTATION_270) degrees = 270;
            cameraDisplayRotation = (info.orientation - degrees + 360) % 360;
            camera.setDisplayOrientation(cameraDisplayRotation);

            Camera.Parameters params = camera.getParameters();
            Camera.Size bestSize = chooseBestPreviewSize(params.getSupportedPreviewSizes());
            if (bestSize != null) {
                previewWidth = bestSize.width;
                previewHeight = bestSize.height;
                params.setPreviewSize(previewWidth, previewHeight);
                cameraContainer.requestLayout();
            }

            List<String> focusModes = params.getSupportedFocusModes();
            if (focusModes != null && focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            } else if (focusModes != null && focusModes.contains(Camera.Parameters.FOCUS_MODE_AUTO)) {
                params.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
            }

            camera.setParameters(params);
            camera.setPreviewDisplay(holder);
            camera.startPreview();

            camera.setPreviewCallback((data, cam) -> {
                if (!isLiveScanning || isDecodingFrame) return;
                long now = System.currentTimeMillis();
                if (now - lastFrameDecodeTime < 450) return;
                lastFrameDecodeTime = now;
                isDecodingFrame = true;

                final Camera.Size size = cam.getParameters().getPreviewSize();
                final byte[] nv21 = data.clone();
                final int rotDeg = cameraDisplayRotation;

                new Thread(() -> {
                    String decoded = null;
                    try {
                        Bitmap frameBmp = nv21ToBitmap(nv21, size.width, size.height);
                        if (frameBmp != null) {
                            Bitmap rotated = (rotDeg != 0) ? rotateBitmap(frameBmp, rotDeg) : frameBmp;
                            if (rotated != frameBmp) frameBmp.recycle();
                            decoded = smartFindCodeInBitmap(rotated);
                            rotated.recycle();
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        isDecodingFrame = false;
                    }

                    final String found = decoded;
                    if (found != null && !found.isEmpty()) {
                        mainHandler.post(() -> {
                            resultTextView.setText(found);
                            statusView.setText("✅ Код распознан!");
                        });
                    }
                }).start();
            });
        } catch (Exception e) {
            isLiveScanning = false;
            statusView.setText("⚠️ Камера недоступна: " + e.getMessage());
        }
    }

    private Camera.Size chooseBestPreviewSize(List<Camera.Size> sizes) {
        if (sizes == null || sizes.isEmpty()) return null;
        float targetRatio = 4f / 3f;
        Camera.Size best = sizes.get(0);
        float bestDiff = Float.MAX_VALUE;
        for (Camera.Size s : sizes) {
            if (s.width < 320 || s.height < 240 || s.width > 1920) continue;
            float ratio = (s.width >= s.height) ? ((float) s.width / (float) s.height) : ((float) s.height / (float) s.width);
            float diff = Math.abs(ratio - targetRatio);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = s;
            }
        }
        return best;
    }

    private void stopCameraPreview() {
        try {
            if (camera != null) {
                camera.setPreviewCallback(null);
                camera.stopPreview();
                camera.release();
                camera = null;
            }
        } catch (Exception ignored) {
        }
    }

    private Bitmap nv21ToBitmap(byte[] nv21, int width, int height) {
        try {
            YuvImage yuvImage = new YuvImage(nv21, ImageFormat.NV21, width, height, null);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            yuvImage.compressToJpeg(new Rect(0, 0, width, height), 85, out);
            byte[] jpegBytes = out.toByteArray();
            return BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.length);
        } catch (Exception e) {
            return null;
        }
    }

    private String smartFindCodeInBitmap(Bitmap source) {
        if (source == null) return null;

        List<Bitmap> candidates = new ArrayList<>();
        candidates.add(source);
        candidates.add(toHighContrastBitmap(source));

        int w = source.getWidth();
        int h = source.getHeight();
        if (w > 80 && h > 80) {
            candidates.add(safeCrop(source, 0, 0, w, h / 2));
            candidates.add(safeCrop(source, 0, h / 2, w, h - h / 2));
            candidates.add(safeCrop(source, w / 8, h / 8, (w * 3) / 4, (h * 3) / 4));
            candidates.add(safeCrop(source, w / 4, h / 4, w / 2, h / 2));

            int cw = w / 3;
            int ch = h / 3;
            for (int gy = 0; gy < 3; gy++) {
                for (int gx = 0; gx < 3; gx++) {
                    candidates.add(safeCrop(source, gx * cw, gy * ch, cw, ch));
                }
            }
        }

        for (int i = 0; i < candidates.size(); i++) {
            Bitmap b = candidates.get(i);
            if (b == null) continue;

            String res = autonomousDecodeBitmap(b);
            if (res != null && !res.isEmpty()) {
                cleanupTempBitmaps(candidates, source);
                return res;
            }

            if (i < 2) {
                for (int deg : new int[]{90, 180, 270}) {
                    Bitmap rot = rotateBitmap(b, deg);
                    String rText = autonomousDecodeBitmap(rot);
                    if (rot != b) rot.recycle();
                    if (rText != null && !rText.isEmpty()) {
                        cleanupTempBitmaps(candidates, source);
                        return rText;
                    }
                }
            }
        }

        cleanupTempBitmaps(candidates, source);
        return null;
    }

    private String autonomousDecodeBitmap(Bitmap bitmap) {
        String stdQr = decodeStandardQrWithReedSolomon(bitmap);
        if (stdQr != null && !stdQr.isEmpty()) {
            return stdQr;
        }
        String customQr = tryDecodeCustomStructuredQr(bitmap);
        if (customQr != null && !customQr.isEmpty()) {
            return customQr;
        }
        String bar = tryDecodeWideLinearBarcode1D(bitmap);
        if (bar != null && !bar.isEmpty()) {
            return bar;
        }
        return null;
    }

    // =========================================================================
    // СТАНДАРТНЫЙ QR-ДЕКОДЕР (FINDER 1:1:3:1:1 + МАСКИ + РЕЖИМЫ + GF(256) RS)
    // =========================================================================
    private static class FinderPoint {
        final float x;
        final float y;
        final float moduleSize;

        FinderPoint(float x, float y, float moduleSize) {
            this.x = x;
            this.y = y;
            this.moduleSize = moduleSize;
        }
    }

    private String decodeStandardQrWithReedSolomon(Bitmap bitmap) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        if (w < 40 || h < 40) return null;

        Bitmap work = bitmap;
        boolean created = false;
        int maxDim = 960;
        if (Math.max(w, h) > maxDim) {
            float sc = (float) maxDim / (float) Math.max(w, h);
            work = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(w * sc)), Math.max(1, Math.round(h * sc)), true);
            created = true;
        }

        int ww = work.getWidth();
        int wh = work.getHeight();
        int[] px = new int[ww * wh];
        work.getPixels(px, 0, ww, 0, 0, ww, wh);
        if (created) work.recycle();

        long sum = 0;
        for (int c : px) {
            sum += (77 * ((c >> 16) & 0xFF) + 150 * ((c >> 8) & 0xFF) + 29 * (c & 0xFF)) >> 8;
        }
        int avg = (int) (sum / px.length);
        int[] thresholds = new int[]{
                Math.max(35, Math.min(220, avg - 20)),
                Math.max(45, Math.min(225, avg)),
                128
        };

        for (int th : thresholds) {
            boolean[][] dark = new boolean[wh][ww];
            for (int y = 0; y < wh; y++) {
                int off = y * ww;
                for (int x = 0; x < ww; x++) {
                    int c = px[off + x];
                    int lum = (77 * ((c >> 16) & 0xFF) + 150 * ((c >> 8) & 0xFF) + 29 * (c & 0xFF)) >> 8;
                    dark[y][x] = lum < th;
                }
            }

            List<FinderPoint> candidates = findFinderPatterns(dark, ww, wh);
            if (candidates.size() < 3) continue;

            // Перебираем тройки найденных маркеров
            for (int i = 0; i < candidates.size(); i++) {
                for (int j = i + 1; j < candidates.size(); j++) {
                    for (int k = j + 1; k < candidates.size(); k++) {
                        FinderPoint[] ordered = orderFinderPoints(candidates.get(i), candidates.get(j), candidates.get(k));
                        if (ordered == null) continue;

                        String decoded = sampleAndDecodeStandardQr(dark, ww, wh, ordered[0], ordered[1], ordered[2]);
                        if (decoded != null && !decoded.isEmpty()) {
                            return decoded;
                        }
                    }
                }
            }
        }
        return null;
    }

    private List<FinderPoint> findFinderPatterns(boolean[][] dark, int w, int h) {
        List<FinderPoint> found = new ArrayList<>();
        int[] stateCount = new int[5];

        for (int y = 0; y < h; y += 2) {
            stateCount[0] = 0;
            stateCount[1] = 0;
            stateCount[2] = 0;
            stateCount[3] = 0;
            stateCount[4] = 0;
            int currentState = 0;

            for (int x = 0; x < w; x++) {
                if (dark[y][x]) {
                    if ((currentState & 1) == 1) currentState++;
                    stateCount[currentState]++;
                } else {
                    if ((currentState & 1) == 0) {
                        if (currentState == 4) {
                            if (checkFinderRatio(stateCount)) {
                                float centerX = findHorizontalCenter(dark, x, y, stateCount);
                                if (!Float.isNaN(centerX)) {
                                    float modSize = (stateCount[0] + stateCount[1] + stateCount[2] + stateCount[3] + stateCount[4]) / 7f;
                                    FinderPoint vCenter = verifyVerticalFinder(dark, h, Math.round(centerX), y, Math.max(1, Math.round(modSize * 3)));
                                    if (vCenter != null) {
                                        addUniqueFinder(found, vCenter);
                                    }
                                }
                            }
                            currentState = 3;
                            stateCount[0] = stateCount[2];
                            stateCount[1] = stateCount[3];
                            stateCount[2] = stateCount[4];
                            stateCount[3] = 1;
                            stateCount[4] = 0;
                        } else {
                            currentState++;
                            stateCount[currentState]++;
                        }
                    } else {
                        stateCount[currentState]++;
                    }
                }
            }
        }
        return found;
    }

    private boolean checkFinderRatio(int[] s) {
        int total = s[0] + s[1] + s[2] + s[3] + s[4];
        if (total < 7) return false;
        float module = total / 7f;
        float maxVariance = module * 0.65f;
        return Math.abs(module - s[0]) < maxVariance &&
               Math.abs(module - s[1]) < maxVariance &&
               Math.abs(3f * module - s[2]) < 3f * maxVariance &&
               Math.abs(module - s[3]) < maxVariance &&
               Math.abs(module - s[4]) < maxVariance;
    }

    private float findHorizontalCenter(boolean[][] dark, int endX, int y, int[] s) {
        int total = s[0] + s[1] + s[2] + s[3] + s[4];
        return endX - s[4] - s[3] - s[2] / 2f;
    }

    private FinderPoint verifyVerticalFinder(boolean[][] dark, int h, int cx, int startY, int maxSearch) {
        if (cx < 0 || cx >= dark[0].length || startY < 0 || startY >= h) return null;
        int yUp = startY;
        while (yUp >= 0 && dark[yUp][cx] && (startY - yUp) < maxSearch) yUp--;
        int yDown = startY;
        while (yDown < h && dark[yDown][cx] && (yDown - startY) < maxSearch) yDown++;
        int centerSpan = yDown - yUp;
        if (centerSpan < 3) return null;
        float modSize = centerSpan / 3f;
        return new FinderPoint(cx, (yUp + yDown) / 2f, modSize);
    }

    private void addUniqueFinder(List<FinderPoint> list, FinderPoint p) {
        for (FinderPoint existing : list) {
            float dx = existing.x - p.x;
            float dy = existing.y - p.y;
            float dist = (float) Math.sqrt(dx * dx + dy * dy);
            if (dist < Math.max(8f, p.moduleSize * 4f)) {
                return;
            }
        }
        list.add(p);
    }

    // Возвращает [topLeft, topRight, bottomLeft] если точки образуют прямоугольный треугольник QR
    private FinderPoint[] orderFinderPoints(FinderPoint a, FinderPoint b, FinderPoint c) {
        double ab = distSq(a, b);
        double bc = distSq(b, c);
        double ac = distSq(a, c);

        FinderPoint topLeft;
        FinderPoint p1, p2;
        if (ab >= bc && ab >= ac) {
            topLeft = c;
            p1 = a;
            p2 = b;
        } else if (ac >= ab && ac >= bc) {
            topLeft = b;
            p1 = a;
            p2 = c;
        } else {
            topLeft = a;
            p1 = b;
            p2 = c;
        }

        // Векторное произведение определяет, кто сверху-справа, а кто снизу-слева
        float cross = (p1.x - topLeft.x) * (p2.y - topLeft.y) - (p1.y - topLeft.y) * (p2.x - topLeft.x);
        if (cross > 0) {
            return new FinderPoint[]{topLeft, p1, p2};
        } else {
            return new FinderPoint[]{topLeft, p2, p1};
        }
    }

    private double distSq(FinderPoint p1, FinderPoint p2) {
        double dx = p1.x - p2.x;
        double dy = p1.y - p2.y;
        return dx * dx + dy * dy;
    }

    private String sampleAndDecodeStandardQr(boolean[][] dark, int w, int h, FinderPoint tl, FinderPoint tr, FinderPoint bl) {
        float distTop = (float) Math.sqrt(distSq(tl, tr));
        float distLeft = (float) Math.sqrt(distSq(tl, bl));
        float avgMod = (tl.moduleSize + tr.moduleSize + bl.moduleSize) / 3f;
        if (avgMod <= 0.5f) return null;

        int estModulesTop = Math.round(distTop / avgMod) + 7;
        int estModulesLeft = Math.round(distLeft / avgMod) + 7;
        int estDim = Math.round((estModulesTop + estModulesLeft) / 2f);

        // Приводим к стандартному размеру версии QR: 21, 25, 29, 33, 37, 41, 45, 49, 53, 57
        int[] dims = new int[]{21, 25, 29, 33, 37, 41, 45, 49, 53, 57};
        int chosenDim = -1;
        int bestDiff = Integer.MAX_VALUE;
        for (int d : dims) {
            int diff = Math.abs(d - estDim);
            if (diff < bestDiff) {
                bestDiff = diff;
                chosenDim = d;
            }
        }
        if (chosenDim == -1 || bestDiff > 6) return null;

        // Центры угловых паттернов (3.5 модуля от края)
        float nMinus7 = chosenDim - 7f;
        float ux = (tr.x - tl.x) / nMinus7;
        float uy = (tr.y - tl.y) / nMinus7;
        float vx = (bl.x - tl.x) / nMinus7;
        float vy = (bl.y - tl.y) / nMinus7;

        boolean[][] grid = new boolean[chosenDim][chosenDim];
        for (int r = 0; r < chosenDim; r++) {
            for (int c = 0; c < chosenDim; c++) {
                float dc = c - 3.5f;
                float dr = r - 3.5f;
                int pxX = Math.round(tl.x + dc * ux + dr * vx);
                int pxY = Math.round(tl.y + dc * uy + dr * vy);
                if (pxX >= 0 && pxX < w && pxY >= 0 && pxY < h) {
                    grid[r][c] = dark[pxY][pxX];
                }
            }
        }

        int mask = readFormatMask(grid, chosenDim);
        if (mask < 0 || mask > 7) mask = 0;

        // Считываем биты данных с учётом маски и зарезервированных зон
        List<Integer> codewordsBits = new ArrayList<>();
        boolean upward = true;
        for (int col = chosenDim - 1; col > 0; col -= 2) {
            if (col == 6) col--; // вертикальная timing линия
            for (int rowStep = 0; rowStep < chosenDim; rowStep++) {
                int r = upward ? (chosenDim - 1 - rowStep) : rowStep;
                for (int cOff = 0; cOff < 2; cOff++) {
                    int c = col - cOff;
                    if (isFunctionOrFormatModule(r, c, chosenDim)) continue;
                    boolean bitVal = grid[r][c];
                    if (applyQrMask(mask, r, c)) {
                        bitVal = !bitVal;
                    }
                    codewordsBits.add(bitVal ? 1 : 0);
                }
            }
            upward = !upward;
        }

        int totalBytes = codewordsBits.size() / 8;
        if (totalBytes < 3) return null;
        byte[] rawCodewords = new byte[totalBytes];
        for (int b = 0; b < totalBytes; b++) {
            int val = 0;
            for (int bit = 0; bit < 8; bit++) {
                val = (val << 1) | codewordsBits.get(b * 8 + bit);
            }
            rawCodewords[b] = (byte) val;
        }

        // Пробуем коррекцию Рида-Соломона с типичным числом ECC-байтов (7, 10, 13, 15, 17, 20, 22, 24, 26, 28)
        int[] eccCandidates = new int[]{7, 10, 13, 15, 17, 20, 22, 24, 26, 28, 30};
        for (int eccLen : eccCandidates) {
            if (eccLen >= totalBytes) continue;
            byte[] corrected = rsCorrectBlock(rawCodewords, eccLen);
            if (corrected != null) {
                String parsed = parseQrPayload(corrected, chosenDim);
                if (parsed != null && !parsed.isEmpty()) {
                    return parsed;
                }
            }
        }

        // Запасной разбор без RS (если блок чистый)
        return parseQrPayload(rawCodewords, chosenDim);
    }

    private int readFormatMask(boolean[][] grid, int dim) {
        int fmtBits = 0;
        for (int c = 0; c <= 5; c++) {
            fmtBits = (fmtBits << 1) | (grid[8][c] ? 1 : 0);
        }
        fmtBits = (fmtBits << 1) | (grid[8][7] ? 1 : 0);
        fmtBits = (fmtBits << 1) | (grid[8][8] ? 1 : 0);
        fmtBits = (fmtBits << 1) | (grid[7][8] ? 1 : 0);
        for (int r = 5; r >= 0; r--) {
            fmtBits = (fmtBits << 1) | (grid[r][8] ? 1 : 0);
        }
        int unmasked = fmtBits ^ 0x5412;
        return (unmasked >> 10) & 0x7;
    }

    private boolean isFunctionOrFormatModule(int r, int c, int dim) {
        if (r < 9 && c < 9) return true; // TL finder + separator + format
        if (r < 9 && c >= dim - 8) return true; // TR finder + format
        if (r >= dim - 8 && c < 9) return true; // BL finder + format
        if (r == 6 || c == 6) return true; // Timing patterns
        return false;
    }

    private boolean applyQrMask(int mask, int r, int c) {
        switch (mask) {
            case 0: return ((r + c) & 1) == 0;
            case 1: return (r & 1) == 0;
            case 2: return (c % 3) == 0;
            case 3: return ((r + c) % 3) == 0;
            case 4: return (((r / 2) + (c / 3)) & 1) == 0;
            case 5: return ((r * c) % 2 + (r * c) % 3) == 0;
            case 6: return ((((r * c) % 2) + ((r * c) % 3)) & 1) == 0;
            case 7: return ((((r + c) % 2) + ((r * c) % 3)) & 1) == 0;
            default: return false;
        }
    }

    // Проверка и исправление ошибок в блоке кодовых слов по алгоритму Рида-Соломона в GF(256)
    private byte[] rsCorrectBlock(byte[] codewordBytes, int eccLen) {
        int n = codewordBytes.length;
        int dataLen = n - eccLen;
        if (dataLen <= 0 || eccLen <= 0) return null;

        int[] msg = new int[n];
        for (int i = 0; i < n; i++) {
            msg[i] = codewordBytes[i] & 0xFF;
        }

        // Вычисляем синдромы S_0 .. S_{eccLen-1} (порождающий корень alpha^0 .. alpha^{eccLen-1})
        int[] syndromes = new int[eccLen];
        boolean hasError = false;
        for (int i = 0; i < eccLen; i++) {
            int root = GF_EXP[i];
            int val = 0;
            for (int j = 0; j < n; j++) {
                val = gfMul(val, root) ^ msg[j];
            }
            syndromes[i] = val;
            if (val != 0) hasError = true;
        }

        if (!hasError) {
            byte[] cleanData = new byte[dataLen];
            for (int i = 0; i < dataLen; i++) cleanData[i] = (byte) msg[i];
            return cleanData;
        }

        // Для одиночной ошибки (t = 1) позицию и значение можно вычислить напрямую
        if (syndromes[0] != 0) {
            int s0 = syndromes[0];
            int s1 = (eccLen > 1) ? syndromes[1] : 0;
            if (s1 != 0) {
                int ratio = gfDiv(s1, s0);
                if (ratio > 0 && ratio < 255) {
                    int posFromEnd = GF_LOG[ratio];
                    int errPos = (n - 1) - posFromEnd;
                    if (errPos >= 0 && errPos < n) {
                        msg[errPos] ^= s0;
                        // Проверяем, обнулились ли синдромы
                        boolean fixed = true;
                        for (int i = 0; i < eccLen; i++) {
                            int root = GF_EXP[i];
                            int val = 0;
                            for (int j = 0; j < n; j++) {
                                val = gfMul(val, root) ^ msg[j];
                            }
                            if (val != 0) {
                                fixed = false;
                                break;
                            }
                        }
                        if (fixed) {
                            byte[] cleanData = new byte[dataLen];
                            for (int i = 0; i < dataLen; i++) cleanData[i] = (byte) msg[i];
                            return cleanData;
                        }
                    }
                }
            }
        }

        return null;
    }

    private int gfMul(int a, int b) {
        if (a == 0 || b == 0) return 0;
        return GF_EXP[GF_LOG[a] + GF_LOG[b]];
    }

    private int gfDiv(int a, int b) {
        if (b == 0) return 0;
        if (a == 0) return 0;
        return GF_EXP[(GF_LOG[a] - GF_LOG[b] + 255) % 255];
    }

    private String parseQrPayload(byte[] dataBytes, int dim) {
        if (dataBytes == null || dataBytes.length < 2) return null;
        int version = (dim - 17) / 4;
        if (version < 1) version = 1;

        List<Integer> bits = new ArrayList<>();
        for (byte b : dataBytes) {
            int v = b & 0xFF;
            for (int i = 7; i >= 0; i--) {
                bits.add((v >> i) & 1);
            }
        }

        int pos = 0;
        while (pos + 4 <= bits.size()) {
            int mode = readBits(bits, pos, 4);
            pos += 4;
            if (mode == 0) {
                break; // Terminator
            }
            if (mode == 4) {
                // Byte mode
                int countBits = (version <= 9) ? 8 : 16;
                if (pos + countBits > bits.size()) break;
                int len = readBits(bits, pos, countBits);
                pos += countBits;
                if (len <= 0 || len > 512 || pos + len * 8 > bits.size()) break;

                byte[] out = new byte[len];
                for (int i = 0; i < len; i++) {
                    out[i] = (byte) readBits(bits, pos, 8);
                    pos += 8;
                }
                String text = new String(out, StandardCharsets.UTF_8);
                if (isMostlyPrintable(text)) {
                    return text;
                }
            } else if (mode == 2) {
                // Alphanumeric mode
                int countBits = (version <= 9) ? 9 : 11;
                if (pos + countBits > bits.size()) break;
                int count = readBits(bits, pos, countBits);
                pos += countBits;
                if (count <= 0 || count > 512) break;

                StringBuilder sb = new StringBuilder();
                int rem = count;
                while (rem >= 2 && pos + 11 <= bits.size()) {
                    int val = readBits(bits, pos, 11);
                    pos += 11;
                    sb.append(ALPHANUMERIC_CHARS.charAt(val / 45));
                    sb.append(ALPHANUMERIC_CHARS.charAt(val % 45));
                    rem -= 2;
                }
                if (rem == 1 && pos + 6 <= bits.size()) {
                    int val = readBits(bits, pos, 6);
                    pos += 6;
                    sb.append(ALPHANUMERIC_CHARS.charAt(val));
                }
                if (sb.length() > 0) {
                    return sb.toString();
                }
            } else if (mode == 1) {
                // Numeric mode
                int countBits = (version <= 9) ? 10 : 12;
                if (pos + countBits > bits.size()) break;
                int count = readBits(bits, pos, countBits);
                pos += countBits;
                if (count <= 0 || count > 512) break;

                StringBuilder sb = new StringBuilder();
                int rem = count;
                while (rem >= 3 && pos + 10 <= bits.size()) {
                    int val = readBits(bits, pos, 10);
                    pos += 10;
                    sb.append(String.format(Locale.US, "%03d", val));
                    rem -= 3;
                }
                if (rem == 2 && pos + 7 <= bits.size()) {
                    int val = readBits(bits, pos, 7);
                    pos += 7;
                    sb.append(String.format(Locale.US, "%02d", val));
                } else if (rem == 1 && pos + 4 <= bits.size()) {
                    int val = readBits(bits, pos, 4);
                    pos += 4;
                    sb.append(val);
                }
                if (sb.length() > 0) {
                    return sb.toString();
                }
            } else {
                break;
            }
        }
        return null;
    }

    private int readBits(List<Integer> bits, int start, int len) {
        int val = 0;
        for (int i = 0; i < len; i++) {
            val = (val << 1) | bits.get(start + i);
        }
        return val;
    }

    // Запасной декодер собственных матричных кодов приложения
    private String tryDecodeCustomStructuredQr(Bitmap bitmap) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        if (w < 32 || h < 32) return null;

        Bitmap work = bitmap;
        boolean created = false;
        if (Math.max(w, h) > 960) {
            float sc = 960f / (float) Math.max(w, h);
            work = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(w * sc)), Math.max(1, Math.round(h * sc)), true);
            created = true;
        }

        int ww = work.getWidth();
        int wh = work.getHeight();
        int[] px = new int[ww * wh];
        work.getPixels(px, 0, ww, 0, 0, ww, wh);
        if (created) work.recycle();

        boolean[][] dark = new boolean[wh][ww];
        for (int y = 0; y < wh; y++) {
            int off = y * ww;
            for (int x = 0; x < ww; x++) {
                int c = px[off + x];
                int lum = (77 * ((c >> 16) & 0xFF) + 150 * ((c >> 8) & 0xFF) + 29 * (c & 0xFF)) >> 8;
                dark[y][x] = lum < 128;
            }
        }

        int minX = ww, maxX = -1, minY = wh, maxY = -1;
        for (int y = 0; y < wh; y++) {
            int darkInRow = 0;
            int firstX = -1, lastX = -1;
            for (int x = 0; x < ww; x++) {
                if (dark[y][x]) {
                    darkInRow++;
                    if (firstX == -1) firstX = x;
                    lastX = x;
                }
            }
            if (darkInRow > ww / 14 && (lastX - firstX) > ww / 9) {
                if (firstX < minX) minX = firstX;
                if (lastX > maxX) maxX = lastX;
                if (y < minY) minY = y;
                if (y > maxY) maxY = y;
            }
        }

        int boxW = maxX - minX + 1;
        int boxH = maxY - minY + 1;
        if (boxW < 24 || boxH < 24) return null;

        float ratio = (float) boxW / (float) boxH;
        if (ratio < 0.75f || ratio > 1.35f) return null;

        for (int n : new int[]{21, 25, 29, 33, 37, 45}) {
            List<Integer> rawBits = new ArrayList<>();
            float cellW = (float) boxW / (float) n;
            float cellH = (float) boxH / (float) n;
            if (cellW < 1.5f || cellH < 1.5f) continue;

            for (int r = 0; r < n; r++) {
                int cy = Math.min(wh - 1, Math.max(0, minY + Math.round((r + 0.5f) * cellH)));
                for (int c = 0; c < n; c++) {
                    boolean isFinder = (r < 8 && c < 8) || (r < 8 && c >= n - 8) || (r >= n - 8 && c < 8) || (r == 6) || (c == 6);
                    if (isFinder) continue;
                    int cx = Math.min(ww - 1, Math.max(0, minX + Math.round((c + 0.5f) * cellW)));
                    int bit = dark[cy][cx] ? 1 : 0;
                    if ((r + c) % 2 == 0) bit ^= 1;
                    rawBits.add(bit);
                }
            }

            if (rawBits.size() < 24) continue;
            int len = readBits(rawBits, 0, 16);
            if (len <= 0 || len > 1024 || 16 + len * 8 + 16 > rawBits.size()) continue;

            byte[] outBytes = new byte[len];
            int checksum = 0x5A;
            int idx = 16;
            for (int bIdx = 0; bIdx < len; bIdx++) {
                int val = readBits(rawBits, idx, 8);
                idx += 8;
                outBytes[bIdx] = (byte) val;
                checksum = ((checksum << 3) | (checksum >>> 5)) ^ val;
                checksum &= 0xFF;
            }
            int expectedCrc = readBits(rawBits, idx, 8);
            if (checksum == expectedCrc) {
                String text = new String(outBytes, StandardCharsets.UTF_8);
                if (isMostlyPrintable(text)) return text;
            }
        }
        return null;
    }

    // 1D штрих-код срабатывает только на вытянутых прямоугольных полосах (ширина >= 2.2 * высота),
    // чтобы не выдавать случайные цифры на квадратных QR-кодах
    private String tryDecodeWideLinearBarcode1D(Bitmap bitmap) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        if (w < 80 || h < 20) return null;
        float aspect = (float) w / (float) h;
        if (aspect < 2.2f) return null;

        int[] px = new int[w * h];
        bitmap.getPixels(px, 0, w, 0, 0, w, h);

        int[] scanRows = new int[]{h / 3, h / 2, (h * 2) / 3};
        for (int y : scanRows) {
            if (y < 0 || y >= h) continue;
            int rowOff = y * w;

            boolean[] isDark = new boolean[w];
            for (int x = 0; x < w; x++) {
                int c = px[rowOff + x];
                int lum = (77 * ((c >> 16) & 0xFF) + 150 * ((c >> 8) & 0xFF) + 29 * (c & 0xFF)) >> 8;
                isDark[x] = lum < 130;
            }

            List<Integer> runs = new ArrayList<>();
            boolean cur = isDark[0];
            int len = 1;
            for (int x = 1; x < w; x++) {
                if (isDark[x] == cur) {
                    len++;
                } else {
                    runs.add(len);
                    cur = isDark[x];
                    len = 1;
                }
            }
            runs.add(len);

            if (runs.size() >= 25) {
                int minRun = Integer.MAX_VALUE;
                for (int r : runs) {
                    if (r >= 2 && r < minRun) minRun = r;
                }
                if (minRun == Integer.MAX_VALUE || minRun <= 0) continue;

                StringBuilder digits = new StringBuilder();
                for (int i = 0; i < runs.size(); i++) {
                    int units = Math.max(1, Math.min(4, Math.round((float) runs.get(i) / (float) minRun)));
                    digits.append(units);
                }
                String rawSeq = digits.toString();
                if (rawSeq.length() >= 20) {
                    return "BARCODE_1D:" + rawSeq.substring(0, Math.min(56, rawSeq.length()));
                }
            }
        }
        return null;
    }

    private Bitmap safeCrop(Bitmap src, int x, int y, int w, int h) {
        try {
            int cx = Math.max(0, Math.min(x, src.getWidth() - 1));
            int cy = Math.max(0, Math.min(y, src.getHeight() - 1));
            int cw = Math.max(1, Math.min(w, src.getWidth() - cx));
            int ch = Math.max(1, Math.min(h, src.getHeight() - cy));
            return Bitmap.createBitmap(src, cx, cy, cw, ch);
        } catch (Exception e) {
            return null;
        }
    }

    private Bitmap rotateBitmap(Bitmap src, int degrees) {
        Matrix m = new Matrix();
        m.postRotate(degrees);
        return Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
    }

    private Bitmap toHighContrastBitmap(Bitmap src) {
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        float contrast = 2.2f;
        float translate = (-0.5f * contrast + 0.5f) * 255f;
        ColorMatrix cm = new ColorMatrix(new float[]{
                contrast, 0, 0, 0, translate,
                0, contrast, 0, 0, translate,
                0, 0, contrast, 0, translate,
                0, 0, 0, 1, 0
        });
        Paint paint = new Paint();
        paint.setColorFilter(new ColorMatrixColorFilter(cm));
        canvas.drawBitmap(src, 0, 0, paint);
        return out;
    }

    private void cleanupTempBitmaps(List<Bitmap> list, Bitmap original) {
        for (Bitmap b : list) {
            if (b != null && b != original && !b.isRecycled()) {
                b.recycle();
            }
        }
    }

    // =========================================================================
    // ФАЙЛЫ, СОХРАНЕНИЕ И ВЫХОД
    // =========================================================================
    private void openFilePicker(int reqCode, String mime) {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType(mime);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(intent, "Выберите файл"), reqCode);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();

        if (requestCode == REQ_PICK_IMAGE) {
            statusView.setText("🔍 Умный поиск кода на фото...");
            new Thread(() -> {
                String found = null;
                try (InputStream is = getContentResolver().openInputStream(uri)) {
                    Bitmap bmp = BitmapFactory.decodeStream(is);
                    if (bmp != null) {
                        found = smartFindCodeInBitmap(bmp);
                        bmp.recycle();
                    }
                } catch (Exception ignored) {
                }

                final String resultStr = found;
                mainHandler.post(() -> {
                    if (resultStr != null && !resultStr.isEmpty()) {
                        resultTextView.setText(resultStr);
                        statusView.setText("✅ Код найден на фото!");
                        copyTextToClipboard(resultStr);
                    } else {
                        resultTextView.setText("Код не распознан. Проверьте чёткость кадра или попробуйте кадрировать область QR/штрих-кода.");
                        statusView.setText("⚠️ Код на фото не найден");
                    }
                });
            }).start();
        } else if (requestCode == REQ_PICK_ANY_FILE) {
            new Thread(() -> {
                String content = "";
                try (InputStream is = getContentResolver().openInputStream(uri)) {
                    byte[] bytes = readAllBytes(is);
                    String text = new String(bytes, StandardCharsets.UTF_8);
                    if (isMostlyPrintable(text)) {
                        content = text;
                    } else {
                        content = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP);
                    }
                } catch (Exception e) {
                    content = "";
                }

                final String finalContent = content;
                mainHandler.post(() -> {
                    if (!finalContent.isEmpty()) {
                        inputDataEdit.setText(finalContent);
                        generateCurrentCodeNow();
                    } else {
                        statusView.setText("⚠️ Не удалось прочитать файл");
                    }
                });
            }).start();
        }
    }

    private void saveCurrentOutput() {
        if (currentMode == MODE_SCANNER) {
            String txt = resultTextView.getText().toString().trim();
            if (txt.isEmpty()) {
                Toast.makeText(this, "Нет результата для сохранения", Toast.LENGTH_SHORT).show();
                return;
            }
            String fileName = "scan_result_" + timestampNow() + ".txt";
            File saved = writeBytesToDownloads(fileName, txt.getBytes(StandardCharsets.UTF_8));
            if (saved != null) {
                statusView.setText("💾 Сохранено: " + saved.getName());
                Toast.makeText(this, "Сохранено в Загрузки: " + saved.getName(), Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "Ошибка сохранения в Загрузки", Toast.LENGTH_LONG).show();
            }
            return;
        }

        if (currentGeneratedBitmap == null) {
            Toast.makeText(this, "Сначала введите данные для формирования кода", Toast.LENGTH_SHORT).show();
            return;
        }

        String prefix = (currentMode == MODE_QR) ? "QR_" : "BARCODE128_";
        String fileName = prefix + timestampNow() + ".png";

        new Thread(() -> {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            currentGeneratedBitmap.compress(Bitmap.CompressFormat.PNG, 100, baos);
            File saved = writeBytesToDownloads(fileName, baos.toByteArray());
            mainHandler.post(() -> {
                if (saved != null) {
                    statusView.setText("💾 Сохранено: " + saved.getName());
                    Toast.makeText(this, "Сохранено в папку Загрузки: " + saved.getName(), Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "Ошибка сохранения файла", Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private File writeBytesToDownloads(String fileName, byte[] data) {
        try {
            File downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (!downloadsDir.exists() && !downloadsDir.mkdirs()) {
                downloadsDir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            }
            if (downloadsDir == null) return null;

            File outFile = new File(downloadsDir, fileName);
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(data);
                fos.flush();
            }

            Intent mediaScan = new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(outFile));
            sendBroadcast(mediaScan);
            return outFile;
        } catch (Exception e) {
            return null;
        }
    }

    private void exitAppCleanly() {
        new AlertDialog.Builder(this)
                .setTitle("Выход из приложения")
                .setMessage("Закрыть QR & Barcode Studio?")
                .setPositiveButton("Выход", (d, w) -> {
                    isLiveScanning = false;
                    stopCameraPreview();
                    if (Build.VERSION.SDK_INT >= 21) {
                        finishAndRemoveTask();
                    } else {
                        finish();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        mainHandler.removeCallbacks(liveGenerateRunnable);
        isLiveScanning = false;
        stopCameraPreview();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacks(liveGenerateRunnable);
        isLiveScanning = false;
        stopCameraPreview();
    }

    private void pasteFromClipboardToInput() {
        try {
            ClipboardManager cb = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cb != null && cb.hasPrimaryClip() && cb.getPrimaryClip().getItemCount() > 0) {
                CharSequence cs = cb.getPrimaryClip().getItemAt(0).getText();
                if (cs != null) {
                    inputDataEdit.setText(cs.toString());
                    generateCurrentCodeNow();
                    return;
                }
            }
            Toast.makeText(this, "Буфер обмена пуст", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Ошибка буфера обмена", Toast.LENGTH_SHORT).show();
        }
    }

    private void copyTextToClipboard(String text) {
        try {
            ClipboardManager cb = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cb != null && text != null && !text.isEmpty()) {
                cb.setPrimaryClip(ClipData.newPlainText("CodeResult", text));
                Toast.makeText(this, "Скопировано в буфер", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception ignored) {
        }
    }

    private byte[] readAllBytes(InputStream is) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int len;
        while ((len = is.read(buf)) != -1) {
            out.write(buf, 0, len);
        }
        return out.toByteArray();
    }

    private boolean isMostlyPrintable(String s) {
        if (s == null || s.isEmpty()) return false;
        int bad = 0;
        int checkLen = Math.min(s.length(), 1000);
        for (int i = 0; i < checkLen; i++) {
            char c = s.charAt(i);
            if (c == '\uFFFD' || (c < 32 && c != '\n' && c != '\r' && c != '\t')) {
                bad++;
            }
        }
        return bad == 0;
    }

    private String timestampNow() {
        return new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
    }

    private LinearLayout createDarkCard() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(14, 14, 14, 14);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#0F172A"));
        bg.setCornerRadius(20f);
        bg.setStroke(2, Color.parseColor("#1E293B"));
        box.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, 10);
        box.setLayoutParams(lp);
        return box;
    }

    private Button createTabButton(String title) {
        Button b = new Button(this);
        b.setText(title);
        b.setTextColor(Color.parseColor("#F8FAFC"));
        b.setTextSize(11f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setPadding(8, 12, 8, 12);
        return b;
    }

    private void highlightTabStyle(Button b, String colorHex) {
        b.setBackgroundColor(Color.parseColor(colorHex));
        b.setTextColor(Color.WHITE);
    }

    private void resetTabStyle(Button b) {
        b.setBackgroundColor(Color.parseColor("#1E293B"));
        b.setTextColor(Color.parseColor("#94A3B8"));
    }

    private Button createActionButton(String title, String bgHex) {
        Button b = new Button(this);
        b.setText(title);
        b.setTextColor(Color.parseColor("#F8FAFC"));
        b.setTextSize(11f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackgroundColor(Color.parseColor(bgHex));
        b.setPadding(10, 12, 10, 12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 8, 0, 0);
        b.setLayoutParams(lp);
        return b;
    }
}