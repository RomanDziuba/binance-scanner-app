package com.example.version1;

// THEME: @android:style/Theme.Material.NoActionBar

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Locale;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class MainActivity extends Activity {

    private static final String PREFS = "T154WifiPrefs";
    private final OkHttpClient httpClient = new OkHttpClient();

    private EditText ipInput;
    private EditText httpPortInput;
    private EditText pathInput;
    private EditText bodyInput;
    private EditText modbusPortInput;
    private EditText regAddrInput;
    private EditText writeValInput;
    private TextView logView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#030712"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);

        TextView title = new TextView(this);
        title.setText("Tecsystem T154 WS — Wi-Fi Controller");
        title.setTextColor(Color.parseColor("#38BDF8"));
        title.setTextSize(18f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, 16);
        root.addView(title);

        ipInput = addField(root, "IP-адрес или хост прибора", sp.getString("ip", "192.168.4.1"));
        httpPortInput = addField(root, "HTTP порт (обычно 80)", sp.getString("httpPort", "80"));
        pathInput = addField(root, "Путь запроса (например: / или /api/status)", sp.getString("path", "/"));
        bodyInput = addField(root, "Тело POST / команда (JSON или параметры)", sp.getString("body", ""));

        Button btnGet = makeBtn(root, "GET запрос (чтение состояния/страницы)", "#1D4ED8");
        btnGet.setOnClickListener(v -> sendHttpGet());

        Button btnPost = makeBtn(root, "POST запрос (отправка настроек/команды)", "#0F766E");
        btnPost.setOnClickListener(v -> sendHttpPost());

        TextView mbLabel = new TextView(this);
        mbLabel.setText("\nModbus TCP (если прибор поддерживает порт 502)");
        mbLabel.setTextColor(Color.parseColor("#94A3B8"));
        mbLabel.setTextSize(12f);
        root.addView(mbLabel);

        modbusPortInput = addField(root, "Modbus TCP порт (обычно 502)", sp.getString("mbPort", "502"));
        regAddrInput = addField(root, "Адрес регистра (0..65535)", sp.getString("regAddr", "0"));
        writeValInput = addField(root, "Значение для записи (FC06)", sp.getString("writeVal", "1"));

        Button btnReadReg = makeBtn(root, "Modbus TCP: Читать регистр (FC03)", "#5B21B6");
        btnReadReg.setOnClickListener(v -> modbusReadRegister());

        Button btnWriteReg = makeBtn(root, "Modbus TCP: Записать регистр (FC06)", "#B45309");
        btnWriteReg.setOnClickListener(v -> modbusWriteRegister());

        logView = new TextView(this);
        logView.setText("Лог подключений и ответов прибора:");
        logView.setTextColor(Color.parseColor("#E2E8F0"));
        logView.setTextSize(11f);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setPadding(12, 16, 12, 16);
        root.addView(logView);

        scroll.addView(root);
        setContentView(scroll);
    }

    private EditText addField(LinearLayout parent, String hint, String defVal) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(defVal);
        et.setTextColor(Color.parseColor("#F8FAFC"));
        et.setHintTextColor(Color.parseColor("#64748B"));
        et.setBackgroundColor(Color.parseColor("#0F172A"));
        et.setTextSize(12f);
        et.setPadding(14, 12, 14, 12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, 10);
        et.setLayoutParams(lp);
        parent.addView(et);
        return et;
    }

    private Button makeBtn(LinearLayout parent, String text, String colorHex) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(11f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackgroundColor(Color.parseColor(colorHex));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, 8);
        b.setLayoutParams(lp);
        parent.addView(b);
        return b;
    }

    private void saveInputs() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString("ip", ipInput.getText().toString().trim())
                .putString("httpPort", httpPortInput.getText().toString().trim())
                .putString("path", pathInput.getText().toString().trim())
                .putString("body", bodyInput.getText().toString())
                .putString("mbPort", modbusPortInput.getText().toString().trim())
                .putString("regAddr", regAddrInput.getText().toString().trim())
                .putString("writeVal", writeValInput.getText().toString().trim())
                .apply();
    }

    private void appendLog(final String msg) {
        runOnUiThread(() -> {
            String cur = logView.getText().toString();
            if (cur.length() > 15000) {
                cur = cur.substring(cur.length() - 15000);
            }
            logView.setText(cur + "\n" + msg);
        });
    }

    private String buildHttpUrl() {
        String ip = ipInput.getText().toString().trim();
        String port = httpPortInput.getText().toString().trim();
        String path = pathInput.getText().toString().trim();
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        if (port.isEmpty() || port.equals("80")) {
            return "http://" + ip + path;
        }
        return "http://" + ip + ":" + port + path;
    }

    private void sendHttpGet() {
        saveInputs();
        String url = buildHttpUrl();
        appendLog("-> GET " + url);
        Request req = new Request.Builder().url(url).get().build();
        httpClient.newCall(req).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                appendLog("ERR GET: " + e.getMessage());
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String respStr = response.body() != null ? response.body().string() : "";
                int code = response.code();
                response.close();
                String preview = respStr.length() > 600 ? respStr.substring(0, 600) + "..." : respStr;
                appendLog("<- HTTP " + code + ": " + preview);
            }
        });
    }

    private void sendHttpPost() {
        saveInputs();
        String url = buildHttpUrl();
        String payload = bodyInput.getText().toString();
        appendLog("-> POST " + url + " | body: " + payload);
        MediaType mt = MediaType.parse("application/json; charset=utf-8");
        RequestBody rb = RequestBody.create(mt, payload);
        Request req = new Request.Builder().url(url).post(rb).build();
        httpClient.newCall(req).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                appendLog("ERR POST: " + e.getMessage());
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String respStr = response.body() != null ? response.body().string() : "";
                int code = response.code();
                response.close();
                String preview = respStr.length() > 600 ? respStr.substring(0, 600) + "..." : respStr;
                appendLog("<- HTTP " + code + ": " + preview);
            }
        });
    }

    private void modbusReadRegister() {
        saveInputs();
        final String ip = ipInput.getText().toString().trim();
        final int port = parseIntSafe(modbusPortInput.getText().toString().trim(), 502);
        final int addr = parseIntSafe(regAddrInput.getText().toString().trim(), 0);
        final int unitId = 1;

        new Thread(() -> {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(ip, port), 3000);
                socket.setSoTimeout(3000);

                // MBAP Header (7 bytes) + PDU (FC03: 5 bytes) = 12 bytes
                byte[] frame = new byte[]{
                        0x00, 0x01, // Transaction ID
                        0x00, 0x00, // Protocol ID (0 = Modbus TCP)
                        0x00, 0x06, // Length (6 bytes following)
                        (byte) unitId,
                        0x03, // Function 03: Read Holding Registers
                        (byte) ((addr >> 8) & 0xFF),
                        (byte) (addr & 0xFF),
                        0x00, 0x01 // Quantity = 1 register
                };

                OutputStream out = socket.getOutputStream();
                out.write(frame);
                out.flush();

                InputStream in = socket.getInputStream();
                byte[] resp = new byte[256];
                int n = in.read(resp);
                if (n >= 11 && resp[7] == 0x03) {
                    int val = ((resp[9] & 0xFF) << 8) | (resp[10] & 0xFF);
                    appendLog(String.format(Locale.US, "Modbus FC03 reg[%d] = %d (0x%04X)", addr, val, val));
                } else {
                    appendLog(String.format(Locale.US, "Modbus ответ (%d байт), проверьте регистр/FC", n));
                }
            } catch (Exception e) {
                appendLog("ERR Modbus Read: " + e.getMessage());
            }
        }).start();
    }

    private void modbusWriteRegister() {
        saveInputs();
        final String ip = ipInput.getText().toString().trim();
        final int port = parseIntSafe(modbusPortInput.getText().toString().trim(), 502);
        final int addr = parseIntSafe(regAddrInput.getText().toString().trim(), 0);
        final int val = parseIntSafe(writeValInput.getText().toString().trim(), 0);
        final int unitId = 1;

        new Thread(() -> {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(ip, port), 3000);
                socket.setSoTimeout(3000);

                byte[] frame = new byte[]{
                        0x00, 0x01,
                        0x00, 0x00,
                        0x00, 0x06,
                        (byte) unitId,
                        0x06, // Function 06: Write Single Register
                        (byte) ((addr >> 8) & 0xFF),
                        (byte) (addr & 0xFF),
                        (byte) ((val >> 8) & 0xFF),
                        (byte) (val & 0xFF)
                };

                OutputStream out = socket.getOutputStream();
                out.write(frame);
                out.flush();

                InputStream in = socket.getInputStream();
                byte[] resp = new byte[256];
                int n = in.read(resp);
                appendLog(String.format(Locale.US, "Modbus FC06 write reg[%d]=%d -> read %d bytes", addr, val, n));
            } catch (Exception e) {
                appendLog("ERR Modbus Write: " + e.getMessage());
            }
        }).start();
    }

    private int parseIntSafe(String s, int defVal) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return defVal;
        }
    }
}