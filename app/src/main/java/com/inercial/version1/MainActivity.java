package com.inercial.version1;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.telephony.CellInfo;
import android.telephony.CellInfoGsm;
import android.telephony.CellInfoLte;
import android.telephony.CellInfoNr;
import android.telephony.CellInfoWcdma;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// THEME: @android:style/Theme.Material.NoActionBar
public class MainActivity extends Activity implements SensorEventListener {

    private static final int PERMISSION_REQ_CODE = 707;
    private static final double EARTH_RADIUS_M = 6378137.0;

    private SensorManager sensorManager;
    private Sensor accelSensor;
    private Sensor magnetSensor;
    private Sensor stepDetectorSensor;
    private Sensor linearAccelSensor;
    private LocationManager locationManager;
    private TelephonyManager telephonyManager;

    private final float[] gravity = new float[3];
    private final float[] geomagnetic = new float[3];
    private boolean hasGravity = false;
    private boolean hasMagnet = false;

    // Стартовая точка (Киев по умолчанию до нажатия кнопки привязки)
    private double currentLat = 50.4501;
    private double currentLon = 30.5234;
    private boolean hasInitialFix = false;
    private String fixSource = "Ожидание привязки";

    // Параметры движения и компаса
    private float currentAzimuthDeg = 0f;
    private float smoothedAzimuthDeg = 0f;
    private double currentSpeedKmh = 0.0;
    private double totalDistanceM = 0.0;
    private int moveEventsCount = 0;
    private double stepLengthM = 0.75;

    private long lastMoveTimeMs = 0;
    private long lastAccelTriggerMs = 0;
    private long lastLinearTriggerMs = 0;
    private float prevAccelMag = 9.81f;

    // Состояние сотовой сети / вышек
    private String lastCellSignature = "";
    private int cellHandoverCount = 0;
    private String currentCellInfoText = "CELL: ожидание данных сети";

    private boolean mapPageLoaded = false;
    private boolean useOfflineRadar = false;

    private TextView tvCoords, tvSourceStatus, tvCellStatus, tvSpeed, tvCompass, tvDistance;
    private Button btnRefreshFix, btnToggleMode, btnResetTrack;
    private WebView mapWebView;
    private OfflineRadarView radarView;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final List<double[]> trackPoints = new ArrayList<>();

