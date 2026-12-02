package com.snjackson.callvars;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;

public class MainActivity extends Activity implements LiveConversation.Ui {
    private static final int PICK_PHOTO = 1, MIC = 2;

    private SharedPreferences prefs;
    private FaceView face;
    private TextView status, transcript;
    private ScrollView transcriptScroll;
    private Button startButton;
    private final AiClient ai = new AiClient();
    private LiveConversation live;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("callvars", MODE_PRIVATE);
        int pad = dp(12);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(232, 232, 236));

        face = new FaceView(this);
        root.addView(face, new LinearLayout.LayoutParams(-1, 0, 3f));

        status = new TextView(this);
        status.setPadding(pad, dp(6), pad, 0);
        status.setTextColor(Color.rgb(40, 40, 48));
        status.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(status);

        transcript = new TextView(this);
        transcript.setPadding(pad, dp(4), pad, dp(4));
        transcript.setTextColor(Color.rgb(40, 40, 48));
        transcriptScroll = new ScrollView(this);
        transcriptScroll.addView(transcript);
        root.addView(transcriptScroll, new LinearLayout.LayoutParams(-1, 0, 1.2f));

        LinearLayout typeRow = new LinearLayout(this);
        typeRow.setPadding(pad, 0, pad, 0);
        EditText input = new EditText(this);
        input.setHint("Type a message, or: solve perimeter a=3 b=4");
        input.setSingleLine(true);
        typeRow.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));
        Button send = new Button(this);
        send.setText("Send");
        send.setOnClickListener(v -> {
            String t = input.getText().toString().trim();
            if (t.isEmpty()) return;
            input.setText("");
            live.typed(t);
        });
        typeRow.addView(send);
        root.addView(typeRow);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setPadding(pad, 0, pad, pad);
        buttons.setGravity(Gravity.CENTER);
        startButton = button("Start", v -> toggle());
        buttons.addView(startButton, new LinearLayout.LayoutParams(0, -2, 1f));
        buttons.addView(button("Face photo", v -> pickPhoto()), new LinearLayout.LayoutParams(0, -2, 1f));
        buttons.addView(button("Settings", v -> settings()), new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(buttons);
        setContentView(root);

        loadSettings();
        File photo = new File(getFilesDir(), "face.jpg");
        if (photo.exists()) face.setPhoto(decode(photo.getPath()));
        live = new LiveConversation(this, face, this, ai, prefs.getString("name", "Emma"));
        status("Tap Start to talk");
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private void loadSettings() {
        ai.key = prefs.getString("key", "");
        ai.chatUrl = prefs.getString("url", "https://api.openai.com/v1/chat/completions");
        ai.model = prefs.getString("model", "gpt-4o-mini");
    }

    private void toggle() {
        if (live.isRunning()) {
            live.stop();
            startButton.setText("Start");
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC);
            return;
        }
        live.setVoice(prefs.getString("voice", ""), prefs.getFloat("rate", 1.0f));
        live.start();
        startButton.setText("Stop");
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (code == MIC && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) toggle();
        else if (code == MIC) status("Microphone permission is needed to talk");
    }

    private void pickPhoto() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        startActivityForResult(Intent.createChooser(i, "Choose a face photo"), PICK_PHOTO);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_PHOTO || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        File out = new File(getFilesDir(), "face.jpg");
        try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream o = new FileOutputStream(out)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        } catch (Exception e) {
            status("Couldn't open that photo");
            return;
        }
        face.setPhoto(decode(out.getPath()));
    }

    private static Bitmap decode(String path) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / sample > 2000) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        return BitmapFactory.decodeFile(path, o);
    }

    private void settings() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);
        EditText name = field(form, "AI name", prefs.getString("name", "Emma"), false);
        EditText key = field(form, "AI API key (OpenAI-compatible)", prefs.getString("key", ""), true);
        EditText url = field(form, "Chat URL", prefs.getString("url", "https://api.openai.com/v1/chat/completions"), false);
        EditText model = field(form, "Model", prefs.getString("model", "gpt-4o-mini"), false);
        EditText rate = field(form, "Speaking speed (1.0 = normal)", String.valueOf(prefs.getFloat("rate", 1.0f)), false);
        TextView vl = new TextView(this);
        vl.setText("Voice");
        form.addView(vl);
        Spinner voice = new Spinner(this);
        ArrayList<String> voices = live.voiceNames();
        voices.add(0, "(default)");
        voice.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, voices));
        int sel = voices.indexOf(prefs.getString("voice", ""));
        if (sel > 0) voice.setSelection(sel);
        form.addView(voice);
        ScrollView sv = new ScrollView(this);
        sv.addView(form);

        new AlertDialog.Builder(this)
                .setTitle("Settings")
                .setView(sv)
                .setPositiveButton("Save", (d, w) -> {
                    float r = 1.0f;
                    try { r = Float.parseFloat(rate.getText().toString()); } catch (Exception ignored) {}
                    String v = voice.getSelectedItemPosition() > 0 ? (String) voice.getSelectedItem() : "";
                    String newName = name.getText().toString().trim().isEmpty() ? "Emma" : name.getText().toString().trim();
                    boolean renamed = !newName.equals(prefs.getString("name", "Emma"));
                    prefs.edit()
                            .putString("name", newName)
                            .putString("key", key.getText().toString().trim())
                            .putString("url", url.getText().toString().trim())
                            .putString("model", model.getText().toString().trim())
                            .putFloat("rate", r)
                            .putString("voice", v)
                            .apply();
                    loadSettings();
                    live.setVoice(v, r);
                    if (renamed) {
                        live.shutdown();
                        startButton.setText("Start");
                        live = new LiveConversation(this, face, this, ai, newName);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private EditText field(LinearLayout form, String label, String value, boolean secret) {
        TextView l = new TextView(this);
        l.setText(label);
        form.addView(l);
        EditText e = new EditText(this);
        e.setText(value);
        e.setSingleLine(true);
        if (secret) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        form.addView(e);
        return e;
    }

    @Override
    public void caption(String who, String text) {
        runOnUiThread(() -> {
            transcript.append((transcript.length() > 0 ? "\n\n" : "") + who + ": " + text);
            transcriptScroll.post(() -> transcriptScroll.fullScroll(View.FOCUS_DOWN));
        });
    }

    @Override
    public void status(String text) {
        runOnUiThread(() -> status.setText(text));
    }

    @Override
    protected void onDestroy() {
        live.shutdown();
        super.onDestroy();
    }
}
