package com.gptastra.version1;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

// THEME: @android:style/Theme.Material.NoActionBar
public class MainActivity extends Activity {

    private static final String PREFS_NAME = "Astra63BetterTokenPrefs";
    private static final int PICK_IMAGE_REQUEST = 2048;

    private static final String MODEL_ID = "gpt-6.3-astra";
    private static final String BASE_URL = "https://bettertoken.ai/v1";
    private static final int CONTEXT_WINDOW = 1050000;
    private static final int MAX_INPUT_TOKENS = 922000;
    private static final int MAX_OUTPUT_TOKENS = 128000;
    private static final int LONG_CONTEXT_THRESHOLD = 272000;

    private static final String[] PROTOCOLS = {
            "Responses (/v1/responses)",
            "Chat Completions (/v1/chat/completions)",
            "Anthropic Messages (/v1/messages)"
    };

    private static final String[] REASONING_LEVELS = {
            "low", "medium", "high", "xhigh", "max"
    };

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private OkHttpClient httpClient;

    private EditText etApiKey, etSystemPrompt, etMaxOutput, etPrompt, etOutput;
    private Spinner spProtocol, spReasoning;
    private TextView tvImageBadge, tvContextMeter, tvStatus;
    private Button btnAttachImage, btnClearImage, btnSend, btnCopy;