    private final LocationListener anchorLocationListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location location) {
            if (location != null) {
                applyAnchorLocation(location);
            }
        }

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {}

        @Override
        public void onProviderEnabled(String provider) {}

        @Override
        public void onProviderDisabled(String provider) {}
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        trackPoints.add(new double[]{currentLat, currentLon});
        initServices();
        buildDarkUi();
        requestNeededPermissions();
        startPeriodicLoops();
    }

    private void initServices() {
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            magnetSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
            stepDetectorSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR);
            linearAccelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
        }
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        telephonyManager = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
    }

    private void buildDarkUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#111111"));
        root.setPadding(14, 14, 14, 14);

        TextView header = new TextView(this);
        header.setText("ДАТЧИКИ + ВЫШКИ СВЯЗИ (PDR / CELL)");
        header.setTextColor(Color.parseColor("#38BDF8"));
        header.setTextSize(14f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, 2, 0, 8);
        root.addView(header);

        LinearLayout metricsRow = new LinearLayout(this);
        metricsRow.setOrientation(LinearLayout.HORIZONTAL);
        metricsRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        tvSpeed = createMetricCard(metricsRow, "СКОРОСТЬ", "0.0 км/ч", "#10B981");
        tvCompass = createMetricCard(metricsRow, "КОМПАС", "0° С", "#F59E0B");
        tvDistance = createMetricCard(metricsRow, "ПУТЬ", "0 м", "#38BDF8");
        root.addView(metricsRow);

        LinearLayout infoCard = new LinearLayout(this);
        infoCard.setOrientation(LinearLayout.VERTICAL);
        infoCard.setPadding(12, 8, 12, 8);
        GradientDrawable infoBg = new GradientDrawable();
        infoBg.setColor(Color.parseColor("#1E1E1E"));
        infoBg.setCornerRadius(18f);
        infoBg.setStroke(2, Color.parseColor("#2D2D2D"));
        infoCard.setBackground(infoBg);

        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        infoLp.setMargins(0, 8, 0, 8);
        infoCard.setLayoutParams(infoLp);

        tvCoords = new TextView(this);
        tvCoords.setText("ШИР: 50.450100  |  ДОЛГ: 30.523400");
        tvCoords.setTextColor(Color.parseColor("#F8FAFC"));
        tvCoords.setTextSize(11f);
        tvCoords.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvCoords.setGravity(Gravity.CENTER);
        infoCard.addView(tvCoords);

        tvSourceStatus = new TextView(this);
        tvSourceStatus.setText("GPS ВЫКЛЮЧЕН • АКТИВНЫ ДАТЧИКИ ДВИЖЕНИЯ");
        tvSourceStatus.setTextColor(Color.parseColor("#94A3B8"));
        tvSourceStatus.setTextSize(10f);
        tvSourceStatus.setGravity(Gravity.CENTER);
        tvSourceStatus.setPadding(0, 3, 0, 0);
        infoCard.addView(tvSourceStatus);

        tvCellStatus = new TextView(this);
        tvCellStatus.setText(currentCellInfoText);
        tvCellStatus.setTextColor(Color.parseColor("#A78BFA"));
        tvCellStatus.setTextSize(10f);
        tvCellStatus.setGravity(Gravity.CENTER);
        tvCellStatus.setPadding(0, 2, 0, 0);
        infoCard.addView(tvCellStatus);

        root.addView(infoCard);

        FrameLayout mapContainer = new FrameLayout(this);
        LinearLayout.LayoutParams mapLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
        mapLp.setMargins(0, 0, 0, 8);
        mapContainer.setLayoutParams(mapLp);

        GradientDrawable mapBorder = new GradientDrawable();
        mapBorder.setColor(Color.parseColor("#121212"));
        mapBorder.setCornerRadius(22f);
        mapBorder.setStroke(2, Color.parseColor("#334155"));
        mapContainer.setBackground(mapBorder);

        mapWebView = new WebView(this);
        mapWebView.setBackgroundColor(Color.parseColor("#121212"));
        WebSettings ws = mapWebView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        mapWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                mapPageLoaded = true;
                pushPositionToMap(true);
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                switchToOfflineRadar();
            }
        });
        mapContainer.addView(mapWebView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        radarView = new OfflineRadarView(this);
        radarView.setVisibility(View.GONE);
        mapContainer.addView(radarView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(mapContainer);

        btnRefreshFix = createOvalButton("ОБНОВИТЬ МЕСТОПОЛОЖЕНИЕ", "#1D4ED8");
        btnRefreshFix.setOnClickListener(v -> triggerOneShotLocationFix());
        root.addView(btnRefreshFix);

        LinearLayout bottomRow = new LinearLayout(this);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        btnToggleMode = createOvalButton("КАРТА / РАДАР", "#334155");
        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1Lp.setMargins(0, 0, 6, 0);
        btnToggleMode.setLayoutParams(b1Lp);
        btnToggleMode.setOnClickListener(v -> toggleMapRadarMode());
        bottomRow.addView(btnToggleMode);

        btnResetTrack = createOvalButton("СБРОС ПУТИ", "#7F1D1D");
        LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b2Lp.setMargins(6, 0, 0, 0);
        btnResetTrack.setLayoutParams(b2Lp);
        btnResetTrack.setOnClickListener(v -> resetTrack());
        bottomRow.addView(btnResetTrack);

        root.addView(bottomRow);

        TextView footer = new TextView(this);
        footer.setText("Dziuba Roman 2026");
        footer.setTextColor(Color.parseColor("#64748B"));
        footer.setTextSize(10f);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, 4, 0, 0);
        root.addView(footer);

        setContentView(root);
        loadInteractiveMapHtml();
        updateTelemetryUi();
    }

    private TextView createMetricCard(LinearLayout parent, String title, String initialVal, String accentHex) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(6, 8, 6, 8);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#1E1E1E"));
        bg.setCornerRadius(18f);
        bg.setStroke(2, Color.parseColor("#2A2A2A"));
        box.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(3, 0, 3, 0);
        box.setLayoutParams(lp);

        TextView lbl = new TextView(this);
        lbl.setText(title);
        lbl.setTextColor(Color.parseColor("#94A3B8"));
        lbl.setTextSize(9f);
        lbl.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(lbl);

        TextView val = new TextView(this);
        val.setText(initialVal);
        val.setTextColor(Color.parseColor(accentHex));
        val.setTextSize(13f);
        val.setTypeface(Typeface.DEFAULT_BOLD);
        val.setPadding(0, 2, 0, 0);
        box.addView(val);

        parent.addView(box);
        return val;
    }

    private Button createOvalButton(String text, String bgHex) {
        Button btn = new Button(this);
        btn.setText(text.toUpperCase(Locale.ROOT));
        btn.setTextColor(Color.parseColor("#F8FAFC"));
        btn.setTextSize(11f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setPadding(14, 14, 14, 14);

        GradientDrawable shape = new GradientDrawable();
        shape.setColor(Color.parseColor(bgHex));
        shape.setCornerRadius(50f);
        btn.setBackground(shape);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, 6);
        btn.setLayoutParams(lp);
        return btn;
    }

    private void requestNeededPermissions() {
        if (Build.VERSION.SDK_INT < 23) return;
        List<String> perms = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 29 &&
            checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.ACTIVITY_RECOGNITION);
        }
        if (!perms.isEmpty()) {
            requestPermissions(perms.toArray(new String[0]), PERMISSION_REQ_CODE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQ_CODE) {
            registerSensorListeners();
            pollCellTowers();
        }
    }

    private void triggerOneShotLocationFix() {
        if (locationManager == null) return;
        if (Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestNeededPermissions();
            Toast.makeText(this, "Выдайте разрешение на геолокацию", Toast.LENGTH_SHORT).show();
            return;
        }

        tvSourceStatus.setText("ПОИСК ТОЧКИ: GPS / ВЫШКИ...");
        btnRefreshFix.setEnabled(false);

        try {
            Location netLoc = locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
                    ? locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) : null;
            Location gpsLoc = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                    ? locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER) : null;

            Location best = (gpsLoc != null && netLoc != null)
                    ? (gpsLoc.getTime() >= netLoc.getTime() - 20000 ? gpsLoc : netLoc)
                    : (gpsLoc != null ? gpsLoc : netLoc);

            if (best != null) {
                applyAnchorLocation(best);
            }

            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 400, 0, anchorLocationListener);
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 400, 0, anchorLocationListener);
            }

            uiHandler.postDelayed(this::stopLocationReceivers, 8000);
        } catch (Exception e) {
            stopLocationReceivers();
            Toast.makeText(this, "Ошибка опроса: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void applyAnchorLocation(Location loc) {
        currentLat = loc.getLatitude();
        currentLon = loc.getLongitude();
        hasInitialFix = true;

        String provider = loc.getProvider();
        if (LocationManager.GPS_PROVIDER.equals(provider)) {
            fixSource = String.format(Locale.US, "GPS (±%.0fм) -> ДАТЧИКИ", loc.getAccuracy());
        } else {
            fixSource = String.format(Locale.US, "ВЫШКИ/СЕТЬ (±%.0fм) -> ДАТЧИКИ", loc.getAccuracy());
        }

        trackPoints.clear();
        trackPoints.add(new double[]{currentLat, currentLon});
        totalDistanceM = 0.0;
        moveEventsCount = 0;

        stopLocationReceivers();
        updateTelemetryUi();
        pushPositionToMap(true);
        Toast.makeText(this, "Координаты зафиксированы. GPS выключен.", Toast.LENGTH_SHORT).show();
    }

    private void stopLocationReceivers() {
        try {
            if (locationManager != null) {
                locationManager.removeUpdates(anchorLocationListener);
            }
        } catch (Exception ignored) {}
        btnRefreshFix.setEnabled(true);
        tvSourceStatus.setText(hasInitialFix ? ("БАЗА: " + fixSource) : "GPS ВЫКЛЮЧЕН • ТОЛЬКО ДАТЧИКИ");
    }

    private void registerSensorListeners() {
        if (sensorManager == null) return;
        sensorManager.unregisterListener(this);
        if (accelSensor != null) {
            sensorManager.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_GAME);
        }
        if (magnetSensor != null) {
            sensorManager.registerListener(this, magnetSensor, SensorManager.SENSOR_DELAY_GAME);
        }
        if (stepDetectorSensor != null) {
            sensorManager.registerListener(this, stepDetectorSensor, SensorManager.SENSOR_DELAY_FASTEST);
        }
        if (linearAccelSensor != null) {
            sensorManager.registerListener(this, linearAccelSensor, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        registerSensorListeners();
        pollCellTowers();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
        stopLocationReceivers();
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        int type = event.sensor.getType();
        long now = System.currentTimeMillis();

        if (type == Sensor.TYPE_ACCELEROMETER) {
            System.arraycopy(event.values, 0, gravity, 0, 3);
            hasGravity = true;
            updateCompass();

            // Детектор перемещения по акселерометру (работает даже при отсутствии аппаратного STEP_DETECTOR)
            float mag = (float) Math.sqrt(
                    event.values[0] * event.values[0] +
                    event.values[1] * event.values[1] +
                    event.values[2] * event.values[2]);
            float delta = Math.abs(mag - prevAccelMag);
            prevAccelMag = mag;

            if (delta > 1.15f && (now - lastAccelTriggerMs) > 350) {
                lastAccelTriggerMs = now;
                registerMovementStep(now, stepLengthM * 0.75);
            }
        } else if (type == Sensor.TYPE_MAGNETIC_FIELD) {
            System.arraycopy(event.values, 0, geomagnetic, 0, 3);
            hasMagnet = true;
            updateCompass();
        } else if (type == Sensor.TYPE_STEP_DETECTOR) {
            lastAccelTriggerMs = now;
            registerMovementStep(now, stepLengthM);
        } else if (type == Sensor.TYPE_LINEAR_ACCELERATION) {
            float linMag = (float) Math.sqrt(
                    event.values[0] * event.values[0] +
                    event.values[1] * event.values[1] +
                    event.values[2] * event.values[2]);
            if (linMag > 1.4f && (now - lastLinearTriggerMs) > 400 && (now - lastAccelTriggerMs) > 250) {
                lastLinearTriggerMs = now;
                registerMovementStep(now, stepLengthM * 0.65);
            }
        }
    }

    private void updateCompass() {
        if (!hasGravity || !hasMagnet) return;
        float[] R = new float[9];
        float[] I = new float[9];
        if (SensorManager.getRotationMatrix(R, I, gravity, geomagnetic)) {
            float[] ori = new float[3];
            SensorManager.getOrientation(R, ori);
            float deg = (float) Math.toDegrees(ori[0]);
            if (deg < 0f) deg += 360f;

            float diff = deg - smoothedAzimuthDeg;
            if (diff > 180f) diff -= 360f;
            if (diff < -180f) diff += 360f;
            smoothedAzimuthDeg = (smoothedAzimuthDeg + 0.2f * diff + 360f) % 360f;
            currentAzimuthDeg = smoothedAzimuthDeg;

            tvCompass.setText(String.format(Locale.US, "%.0f° %s", currentAzimuthDeg, getCardinal(currentAzimuthDeg)));
            updateMapHeadingOnly();
            if (useOfflineRadar) {
                radarView.invalidate();
            }
        }
    }

    private void registerMovementStep(long nowMs, double deltaMeters) {
        moveEventsCount++;
        if (lastMoveTimeMs > 0) {
            long dtMs = nowMs - lastMoveTimeMs;
            if (dtMs > 180 && dtMs < 4000) {
                double instSpeedKmh = (deltaMeters / (dtMs / 1000.0)) * 3.6;
                if (instSpeedKmh > 0.3 && instSpeedKmh < 35.0) {
                    currentSpeedKmh = currentSpeedKmh * 0.45 + instSpeedKmh * 0.55;
                }
            }
        }
        lastMoveTimeMs = nowMs;

        double rad = Math.toRadians(currentAzimuthDeg);
        double dNorth = deltaMeters * Math.cos(rad);
        double dEast = deltaMeters * Math.sin(rad);

        currentLat += (dNorth / EARTH_RADIUS_M) * (180.0 / Math.PI);
        currentLon += (dEast / (EARTH_RADIUS_M * Math.cos(Math.toRadians(currentLat)))) * (180.0 / Math.PI);
        totalDistanceM += deltaMeters;

        trackPoints.add(new double[]{currentLat, currentLon});
        if (trackPoints.size() > 2000) {
            trackPoints.remove(0);
        }

        updateTelemetryUi();
        pushPositionToMap(false);
        if (useOfflineRadar) {
            radarView.invalidate();
        }
    }

    // Мониторинг сотовых вышек / уровня сигнала через TelephonyManager
    private void pollCellTowers() {
        if (telephonyManager == null) return;
        if (Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        try {
            List<CellInfo> cells = telephonyManager.getAllCellInfo();
            if (cells == null || cells.isEmpty()) {
                currentCellInfoText = "ВЫШКИ: нет данных сот";
                tvCellStatus.setText(currentCellInfoText);
                return;
            }
            String netType = "CELL";
            String cellId = "?";
            int dbm = -999;

            for (CellInfo ci : cells) {
                if (!ci.isRegistered()) continue;
                if (ci instanceof CellInfoLte) {
                    CellInfoLte lte = (CellInfoLte) ci;
                    netType = "LTE";
                    cellId = String.valueOf(lte.getCellIdentity().getCi());
                    dbm = lte.getCellSignalStrength().getDbm();
                    break;
                } else if (Build.VERSION.SDK_INT >= 29 && ci instanceof CellInfoNr) {
                    CellInfoNr nr = (CellInfoNr) ci;
                    netType = "5G/NR";
                    cellId = String.valueOf(nr.getCellIdentity().getNci());
                    dbm = nr.getCellSignalStrength().getDbm();
                    break;
                } else if (ci instanceof CellInfoWcdma) {
                    CellInfoWcdma w = (CellInfoWcdma) ci;
                    netType = "3G";
                    cellId = String.valueOf(w.getCellIdentity().getCid());
                    dbm = w.getCellSignalStrength().getDbm();
                    break;
                } else if (ci instanceof CellInfoGsm) {
                    CellInfoGsm g = (CellInfoGsm) ci;
                    netType = "2G";
                    cellId = String.valueOf(g.getCellIdentity().getCid());
                    dbm = g.getCellSignalStrength().getDbm();
                    break;
                }
            }

            String sig = netType + ":" + cellId;
            if (!lastCellSignature.isEmpty() && !sig.equals(lastCellSignature)) {
                cellHandoverCount++;
            }
            lastCellSignature = sig;

            currentCellInfoText = String.format(Locale.US, "ВЫШКА %s | %d dBm | СМЕН СОТ: %d",
                    sig, dbm, cellHandoverCount);
            tvCellStatus.setText(currentCellInfoText);
        } catch (Exception ignored) {}
    }

    private void startPeriodicLoops() {
        uiHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (System.currentTimeMillis() - lastMoveTimeMs > 1600 && currentSpeedKmh > 0.05) {
                    currentSpeedKmh *= 0.55;
                    if (currentSpeedKmh < 0.2) currentSpeedKmh = 0.0;
                    tvSpeed.setText(String.format(Locale.US, "%.1f км/ч", currentSpeedKmh));
                }
                pollCellTowers();
                uiHandler.postDelayed(this, 1000);
            }
        }, 1000);
    }

    private void updateTelemetryUi() {
        tvCoords.setText(String.format(Locale.US, "ШИР: %.6f  |  ДОЛГ: %.6f", currentLat, currentLon));
        tvSpeed.setText(String.format(Locale.US, "%.1f км/ч", currentSpeedKmh));
        tvDistance.setText(String.format(Locale.US, "%.0f м (%d)", totalDistanceM, moveEventsCount));
    }

    private String getCardinal(float deg) {
        String[] dirs = {"С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ"};
        return dirs[Math.round(deg / 45f) % 8];
    }

    private void toggleMapRadarMode() {
        useOfflineRadar = !useOfflineRadar;
        if (useOfflineRadar) {
            mapWebView.setVisibility(View.GONE);
            radarView.setVisibility(View.VISIBLE);
            radarView.invalidate();
        } else {
            radarView.setVisibility(View.GONE);
            mapWebView.setVisibility(View.VISIBLE);
            pushPositionToMap(true);
        }
    }

    private void switchToOfflineRadar() {
        useOfflineRadar = true;
        mapWebView.setVisibility(View.GONE);
        radarView.setVisibility(View.VISIBLE);
        radarView.invalidate();
    }

    private void resetTrack() {
        trackPoints.clear();
        trackPoints.add(new double[]{currentLat, currentLon});
        totalDistanceM = 0.0;
        moveEventsCount = 0;
        cellHandoverCount = 0;
        currentSpeedKmh = 0.0;
        updateTelemetryUi();
        if (mapPageLoaded) {
            mapWebView.evaluateJavascript("resetTrack(" + currentLat + "," + currentLon + ");", null);
        }
        radarView.invalidate();
        Toast.makeText(this, "Путь обнулён", Toast.LENGTH_SHORT).show();
    }

    private void pushPositionToMap(boolean centerMap) {
        if (!mapPageLoaded || useOfflineRadar) return;
        String js = String.format(Locale.US, "updatePosition(%.7f, %.7f, %.1f, %b);",
                currentLat, currentLon, currentAzimuthDeg, centerMap);
        mapWebView.evaluateJavascript(js, null);
    }

    private void updateMapHeadingOnly() {
        if (!mapPageLoaded || useOfflineRadar) return;
        String js = String.format(Locale.US, "updateHeading(%.1f);", currentAzimuthDeg);
        mapWebView.evaluateJavascript(js, null);
    }

    private void loadInteractiveMapHtml() {
        String html = "<!DOCTYPE html><html><head>" +
                "<meta name='viewport' content='width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no'/>" +
                "<link rel='stylesheet' href='https://unpkg.com/leaflet@1.9.4/dist/leaflet.css'/>" +
                "<script src='https://unpkg.com/leaflet@1.9.4/dist/leaflet.js'></script>" +
                "<style>" +
                "html, body, #map { height:100%; width:100%; margin:0; padding:0; background:#121212; }" +
                ".leaflet-tile-pane { filter: invert(100%) hue-rotate(180deg) brightness(92%) contrast(90%); }" +
                ".arrow-icon { width:28px; height:28px; display:flex; align-items:center; justify-content:center; }" +
                "</style></head><body><div id='map'></div><script>" +
                "var map = L.map('map', {zoomControl: true}).setView([50.4501, 30.5234], 17);" +
                "L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {maxZoom: 19}).addTo(map);" +
                "var arrowHtml = '<div id=\"arrow\" class=\"arrow-icon\"><svg width=\"28\" height=\"28\" viewBox=\"0 0 24 24\">" +
                "<polygon points=\"12,2 21,21 12,16 3,21\" fill=\"#38BDF8\" stroke=\"#111111\" stroke-width=\"1.5\"/></svg></div>';" +
                "var icon = L.divIcon({html: arrowHtml, className: '', iconSize:[28,28], iconAnchor:[14,14]});" +
                "var marker = L.marker([50.4501, 30.5234], {icon: icon}).addTo(map);" +
                "var track = L.polyline([[50.4501, 30.5234]], {color: '#10B981', weight: 4}).addTo(map);" +
                "function updatePosition(lat, lon, deg, center) {" +
                "  var ll = [lat, lon];" +
                "  marker.setLatLng(ll);" +
                "  track.addLatLng(ll);" +
                "  updateHeading(deg);" +
                "  if (center) map.setView(ll, map.getZoom());" +
                "}" +
                "function updateHeading(deg) {" +
                "  var el = document.getElementById('arrow');" +
                "  if (el) el.style.transform = 'rotate(' + deg + 'deg)';" +
                "}" +
                "function resetTrack(lat, lon) {" +
                "  track.setLatLngs([[lat, lon]]);" +
                "  marker.setLatLng([lat, lon]);" +
                "  map.setView([lat, lon], 17);" +
                "}" +
                "</script></body></html>";

        mapWebView.loadDataWithBaseURL("https://localhost/", html, "text/html", "UTF-8", null);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    private class OfflineRadarView extends View {
        private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public OfflineRadarView(Context ctx) {
            super(ctx);
            gridPaint.setColor(Color.parseColor("#1E293B"));
            gridPaint.setStyle(Paint.Style.STROKE);
            gridPaint.setStrokeWidth(2f);

            trackPaint.setColor(Color.parseColor("#10B981"));
            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setStrokeWidth(5f);

            arrowPaint.setColor(Color.parseColor("#38BDF8"));
            arrowPaint.setStyle(Paint.Style.FILL);

            textPaint.setColor(Color.parseColor("#64748B"));
            textPaint.setTextSize(24f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawColor(Color.parseColor("#121212"));

            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float maxR = Math.min(cx, cy) - 24f;

            for (int i = 1; i <= 4; i++) {
                float r = maxR * (i / 4f);
                canvas.drawCircle(cx, cy, r, gridPaint);
                canvas.drawText((i * 25) + "м", cx + 8, cy - r + 22, textPaint);
            }
            canvas.drawLine(cx - maxR, cy, cx + maxR, cy, gridPaint);
            canvas.drawLine(cx, cy - maxR, cx, cy + maxR, gridPaint);
            canvas.drawText("С", cx - 10, cy - maxR - 6, textPaint);

            if (trackPoints.size() > 1) {
                float pxPerMeter = maxR / 100f;
                Path path = new Path();
                for (int i = 0; i < trackPoints.size(); i++) {
                    double[] pt = trackPoints.get(i);
                    double dyM = (pt[0] - currentLat) * (Math.PI / 180.0) * EARTH_RADIUS_M;
                    double dxM = (pt[1] - currentLon) * (Math.PI / 180.0) * EARTH_RADIUS_M * Math.cos(Math.toRadians(currentLat));
                    float sx = (float) (cx + dxM * pxPerMeter);
                    float sy = (float) (cy - dyM * pxPerMeter);
                    if (i == 0) path.moveTo(sx, sy);
                    else path.lineTo(sx, sy);
                }
                canvas.drawPath(path, trackPaint);
            }

            canvas.save();
            canvas.rotate(currentAzimuthDeg, cx, cy);
            Path arrow = new Path();
            arrow.moveTo(cx, cy - 26);
            arrow.lineTo(cx + 18, cy + 20);
            arrow.lineTo(cx, cy + 10);
            arrow.lineTo(cx - 18, cy + 20);
            arrow.close();
            canvas.drawPath(arrow, arrowPaint);
            canvas.restore();
        }
    }
}