package com.roman.version1;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class MainActivity extends Activity {

    // ================== НАСТРОЙКИ ПО УМОЛЧАНИЮ ==================
    private static final int REQUEST_PERMS_CODE = 101;
    private static final int SCAN_DURATION_MS = 8000;
    private static final int REQUESTED_MTU = 247;
    private static final int QUEUE_DELAY_MS = 140;
    private static final int DEFAULT_HEARTBEAT_MS = 2500;
    private static final int MAX_CONSOLE_CHARS = 80000;

    private static final UUID CLIENT_CHARACTERISTIC_CONFIG =
            UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    // ================== UI КОМПОНЕНТЫ ==================
    private TextView statusTextView;
    private TableLayout telemetryTable;
    private EditText logConsole;
    private Button btnPermissions, btnScan, btnConnect, btnDumpGatt, btnQuickProbe, btnReadRegs,
            btnWriteReg, btnRawHex, btnScanRange, btnHeartbeatToggle, btnSaveDump, btnCopyLog, btnClearLog;

    // ================== BLE СОСТОЯНИЕ ==================
    private BluetoothAdapter bluetoothAdapter;
    private BluetoothLeScanner bleScanner;
    private BluetoothGatt bluetoothGatt;
    private BluetoothGattCharacteristic writeCharacteristic = null;
    private BluetoothGattCharacteristic notifyCharacteristic = null;
    private BluetoothGattCharacteristic extraNotifyCharacteristic = null;
    private final List<BluetoothGattCharacteristic> allCharacteristics = new ArrayList<>();

    private String connectedDeviceAddress = null;
    private String connectedDeviceName = "Не выбрано";
    private boolean isScanning = false;
    private boolean isConnected = false;
    private boolean notificationsEnabled = false;
    private boolean heartbeatEnabled = false;
    private volatile boolean isScannerRunning = false;
    private volatile boolean serviceDiscoveryTriggered = false;
    private int currentMtu = 23;
    private int lastRssi = 0;
    private int rxCount = 0;
    private int txCount = 0;

    private final List<BluetoothDevice> scannedDevices = new ArrayList<>();
    private final List<String> scannedDeviceNames = new ArrayList<>();

    // ================== ОЧЕРЕДЬ ОПЕРАЦИЙ BLE ==================
    private enum BleOpType {
        WRITE_CHAR,
        WRITE_DESC,
        READ_CHAR,
        READ_RSSI
    }

    private static class BleOp {
        final BleOpType type;
        final BluetoothGattCharacteristic characteristic;
        final BluetoothGattDescriptor descriptor;
        final byte[] payload;
        final int writeType;
        final boolean silent;
        final String tag;

        BleOp(BleOpType type, BluetoothGattCharacteristic ch, BluetoothGattDescriptor desc,
              byte[] payload, int writeType, boolean silent, String tag) {
            this.type = type;
            this.characteristic = ch;
            this.descriptor = desc;
            this.payload = payload;
            this.writeType = writeType;
            this.silent = silent;
            this.tag = tag;
        }
    }

    private final Deque<BleOp> bleQueue = new ArrayDeque<>();
    private volatile boolean isBleOpInFlight = false;

    // ================== ПОТОКИ И ТАЙМЕРЫ ==================
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Handler queueHandler = new Handler(Looper.getMainLooper());
    private final Handler heartbeatHandler = new Handler(Looper.getMainLooper());
    private final Handler rangeScanHandler = new Handler(Looper.getMainLooper());
    private Runnable heartbeatRunnable;
    private Runnable rangeScanRunnable;

    private File currentDumpFile = null;

    // ================== BLE СКАНЕР ==================
    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            super.onScanResult(callbackType, result);
            if (result == null || result.getDevice() == null) return;
            BluetoothDevice device = result.getDevice();
            if (!hasConnectPermission()) return;

            String name = device.getName();
            String address = device.getAddress();
            int rssi = result.getRssi();

            if (address != null && !addressListContains(address)) {
                scannedDevices.add(device);
                String displayName = (name != null && !name.trim().isEmpty()) ? name.trim() : "[Без имени]";
                scannedDeviceNames.add("🔋 " + displayName + " (" + rssi + " dBm)\n📍 " + address);
                appendLog("🔍 Найдено: " + displayName + " [" + address + "] RSSI=" + rssi + " dBm");
            }
        }

        @Override
        public void onBatchScanResults(List<ScanResult> results) {
            super.onBatchScanResults(results);
            if (results == null) return;
            for (ScanResult r : results) {
                onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES, r);
            }
        }

        @Override
        public void onScanFailed(int errorCode) {
            super.onScanFailed(errorCode);
            isScanning = false;
            appendLog("❌ Ошибка BLE-сканирования: код " + errorCode);
            updateUiState();
        }
    };

    private boolean addressListContains(String address) {
        for (BluetoothDevice d : scannedDevices) {
            if (address.equalsIgnoreCase(d.getAddress())) return true;
        }
        return false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        initDumpFile();

        LinearLayout rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setPadding(12, 12, 12, 12);
        rootLayout.setBackgroundColor(Color.parseColor("#030712"));

        ScrollView mainScroll = new ScrollView(this);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(6, 6, 6, 6);

        BluetoothManager bluetoothManager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        if (bluetoothManager != null) {
            bluetoothAdapter = bluetoothManager.getAdapter();
            if (bluetoothAdapter != null) {
                bleScanner = bluetoothAdapter.getBluetoothLeScanner();
            }
        }

        initInterface(container);
        mainScroll.addView(container);
        rootLayout.addView(mainScroll);
        setContentView(rootLayout);

        updateTelemetryTable();
        updateUiState();

        appendLog("🚀 Bluetti Deep GATT & Register Explorer запущен.");
        if (currentDumpFile != null) {
            appendLog("💾 Файл дампа: " + currentDumpFile.getAbsolutePath());
        }

        requestAllRequiredPermissions(false);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopHeartbeat();
        stopRangeScan();
        closeGattQuietly();
    }

    // ================== ИНТЕРФЕЙС ==================
    private void initInterface(LinearLayout container) {
        TextView title = new TextView(this);
        title.setText("⚡ Bluetti Deep GATT & Register Explorer");
        title.setTextColor(Color.parseColor("#38BDF8"));
        title.setTextSize(15f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, 6);
        container.addView(title);

        statusTextView = new TextView(this);
        statusTextView.setText("Статус: Ожидание сканирования 🔍");
        statusTextView.setTextColor(Color.parseColor("#10B981"));
        statusTextView.setTextSize(11f);
        statusTextView.setGravity(Gravity.CENTER);
        statusTextView.setPadding(0, 0, 0, 8);
        container.addView(statusTextView);

        btnPermissions = createStyledButton("🔐 Запросить / Проверить все разрешения", "#9333EA");
        btnPermissions.setOnClickListener(v -> requestAllRequiredPermissions(true));
        container.addView(btnPermissions);

        btnScan = createStyledButton("🔍 1. Сканировать эфир", "#2563EB");
        btnScan.setOnClickListener(v -> startBleScan());
        container.addView(btnScan);

        btnConnect = createStyledButton("🔗 2. Выбрать / Подключить станцию", "#0D9488");
        btnConnect.setOnClickListener(v -> showDeviceSelectionDialog());
        container.addView(btnConnect);

        btnDumpGatt = createStyledButton("🧬 Дамп всех сервисов и характеристик GATT", "#4F46E5");
        btnDumpGatt.setOnClickListener(v -> dumpAllGattServices());
        container.addView(btnDumpGatt);

        btnQuickProbe = createStyledButton("⚡ Быстрый тест чтения 0x03 (0x0000..0x000F)", "#0284C7");
        btnQuickProbe.setOnClickListener(v -> runQuickModbusProbe());
        container.addView(btnQuickProbe);

        btnReadRegs = createStyledButton("📥 Прочитать регистры (Modbus 0x03 + авто-CRC16)", "#0369A1");
        btnReadRegs.setOnClickListener(v -> showReadRegistersDialog());
        container.addView(btnReadRegs);

        btnWriteReg = createStyledButton("✏️ Записать регистр (Modbus 0x06 + авто-CRC16)", "#B45309");
        btnWriteReg.setOnClickListener(v -> showWriteRegisterDialog());
        container.addView(btnWriteReg);

        btnRawHex = createStyledButton("🛠 Отправить сырой HEX-пакет (с авто-CRC16 или как есть)", "#6D28D9");
        btnRawHex.setOnClickListener(v -> showRawHexDialog());
        container.addView(btnRawHex);

        btnScanRange = createStyledButton("🔎 Сканер диапазона регистров (поиск скрытых адресов)", "#047857");
        btnScanRange.setOnClickListener(v -> {
            if (isScannerRunning) {
                stopRangeScan();
            } else {
                showRangeScanDialog();
            }
        });
        container.addView(btnScanRange);

        btnHeartbeatToggle = createStyledButton("💓 Пульс сессии (Heartbeat): ВЫКЛ", "#334155");
        btnHeartbeatToggle.setOnClickListener(v -> {
            if (heartbeatEnabled) {
                stopHeartbeat();
            } else {
                startHeartbeat();
            }
        });
        container.addView(btnHeartbeatToggle);

        telemetryTable = new TableLayout(this);
        telemetryTable.setStretchAllColumns(true);
        container.addView(telemetryTable);

        TextView logLabel = new TextView(this);
        logLabel.setText("📋 Полный лог пакетов, статусов GATT и ответов (HEX/ASCII):");
        logLabel.setTextColor(Color.parseColor("#94A3B8"));
        logLabel.setTextSize(11f);
        logLabel.setPadding(0, 8, 0, 4);
        container.addView(logLabel);

        logConsole = new EditText(this);
        logConsole.setTextSize(10f);
        logConsole.setTypeface(Typeface.MONOSPACE);
        logConsole.setTextColor(Color.parseColor("#38BDF8"));
        logConsole.setBackgroundColor(Color.parseColor("#090D16"));
        logConsole.setPadding(10, 10, 10, 10);
        logConsole.setGravity(Gravity.TOP);
        logConsole.setMinLines(10);
        logConsole.setMaxLines(16);
        logConsole.setKeyListener(null);
        container.addView(logConsole);

        btnSaveDump = createStyledButton("💾 Сохранить / Обновить лог в Download", "#1D4ED8");
        btnSaveDump.setOnClickListener(v -> saveFullLogToDownloads());
        container.addView(btnSaveDump);

        btnCopyLog = createStyledButton("📋 Скопировать весь лог в буфер", "#334155");
        btnCopyLog.setOnClickListener(v -> copyLogToClipboard());
        container.addView(btnCopyLog);

        btnClearLog = createStyledButton("🧹 Очистить консоль и начать новый файл дампа", "#7F1D1D");
        btnClearLog.setOnClickListener(v -> clearLogAndRotateFile());
        container.addView(btnClearLog);
    }

    private Button createStyledButton(String text, String colorHex) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(11f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setBackgroundColor(Color.parseColor(colorHex));
        btn.setPadding(10, 10, 10, 10);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.setMargins(0, 0, 0, 5);
        btn.setLayoutParams(params);
        return btn;
    }

    private void updateUiState() {
        mainHandler.post(() -> {
            boolean readyForCmd = isConnected && bluetoothGatt != null;
            if (btnDumpGatt != null) btnDumpGatt.setEnabled(readyForCmd);
            if (btnQuickProbe != null) btnQuickProbe.setEnabled(readyForCmd);
            if (btnReadRegs != null) btnReadRegs.setEnabled(readyForCmd);
            if (btnWriteReg != null) btnWriteReg.setEnabled(readyForCmd);
            if (btnRawHex != null) btnRawHex.setEnabled(readyForCmd);
            if (btnScanRange != null) {
                btnScanRange.setEnabled(readyForCmd);
                btnScanRange.setText(isScannerRunning
                        ? "⏹ Остановить сканер диапазона регистров"
                        : "🔎 Сканер диапазона регистров (поиск скрытых адресов)");
                btnScanRange.setBackgroundColor(Color.parseColor(isScannerRunning ? "#DC2626" : "#047857"));
            }
            if (btnHeartbeatToggle != null) {
                btnHeartbeatToggle.setEnabled(readyForCmd);
                btnHeartbeatToggle.setText(heartbeatEnabled
                        ? "💓 Пульс сессии (Heartbeat): ВКЛ"
                        : "💓 Пульс сессии (Heartbeat): ВЫКЛ");
                btnHeartbeatToggle.setBackgroundColor(Color.parseColor(heartbeatEnabled ? "#059669" : "#334155"));
            }

            if (!isConnected) {
                statusTextView.setText("Статус: 🔌 Не подключено");
            } else if (isScannerRunning) {
                statusTextView.setText("Статус: 🔎 Идёт сканирование регистров...");
            } else {
                statusTextView.setText("Статус: 🟢 Подключено (" + connectedDeviceAddress + ") | MTU=" + currentMtu);
            }
            updateTelemetryTable();
        });
    }

    private void updateTelemetryTable() {
        if (telemetryTable == null) return;
        telemetryTable.removeAllViews();
        addTableRow("Параметр", "Значение", true);
        addTableRow("Связь", isConnected ? "Подключено ✅" : "Отключено ❌", false);
        addTableRow("Устройство", connectedDeviceName, false);
        addTableRow("Notify / Write",
                (notifyCharacteristic != null ? shortUuid(notifyCharacteristic.getUuid()) : "-")
                        + " / " + (writeCharacteristic != null ? shortUuid(writeCharacteristic.getUuid()) : "-")
                        + (notificationsEnabled ? " (Notify ON)" : ""),
                false);
        addTableRow("MTU / RSSI / TX / RX",
                currentMtu + "B / " + lastRssi + "dBm / " + txCount + " / " + rxCount,
                false);
        addTableRow("Очередь / Пульс / Сканер",
                bleQueue.size() + " / " + (heartbeatEnabled ? "ON" : "OFF") + " / " + (isScannerRunning ? "RUN" : "OFF"),
                false);
    }

    private void addTableRow(String label, String value, boolean isHeader) {
        TableRow row = new TableRow(this);

        TextView tv1 = new TextView(this);
        tv1.setText(label);
        tv1.setTextSize(10f);
        tv1.setTextColor(isHeader ? Color.parseColor("#38BDF8") : Color.parseColor("#E2E8F0"));
        tv1.setTypeface(isHeader ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tv1.setPadding(8, 6, 8, 6);

        TextView tv2 = new TextView(this);
        tv2.setText(value);
        tv2.setTextSize(10f);
        tv2.setTextColor(isHeader ? Color.parseColor("#38BDF8") : Color.parseColor("#10B981"));
        tv2.setTypeface(isHeader ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tv2.setPadding(8, 6, 8, 6);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(isHeader ? Color.parseColor("#1E293B") : Color.parseColor("#0F172A"));
        bg.setStroke(1, Color.parseColor("#334155"));
        row.setBackground(bg);

        row.addView(tv1);
        row.addView(tv2);
        telemetryTable.addView(row);
    }

    // ================== ПОЛНЫЙ ЗАПРОС РАЗРЕШЕНИЙ ==================
    private List<String> buildAllRequiredPermissionsList() {
        List<String> perms = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_SCAN);
            perms.add(Manifest.permission.BLUETOOTH_CONNECT);
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
            perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        } else {
            perms.add(Manifest.permission.BLUETOOTH);
            perms.add(Manifest.permission.BLUETOOTH_ADMIN);
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
            perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        return perms;
    }

    private void requestAllRequiredPermissions(boolean openSettingsIfBlocked) {
        List<String> allPerms = buildAllRequiredPermissionsList();
        List<String> missing = new ArrayList<>();
        List<String> permanentlyDenied = new ArrayList<>();

        for (String p : allPerms) {
            if (ActivityCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                missing.add(p);
                if (!ActivityCompat.shouldShowRequestPermissionRationale(this, p)) {
                    permanentlyDenied.add(p);
                }
            }
        }

        appendLog("🔐 Проверка разрешений (SDK " + Build.VERSION.SDK_INT + "): недостаёт=" + missing.size());
        for (String p : allPerms) {
            boolean granted = ActivityCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED;
            appendLog("   • " + p + " -> " + (granted ? "GRANTED ✅" : "DENIED ❌"));
        }

        if (!missing.isEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toArray(new String[0]), REQUEST_PERMS_CODE);
            appendLog("📨 Отправлен системный запрос разрешений...");

            if (openSettingsIfBlocked && !permanentlyDenied.isEmpty()) {
                new AlertDialog.Builder(this)
                        .setTitle("Разрешения заблокированы системой")
                        .setMessage("Часть разрешений была отклонена ранее и не появляется во всплывающем окне. Открыть экран настроек приложения?")
                        .setPositiveButton("Открыть настройки", (d, w) -> openAppSettingsPage())
                        .setNegativeButton("Закрыть", null)
                        .show();
            }
        } else if (openSettingsIfBlocked) {
            Toast.makeText(this, "Все основные разрешения уже выданы ✅", Toast.LENGTH_SHORT).show();
        }
    }

    private void openAppSettingsPage() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.fromParts("package", getPackageName(), null));
            startActivity(intent);
        } catch (Exception e) {
            appendLog("❌ Не удалось открыть настройки приложения: " + e.getMessage());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_PERMS_CODE && permissions != null && grantResults != null) {
            appendLog("📩 Ответ системы на запрос разрешений:");
            for (int i = 0; i < permissions.length; i++) {
                boolean ok = i < grantResults.length && grantResults[i] == PackageManager.PERMISSION_GRANTED;
                appendLog("   • " + permissions[i] + " -> " + (ok ? "GRANTED ✅" : "DENIED ❌"));
            }
            updateUiState();
        }
    }

    private boolean hasScanPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED;
        }
        return ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasConnectPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private boolean isLocationEnabled() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return true;
            boolean gps = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
            boolean net = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
            return gps || net;
        } catch (Exception e) {
            return true;
        }
    }

    // ================== ФАЙЛ ЛОГА ==================
    private void initDumpFile() {
        try {
            File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (!downloads.exists()) {
                downloads.mkdirs();
            }
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            currentDumpFile = new File(downloads, "bluetti_dump_" + stamp + ".txt");
        } catch (Exception ignored) {
            currentDumpFile = new File(getCacheDir(), "bluetti_dump.txt");
        }
    }

    private synchronized void appendToDumpFile(String line) {
        if (currentDumpFile == null) return;
        try (OutputStreamWriter writer = new OutputStreamWriter(
                new FileOutputStream(currentDumpFile, true), StandardCharsets.UTF_8)) {
            writer.write(line);
            writer.write("\n");
        } catch (Exception ignored) {
        }
    }

    private void appendLog(String message) {
        String timeStr = new SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(new Date());
        String formatted = "[" + timeStr + "] " + message;
        appendToDumpFile(formatted);

        mainHandler.post(() -> {
            if (logConsole != null) {
                logConsole.append(formatted + "\n");
                String current = logConsole.getText().toString();
                if (current.length() > MAX_CONSOLE_CHARS) {
                    logConsole.setText(current.substring(current.length() - MAX_CONSOLE_CHARS));
                }
                int lineCount = logConsole.getLineCount();
                if (logConsole.getLayout() != null && lineCount > 0) {
                    int scrollAmount = logConsole.getLayout().getLineTop(lineCount) - logConsole.getHeight();
                    logConsole.scrollTo(0, Math.max(0, scrollAmount));
                }
            }
            updateTelemetryTable();
        });
    }

    private void saveFullLogToDownloads() {
        try {
            if (currentDumpFile == null) initDumpFile();
            String text = logConsole != null ? logConsole.getText().toString() : "";
            try (OutputStreamWriter writer = new OutputStreamWriter(
                    new FileOutputStream(currentDumpFile, false), StandardCharsets.UTF_8)) {
                writer.write(text);
            }
            Toast.makeText(this, "Сохранено: " + currentDumpFile.getName(), Toast.LENGTH_LONG).show();
            appendLog("💾 Дамп сохранён в: " + currentDumpFile.getAbsolutePath());
        } catch (Exception e) {
            Toast.makeText(this, "Ошибка сохранения: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void copyLogToClipboard() {
        try {
            if (logConsole == null) return;
            String text = logConsole.getText().toString();
            if (text.isEmpty()) {
                Toast.makeText(this, "Лог пуст", Toast.LENGTH_SHORT).show();
                return;
            }
            ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("BluettiFullLogs", text));
                Toast.makeText(this, "Лог скопирован в буфер!", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Ошибка копирования: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void clearLogAndRotateFile() {
        stopRangeScan();
        initDumpFile();
        if (logConsole != null) {
            logConsole.setText("");
        }
        appendLog("🧹 Консоль очищена, создан новый файл дампа: " +
                (currentDumpFile != null ? currentDumpFile.getName() : "нет"));
    }

    // ================== СКАНИРОВАНИЕ И ПОДКЛЮЧЕНИЕ BLE ==================
    private void startBleScan() {
        if (bluetoothAdapter == null) {
            BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            if (bm != null) bluetoothAdapter = bm.getAdapter();
        }
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled()) {
            Toast.makeText(this, "Включите Bluetooth на устройстве!", Toast.LENGTH_SHORT).show();
            appendLog("❌ Bluetooth выключен или недоступен.");
            return;
        }
        if (!hasScanPermission()) {
            appendLog("⚠️ Нет разрешения на BLE-сканирование. Запрашиваю...");
            requestAllRequiredPermissions(true);
            return;
        }
        if (!isLocationEnabled()) {
            appendLog("⚠️ Геолокация (GPS) выключена — на части устройств Android BLE-сканирование без геолокации возвращает 0 устройств.");
            Toast.makeText(this, "Рекомендуется включить Геолокацию (GPS) для BLE-сканирования", Toast.LENGTH_LONG).show();
        }
        if (bleScanner == null) {
            bleScanner = bluetoothAdapter.getBluetoothLeScanner();
        }
        if (bleScanner == null) {
            appendLog("❌ BluetoothLeScanner == null.");
            return;
        }

        scannedDevices.clear();
        scannedDeviceNames.clear();
        isScanning = true;
        statusTextView.setText("Статус: 🔍 Сканирование BLE-эфира...");
        appendLog("🔍 Старт BLE-сканирования (" + SCAN_DURATION_MS + " мс)...");

        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build();

        try {
            bleScanner.startScan(null, settings, scanCallback);
        } catch (Exception e) {
            isScanning = false;
            appendLog("❌ Исключение при старте сканирования: " + e.getMessage());
            requestAllRequiredPermissions(true);
            return;
        }

        mainHandler.postDelayed(() -> {
            if (isScanning) {
                try {
                    if (hasScanPermission() && bleScanner != null) {
                        bleScanner.stopScan(scanCallback);
                    }
                } catch (Exception ignored) {
                }
                isScanning = false;
                appendLog("⏹ Сканирование завершено. Найдено устройств: " + scannedDevices.size());
                updateUiState();
                if (!scannedDevices.isEmpty()) {
                    showDeviceSelectionDialog();
                } else {
                    Toast.makeText(this, "Устройства не найдены", Toast.LENGTH_SHORT).show();
                }
            }
        }, SCAN_DURATION_MS);
    }

    private void showDeviceSelectionDialog() {
        if (scannedDevices.isEmpty()) {
            Toast.makeText(this, "Список пуст. Сначала нажмите «Сканировать эфир»", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] items = scannedDeviceNames.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("Выберите устройство BLE")
                .setItems(items, (dialog, which) -> {
                    BluetoothDevice device = scannedDevices.get(which);
                    if (!hasConnectPermission()) {
                        requestAllRequiredPermissions(true);
                        return;
                    }
                    connectedDeviceAddress = device.getAddress();
                    String devName = device.getName();
                    connectedDeviceName = (devName != null && !devName.trim().isEmpty()) ? devName.trim() : "BLE Device";
                    connectToDevice(device);
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void connectToDevice(BluetoothDevice device) {
        stopHeartbeat();
        stopRangeScan();
        bleQueue.clear();
        isBleOpInFlight = false;
        serviceDiscoveryTriggered = false;
        notificationsEnabled = false;
        writeCharacteristic = null;
        notifyCharacteristic = null;
        extraNotifyCharacteristic = null;
        allCharacteristics.clear();

        closeGattQuietly();

        appendLog("🔗 Подключение к " + connectedDeviceName + " [" + device.getAddress() + "]...");
        if (!hasConnectPermission()) {
            requestAllRequiredPermissions(true);
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            bluetoothGatt = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
        } else {
            bluetoothGatt = device.connectGatt(this, false, gattCallback);
        }
    }

    private void closeGattQuietly() {
        if (bluetoothGatt != null) {
            try {
                if (hasConnectPermission()) {
                    bluetoothGatt.disconnect();
                }
            } catch (Exception ignored) {
            }
            try {
                bluetoothGatt.close();
            } catch (Exception ignored) {
            }
            bluetoothGatt = null;
        }
        isConnected = false;
    }

    private void triggerServiceDiscovery(BluetoothGatt gatt, int attempt) {
        if (!isConnected || bluetoothGatt == null || gatt != bluetoothGatt) return;
        if (!gatt.getServices().isEmpty()) return;
        if (!hasConnectPermission()) return;

        serviceDiscoveryTriggered = true;
        boolean started = false;
        try {
            started = gatt.discoverServices();
        } catch (Exception e) {
            appendLog("❌ Исключение discoverServices (попытка " + attempt + "): " + e.getMessage());
        }
        appendLog("🔎 discoverServices() [попытка " + attempt + "] -> " + started);

        if (!started && attempt < 4) {
            final int nextAttempt = attempt + 1;
            mainHandler.postDelayed(() -> triggerServiceDiscovery(gatt, nextAttempt), 500L * nextAttempt);
        }
    }

    // ================== ПОЛНЫЙ GATT CALLBACK ==================
    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
            appendLog("📡 onConnectionStateChange: status=" + status + " (" + gattStatusName(status) + ")"
                    + ", newState=" + newState + " (" + connStateName(newState) + ")");

            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                isConnected = true;
                serviceDiscoveryTriggered = false;
                updateUiState();
                if (!hasConnectPermission()) return;

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    appendLog("📏 Запрос MTU=" + REQUESTED_MTU + "...");
                    boolean mtuReq = gatt.requestMtu(REQUESTED_MTU);
                    appendLog("📏 requestMtu -> " + mtuReq);
                    mainHandler.postDelayed(() -> {
                        if (!serviceDiscoveryTriggered && gatt.getServices().isEmpty()) {
                            triggerServiceDiscovery(gatt, 1);
                        }
                    }, 700);
                } else {
                    mainHandler.postDelayed(() -> triggerServiceDiscovery(gatt, 1), 300);
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                isConnected = false;
                serviceDiscoveryTriggered = false;
                notificationsEnabled = false;
                isBleOpInFlight = false;
                bleQueue.clear();
                stopHeartbeat();
                stopRangeScan();
                appendLog("🔌 Соединение разорвано (status=" + status + ").");
                updateUiState();
            }
        }

        @Override
        public void onMtuChanged(BluetoothGatt gatt, int mtu, int status) {
            currentMtu = mtu;
            appendLog("📏 onMtuChanged: mtu=" + mtu + ", status=" + status + " (" + gattStatusName(status) + ")");
            updateUiState();
            if (isConnected && hasConnectPermission() && gatt.getServices().isEmpty()) {
                mainHandler.postDelayed(() -> triggerServiceDiscovery(gatt, 1), 200);
            }
        }

        @Override
        public void onReadRemoteRssi(BluetoothGatt gatt, int rssi, int status) {
            lastRssi = rssi;
            appendLog("📶 onReadRemoteRssi: rssi=" + rssi + " dBm, status=" + status);
            onBleOperationFinished();
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt gatt, int status) {
            appendLog("🧩 onServicesDiscovered: status=" + status + " (" + gattStatusName(status) + ")");
            if (status != BluetoothGatt.GATT_SUCCESS) return;

            allCharacteristics.clear();
            writeCharacteristic = null;
            notifyCharacteristic = null;
            extraNotifyCharacteristic = null;

            List<BluetoothGattService> services = gatt.getServices();
            appendLog("📋 Найдено сервисов: " + services.size());

            for (BluetoothGattService service : services) {
                String sUuid = service.getUuid().toString();
                appendLog("  🔹 Service: " + sUuid + " (type=" + service.getType() + ")");

                for (BluetoothGattCharacteristic ch : service.getCharacteristics()) {
                    allCharacteristics.add(ch);
                    String cUuid = ch.getUuid().toString().toLowerCase(Locale.ROOT);
                    int props = ch.getProperties();
                    appendLog("     🔸 Char: " + ch.getUuid() + " | props=0x" + Integer.toHexString(props)
                            + " [" + propsToString(props) + "]");

                    if (cUuid.contains("ff02")
                            || ((props & (BluetoothGattCharacteristic.PROPERTY_WRITE
                            | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0 && writeCharacteristic == null)) {
                        if (cUuid.contains("ff02") || writeCharacteristic == null) {
                            writeCharacteristic = ch;
                        }
                    }

                    if (cUuid.contains("ff01")
                            || ((props & (BluetoothGattCharacteristic.PROPERTY_NOTIFY
                            | BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0 && notifyCharacteristic == null)) {
                        if (cUuid.contains("ff01") || notifyCharacteristic == null) {
                            notifyCharacteristic = ch;
                        }
                    }

                    if (cUuid.contains("ff04")
                            && ((props & (BluetoothGattCharacteristic.PROPERTY_NOTIFY
                            | BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0)) {
                        extraNotifyCharacteristic = ch;
                    }

                    for (BluetoothGattDescriptor desc : ch.getDescriptors()) {
                        appendLog("        📎 Desc: " + desc.getUuid().toString());
                    }
                }
            }

            if (notifyCharacteristic != null) {
                enableCharacteristicNotifications(notifyCharacteristic);
            } else {
                appendLog("⚠️ Характеристика уведомлений (ff01 / NOTIFY) не найдена.");
            }

            if (extraNotifyCharacteristic != null) {
                enableCharacteristicNotifications(extraNotifyCharacteristic);
            }

            if (writeCharacteristic == null) {
                appendLog("⚠️ Характеристика записи (ff02 / WRITE) не найдена.");
            } else {
                appendLog("✅ Основная характеристика записи: " + writeCharacteristic.getUuid());
            }

            updateUiState();
        }

        private void enableCharacteristicNotifications(BluetoothGattCharacteristic ch) {
            if (!hasConnectPermission() || bluetoothGatt == null) return;
            boolean localSet = bluetoothGatt.setCharacteristicNotification(ch, true);
            appendLog("🔔 setCharacteristicNotification(" + shortUuid(ch.getUuid()) + ", true) -> " + localSet);

            BluetoothGattDescriptor cccd = ch.getDescriptor(CLIENT_CHARACTERISTIC_CONFIG);
            if (cccd != null) {
                byte[] enableValue = ((ch.getProperties() & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0)
                        ? BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                        : BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;
                enqueueDescriptorWrite(cccd, enableValue, "Enable CCCD on " + shortUuid(ch.getUuid()));
            } else {
                notificationsEnabled = true;
                appendLog("ℹ️ Дескриптор 0x2902 отсутствует на " + shortUuid(ch.getUuid()));
            }
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt gatt, BluetoothGattDescriptor descriptor, int status) {
            appendLog("✍️ onDescriptorWrite: desc=" + shortUuid(descriptor.getUuid())
                    + ", char=" + shortUuid(descriptor.getCharacteristic().getUuid())
                    + ", status=" + status + " (" + gattStatusName(status) + ")");
            if (status == BluetoothGatt.GATT_SUCCESS) {
                notificationsEnabled = true;
            }
            onBleOperationFinished();
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int status) {
            byte[] val = characteristic.getValue();
            appendLog("📤 onCharacteristicWrite: char=" + shortUuid(characteristic.getUuid())
                    + ", status=" + status + " (" + gattStatusName(status) + ")"
                    + (val != null ? " | data=" + bytesToHex(val) : ""));
            onBleOperationFinished();
        }

        @Override
        public void onCharacteristicRead(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int status) {
            byte[] val = characteristic.getValue();
            appendLog("📖 onCharacteristicRead: char=" + shortUuid(characteristic.getUuid())
                    + ", status=" + status + " (" + gattStatusName(status) + ")"
                    + " | " + formatPayload(val));
            onBleOperationFinished();
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic) {
            byte[] data = characteristic.getValue();
            rxCount++;
            appendLog("📥 RX [" + shortUuid(characteristic.getUuid()) + "] " + formatPayload(data));
        }
    };

    private void dumpAllGattServices() {
        if (bluetoothGatt == null || !hasConnectPermission()) return;
        appendLog("🧬 === ДАМП ВСЕХ СЕРВИСОВ, ХАРАКТЕРИСТИК И ЧТЕНИЕ READ-ПОЛЕЙ ===");
        List<BluetoothGattService> services = bluetoothGatt.getServices();
        for (BluetoothGattService s : services) {
            appendLog("Service: " + s.getUuid() + " (inst=" + s.getInstanceId() + ", type=" + s.getType() + ")");
            for (BluetoothGattCharacteristic c : s.getCharacteristics()) {
                int p = c.getProperties();
                appendLog("  Char: " + c.getUuid() + " | props=[" + propsToString(p) + "]");
                if ((p & BluetoothGattCharacteristic.PROPERTY_READ) != 0) {
                    enqueueReadCharacteristic(c, "Dump READ " + shortUuid(c.getUuid()));
                }
            }
        }
        enqueueReadRssi("Dump RSSI");
    }

    private void runQuickModbusProbe() {
        if (bluetoothGatt == null || writeCharacteristic == null) {
            appendLog("⚠️ Нет активной характеристики записи (ff02).");
            return;
        }
        appendLog("⚡ Быстрый тест чтения регистров 0x03 (0x0000..0x000F, slave=1)...");
        sendFrameToWriteChar(buildModbusRead03(1, 0x0000, 16), false, "Probe03@0x0000..0x000F");
        enqueueReadRssi("Probe RSSI");
    }

    // ================== ОЧЕРЕДЬ ОПЕРАЦИЙ BLE ==================
    private synchronized void enqueueWriteCharacteristic(BluetoothGattCharacteristic ch, byte[] data,
                                                       int writeType, boolean silent, String tag) {
        if (data == null || data.length == 0) return;
        bleQueue.addLast(new BleOp(BleOpType.WRITE_CHAR, ch, null, data, writeType, silent, tag));
        drainBleQueueIfIdle();
    }

    private synchronized void enqueueDescriptorWrite(BluetoothGattDescriptor desc, byte[] value, String tag) {
        bleQueue.addLast(new BleOp(BleOpType.WRITE_DESC, desc.getCharacteristic(), desc, value,
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT, false, tag));
        drainBleQueueIfIdle();
    }

    private synchronized void enqueueReadCharacteristic(BluetoothGattCharacteristic ch, String tag) {
        bleQueue.addLast(new BleOp(BleOpType.READ_CHAR, ch, null, null, 0, false, tag));
        drainBleQueueIfIdle();
    }

    private synchronized void enqueueReadRssi(String tag) {
        bleQueue.addLast(new BleOp(BleOpType.READ_RSSI, null, null, null, 0, true, tag));
        drainBleQueueIfIdle();
    }

    private synchronized void drainBleQueueIfIdle() {
        if (isBleOpInFlight || bleQueue.isEmpty() || bluetoothGatt == null || !isConnected) {
            updateTelemetryTable();
            return;
        }
        if (!hasConnectPermission()) return;

        BleOp op = bleQueue.pollFirst();
        if (op == null) return;
        isBleOpInFlight = true;
        updateTelemetryTable();

        boolean started = false;
        try {
            switch (op.type) {
                case WRITE_CHAR:
                    if (op.characteristic != null) {
                        op.characteristic.setWriteType(op.writeType);
                        op.characteristic.setValue(op.payload);
                        txCount++;
                        if (!op.silent) {
                            appendLog("📤 TX [" + shortUuid(op.characteristic.getUuid()) + "] ("
                                    + (op.tag != null ? op.tag : "WRITE") + "): " + bytesToHex(op.payload));
                        }
                        started = bluetoothGatt.writeCharacteristic(op.characteristic);
                        if (!started && !op.silent) {
                            appendLog("⚠️ writeCharacteristic вернул false для " + op.tag);
                        }
                    }
                    break;
                case WRITE_DESC:
                    if (op.descriptor != null) {
                        op.descriptor.setValue(op.payload);
                        started = bluetoothGatt.writeDescriptor(op.descriptor);
                        appendLog("📝 writeDescriptor [" + shortUuid(op.descriptor.getUuid()) + "] -> " + started);
                    }
                    break;
                case READ_CHAR:
                    if (op.characteristic != null) {
                        started = bluetoothGatt.readCharacteristic(op.characteristic);
                        appendLog("📖 readCharacteristic [" + shortUuid(op.characteristic.getUuid()) + "] -> " + started);
                    }
                    break;
                case READ_RSSI:
                    started = bluetoothGatt.readRemoteRssi();
                    break;
            }
        } catch (Exception e) {
            appendLog("❌ Ошибка выполнения BLE-операции (" + op.tag + "): " + e.getMessage());
            started = false;
        }

        if (!started) {
            queueHandler.postDelayed(this::onBleOperationFinished, QUEUE_DELAY_MS);
        }
    }

    private void onBleOperationFinished() {
        queueHandler.postDelayed(() -> {
            isBleOpInFlight = false;
            drainBleQueueIfIdle();
        }, QUEUE_DELAY_MS);
    }

    // ================== MODBUS CRC16 И КОМАНДЫ ==================
    private int calcModbusCrc16(byte[] data, int length) {
        int crc = 0xFFFF;
        for (int pos = 0; pos < length; pos++) {
            crc ^= (data[pos] & 0xFF);
            for (int i = 8; i != 0; i--) {
                if ((crc & 0x0001) != 0) {
                    crc >>= 1;
                    crc ^= 0xA001;
                } else {
                    crc >>= 1;
                }
            }
        }
        return crc & 0xFFFF;
    }

    private byte[] appendModbusCrc16(byte[] frameWithoutCrc) {
        int crc = calcModbusCrc16(frameWithoutCrc, frameWithoutCrc.length);
        byte[] out = new byte[frameWithoutCrc.length + 2];
        System.arraycopy(frameWithoutCrc, 0, out, 0, frameWithoutCrc.length);
        out[frameWithoutCrc.length] = (byte) (crc & 0xFF);
        out[frameWithoutCrc.length + 1] = (byte) ((crc >> 8) & 0xFF);
        return out;
    }

    private byte[] buildModbusRead03(int slaveId, int startReg, int regCount) {
        byte[] frame = new byte[]{
                (byte) (slaveId & 0xFF),
                0x03,
                (byte) ((startReg >> 8) & 0xFF),
                (byte) (startReg & 0xFF),
                (byte) ((regCount >> 8) & 0xFF),
                (byte) (regCount & 0xFF)
        };
        return appendModbusCrc16(frame);
    }

    private byte[] buildModbusWriteSingle06(int slaveId, int regAddr, int regValue) {
        byte[] frame = new byte[]{
                (byte) (slaveId & 0xFF),
                0x06,
                (byte) ((regAddr >> 8) & 0xFF),
                (byte) (regAddr & 0xFF),
                (byte) ((regValue >> 8) & 0xFF),
                (byte) (regValue & 0xFF)
        };
        return appendModbusCrc16(frame);
    }

    private void sendFrameToWriteChar(byte[] frame, boolean silent, String tag) {
        if (bluetoothGatt == null || writeCharacteristic == null) {
            appendLog("⚠️ Нет активной характеристики записи (ff02).");
            return;
        }
        int props = writeCharacteristic.getProperties();
        int writeType = ((props & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                && (props & BluetoothGattCharacteristic.PROPERTY_WRITE) == 0)
                ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
        enqueueWriteCharacteristic(writeCharacteristic, frame, writeType, silent, tag);
    }

    // ================== ДИАЛОГИ ЧТЕНИЯ, ЗАПИСИ, HEX И СКАНЕРА ==================
    private void showReadRegistersDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(20, 14, 20, 14);

        final EditText edSlave = createStyledInput("Slave ID (обычно 1)", "1");
        final EditText edStart = createStyledInput("Стартовый регистр (dec или 0xHEX, напр. 0x0000 или 11)", "0x0000");
        final EditText edCount = createStyledInput("Количество регистров (1..125)", "10");

        box.addView(edSlave);
        box.addView(edStart);
        box.addView(edCount);

        new AlertDialog.Builder(this)
                .setTitle("📥 Чтение регистров (Modbus 0x03)")
                .setView(box)
                .setPositiveButton("Отправить", (d, w) -> {
                    try {
                        int slave = parseFlexibleInt(edSlave.getText().toString().trim());
                        int start = parseFlexibleInt(edStart.getText().toString().trim());
                        int count = parseFlexibleInt(edCount.getText().toString().trim());
                        byte[] pkt = buildModbusRead03(slave, start, count);
                        sendFrameToWriteChar(pkt, false, "Read03 start=" + start + " cnt=" + count);
                    } catch (Exception e) {
                        Toast.makeText(this, "Некорректные числа: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void showWriteRegisterDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(20, 14, 20, 14);

        final EditText edSlave = createStyledInput("Slave ID (обычно 1)", "1");
        final EditText edReg = createStyledInput("Адрес регистра (dec или 0xHEX)", "0x0000");
        final EditText edVal = createStyledInput("Значение 16-bit (dec или 0xHEX, напр. 1 или 0x0001)", "1");
        final CheckBox cbConfirm = new CheckBox(this);
        cbConfirm.setText("Подтверждаю запись в регистр железа");

        box.addView(edSlave);
        box.addView(edReg);
        box.addView(edVal);
        box.addView(cbConfirm);

        new AlertDialog.Builder(this)
                .setTitle("✏️ Запись регистра (Modbus 0x06)")
                .setView(box)
                .setPositiveButton("Записать", (d, w) -> {
                    if (!cbConfirm.isChecked()) {
                        Toast.makeText(this, "Отметьте галочку подтверждения записи", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    try {
                        int slave = parseFlexibleInt(edSlave.getText().toString().trim());
                        int reg = parseFlexibleInt(edReg.getText().toString().trim());
                        int val = parseFlexibleInt(edVal.getText().toString().trim());
                        byte[] pkt = buildModbusWriteSingle06(slave, reg, val);
                        sendFrameToWriteChar(pkt, false, "Write06 reg=" + reg + " val=" + val);
                    } catch (Exception e) {
                        Toast.makeText(this, "Ошибка параметров: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void showRawHexDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(20, 14, 20, 14);

        final EditText edHex = createStyledInput("HEX-байты (напр. 01 03 00 00 00 0A)", "01 03 00 00 00 0A");
        final CheckBox cbAutoCrc = new CheckBox(this);
        cbAutoCrc.setText("Автоматически дописать Modbus CRC16 в конец");
        cbAutoCrc.setChecked(true);

        box.addView(edHex);
        box.addView(cbAutoCrc);

        new AlertDialog.Builder(this)
                .setTitle("🛠 Отправка сырого HEX-пакета")
                .setView(box)
                .setPositiveButton("Отправить", (d, w) -> {
                    try {
                        byte[] raw = parseHexString(edHex.getText().toString());
                        if (raw.length == 0) {
                            Toast.makeText(this, "Пустой HEX", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        byte[] finalBytes = cbAutoCrc.isChecked() ? appendModbusCrc16(raw) : raw;
                        sendFrameToWriteChar(finalBytes, false, "RawHex");
                    } catch (Exception e) {
                        Toast.makeText(this, "Ошибка HEX: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void showRangeScanDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(20, 14, 20, 14);

        final EditText edSlave = createStyledInput("Slave ID (обычно 1)", "1");
        final EditText edFrom = createStyledInput("Начальный адрес (dec или 0xHEX)", "0x0000");
        final EditText edTo = createStyledInput("Конечный адрес (dec или 0xHEX)", "0x0080");
        final EditText edStep = createStyledInput("Шаг по адресам (напр. 1 или 8)", "1");
        final EditText edBatch = createStyledInput("Регистров за один запрос (напр. 1 или 8)", "1");
        final EditText edDelay = createStyledInput("Пауза между запросами (мс, напр. 220)", "220");

        box.addView(edSlave);
        box.addView(edFrom);
        box.addView(edTo);
        box.addView(edStep);
        box.addView(edBatch);
        box.addView(edDelay);

        new AlertDialog.Builder(this)
                .setTitle("🔎 Сканер диапазона регистров (0x03)")
                .setView(box)
                .setPositiveButton("Запустить", (d, w) -> {
                    try {
                        int slave = parseFlexibleInt(edSlave.getText().toString().trim());
                        int from = parseFlexibleInt(edFrom.getText().toString().trim());
                        int to = parseFlexibleInt(edTo.getText().toString().trim());
                        int step = Math.max(1, parseFlexibleInt(edStep.getText().toString().trim()));
                        int batch = Math.max(1, Math.min(64, parseFlexibleInt(edBatch.getText().toString().trim())));
                        int delay = Math.max(80, parseFlexibleInt(edDelay.getText().toString().trim()));
                        startRangeScan(slave, from, to, step, batch, delay);
                    } catch (Exception e) {
                        Toast.makeText(this, "Ошибка ввода: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void startRangeScan(final int slave, final int fromAddr, final int toAddr,
                                final int step, final int batchCount, final int delayMs) {
        stopRangeScan();
        isScannerRunning = true;
        updateUiState();

        appendLog("🔎 Старт сканера регистров: slave=" + slave
                + ", range=[" + fromAddr + " (0x" + Integer.toHexString(fromAddr) + ") .. "
                + toAddr + " (0x" + Integer.toHexString(toAddr) + ")], step=" + step
                + ", batch=" + batchCount + ", delay=" + delayMs + "мс");

        final int[] currentAddr = {fromAddr};
        rangeScanRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isScannerRunning || !isConnected || bluetoothGatt == null) {
                    stopRangeScan();
                    return;
                }
                if (currentAddr[0] > toAddr) {
                    appendLog("✅ Сканирование диапазона завершено.");
                    stopRangeScan();
                    return;
                }

                if (bleQueue.size() < 4) {
                    int addr = currentAddr[0];
                    byte[] pkt = buildModbusRead03(slave, addr, batchCount);
                    sendFrameToWriteChar(pkt, true, "Scan03@0x" + Integer.toHexString(addr));
                    currentAddr[0] += step;
                }
                rangeScanHandler.postDelayed(this, delayMs);
            }
        };
        rangeScanHandler.post(rangeScanRunnable);
    }

    private void stopRangeScan() {
        isScannerRunning = false;
        if (rangeScanRunnable != null) {
            rangeScanHandler.removeCallbacks(rangeScanRunnable);
            rangeScanRunnable = null;
        }
        updateUiState();
    }

    // ================== HEARTBEAT ==================
    private void startHeartbeat() {
        stopHeartbeat();
        heartbeatEnabled = true;
        updateUiState();
        appendLog("💓 Запуск цикла Heartbeat (" + DEFAULT_HEARTBEAT_MS + " мс)...");

        heartbeatRunnable = new Runnable() {
            @Override
            public void run() {
                if (!heartbeatEnabled || !isConnected || bluetoothGatt == null) {
                    return;
                }
                if (bleQueue.isEmpty() && !isBleOpInFlight) {
                    byte[] hb = new byte[]{(byte) 0xAA, 0x55, 0x01, 0x00, 0x00, 0x00};
                    sendFrameToWriteChar(hb, true, "Heartbeat");
                }
                heartbeatHandler.postDelayed(this, DEFAULT_HEARTBEAT_MS);
            }
        };
        heartbeatHandler.postDelayed(heartbeatRunnable, DEFAULT_HEARTBEAT_MS);
    }

    private void stopHeartbeat() {
        heartbeatEnabled = false;
        if (heartbeatRunnable != null) {
            heartbeatHandler.removeCallbacks(heartbeatRunnable);
            heartbeatRunnable = null;
        }
        updateUiState();
    }

    // ================== ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ==================
    private EditText createStyledInput(String hint, String defaultVal) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(defaultVal);
        et.setTextSize(12f);
        et.setPadding(16, 12, 16, 12);
        return et;
    }

    private int parseFlexibleInt(String s) {
        String clean = s.trim().toLowerCase(Locale.ROOT);
        if (clean.startsWith("0x")) {
            return Integer.parseInt(clean.substring(2), 16);
        }
        return Integer.parseInt(clean, 10);
    }

    private byte[] parseHexString(String hexStr) {
        String cleaned = hexStr.replaceAll("[^0-9a-fA-F]", "");
        if (cleaned.length() % 2 != 0) {
            throw new IllegalArgumentException("Нечётное число HEX-символов");
        }
        int len = cleaned.length() / 2;
        byte[] data = new byte[len];
        for (int i = 0; i < len; i++) {
            data[i] = (byte) ((Character.digit(cleaned.charAt(i * 2), 16) << 4)
                    + Character.digit(cleaned.charAt(i * 2 + 1), 16));
        }
        return data;
    }

    private String bytesToHex(byte[] data) {
        if (data == null || data.length == 0) return "";
        StringBuilder sb = new StringBuilder(data.length * 3);
        for (byte b : data) {
            sb.append(String.format(Locale.US, "%02X ", b));
        }
        return sb.toString().trim();
    }

    private String formatPayload(byte[] data) {
        if (data == null || data.length == 0) return "[empty]";
        StringBuilder ascii = new StringBuilder(data.length);
        for (byte b : data) {
            int v = b & 0xFF;
            if (v >= 32 && v <= 126) {
                ascii.append((char) v);
            } else {
                ascii.append('.');
            }
        }
        String extra = "";
        if (data.length >= 2) {
            int computedCrc = calcModbusCrc16(data, data.length - 2);
            int packetCrc = ((data[data.length - 1] & 0xFF) << 8) | (data[data.length - 2] & 0xFF);
            extra = (computedCrc == packetCrc) ? " | CRC16=OK" : " | CRC16=MISMATCH";
        }
        return "(" + data.length + "B) HEX: [" + bytesToHex(data) + "] | ASCII: " + ascii + extra;
    }

    private String shortUuid(UUID uuid) {
        if (uuid == null) return "?";
        String s = uuid.toString();
        return s.length() >= 8 ? s.substring(0, 8) : s;
    }

    private String propsToString(int props) {
        List<String> list = new ArrayList<>();
        if ((props & BluetoothGattCharacteristic.PROPERTY_READ) != 0) list.add("READ");
        if ((props & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) list.add("WRITE");
        if ((props & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) list.add("WRITE_NO_RSP");
        if ((props & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) list.add("NOTIFY");
        if ((props & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) list.add("INDICATE");
        if (list.isEmpty()) list.add("NONE");
        return String.join("|", list);
    }

    private String gattStatusName(int status) {
        if (status == BluetoothGatt.GATT_SUCCESS) return "GATT_SUCCESS";
        if (status == 133) return "GATT_ERROR_133";
        return "ERR_" + status;
    }

    private String connStateName(int state) {
        switch (state) {
            case BluetoothProfile.STATE_CONNECTED:
                return "CONNECTED";
            case BluetoothProfile.STATE_CONNECTING:
                return "CONNECTING";
            case BluetoothProfile.STATE_DISCONNECTED:
                return "DISCONNECTED";
            case BluetoothProfile.STATE_DISCONNECTING:
                return "DISCONNECTING";
            default:
                return "STATE_" + state;
        }
    }
}