    private String attachedImageBase64 = null;
    private String attachedImageMime = "image/jpeg";
    private String lastRawJson = "";
    private boolean showRawJson = false;
    private volatile boolean isRequestRunning = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        httpClient = new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(180, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .build();

        buildUi();
        loadPrefs();
        updateContextMeter();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#050811"));
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(20, 24, 20, 24);

        TextView title = new TextView(this);
        title.setText("✦ GPT-6.3 ASTRA STUDIO");
        title.setTextColor(Color.parseColor("#E2E8F0"));
        title.setTextSize(22f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("BetterToken API • Responses / Chat / Anthropic • Reasoning");
        subtitle.setTextColor(Color.parseColor("#64748B"));
        subtitle.setTextSize(11.5f);
        subtitle.setPadding(0, 2, 0, 14);
        root.addView(subtitle);

        // Карточка подключения и протокола
        LinearLayout cfgCard = createCard("#0E1525", "#1E293B", 18f);
        cfgCard.setPadding(16, 16, 16, 16);

        etApiKey = createField("BetterToken API Key", true);
        cfgCard.addView(etApiKey);

        addSpacer(cfgCard, 10);
        cfgCard.addView(createLabel("Protocol"));
        spProtocol = createSpinner(PROTOCOLS);
        cfgCard.addView(spProtocol);

        LinearLayout rowParams = new LinearLayout(this);
        rowParams.setOrientation(LinearLayout.HORIZONTAL);
        rowParams.setPadding(0, 10, 0, 0);

        LinearLayout leftCol = new LinearLayout(this);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        leftCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        leftCol.addView(createLabel("Reasoning Effort"));
        spReasoning = createSpinner(REASONING_LEVELS);
        leftCol.addView(spReasoning);
        rowParams.addView(leftCol);

        addSpacerW(rowParams, 10);

        LinearLayout rightCol = new LinearLayout(this);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rightCol.addView(createLabel("Max Output (<= 128000)"));
        etMaxOutput = createField("16384", false);
        etMaxOutput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        rightCol.addView(etMaxOutput);
        rowParams.addView(rightCol);

        cfgCard.addView(rowParams);

        addSpacer(cfgCard, 10);
        etSystemPrompt = createField("System / Developer instructions (optional)", false);
        etSystemPrompt.setMinLines(2);
        etSystemPrompt.setGravity(Gravity.TOP);
        cfgCard.addView(etSystemPrompt);

        root.addView(cfgCard);
        addSpacer(root, 12);

        // Карточка запроса и вложений
        LinearLayout promptCard = createCard("#0E1525", "#1E293B", 18f);
        promptCard.setPadding(16, 16, 16, 16);

        etPrompt = createField("Enter prompt for gpt-6.3-astra...", false);
        etPrompt.setMinLines(5);
        etPrompt.setGravity(Gravity.TOP);
        etPrompt.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                updateContextMeter();
            }
        });
        promptCard.addView(etPrompt);

        tvContextMeter = new TextView(this);
        tvContextMeter.setTextColor(Color.parseColor("#38BDF8"));
        tvContextMeter.setTextSize(10.5f);
        tvContextMeter.setPadding(2, 8, 2, 10);
        promptCard.addView(tvContextMeter);

        LinearLayout imgRow = new LinearLayout(this);
        imgRow.setOrientation(LinearLayout.HORIZONTAL);

        btnAttachImage = createButton("🖼 Attach Image", "#1E293B", "#38BDF8");
        btnAttachImage.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnAttachImage.setOnClickListener(v -> pickImage());
        imgRow.addView(btnAttachImage);

        addSpacerW(imgRow, 8);

        btnClearImage = createButton("✕ Image", "#1E293B", "#94A3B8");
        btnClearImage.setEnabled(false);
        btnClearImage.setAlpha(0.5f);
        btnClearImage.setOnClickListener(v -> clearAttachedImage());
        imgRow.addView(btnClearImage);

        promptCard.addView(imgRow);

        tvImageBadge = new TextView(this);
        tvImageBadge.setText("No image attached");
        tvImageBadge.setTextColor(Color.parseColor("#64748B"));
        tvImageBadge.setTextSize(10.5f);
        tvImageBadge.setPadding(2, 6, 2, 10);
        promptCard.addView(tvImageBadge);

        btnSend = createButton("🚀 Send to gpt-6.3-astra", "#2563EB", "#FFFFFF");
        btnSend.setOnClickListener(v -> sendRequest());
        promptCard.addView(btnSend);

        root.addView(promptCard);
        addSpacer(root, 12);

        // Карточка ответа
        LinearLayout outCard = createCard("#0E1525", "#1E293B", 18f);
        outCard.setPadding(16, 16, 16, 16);

        tvStatus = new TextView(this);
        tvStatus.setText("Ready • no temp/top_p • no Pro/Ultrafast");
        tvStatus.setTextColor(Color.parseColor("#10B981"));
        tvStatus.setTextSize(11f);
        outCard.addView(tvStatus);

        addSpacer(outCard, 8);

        etOutput = createField("Model response will appear here...", false);
        etOutput.setMinLines(8);
        etOutput.setGravity(Gravity.TOP);
        etOutput.setTypeface(Typeface.MONOSPACE);
        etOutput.setTextSize(11.5f);
        outCard.addView(etOutput);

        LinearLayout outActions = new LinearLayout(this);
        outActions.setOrientation(LinearLayout.HORIZONTAL);
        outActions.setPadding(0, 10, 0, 0);

        btnCopy = createButton("📋 Copy", "#1E293B", "#E2E8F0");
        btnCopy.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnCopy.setOnClickListener(v -> copyText(etOutput.getText().toString()));
        outActions.addView(btnCopy);

        addSpacerW(outActions, 8);

        Button btnToggleRaw = createButton("{ } Raw JSON", "#1E293B", "#F59E0B");
        btnToggleRaw.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnToggleRaw.setOnClickListener(v -> {
            if (lastRawJson.isEmpty()) {
                Toast.makeText(this, "No raw JSON yet", Toast.LENGTH_SHORT).show();
                return;
            }
            showRawJson = !showRawJson;
            etOutput.setText(showRawJson ? lastRawJson : etOutput.getText().toString());
        });
        outActions.addView(btnToggleRaw);

        outCard.addView(outActions);
        root.addView(outCard);

        // Неприметная подпись создателя на английском
        TextView sig = new TextView(this);
        sig.setText("Engineered & designed • Created by Dziuba Roman 2026");
        sig.setTextColor(Color.parseColor("#243046"));
        sig.setTextSize(9.5f);
        sig.setTypeface(Typeface.create("sans-serif-light", Typeface.ITALIC));
        sig.setGravity(Gravity.CENTER);
        sig.setPadding(0, 28, 0, 6);
        root.addView(sig);

        scroll.addView(root);
        setContentView(scroll);

        AdapterView.OnItemSelectedListener prefListener = new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                savePrefs();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        };
        spProtocol.setOnItemSelectedListener(prefListener);
        spReasoning.setOnItemSelectedListener(prefListener);
    }

    private LinearLayout createCard(String bg, String stroke, float radius) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(bg));
        gd.setCornerRadius(radius);
        gd.setStroke(2, Color.parseColor(stroke));
        card.setBackground(gd);
        return card;
    }

    private TextView createLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#94A3B8"));
        tv.setTextSize(10.5f);
        tv.setPadding(2, 0, 2, 4);
        return tv;
    }

    private EditText createField(String hint, boolean password) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(Color.parseColor("#475569"));
        et.setTextColor(Color.parseColor("#F8FAFC"));
        et.setTextSize(12.5f);
        et.setPadding(14, 12, 14, 12);
        if (password) {
            et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#050811"));
        gd.setCornerRadius(12f);
        gd.setStroke(2, Color.parseColor("#1E293B"));
        et.setBackground(gd);
        return et;
    }

    private Spinner createSpinner(String[] items) {
        Spinner sp = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items);
        sp.setAdapter(adapter);
        sp.setBackgroundColor(Color.parseColor("#1E293B"));
        return sp;
    }

    private Button createButton(String text, String bg, String fg) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.parseColor(fg));
        b.setTextSize(12f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(bg));
        gd.setCornerRadius(24f);
        b.setBackground(gd);
        b.setPadding(16, 12, 16, 12);
        return b;
    }

    private void addSpacer(LinearLayout parent, int dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (dp * getResources().getDisplayMetrics().density)));
        parent.addView(v);
    }

    private void addSpacerW(LinearLayout parent, int dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams((int) (dp * getResources().getDisplayMetrics().density), 1));
        parent.addView(v);
    }

    private void loadPrefs() {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        etApiKey.setText(sp.getString("api_key", ""));
        etSystemPrompt.setText(sp.getString("sys_prompt", ""));
        etMaxOutput.setText(String.valueOf(sp.getInt("max_out", 16384)));
        spProtocol.setSelection(sp.getInt("proto_idx", 0));
        spReasoning.setSelection(sp.getInt("reason_idx", 2));
    }

    private void savePrefs() {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        int maxOut = parseMaxOutput();
        sp.edit()
                .putString("api_key", etApiKey.getText().toString().trim())
                .putString("sys_prompt", etSystemPrompt.getText().toString())
                .putInt("max_out", maxOut)
                .putInt("proto_idx", spProtocol.getSelectedItemPosition())
                .putInt("reason_idx", spReasoning.getSelectedItemPosition())
                .apply();
    }

    private int parseMaxOutput() {
        try {
            int v = Integer.parseInt(etMaxOutput.getText().toString().trim());
            if (v < 1) return 1024;
            return Math.min(v, MAX_OUTPUT_TOKENS);
        } catch (Exception e) {
            return 16384;
        }
    }

    private void updateContextMeter() {
        String sys = etSystemPrompt != null ? etSystemPrompt.getText().toString() : "";
        String usr = etPrompt != null ? etPrompt.getText().toString() : "";
        int estTokens = (sys.length() + usr.length()) / 4 + (attachedImageBase64 != null ? 1200 : 0);
        boolean longCtx = estTokens > LONG_CONTEXT_THRESHOLD;
        String tier = longCtx ? "LONG CTX (x2 in/cache, x1.5 out)" : "Standard tier";
        tvContextMeter.setText("~" + estTokens + " est. tokens / " + MAX_INPUT_TOKENS + " max in (ctx " + CONTEXT_WINDOW + ") • " + tier);
        tvContextMeter.setTextColor(Color.parseColor(longCtx ? "#F59E0B" : "#38BDF8"));
    }

    private void pickImage() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(i, "Select image"), PICK_IMAGE_REQUEST);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_IMAGE_REQUEST && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                ContentResolver cr = getContentResolver();
                String mime = cr.getType(uri);
                if (mime == null || !mime.startsWith("image/")) mime = "image/jpeg";
                InputStream is = cr.openInputStream(uri);
                Bitmap bmp = BitmapFactory.decodeStream(is);
                if (is != null) is.close();
                if (bmp == null) {
                    Toast.makeText(this, "Cannot decode image", Toast.LENGTH_SHORT).show();
                    return;
                }
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                Bitmap.CompressFormat fmt = mime.contains("png") ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG;
                bmp.compress(fmt, 85, baos);
                attachedImageBase64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
                attachedImageMime = (fmt == Bitmap.CompressFormat.PNG) ? "image/png" : "image/jpeg";
                tvImageBadge.setText("Attached: " + attachedImageMime + " (" + (baos.size() / 1024) + " KB)");
                btnClearImage.setEnabled(true);
                btnClearImage.setAlpha(1f);
                updateContextMeter();
            } catch (Exception e) {
                Toast.makeText(this, "Image error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void clearAttachedImage() {
        attachedImageBase64 = null;
        tvImageBadge.setText("No image attached");
        btnClearImage.setEnabled(false);
        btnClearImage.setAlpha(0.5f);
        updateContextMeter();
    }

    private void sendRequest() {
        if (isRequestRunning) return;
        String apiKey = etApiKey.getText().toString().trim();
        String prompt = etPrompt.getText().toString().trim();
        if (apiKey.isEmpty()) {
            Toast.makeText(this, "Enter BetterToken API Key", Toast.LENGTH_SHORT).show();
            return;
        }
        if (prompt.isEmpty() && attachedImageBase64 == null) {
            Toast.makeText(this, "Enter prompt or attach an image", Toast.LENGTH_SHORT).show();
            return;
        }

        savePrefs();
        int protoIdx = spProtocol.getSelectedItemPosition();
        String reasoning = REASONING_LEVELS[spReasoning.getSelectedItemPosition()];
        int maxOut = parseMaxOutput();
        String sysPrompt = etSystemPrompt.getText().toString().trim();

        isRequestRunning = true;
        btnSend.setEnabled(false);
        tvStatus.setText("Calling " + MODEL_ID + " (" + reasoning + ")...");
        tvStatus.setTextColor(Color.parseColor("#38BDF8"));

        try {
            Request req = buildProtocolRequest(protoIdx, apiKey, sysPrompt, prompt, reasoning, maxOut);
            httpClient.newCall(req).enqueue(new Callback() {
                @Override
                public void onFailure(Call call, IOException e) {
                    uiHandler.post(() -> finishError("Network error: " + e.getMessage()));
                }

                @Override
                public void onResponse(Call call, Response response) throws IOException {
                    final int code = response.code();
                    final String bodyStr = response.body() != null ? response.body().string() : "";
                    lastRawJson = bodyStr;
                    uiHandler.post(() -> {
                        isRequestRunning = false;
                        btnSend.setEnabled(true);
                        if (code < 200 || code >= 300) {
                            tvStatus.setText("HTTP " + code);
                            tvStatus.setTextColor(Color.parseColor("#EF4444"));
                            etOutput.setText(bodyStr);
                            return;
                        }
                        String parsed = parseProtocolResponse(protoIdx, bodyStr);
                        showRawJson = false;
                        etOutput.setText(parsed);
                        tvStatus.setText("OK (" + MODEL_ID + " • " + reasoning + ")");
                        tvStatus.setTextColor(Color.parseColor("#10B981"));
                    });
                }
            });
        } catch (Exception e) {
            finishError("Build request error: " + e.getMessage());
        }
    }

    private Request buildProtocolRequest(int protoIdx, String apiKey, String sysPrompt,
                                         String userPrompt, String reasoning, int maxOut) throws Exception {
        MediaType jsonMt = MediaType.parse("application/json; charset=utf-8");
        JSONObject payload = new JSONObject();
        payload.put("model", MODEL_ID);

        if (protoIdx == 0) {
            // Responses API: POST /v1/responses
            if (!TextUtils.isEmpty(sysPrompt)) {
                payload.put("instructions", sysPrompt);
            }
            JSONArray inputArr = new JSONArray();
            JSONObject msg = new JSONObject();
            msg.put("role", "user");
            JSONArray content = new JSONArray();
            if (!TextUtils.isEmpty(userPrompt)) {
                content.put(new JSONObject().put("type", "input_text").put("text", userPrompt));
            }
            if (attachedImageBase64 != null) {
                String dataUrl = "data:" + attachedImageMime + ";base64," + attachedImageBase64;
                content.put(new JSONObject().put("type", "input_image").put("image_url", dataUrl));
            }
            msg.put("content", content);
            inputArr.put(msg);
            payload.put("input", inputArr);
            payload.put("max_output_tokens", maxOut);
            payload.put("reasoning", new JSONObject().put("effort", reasoning));

            return new Request.Builder()
                    .url(BASE_URL + "/responses")
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .post(RequestBody.create(jsonMt, payload.toString()))
                    .build();
        } else if (protoIdx == 1) {
            // Chat Completions API: POST /v1/chat/completions
            JSONArray messages = new JSONArray();
            if (!TextUtils.isEmpty(sysPrompt)) {
                messages.put(new JSONObject().put("role", "developer").put("content", sysPrompt));
            }
            JSONArray content = new JSONArray();
            if (!TextUtils.isEmpty(userPrompt)) {
                content.put(new JSONObject().put("type", "text").put("text", userPrompt));
            }
            if (attachedImageBase64 != null) {
                String dataUrl = "data:" + attachedImageMime + ";base64," + attachedImageBase64;
                content.put(new JSONObject()
                        .put("type", "image_url")
                        .put("image_url", new JSONObject().put("url", dataUrl)));
            }
            messages.put(new JSONObject().put("role", "user").put("content", content));
            payload.put("messages", messages);
            payload.put("max_completion_tokens", maxOut);
            payload.put("reasoning_effort", reasoning);

            return new Request.Builder()
                    .url(BASE_URL + "/chat/completions")
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .post(RequestBody.create(jsonMt, payload.toString()))
                    .build();
        } else {
            // Anthropic Messages API: POST /v1/messages
            if (!TextUtils.isEmpty(sysPrompt)) {
                payload.put("system", sysPrompt);
            }
            JSONArray content = new JSONArray();
            if (attachedImageBase64 != null) {
                JSONObject imgSrc = new JSONObject()
                        .put("type", "base64")
                        .put("media_type", attachedImageMime)
                        .put("data", attachedImageBase64);
                content.put(new JSONObject().put("type", "image").put("source", imgSrc));
            }
            if (!TextUtils.isEmpty(userPrompt)) {
                content.put(new JSONObject().put("type", "text").put("text", userPrompt));
            }
            payload.put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", content)));
            payload.put("max_tokens", maxOut);
            payload.put("thinking", new JSONObject().put("type", "enabled").put("budget_tokens", Math.min(maxOut, 32000)));

            return new Request.Builder()
                    .url(BASE_URL + "/messages")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", "2023-06-01")
                    .header("Content-Type", "application/json")
                    .post(RequestBody.create(jsonMt, payload.toString()))
                    .build();
        }
    }

    private String parseProtocolResponse(int protoIdx, String bodyStr) {
        try {
            JSONObject json = new JSONObject(bodyStr);
            if (json.has("output_text")) {
                return json.optString("output_text", "");
            }
            StringBuilder sb = new StringBuilder();
            if (protoIdx == 0) {
                JSONArray output = json.optJSONArray("output");
                if (output != null) {
                    for (int i = 0; i < output.length(); i++) {
                        JSONObject item = output.optJSONObject(i);
                        if (item == null) continue;
                        JSONArray content = item.optJSONArray("content");
                        if (content != null) {
                            for (int j = 0; j < content.length(); j++) {
                                JSONObject c = content.optJSONObject(j);
                                if (c != null && c.has("text")) {
                                    sb.append(c.optString("text", ""));
                                }
                            }
                        }
                    }
                }
            } else if (protoIdx == 1) {
                JSONArray choices = json.optJSONArray("choices");
                if (choices != null && choices.length() > 0) {
                    JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
                    if (msg != null) sb.append(msg.optString("content", ""));
                }
            } else {
                JSONArray content = json.optJSONArray("content");
                if (content != null) {
                    for (int i = 0; i < content.length(); i++) {
                        JSONObject c = content.optJSONObject(i);
                        if (c != null && "text".equals(c.optString("type", ""))) {
                            sb.append(c.optString("text", ""));
                        }
                    }
                }
            }
            String out = sb.toString().trim();
            return out.isEmpty() ? bodyStr : out;
        } catch (Exception e) {
            return bodyStr;
        }
    }

    private void finishError(String msg) {
        isRequestRunning = false;
        btnSend.setEnabled(true);
        tvStatus.setText(msg);
        tvStatus.setTextColor(Color.parseColor("#EF4444"));
    }

    private void copyText(String text) {
        if (TextUtils.isEmpty(text)) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Astra63Response", text));
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
        }
    }
}