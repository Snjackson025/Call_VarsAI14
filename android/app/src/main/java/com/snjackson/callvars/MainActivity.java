package com.snjackson.callvars;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** A FaceTime-style call with the AI: its face full screen, you in the corner, captions, and controls. */
public class MainActivity extends Activity implements LiveConversation.Ui, LiveConversation.Avatar, Tools.CodeSink {
    private static final int PICK_PHOTO = 1, PERMS = 2, CLIP_LISTEN = 3, CLIP_TALK = 4;

    private SharedPreferences prefs;
    private FaceView photoFace;
    private FaceVideoView videoFace;
    private boolean useVideo;
    private SelfView self;
    private TextView nameLabel, status, caption, youSaid;
    private LinearLayout typeRow;
    private FrameLayout codePanel;
    private TextView codeText, codeTitle;
    private Button callButton;
    private final AiClient ai = new AiClient();
    private Tools tools;
    private Brain brain;
    private int callStartIndex;
    private final java.util.concurrent.ExecutorService learner = java.util.concurrent.Executors.newSingleThreadExecutor();
    private LiveConversation live;
    private final StringBuilder transcript = new StringBuilder();

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.BLACK);
        prefs = getSharedPreferences("callvars", MODE_PRIVATE);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        photoFace = new FaceView(this);
        root.addView(photoFace, new FrameLayout.LayoutParams(-1, -1));
        videoFace = new FaceVideoView(this);
        root.addView(videoFace, new FrameLayout.LayoutParams(-1, -1));

        // Top bar: name and status.
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(dp(18), dp(14), dp(18), dp(24));
        top.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xAA000000, 0x00000000}));
        nameLabel = text(22, true);
        status = text(14, false);
        status.setAlpha(0.85f);
        top.addView(nameLabel);
        top.addView(status);
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // You, in the corner.
        self = new SelfView(this);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(dp(104), dp(150), Gravity.TOP | Gravity.END);
        sp.setMargins(0, dp(84), dp(14), 0);
        root.addView(self, sp);
        self.setElevation(dp(6));

        // Bottom: captions, typing row, controls.
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setGravity(Gravity.CENTER_HORIZONTAL);
        bottom.setPadding(dp(16), dp(40), dp(16), dp(18));
        bottom.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xCC000000, 0x00000000}));

        youSaid = text(14, false);
        youSaid.setGravity(Gravity.CENTER);
        youSaid.setAlpha(0.8f);
        bottom.addView(youSaid);

        caption = text(25, true);
        caption.setGravity(Gravity.CENTER);
        caption.setAllCaps(true);
        caption.setShadowLayer(dp(4), 0, dp(1), Color.BLACK);
        caption.setPadding(0, dp(6), 0, dp(14));
        bottom.addView(caption);

        typeRow = new LinearLayout(this);
        typeRow.setVisibility(View.GONE);
        EditText input = new EditText(this);
        input.setHint("Message " + prefs.getString("name", "Emma"));
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(0x99FFFFFF);
        input.setSingleLine(true);
        typeRow.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));
        Button send = pill("Send", 0xFF2D7FF9);
        send.setOnClickListener(v -> {
            String t = input.getText().toString().trim();
            if (t.isEmpty()) return;
            input.setText("");
            live.typed(t);
        });
        typeRow.addView(send);
        bottom.addView(typeRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        controls.setPadding(0, dp(8), 0, 0);
        controls.addView(round("Aa", 0x55FFFFFF, v -> typeRow.setVisibility(typeRow.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE)));
        controls.addView(round("Face", 0x55FFFFFF, v -> faceMenu()));
        callButton = round("Call", 0xFF34C759, v -> toggle());
        controls.addView(callButton);
        controls.addView(round("Brain", 0x55FFFFFF, v -> brainDialog()));
        controls.addView(round("Set", 0x55FFFFFF, v -> settings()));
        bottom.addView(controls);
        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        // Code panel, shown when the AI writes code.
        codePanel = new FrameLayout(this);
        codePanel.setVisibility(View.GONE);
        codePanel.setBackgroundColor(0xF0101418);
        LinearLayout cp = new LinearLayout(this);
        cp.setOrientation(LinearLayout.VERTICAL);
        cp.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        codeTitle = text(16, true);
        head.addView(codeTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        Button copy = pill("Copy", 0xFF2D7FF9);
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("code", codeText.getText()));
            status("Code copied");
        });
        head.addView(copy);
        Button close = pill("Close", 0xFF555555);
        close.setOnClickListener(v -> codePanel.setVisibility(View.GONE));
        head.addView(close);
        cp.addView(head);
        codeText = new TextView(this);
        codeText.setTypeface(Typeface.MONOSPACE);
        codeText.setTextColor(0xFFE6EDF3);
        codeText.setTextSize(12);
        codeText.setTextIsSelectable(true);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.addView(codeText);
        ScrollView vs = new ScrollView(this);
        vs.addView(hs);
        cp.addView(vs, new LinearLayout.LayoutParams(-1, 0, 1f));
        codePanel.addView(cp);
        FrameLayout.LayoutParams cpp = new FrameLayout.LayoutParams(-1, -1);
        cpp.setMargins(dp(10), dp(80), dp(10), dp(200));
        root.addView(codePanel, cpp);

        setContentView(root);

        tools = new Tools(this, prefs, this);
        brain = new Brain(this);
        tools.brain = brain;
        ai.tools = tools;
        ai.brain = brain;
        ai.notice = name -> status(toolStatus(name));
        loadSettings();
        loadFace();
        newConversation();
        status("Tap Call to start");
        learnGitHub(false);
    }

    private void learnGitHub(boolean force) {
        if (prefs.getString("github_token", "").trim().isEmpty()) {
            if (force) status("Add a GitHub token in Set first");
            return;
        }
        if (!force && !brain.githubStale()) return;
        if (force) status("Learning from GitHub...");
        learner.execute(() -> {
            String r = brain.learnFromGitHub(tools);
            if (force) status(r);
        });
    }

    private void brainDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);
        TextView hint = new TextView(this);
        hint.setText("What " + prefs.getString("name", "Emma") + " remembers about you, one fact per line. Edit, add or delete lines. "
                + "She also learns from every call, and from your GitHub when a token is set.");
        form.addView(hint);
        EditText facts = new EditText(this);
        facts.setText(String.join("\n", brain.facts()));
        facts.setMinLines(6);
        facts.setGravity(Gravity.TOP);
        facts.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        form.addView(facts);
        TextView gh = new TextView(this);
        String g = brain.githubSummary();
        gh.setText(g.isEmpty() ? "GitHub: not learned yet." : "GitHub: knows " + g.split("\n").length + " repos.");
        gh.setPadding(0, dp(8), 0, 0);
        form.addView(gh);
        ScrollView sv = new ScrollView(this);
        sv.addView(form);
        new AlertDialog.Builder(this)
                .setTitle("Brain")
                .setView(sv)
                .setPositiveButton("Save", (d, w) -> {
                    brain.replaceFacts(java.util.Arrays.asList(facts.getText().toString().split("\n")));
                    status("Memory saved");
                })
                .setNeutralButton("Learn GitHub", (d, w) -> learnGitHub(true))
                .setNegativeButton("Conversation", (d, w) -> showTranscript())
                .show();
    }

    private void newConversation() {
        String name = prefs.getString("name", "Emma");
        nameLabel.setText(name);
        live = new LiveConversation(this, this, this, ai, name);
    }

    private static String toolStatus(String tool) {
        switch (tool) {
            case "get_weather": return "Checking the weather...";
            case "list_calendar_events": case "create_calendar_event": return "Looking at your calendar...";
            case "list_emails": case "send_email": return "Checking your email...";
            case "github": return "On GitHub...";
            case "show_code": return "Writing code...";
            case "call_vars_solve": return "Solving with Call_Vars...";
            default: return "Working...";
        }
    }

    // ---------- Small UI helpers ----------

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private TextView text(int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setTextColor(Color.WHITE);
        t.setTextSize(sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button pill(String label, int color) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(20));
        b.setBackground(g);
        b.setPadding(dp(14), 0, dp(14), 0);
        return b;
    }

    private Button round(String label, int color, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(13);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        b.setBackground(g);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(58), dp(58));
        p.setMargins(dp(6), 0, dp(6), 0);
        b.setLayoutParams(p);
        return b;
    }

    private void setRoundColor(Button b, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        b.setBackground(g);
    }

    // ---------- Settings ----------

    private void loadSettings() {
        ai.key = prefs.getString("key", "");
        ai.chatUrl = prefs.getString("url", "https://api.openai.com/v1/chat/completions");
        ai.model = prefs.getString("model", "gpt-4o-mini");
    }

    private void settings() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);
        EditText name = field(form, "AI name", prefs.getString("name", "Emma"), false);
        EditText key = field(form, "AI API key (OpenAI-compatible, needed for skills)", prefs.getString("key", ""), true);
        EditText url = field(form, "Chat URL", prefs.getString("url", "https://api.openai.com/v1/chat/completions"), false);
        EditText model = field(form, "Model", prefs.getString("model", "gpt-4o-mini"), false);
        EditText gh = field(form, "GitHub token (for GitHub skills)", prefs.getString("github_token", ""), true);
        EditText mailUser = field(form, "Email address", prefs.getString("mail_user", ""), false);
        EditText mailPass = field(form, "Email app password (Gmail: Google Account > Security > App passwords)", prefs.getString("mail_pass", ""), true);
        EditText mailHost = field(form, "Email provider domain", prefs.getString("mail_host", "gmail.com"), false);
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
                            .putString("github_token", gh.getText().toString().trim())
                            .putString("mail_user", mailUser.getText().toString().trim())
                            .putString("mail_pass", mailPass.getText().toString().trim())
                            .putString("mail_host", mailHost.getText().toString().trim().isEmpty() ? "gmail.com" : mailHost.getText().toString().trim())
                            .putFloat("rate", r)
                            .putString("voice", v)
                            .apply();
                    loadSettings();
                    learnGitHub(false);
                    live.setVoice(v, r);
                    if (renamed) {
                        live.shutdown();
                        setRoundColor(callButton, 0xFF34C759);
                        callButton.setText("Call");
                        newConversation();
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

    // ---------- Call ----------

    private void toggle() {
        if (live.isRunning()) {
            live.stop();
            String thisCall = transcript.substring(Math.min(callStartIndex, transcript.length()));
            learner.execute(() -> brain.learnFromCall(ai, thisCall));
            self.stop();
            caption.setText("");
            setRoundColor(callButton, 0xFF34C759);
            callButton.setText("Call");
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            List<String> want = new ArrayList<>();
            for (String p : new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA,
                    Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.READ_CALENDAR,
                    Manifest.permission.WRITE_CALENDAR})
                if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) want.add(p);
            requestPermissions(want.toArray(new String[0]), PERMS);
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) self.start();
        live.setVoice(prefs.getString("voice", ""), prefs.getFloat("rate", 1.0f));
        callStartIndex = transcript.length();
        live.start();
        setRoundColor(callButton, 0xFFFF3B30);
        callButton.setText("End");
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (code != PERMS) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) toggle();
        else status("The microphone is needed to talk");
    }

    // ---------- Face ----------

    private File clip(String name) { return new File(getFilesDir(), name); }

    private void loadFace() {
        useVideo = videoFace.load(clip("listen.mp4"), clip("talk.mp4"));
        videoFace.setVisibility(useVideo ? View.VISIBLE : View.GONE);
        photoFace.setVisibility(useVideo ? View.GONE : View.VISIBLE);
        File photo = clip("face.jpg");
        if (!useVideo && photo.exists()) photoFace.setPhoto(decode(photo.getPath()));
    }

    private void faceMenu() {
        String[] items = {
                "Record listening clip (10 sec: look at the camera, relaxed, nod a little, blink, mouth closed)",
                "Record talking clip (10 sec: talk naturally to the camera about anything)",
                "Use a photo instead",
                "Remove video face"};
        new AlertDialog.Builder(this).setTitle("Live face").setItems(items, (d, which) -> {
            if (which == 0) recordClip(CLIP_LISTEN);
            else if (which == 1) recordClip(CLIP_TALK);
            else if (which == 2) {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.setType("image/*");
                startActivityForResult(Intent.createChooser(i, "Choose a face photo"), PICK_PHOTO);
            } else {
                clip("listen.mp4").delete();
                clip("talk.mp4").delete();
                loadFace();
            }
        }).show();
    }

    private void recordClip(int which) {
        Intent capture = new Intent(MediaStore.ACTION_VIDEO_CAPTURE);
        capture.putExtra(MediaStore.EXTRA_DURATION_LIMIT, 10);
        capture.putExtra(MediaStore.EXTRA_VIDEO_QUALITY, 1);
        capture.putExtra("android.intent.extras.CAMERA_FACING", 1);
        capture.putExtra("android.intent.extras.LENS_FACING_FRONT", 1);
        capture.putExtra("android.intent.extra.USE_FRONT_CAMERA", true);
        Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
        pick.setType("video/*");
        Intent chooser = Intent.createChooser(pick, which == CLIP_LISTEN ? "Listening clip" : "Talking clip");
        chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{capture});
        try {
            startActivityForResult(chooser, which);
        } catch (Exception e) {
            status("No camera app found");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        String target = request == PICK_PHOTO ? "face.jpg" : request == CLIP_LISTEN ? "listen.mp4" : request == CLIP_TALK ? "talk.mp4" : null;
        if (target == null) return;
        if (!copy(data.getData(), clip(target))) { status("Couldn't open that file"); return; }
        if (request == PICK_PHOTO) {
            clip("listen.mp4").delete();
            clip("talk.mp4").delete();
        }
        loadFace();
        if (request == CLIP_LISTEN && !clip("talk.mp4").exists()) status("Nice. Now record the talking clip from Face");
        else status("Face updated");
    }

    private boolean copy(Uri uri, File out) {
        try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream o = new FileOutputStream(out)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return true;
        } catch (Exception e) {
            return false;
        }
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

    // ---------- Avatar (drives whichever face is showing) ----------

    @Override public void setMood(int mood) {
        photoFace.setMood(mood);
        if (!live.isRunning()) return;
        status(mood == FaceView.LISTENING ? "Listening" : mood == FaceView.THINKING ? "Thinking..."
                : mood == FaceView.SPEAKING ? "Speaking" : "");
    }

    @Override public void nod() { photoFace.nod(); }

    @Override public void setTalking(boolean talking) {
        runOnUiThread(() -> {
            photoFace.setTalking(talking);
            if (useVideo) videoFace.setTalking(talking);
        });
    }

    @Override public void setWord(String word) { photoFace.setWord(word); }

    // ---------- Ui ----------

    @Override
    public void caption(String who, String text) {
        runOnUiThread(() -> {
            transcript.append(transcript.length() > 0 ? "\n\n" : "").append(who).append(": ").append(text);
            if ("You".equals(who)) {
                youSaid.setText(text);
                youSaid.removeCallbacks(clearYou);
                youSaid.postDelayed(clearYou, 5000);
            }
        });
    }

    private final Runnable clearYou = () -> youSaid.setText("");

    @Override
    public void liveCaption(String text) {
        runOnUiThread(() -> caption.setText(text));
    }

    @Override
    public void status(String text) {
        runOnUiThread(() -> status.setText(text));
    }

    @Override
    public void showCode(String filename, String language, String code) {
        runOnUiThread(() -> {
            codeTitle.setText(filename);
            codeText.setText(code);
            codePanel.setVisibility(View.VISIBLE);
        });
    }

    private void showTranscript() {
        TextView t = new TextView(this);
        t.setPadding(dp(20), dp(10), dp(20), dp(10));
        t.setTextIsSelectable(true);
        t.setText(transcript.length() == 0 ? "Nothing yet." : transcript);
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        new AlertDialog.Builder(this).setTitle("Conversation").setView(sv).setPositiveButton("Close", null).show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        self.stop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (live != null && live.isRunning() && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
            self.start();
    }

    @Override
    protected void onDestroy() {
        live.shutdown();
        videoFace.release();
        super.onDestroy();
    }
}
