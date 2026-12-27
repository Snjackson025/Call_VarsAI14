package com.snjackson.callvars;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.Context;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Autonomous visible in-app Browser Agent:
 * - Drives a live WebView on screen with an Agent HUD banner, Pause/Take Over & Resume controls,
 *   Desktop/Mobile UA toggle, and contextual Save-Token quick-bar (e.g., HubSpot Private App token).
 * - Exposes synchronous-from-worker-thread DOM automation (open, inspect, click by index/text/CSS,
 *   React/SPA-compatible native value typing, scroll, back, pauseForUser) with strict timeouts.
 * - Detects login/password/CAPTCHA/2FA checkpoints cleanly so the user can step in and resume.
 */
final class AgentBrowser {
    static final String DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private final Activity a;
    private final ActionApproval approval;
    private final RealBusinessConnectors biz;

    private Dialog dlg;
    private WebView web;
    private EditText urlBox;
    private ProgressBar progress;
    private TextView bannerText;
    private LinearLayout bannerRow;
    private LinearLayout tokenBar;
    private TextView tokenBarLabel;
    private Button tokenBarBtn;
    private volatile String captureKind = "hubspot"; // hubspot | stream | apikey | autofetch
    private volatile String autoFetchName = "";
    private Runnable autoFetchScan, autoFetchClip, autoFetchPageUrl;
    private LinearLayout autoFetchBar;
    private LinearLayout pilotRow, pilotRow2;
    private Button youDoItBtn;
    private int textZoom = 115;
    AutonomousBrowserRunner runner;
    ConnectionAutoFetch autoFetchRef;
    interface InfoListener { void onInfo(String text); }
    private volatile InfoListener infoListener;

    void setAutoFetch(String providerId, String providerName, Runnable scan, Runnable clip, Runnable pageUrl) {
        autoFetchPageUrl = pageUrl;
        captureKind = "autofetch";
        captureId = providerId == null ? "" : providerId;
        autoFetchName = providerName == null ? "provider" : providerName;
        autoFetchScan = scan;
        autoFetchClip = clip;
        a.runOnUiThread(this::updateAutoFetchBar);
    }

    /** v4.9.4: switch the Auto-Fetch provider label when the current website belongs to another provider. */
    void updateAutoFetchProvider(String providerId, String providerName) {
        captureId = providerId == null ? "" : providerId;
        autoFetchName = providerName == null ? "provider" : providerName;
        a.runOnUiThread(() -> {
            if ("autofetch".equals(captureKind)) setBanner("\uD83E\uDD16 Auto-Fetch: " + autoFetchName + " \u2014 scanning this page for keys", 0xFF2D7FF9);
        });
    }

    String autoFetchProviderId() { return "autofetch".equals(captureKind) ? captureId : ""; }

    void setAutoFetchStatus(String msg) {
        a.runOnUiThread(() -> {
            if ("autofetch".equals(captureKind)) setBanner("\uD83E\uDD16 Auto-Fetch: " + msg, msg.startsWith("\u2705") ? 0xFF34C759 : 0xFF2D7FF9);
        });
    }

    private void updateAutoFetchBar() {
        if (autoFetchBar == null) return;
        autoFetchBar.setVisibility("autofetch".equals(captureKind) ? View.VISIBLE : View.GONE);
    }

    /** Visible page text plus all input/textarea/code values, for Auto-Fetch key scanning. */
    String pageTextForCapture() {
        if (!isOpen()) return "";
        String js = "(function(){var t=(document.body&&document.body.innerText)||'';"
                + "var v=[];var els=document.querySelectorAll('input,textarea,code,pre,[data-clipboard-text]');"
                + "for(var i=0;i<els.length;i++){var e=els[i];if((e.getAttribute('type')||'').toLowerCase()==='password')continue;"
                + "var x=e.value||e.getAttribute('data-clipboard-text')||e.innerText||'';if(x)v.push(x);}"
                + "return t+'\\n'+v.join('\\n');})();";
        return evalJsSync(js, 6);
    }
    private volatile String captureId = "";
    private volatile String captureName = "";
    private volatile String captureExtra = "";
    private Button pauseResumeBtn;
    private Button uaBtn;

    private volatile boolean desktopMode = false;
    private volatile boolean userPaused = false;
    private volatile boolean pageLoading = false;
    private volatile String currentUrl = "";
    private volatile String currentTitle = "";
    private volatile CountDownLatch loadLatch;

    AgentBrowser(Activity a, ActionApproval approval, RealBusinessConnectors biz) {
        this.a = a;
        this.approval = approval;
        this.biz = biz;
    }

    boolean isOpen() { return dlg != null && dlg.isShowing(); }
    boolean isUserPaused() { return userPaused; }
    String currentUrl() { return currentUrl; }

    void setStreamCaptureContext(String platformId, String platformName, String defaultUrl) {
        captureKind = "stream";
        captureId = platformId == null ? "" : platformId;
        captureName = platformName == null ? "Live Stream" : platformName;
        captureExtra = defaultUrl == null ? "" : defaultUrl;
        useDesktopForLive();
    }

    /** v4.9.10: live dashboards only show RTMP Server URL + Stream Key in desktop view. */
    void useDesktopForLive() {
        desktopMode = true;
        a.runOnUiThread(() -> {
            if (web != null) web.getSettings().setUserAgentString(DESKTOP_UA);
            if (uaBtn != null) uaBtn.setText("Desktop");
        });
    }

    private String clipText() {
        try {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return "";
            ClipData cd = cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return "";
            CharSequence t = cd.getItemAt(0).coerceToText(a);
            return t == null ? "" : t.toString();
        } catch (Exception e) { return ""; }
    }

    private String detectedUrl = "", detectedKey = "";

    /** Scans the page DOM and the clipboard, shows what was found on the stream bar. */
    void scanStreamCapture() {
        if (!"stream".equals(captureKind) || captureId.isEmpty() || !isOpen()) return;
        String page = pageTextForCapture();
        StreamCapture.Found f = StreamCapture.parse(page);
        StreamCapture.Found c = StreamCapture.parse(clipText());
        if (f.url.isEmpty()) f.url = c.url;
        if (f.key.isEmpty()) f.key = c.key;
        if (!f.url.isEmpty()) detectedUrl = f.url;
        if (!f.key.isEmpty()) detectedKey = f.key;
        final String u = detectedUrl, k = detectedKey;
        a.runOnUiThread(() -> {
            if (tokenBarLabel == null) return;
            StringBuilder sb = new StringBuilder("📡 " + captureName + "\n");
            sb.append("Server URL: ").append(u.isEmpty() ? "not found yet" : u).append("\n");
            sb.append("Stream key: ").append(k.isEmpty() ? "not found yet" : LiveIngest.maskKey(k));
            if (!u.isEmpty() && k.isEmpty()) sb.append("\nServer URL found — now tap Copy on your Stream Key, then Scan again.");
            if (u.isEmpty() && k.isEmpty()) sb.append("\nDesktop view is on. Open LIVE Producer, then tap Copy next to the Server URL / Stream Key.");
            tokenBarLabel.setText(sb.toString());
            tokenBarLabel.setTextSize(15);
            tokenBarBtn.setText(u.isEmpty() && k.isEmpty() ? "Scan Page + Clipboard" : "✅ Save & Test Live Ingest");
        });
    }


    void setApiKeyCaptureContext(String providerId, String providerName, String storeKey) {
        captureKind = "apikey";
        captureId = providerId == null ? "" : providerId;
        captureName = providerName == null ? "API Key" : providerName;
        captureExtra = storeKey == null ? "" : storeKey;
    }

    // ---------- Pure JVM-testable helpers & JS builders ----------

    static String normalizeUrl(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "https://duckduckgo.com/";
        String s = raw.trim();
        if (!s.contains("://")) s = "https://" + s;
        return s;
    }

    static String detectCheckpoint(String url, String title, String text,
                                   boolean hasPassword, boolean hasCaptcha, boolean hasOtp) {
        String low = ((url == null ? "" : url) + " " + (title == null ? "" : title) + " "
                + (text == null ? "" : text)).toLowerCase(Locale.ROOT);
        if (hasCaptcha || low.contains("recaptcha") || low.contains("hcaptcha")
                || low.contains("cloudflare") && low.contains("verify you are human")
                || low.contains("i'm not a robot")) {
            return "CAPTCHA";
        }
        if (hasOtp || low.contains("verification code") || low.contains("enter the code")
                || low.contains("two-factor") || low.contains("2fa") || low.contains("check your email")) {
            return "VERIFICATION_CODE";
        }
        if (hasPassword || low.contains("enter your password") || low.contains("create a password")) {
            return "PASSWORD";
        }
        return "NONE";
    }

    static String buildInspectJs() {
        return "(function(){"
                + "var els=Array.from(document.querySelectorAll('a,button,input,textarea,select,[role=\"button\"],[role=\"link\"]'));"
                + "var list=[]; var idx=0; var hasPwd=false; var hasCaptcha=false; var hasOtp=false;"
                + "if(document.querySelector('iframe[src*=\"recaptcha\"],iframe[src*=\"hcaptcha\"],iframe[src*=\"turnstile\"],.g-recaptcha,.cf-turnstile')) hasCaptcha=true;"
                + "for(var i=0;i<els.length && idx<60;i++){"
                + "  var e=els[i]; var r=e.getBoundingClientRect();"
                + "  if(r.width<2 && r.height<2) continue;"
                + "  var st=window.getComputedStyle(e);"
                + "  if(st.visibility==='hidden'||st.display==='none') continue;"
                + "  idx++; e.setAttribute('data-cv-id', String(idx));"
                + "  var tag=e.tagName.toLowerCase();"
                + "  var type=(e.getAttribute('type')||'').toLowerCase();"
                + "  if(type==='password') hasPwd=true;"
                + "  var label=(e.innerText||e.value||e.getAttribute('aria-label')||e.getAttribute('placeholder')||e.getAttribute('name')||'').replace(/\\s+/g,' ').trim();"
                + "  if(label.length>70) label=label.slice(0,70)+'...';"
                + "  var low=(label+' '+(e.getAttribute('name')||'')+' '+(e.getAttribute('autocomplete')||'')).toLowerCase();"
                + "  if(low.indexOf('otp')>=0||low.indexOf('verification')>=0||low.indexOf('one-time')>=0) hasOtp=true;"
                + "  list.push({id:idx,tag:tag,type:type,label:label});"
                + "}"
                + "var body=(document.body&&document.body.innerText?document.body.innerText:'').replace(/\\s+/g,' ').trim().slice(0,2200);"
                + "return JSON.stringify({url:location.href,title:document.title,hasPwd:hasPwd,hasCaptcha:hasCaptcha,hasOtp:hasOtp,elements:list,text:body});"
                + "})();";
    }

    static String buildClickJs(String target) {
        String q = JSONObject.quote(target == null ? "" : target.trim());
        return "(function(){"
                + "var t=" + q + "; var el=null;"
                + "var numMatch=t.match(/^#?(\\d+)$/);"
                + "if(numMatch){ el=document.querySelector('[data-cv-id=\"'+numMatch[1]+'\"]'); }"
                + "if(!el){ try{ el=document.querySelector(t); }catch(e){} }"
                + "if(!el){"
                + "  var low=t.toLowerCase();"
                + "  var all=document.querySelectorAll('[data-cv-id],a,button,[role=\"button\"],input[type=\"submit\"]');"
                + "  for(var i=0;i<all.length;i++){"
                + "    var txt=(all[i].innerText||all[i].value||all[i].getAttribute('aria-label')||'').replace(/\\s+/g,' ').trim().toLowerCase();"
                + "    if(txt===low || (low.length>=3 && txt.indexOf(low)>=0)){ el=all[i]; break; }"
                + "  }"
                + "}"
                + "if(!el) return JSON.stringify({ok:false,error:'Element not found: '+t});"
                + "el.scrollIntoView({behavior:'instant',block:'center'});"
                + "var lbl=(el.innerText||el.value||el.getAttribute('aria-label')||el.tagName).replace(/\\s+/g,' ').trim().slice(0,80);"
                + "el.click();"
                + "return JSON.stringify({ok:true,clicked:lbl});"
                + "})();";
    }

    static String buildTypeJs(String target, String text, boolean submit, boolean allowPassword) {
        String qTarget = JSONObject.quote(target == null ? "" : target.trim());
        String qText = JSONObject.quote(text == null ? "" : text);
        return "(function(){"
                + "var t=" + qTarget + "; var val=" + qText + "; var el=null;"
                + "var numMatch=t.match(/^#?(\\d+)$/);"
                + "if(numMatch){ el=document.querySelector('[data-cv-id=\"'+numMatch[1]+'\"]'); }"
                + "if(!el){ try{ el=document.querySelector(t); }catch(e){} }"
                + "if(!el){"
                + "  var low=t.toLowerCase();"
                + "  var all=document.querySelectorAll('input,textarea,select');"
                + "  for(var i=0;i<all.length;i++){"
                + "    var hint=((all[i].getAttribute('placeholder')||'')+' '+(all[i].getAttribute('aria-label')||'')+' '+(all[i].getAttribute('name')||'')+' '+(all[i].getAttribute('type')||'')).toLowerCase();"
                + "    if(hint.indexOf(low)>=0){ el=all[i]; break; }"
                + "  }"
                + "}"
                + "if(!el) return JSON.stringify({ok:false,error:'Input not found: '+t});"
                + "var type=(el.getAttribute('type')||'').toLowerCase();"
                + "if(type==='password' && !" + allowPassword + ") return JSON.stringify({ok:false,checkpoint:'PASSWORD',error:'Password field detected — paused for user to type securely.'});"
                + "el.scrollIntoView({behavior:'instant',block:'center'});"
                + "el.focus();"
                + "var proto=el.tagName==='TEXTAREA'?window.HTMLTextAreaElement.prototype:window.HTMLInputElement.prototype;"
                + "var desc=Object.getOwnPropertyDescriptor(proto,'value');"
                + "if(desc && desc.set){ desc.set.call(el,val); } else { el.value=val; }"
                + "el.dispatchEvent(new Event('input',{bubbles:true}));"
                + "el.dispatchEvent(new Event('change',{bubbles:true}));"
                + "el.dispatchEvent(new Event('blur',{bubbles:true}));"
                + "if(" + submit + "){"
                + "  if(el.form){ try{ el.form.requestSubmit ? el.form.requestSubmit() : el.form.submit(); }catch(e){} }"
                + "  else { el.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',keyCode:13,bubbles:true})); }"
                + "}"
                + "return JSON.stringify({ok:true,field:(el.getAttribute('name')||el.getAttribute('placeholder')||el.tagName)});"
                + "})();";
    }

    // ---------- Synchronous Agent Tools (Worker-Thread Safe) ----------

    String open(String rawUrl) {
        String url = normalizeUrl(rawUrl);
        String dash = StreamCapture.platformForDashboard(url);
        final String openUrl = ("tiktok".equals(dash) && !url.toLowerCase(Locale.ROOT).contains("livecenter")) ? "https://livecenter.tiktok.com/producer" : url;
        if (!dash.isEmpty()) {
            if (!"stream".equals(captureKind) || captureId.isEmpty()) {
                StudioDestinations.Preset p = StudioDestinations.preset(dash);
                setStreamCaptureContext(dash, p == null ? "Live Stream" : p.name, p == null ? "" : p.defaultUrl);
            }
            useDesktopForLive();
        }
        userPaused = false;
        reportBot("Opening " + openUrl);
        CountDownLatch ready = new CountDownLatch(1);
        loadLatch = ready;
        a.runOnUiThread(() -> {
            ensureDialog();
            if (!dlg.isShowing()) dlg.show();
            if ("autofetch".equals(captureKind)) setBanner("\uD83E\uDD16 Auto-Fetch: " + autoFetchName + " \u2014 Sign in if prompted; CallVars will scan & save your keys automatically", 0xFF2D7FF9);
            else setBanner("\uD83E\uDD16 Agent: opening " + openUrl + "\u2026", 0xFF2D7FF9);
            updateAutoFetchBar();
            urlBox.setText(openUrl);
            updateTokenBarVisibility(openUrl);
            web.loadUrl(openUrl);
        });
        awaitQuiet(ready, 14);
        sleepQuiet(700);
        return inspect();
    }

    String inspect() {
        if (!isOpen()) {
            return "Browser is not open yet. Call browser_open(url) first.";
        }
        String raw = evalJsSync(buildInspectJs(), 6);
        if (raw == null || raw.isEmpty()) {
            return "Browser open at " + currentUrl + " (page still loading or empty DOM).";
        }
        try {
            JSONObject o = new JSONObject(raw);
            String url = o.optString("url", currentUrl);
            String title = o.optString("title", currentTitle);
            currentUrl = url;
            currentTitle = title;
            String text = o.optString("text", "");
            String cp = detectCheckpoint(url, title, text,
                    o.optBoolean("hasPwd", false), o.optBoolean("hasCaptcha", false), o.optBoolean("hasOtp", false));

            a.runOnUiThread(() -> {
                if (urlBox != null) urlBox.setText(url);
                updateTokenBarVisibility(url);
                if (!"NONE".equals(cp)) {
                    userPaused = true;
                    if ("autofetch".equals(captureKind)) setBanner("\uD83E\uDD16 Auto-Fetch " + autoFetchName + ": Sign in or tap 2FA \u2014 I'll grab the keys once the dashboard loads (" + cp + ")", 0xFFF59E0B);
                    else setBanner("\u26A0\uFE0F Your turn (" + cp + "): complete on screen, then tap Resume Agent", 0xFFF59E0B);
                    if (pauseResumeBtn != null) pauseResumeBtn.setText("Resume Agent");
                } else if (!userPaused) {
                    setBanner("\uD83E\uDD16 Agent ready on " + (title.isEmpty() ? url : title), 0xFF34C759);
                }
            });

            StringBuilder sb = new StringBuilder();
            sb.append("URL: ").append(url).append('\n');
            sb.append("Title: ").append(title).append('\n');
            sb.append("Checkpoint: ").append(cp).append('\n');
            JSONArray els = o.optJSONArray("elements");
            if (els != null && els.length() > 0) {
                sb.append("Interactive Elements:\n");
                int max = Math.min(els.length(), 40);
                for (int i = 0; i < max; i++) {
                    JSONObject e = els.getJSONObject(i);
                    String type = e.optString("type", "");
                    sb.append("[").append(e.optInt("id")).append("] ")
                            .append(e.optString("tag"))
                            .append(type.isEmpty() ? "" : "(" + type + ")")
                            .append(": \"").append(e.optString("label")).append("\"\n");
                }
            }
            if (!text.isEmpty()) {
                sb.append("Visible Text:\n").append(text.length() > 1400 ? text.substring(0, 1400) + "..." : text);
            }
            return sb.toString().trim();
        } catch (Exception e) {
            return "Browser snapshot error: " + e.getMessage() + " (raw=" + raw.substring(0, Math.min(raw.length(), 200)) + ")";
        }
    }

    String click(String target) {
        if (!isOpen()) return "Browser is not open. Call browser_open(url) first.";
        if (userPaused) return "Browser Agent is paused for user takeover. Tap Resume Agent or ask CallVars to resume.";
        reportBot("Clicking " + target);
        a.runOnUiThread(() -> setBanner("\uD83E\uDD16 Agent: clicking \"" + target + "\"\u2026", 0xFF2D7FF9));
        CountDownLatch navLatch = new CountDownLatch(1);
        loadLatch = navLatch;
        String raw = evalJsSync(buildClickJs(target), 6);
        try {
            JSONObject o = new JSONObject(raw == null ? "{}" : raw);
            if (!o.optBoolean("ok", false)) {
                return "Click failed: " + o.optString("error", "Unknown error") + "\n\n" + inspect();
            }
            awaitQuiet(navLatch, 5);
            sleepQuiet(650);
            return "Clicked: " + o.optString("clicked", target) + "\n\n" + inspect();
        } catch (Exception e) {
            return "Click error: " + e.getMessage();
        }
    }

    String type(String target, String text, boolean submit) {
        if (!isOpen()) return "Browser is not open. Call browser_open(url) first.";
        if (userPaused) return "Browser Agent is paused for user takeover.";
        if (submit && approval != null) {
            boolean ok = approval.request("browser_submit", "Submit Web Form",
                    "Allow CallVars to type into \"" + target + "\" and submit the form on " + currentUrl + "?",
                    "Field: " + target + "\nValue length: " + (text == null ? 0 : text.length()) + " chars");
            if (!ok) return "User denied form submission on " + currentUrl + ".";
        }
        reportBot("Typing into " + target);
        a.runOnUiThread(() -> setBanner("\uD83E\uDD16 Agent: typing into \"" + target + "\"\u2026", 0xFF2D7FF9));
        String raw = evalJsSync(buildTypeJs(target, text, submit, false), 6);
        try {
            JSONObject o = new JSONObject(raw == null ? "{}" : raw);
            if (!o.optBoolean("ok", false)) {
                if ("PASSWORD".equals(o.optString("checkpoint", ""))) {
                    pauseForUser("Password field reached on " + currentUrl + ". Enter your password directly, then tap Resume Agent.");
                }
                return "Type stopped: " + o.optString("error", "Unknown error") + "\n\n" + inspect();
            }
            if (submit) sleepQuiet(1000);
            return "Typed into " + o.optString("field", target) + (submit ? " and submitted." : ".") + "\n\n" + inspect();
        } catch (Exception e) {
            return "Type error: " + e.getMessage();
        }
    }

    String scroll(String direction) {
        if (!isOpen()) return "Browser is not open. Call browser_open(url) first.";
        String d = direction == null ? "down" : direction.trim().toLowerCase(Locale.ROOT);
        String js;
        switch (d) {
            case "up": js = "window.scrollBy(0, -Math.round(window.innerHeight*0.75)); 'ok';"; break;
            case "top": js = "window.scrollTo(0, 0); 'ok';"; break;
            case "bottom": js = "window.scrollTo(0, document.body.scrollHeight); 'ok';"; break;
            default: js = "window.scrollBy(0, Math.round(window.innerHeight*0.75)); 'ok';"; break;
        }
        evalJsSync(js, 4);
        sleepQuiet(300);
        return "Scrolled " + d + ".\n\n" + inspect();
    }

    String back() {
        if (!isOpen()) return "Browser is not open.";
        CountDownLatch navLatch = new CountDownLatch(1);
        loadLatch = navLatch;
        a.runOnUiThread(() -> { if (web != null && web.canGoBack()) web.goBack(); });
        awaitQuiet(navLatch, 4);
        sleepQuiet(400);
        return "Navigated back.\n\n" + inspect();
    }

    String pauseForUser(String reason) {
        userPaused = true;
        String msg = (reason == null || reason.trim().isEmpty())
                ? "Your turn: complete sign-in / CAPTCHA / verification code, then tap Resume Agent."
                : reason.trim();
        a.runOnUiThread(() -> {
            ensureDialog();
            if (!dlg.isShowing()) dlg.show();
            setBanner("\u26A0\uFE0F " + msg, 0xFFF59E0B);
            if (pauseResumeBtn != null) pauseResumeBtn.setText("Resume Agent");
        });
        return "Paused for user on " + currentUrl + ": " + msg;
    }

    // ---------- Visible Browser Agent UI ----------

    @SuppressLint("SetJavaScriptEnabled")
    private void ensureDialog() {
        if (dlg != null) return;
        dlg = new Dialog(a, android.R.style.Theme_Material_Light_NoActionBar_Fullscreen);
        dlg.setOnShowListener(d -> fitWindow());
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        // 1. Live Agent Status Banner
        bannerRow = new LinearLayout(a);
        bannerRow.setOrientation(LinearLayout.HORIZONTAL);
        bannerRow.setGravity(Gravity.CENTER_VERTICAL);
        bannerRow.setPadding(Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8));
        bannerRow.setBackgroundColor(0xFF2D7FF9);

        bannerText = new TextView(a);
        bannerText.setText("\uD83E\uDD16 Agent Browser ready");
        bannerText.setTextColor(Color.WHITE);
        bannerText.setTextSize(16);
        bannerText.setTypeface(Typeface.DEFAULT_BOLD);
        bannerText.setMaxLines(4);
        bannerRow.addView(bannerText, new LinearLayout.LayoutParams(0, -2, 1f));

        pauseResumeBtn = Ui.pill(a, "Pause / Take Over", 0xFF111827, v -> {
            userPaused = !userPaused;
            pauseResumeBtn.setText(userPaused ? "Resume Agent" : "Pause / Take Over");
            setBanner(userPaused
                    ? "\u26A0\uFE0F Paused — you have full control. Tap Resume Agent when ready."
                    : "\uD83E\uDD16 Agent resumed — ready for next command", userPaused ? 0xFFF59E0B : 0xFF34C759);
        });
        bannerRow.addView(pauseResumeBtn);
        root.addView(bannerRow);

        // 2. Navigation Bar (Back, Reload, URL, Desktop/Mobile, Close)
        LinearLayout nav = new LinearLayout(a);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setPadding(Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 4));
        nav.setBackgroundColor(0xFFF3F4F6);

        Button backBtn = Ui.pill(a, "\u2190", 0xFF4B5563, v -> { if (web != null && web.canGoBack()) web.goBack(); });
        Button reloadBtn = Ui.pill(a, "\u21BB", 0xFF4B5563, v -> { if (web != null) web.reload(); });
        Button fwdBtn = Ui.pill(a, "▶", 0xFF4B5563, v -> { if (web != null && web.canGoForward()) web.goForward(); });   // v4.9.32
        urlBox = new EditText(a);
        urlBox.setSingleLine(true);
        urlBox.setTextSize(12);
        urlBox.setTextColor(0xFF111111);
        urlBox.setHint("https://...");
        urlBox.setImeOptions(EditorInfo.IME_ACTION_GO);
        urlBox.setOnEditorActionListener((tv, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                web.loadUrl(normalizeUrl(urlBox.getText().toString()));
                return true;
            }
            return false;
        });
        uaBtn = Ui.pill(a, "Mobile", 0xFF6B7280, v -> {
            desktopMode = !desktopMode;
            uaBtn.setText(desktopMode ? "Desktop" : "Mobile");
            web.getSettings().setUserAgentString(desktopMode ? DESKTOP_UA : null);
            web.reload();
        });
        Button extBtn = Ui.pill(a, "🌐", 0xFF2D7FF9, v -> {
            if (currentUrl != null && !currentUrl.isEmpty()) {
                try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl))); } catch (Exception ignored) { }
            }
        });
        Button closeBtn = Ui.pill(a, "✕", 0xFFFF3B30, v -> dlg.dismiss());

        Button goBtn = Ui.pill(a, "GO", 0xFF15803D, v -> web.loadUrl(normalizeUrl(urlBox.getText().toString())));   // v4.9.32
        for (Button b : new Button[]{backBtn, fwdBtn, reloadBtn, goBtn, uaBtn, extBtn, closeBtn}) {
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setPadding(0, 0, 0, 0);
            b.setTextSize(16);
            b.setTypeface(Typeface.DEFAULT_BOLD);
        }
        closeBtn.setText("\u2715");
        closeBtn.setTextColor(Color.WHITE);
        int m = Ui.dp(a, 3);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, Ui.dp(a, 46), 1f);
        bp.setMargins(m, 0, m, 0);
        nav.addView(backBtn, bp);
        nav.addView(reloadBtn, new LinearLayout.LayoutParams(bp));
        nav.addView(fwdBtn, new LinearLayout.LayoutParams(bp));
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(0, -2, 2.2f);
        up.setMargins(m, 0, m, 0);
        nav.addView(urlBox, up);
        nav.addView(goBtn, new LinearLayout.LayoutParams(bp));
        nav.addView(uaBtn, new LinearLayout.LayoutParams(bp));
        nav.addView(extBtn, new LinearLayout.LayoutParams(bp));
        nav.addView(closeBtn, new LinearLayout.LayoutParams(bp));
        root.addView(nav);

        // 3. Contextual HubSpot Token Quick-Save Bar (hidden unless on HubSpot)
        tokenBar = new LinearLayout(a);
        tokenBar.setOrientation(LinearLayout.HORIZONTAL);
        tokenBar.setGravity(Gravity.CENTER_VERTICAL);
        tokenBar.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6));
        tokenBar.setBackgroundColor(0xFFFFF7ED);
        tokenBar.setVisibility(View.GONE);
        tokenBarLabel = Ui.label(a, "🔑 HubSpot Setup: got your Private App Token?", 12, 0xFF9A3412);
        tokenBarLabel.setTypeface(Typeface.DEFAULT_BOLD);
        tokenBar.addView(tokenBarLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        tokenBarBtn = Ui.pill(a, "Save Token & Test CRM", 0xFFFF7A59, v -> handleTokenBarClick());
        tokenBar.addView(tokenBarBtn);
        root.addView(tokenBar);

        progress = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setLayoutParams(new LinearLayout.LayoutParams(-1, Ui.dp(a, 3)));
        root.addView(progress);

        web = new WebView(a);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setSupportMultipleWindows(false);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setSupportZoom(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setTextZoom(textZoom);
        ws.setDomStorageEnabled(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress < 100 ? View.VISIBLE : View.GONE);
            }
            @Override public void onReceivedTitle(WebView view, String title) {
                if (title != null) currentTitle = title;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return false;
            }
            @Override public void onPageStarted(WebView view, String url, Bitmap favicon) {
                pageLoading = true;
                currentUrl = url == null ? "" : url;
                if (urlBox != null) urlBox.setText(currentUrl);
                updateTokenBarVisibility(currentUrl);
            }
            @Override public void onPageFinished(WebView view, String url) {
                pageLoading = false;
                fitPageIfOverflowing(view);
                currentUrl = url == null ? "" : url;
                if (urlBox != null) urlBox.setText(currentUrl);
                updateTokenBarVisibility(currentUrl);
                if ("stream".equals(captureKind)) if (web != null) web.postDelayed(() -> scanStreamCapture(), 1200);
                CountDownLatch l = loadLatch;
                if (l != null) l.countDown();
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1f));
        autoFetchBar = new LinearLayout(a);
        autoFetchBar.setOrientation(LinearLayout.HORIZONTAL);
        autoFetchBar.setGravity(Gravity.CENTER);
        autoFetchBar.setPadding(Ui.dp(a, 8), Ui.dp(a, 6), Ui.dp(a, 8), Ui.dp(a, 10));
        autoFetchBar.setBackgroundColor(0xFF111827);
        autoFetchBar.addView(Ui.pill(a, "\uD83E\uDD16 Scan Page Now & Save Keys", 0xFF34C759, v -> { if (autoFetchScan != null) autoFetchScan.run(); }));
        autoFetchBar.addView(Ui.pill(a, "\uD83D\uDCCB Capture from Clipboard", 0xFF5856D6, v -> { if (autoFetchClip != null) autoFetchClip.run(); }));
        autoFetchBar.addView(Ui.pill(a, "\uD83D\uDD17 Use Current Page URL", 0xFF2D7FF9, v -> { if (autoFetchPageUrl != null) autoFetchPageUrl.run(); }));
        autoFetchBar.setVisibility(View.GONE);
        root.addView(scrollRow(autoFetchBar));
        pilotRow = bigRow();
        youDoItBtn = bigBtn("\uD83E\uDD16 YOU DO IT (Auto-Pilot)", 0xFF15803D, v -> toggleAutopilot());
        pilotRow.addView(youDoItBtn);
        pilotRow.addView(bigBtn("\uD83D\uDD0A What's Next?", 0xFF7C3AED, v -> {
            if (runner != null) runner.calculateWhatsNext(autoFetchProviderId(), "user asked what's next");
        }));
        pilotRow.addView(bigBtn("\uD83D\uDCCB Give Info", 0xFF1D4ED8, v -> showGiveInfoDialog("Type or paste anything CallVars should enter (name, business name, email, code). CallVars types it in and keeps going.")));
        pilotRow.addView(bigBtn("A\u2212", 0xFF374151, v -> changeZoom(-15)));
        pilotRow.addView(bigBtn("A+", 0xFF374151, v -> changeZoom(15)));
        pilotRow.addView(bigBtn(pauseResumeBtn.getText().toString(), 0xFF111827, v -> pauseResumeBtn.performClick()));
        root.addView(scrollRow(pilotRow));
        root.addView(buildTapThroughBar());   // v4.9.32: Open & Tap-Through Browser bar
        dlg.setContentView(root);
        updateAutoFetchBar();
        fitWindow();
    }

    private void updateTokenBarVisibility(String url) {
        if (tokenBar == null) return;
        boolean hs = url != null && url.toLowerCase(Locale.ROOT).contains("hubspot");
        if (hs) {
            captureKind = "hubspot";
            if (tokenBarLabel != null) tokenBarLabel.setText("🔑 HubSpot Setup: got your Private App Token?");
            if (tokenBarBtn != null) tokenBarBtn.setText("Save Token & Test CRM");
            tokenBar.setVisibility(View.VISIBLE);
        } else if ("stream".equals(captureKind) && !captureId.isEmpty()) {
            if (tokenBarLabel != null) tokenBarLabel.setText("📡 " + captureName + ": ready to save Stream URL & Key?");
            if (tokenBarBtn != null) tokenBarBtn.setText("Save Stream Key");
            tokenBar.setVisibility(View.VISIBLE);
        } else if ("apikey".equals(captureKind) && !captureId.isEmpty()) {
            if (tokenBarLabel != null) tokenBarLabel.setText("🔑 " + captureName + ": copied your API key?");
            if (tokenBarBtn != null) tokenBarBtn.setText("Save API Key");
            tokenBar.setVisibility(View.VISIBLE);
        } else {
            tokenBar.setVisibility(View.GONE);
        }
    }

    private void saveDetectedStream() {
        StudioDestinations sd = new StudioDestinations(a, a.getSharedPreferences("callvars", Activity.MODE_PRIVATE));
        StudioDestinations.Preset p = StudioDestinations.preset(captureId);
        if (p == null) return;
        StudioDestinations.Dest dest = sd.load(p);
        String u = detectedUrl.isEmpty() ? dest.url : LiveIngest.stripTrailingKey(detectedUrl, detectedKey);
        if (u != null && !u.isEmpty()) dest.url = LiveIngest.publishUrl(u);
        if (!detectedKey.isEmpty()) dest.key = detectedKey;
        if (dest.ready()) dest.enabled = true;
        sd.save(dest);
        final String url = dest.url, key = dest.key;
        if (detectedKey.isEmpty()) {
            Toast.makeText(a, "Server URL saved for " + p.name + ". Now tap Copy on your Stream Key, then Scan again.", Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(a, "Saved " + p.name + ". Testing live ingest...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            LiveIngest.Probe probe = LiveIngest.probe(url, key, 8000);
            String msg = (probe.ok ? "Saved. Ingest OK: " : "Saved, but ingest test failed: ") + probe.message
                    + "\nServer: " + url + "\nStream key: " + LiveIngest.maskKey(key);
            a.runOnUiThread(() -> new AlertDialog.Builder(a).setTitle(p.name + " stream").setMessage(msg).setPositiveButton("OK", null).show());
        }).start();
    }

    private void handleTokenBarClick() {
        if ("stream".equals(captureKind) && !captureId.isEmpty()) {
            if (detectedUrl.isEmpty() && detectedKey.isEmpty()) { scanStreamCapture(); if (detectedUrl.isEmpty() && detectedKey.isEmpty()) { /* fall through to manual */ } }
            if (!detectedUrl.isEmpty() || !detectedKey.isEmpty()) {
                saveDetectedStream();
                return;
            }
            LinearLayout form = new LinearLayout(a);
            form.setOrientation(LinearLayout.VERTICAL);
            form.setPadding(Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 8));
            EditText urlEd = Ui.field(form, "RTMP(S) Server URL", captureExtra, false);
            EditText keyEd = Ui.field(form, "Stream Key", "", true);
            new AlertDialog.Builder(a)
                    .setTitle("Save " + captureName + " Stream Key")
                    .setView(form)
                    .setPositiveButton("Save & Enable", (d, w) -> {
                        StudioDestinations sd = new StudioDestinations(a, a.getSharedPreferences("callvars", Activity.MODE_PRIVATE));
                        StudioDestinations.Preset p = StudioDestinations.preset(captureId);
                        if (p != null) {
                            StudioDestinations.Dest dest = sd.load(p);
                            String u = urlEd.getText().toString().trim();
                            if (!u.isEmpty()) dest.url = u;
                            dest.key = keyEd.getText().toString().trim();
                            dest.enabled = true;
                            sd.save(dest);
                            Toast.makeText(a, "✅ Saved & enabled " + captureName + " stream!", Toast.LENGTH_LONG).show();
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        if ("apikey".equals(captureKind) && !captureExtra.isEmpty()) {
            EditText keyEd = new EditText(a);
            keyEd.setHint("Paste " + captureName + " API key");
            new AlertDialog.Builder(a)
                    .setTitle("Save " + captureName + " API Key")
                    .setView(keyEd)
                    .setPositiveButton("Save Encrypted", (d, w) -> {
                        String k = keyEd.getText().toString().trim();
                        if (k.isEmpty()) return;
                        String canonKey = KeyGuard.canonicalStoreKey(captureExtra);
                        String targetId = captureId != null && !captureId.isEmpty() ? captureId : KeyGuard.providerIdForStoreKey(canonKey);
                        KeyGuard.Mismatch mm = targetId != null ? KeyGuard.mismatch(targetId, k) : null;
                        if (mm != null) {
                            new AlertDialog.Builder(a)
                                    .setTitle("Wrong Provider Key")
                                    .setMessage(mm.message + "\n\nSave it under " + mm.detectedName + " instead?")
                                    .setPositiveButton("Save to " + mm.detectedName, (d2, w2) -> {
                                        KeyGuard.writeProviderKey(a, mm.detectedId, k);
                                        Toast.makeText(a, "✅ Saved encrypted key for " + mm.detectedName + "!", Toast.LENGTH_LONG).show();
                                    })
                                    .setNegativeButton("Cancel", null)
                                    .show();
                            return;
                        }
                        if (Secrets.OPENAI_KEY.equals(canonKey) || Secrets.GEMINI_KEY.equals(canonKey)) {
                            Secrets.put(a, canonKey, k);
                        } else {
                            biz.creds().put(canonKey, k);
                        }
                        Toast.makeText(a, "✅ Saved encrypted key for " + captureName + "!", Toast.LENGTH_LONG).show();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        promptSaveHubSpotToken();
    }

    private void promptSaveHubSpotToken() {
        EditText input = new EditText(a);
        input.setHint("pat-na1-... (HubSpot Private App Access Token)");
        input.setText(biz.creds().get(RealBusinessConnectors.K_HUBSPOT_TOKEN));
        new AlertDialog.Builder(a)
                .setTitle("Save HubSpot Access Token")
                .setMessage("Paste your HubSpot Private App token to connect Real CRM live:")
                .setView(input)
                .setPositiveButton("Save & Test Live CRM", (d, w) -> {
                    String tok = input.getText().toString().trim();
                    if (tok.isEmpty()) return;
                    biz.creds().put(RealBusinessConnectors.K_HUBSPOT_TOKEN, tok);
                    Toast.makeText(a, "Testing live HubSpot CRM connection\u2026", Toast.LENGTH_SHORT).show();
                    new Thread(() -> {
                        RealBusinessConnectors.Result r = biz.syncHubSpotContacts();
                        a.runOnUiThread(() -> new AlertDialog.Builder(a)
                                .setTitle(r.ok ? "\u2705 HubSpot CRM Connected!" : "\u26A0\uFE0F HubSpot Check")
                                .setMessage(r.formatted())
                                .setPositiveButton("OK", null)
                                .show());
                    }).start();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private LinearLayout bigRow() {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 4));
        r.setBackgroundColor(0xFF111827);
        return r;
    }

    private android.widget.HorizontalScrollView scrollRow(LinearLayout row) {
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setFillViewport(false);
        hs.addView(row);
        return hs;
    }

    private Button bigBtn(String label, int color, View.OnClickListener l) {
        Button b = Ui.pill(a, label, color, l);
        b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setMinHeight(Ui.dp(a, 48));
        b.setMinimumHeight(Ui.dp(a, 48));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Ui.dp(a, 50));
        lp.setMargins(Ui.dp(a, 4), Ui.dp(a, 2), Ui.dp(a, 4), Ui.dp(a, 2));
        b.setLayoutParams(lp);
        return b;
    }

    private void fitWindow() {
        if (dlg == null || dlg.getWindow() == null) return;
        android.view.Window w = dlg.getWindow();
        w.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT);
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.WHITE));
        w.getDecorView().setPadding(0, 0, 0, 0);
        w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private void changeZoom(int delta) {
        textZoom = Math.max(70, Math.min(250, textZoom + delta));
        if (web != null) web.getSettings().setTextZoom(textZoom);
        setBanner("Text size " + textZoom + "%", 0xFF2D7FF9);
    }

    void setPilotBanner(String msg, int color) {
        a.runOnUiThread(() -> setBanner(msg, color));
    }

    void setAutopilotRunning(boolean running) {
        a.runOnUiThread(() -> {
            if (youDoItBtn == null) return;
            youDoItBtn.setText(running ? "\u23F9 Stop Auto-Pilot" : "\uD83E\uDD16 YOU DO IT (Auto-Pilot)");
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(running ? 0xFFDC2626 : 0xFF15803D);
            g.setCornerRadius(Ui.dp(a, 20));
            youDoItBtn.setBackground(g);
        });
    }

    private void toggleAutopilot() {
        if (runner == null) return;
        if (runner.isRunning()) { runner.stop("Stopped by you."); return; }
        userPaused = false;
        String provider = "autofetch".equals(captureKind) ? captureId : "";
        new Thread(() -> runner.start(AutonomousBrowserRunner.goalForProvider(provider), provider, "", "")).start();
    }

    /** Auto-start autopilot after Auto-Fetch opens a provider dashboard. */
    void startAutopilotForProvider(String provider) {
        if (runner == null) return;
        userPaused = false;
        new Thread(() -> runner.start(AutonomousBrowserRunner.goalForProvider(provider), provider, "", "")).start();
    }

    void setInfoListener(InfoListener l) { infoListener = l; }

    void showGiveInfoDialog(String prompt) {
        a.runOnUiThread(() -> {
            LinearLayout form = new LinearLayout(a);
            form.setOrientation(LinearLayout.VERTICAL);
            form.setPadding(Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 8));
            TextView p = new TextView(a);
            p.setText(prompt);
            p.setTextSize(17);
            p.setTextColor(0xFF111111);
            form.addView(p);
            EditText in = new EditText(a);
            in.setTextSize(18);
            in.setMinLines(2);
            in.setHint("Type or paste here");
            form.addView(in);
            new AlertDialog.Builder(a)
                    .setTitle("\uD83D\uDCCB Give Info to CallVars")
                    .setView(form)
                    .setPositiveButton("Send & Continue", (d, w) -> {
                        String t = in.getText().toString().trim();
                        InfoListener l = infoListener;
                        if (l != null) l.onInfo(t);
                        else if (runner != null) runner.giveInfo(t);
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    /** JSON snapshot for the autopilot: url, title, checkpoint flags, numbered visible elements, visible text. */
    String inspectPageForAutopilot() {
        if (!isOpen()) return "{}";
        String js = "(function(){"
                + "var els=Array.from(document.querySelectorAll('a,button,input,textarea,select,[role=\"button\"],[role=\"link\"],[role=\"menuitem\"],[role=\"tab\"],[contenteditable=\"true\"]'));"
                + "var list=[];var idx=0;var hasPwd=false,hasCaptcha=false,hasOtp=false;"
                + "if(document.querySelector('iframe[src*=\"recaptcha\"],iframe[src*=\"hcaptcha\"],iframe[src*=\"turnstile\"],.g-recaptcha,.cf-turnstile'))hasCaptcha=true;"
                + "for(var i=0;i<els.length&&idx<50;i++){var e=els[i];var r=e.getBoundingClientRect();"
                + "if(r.width<2&&r.height<2)continue;var st=getComputedStyle(e);if(st.visibility==='hidden'||st.display==='none')continue;"
                + "e.setAttribute('data-cv-idx',String(idx));var tag=e.tagName.toLowerCase();var type=(e.getAttribute('type')||'').toLowerCase();"
                + "if(type==='password')hasPwd=true;"
                + "var label=(e.innerText||(type==='password'?'':e.value)||e.getAttribute('aria-label')||e.getAttribute('placeholder')||e.getAttribute('name')||e.getAttribute('title')||'').replace(/\\s+/g,' ').trim().slice(0,80);"
                + "var low=(label+' '+(e.getAttribute('name')||'')+' '+(e.getAttribute('autocomplete')||'')+' '+(e.id||'')).toLowerCase();"
                + "if(low.indexOf('otp')>=0||low.indexOf('one-time')>=0||low.indexOf('verification code')>=0)hasOtp=true;"
                + "list.push({i:idx,tag:tag,type:type,label:label,disabled:!!e.disabled,password:type==='password'});idx++;}"
                + "var body=(document.body&&document.body.innerText||'').replace(/\\s+/g,' ').trim().slice(0,3500);"
                + "return JSON.stringify({url:location.href,title:document.title,hasPwd:hasPwd,hasCaptcha:hasCaptcha,hasOtp:hasOtp,elements:list,text:body});})();";
        return evalJsSync(js, 6);
    }

    String autopilotClick(int index) {
        String js = "(function(){var el=document.querySelector('[data-cv-idx=\"" + index + "\"]');"
                + "if(!el)return JSON.stringify({ok:false,error:'Element " + index + " not found'});"
                + "el.scrollIntoView({block:'center'});var old=el.style.outline;el.style.outline='4px solid #22c55e';setTimeout(function(){el.style.outline=old;},1200);"
                + "try{el.focus();}catch(e){}"
                + "var lbl=(el.innerText||el.value||el.getAttribute('aria-label')||el.tagName).replace(/\\s+/g,' ').trim().slice(0,60);"
                + "try{el.click();}catch(e){el.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true,view:window}));}"
                + "return JSON.stringify({ok:true,label:lbl});})();";
        CountDownLatch nav = new CountDownLatch(1);
        loadLatch = nav;
        String r = evalJsSync(js, 6);
        awaitQuiet(nav, 3);
        sleepQuiet(1800);
        return r;
    }

    String autopilotType(int index, String text) {
        String q = JSONObject.quote(text == null ? "" : text);
        String js = "(function(){var el=document.querySelector('[data-cv-idx=\"" + index + "\"]');"
                + "if(!el)return JSON.stringify({ok:false,error:'Field " + index + " not found'});"
                + "el.scrollIntoView({block:'center'});el.focus();var val=" + q + ";"
                + "if(el.isContentEditable){el.innerText=val;}"
                + "else{var proto=el.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:(el.tagName==='SELECT'?HTMLSelectElement.prototype:HTMLInputElement.prototype);"
                + "var d=Object.getOwnPropertyDescriptor(proto,'value');if(d&&d.set)d.set.call(el,val);else el.value=val;}"
                + "el.style.outline='4px solid #22c55e';"
                + "el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));"
                + "return JSON.stringify({ok:true});})();";
        String r = evalJsSync(js, 6);
        sleepQuiet(700);
        return r;
    }

    void autopilotScroll(String dir) {
        String js = "up".equalsIgnoreCase(dir) ? "window.scrollBy({top:-Math.round(innerHeight*0.7),behavior:'smooth'});'ok'"
                : "window.scrollBy({top:Math.round(innerHeight*0.7),behavior:'smooth'});'ok'";
        evalJsSync(js, 4);
        sleepQuiet(1200);
    }

    void autopilotNavigate(String url) {
        CountDownLatch nav = new CountDownLatch(1);
        loadLatch = nav;
        a.runOnUiThread(() -> { ensureDialog(); if (!dlg.isShowing()) dlg.show(); web.loadUrl(normalizeUrl(url)); });
        awaitQuiet(nav, 14);
        sleepQuiet(1800);
    }

    /** Responsive fit: if the page is wider than the screen, scale it down to fit. */
    private void fitPageIfOverflowing(WebView view) {
        view.evaluateJavascript("(function(){var d=document.documentElement;return (d.scrollWidth>window.innerWidth+4)?1:0;})();", v -> {
            if (v != null && v.contains("1")) {
                view.evaluateJavascript("(function(){var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head&&document.head.appendChild(m);}m.setAttribute('content','width=device-width, initial-scale=1.0');})();", null);
            }
        });
    }

    private void setBanner(String msg, int color) {
        if (bannerText != null) bannerText.setText(msg);
        if (bannerRow != null) bannerRow.setBackgroundColor(color);
    }

    private String evalJsSync(String js, int timeoutSec) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<String> out = new AtomicReference<>("");
        a.runOnUiThread(() -> {
            if (web == null) { latch.countDown(); return; }
            web.evaluateJavascript(js, val -> {
                out.set(unquoteJsResult(val));
                latch.countDown();
            });
        });
        awaitQuiet(latch, timeoutSec);
        return out.get();
    }

    static String unquoteJsResult(String val) {
        if (val == null || "null".equals(val)) return "";
        if (val.length() >= 2 && val.startsWith("\"") && val.endsWith("\"")) {
            try { return new JSONObject("{\"v\":" + val + "}").optString("v", ""); }
            catch (Exception ignored) { return val.substring(1, val.length() - 1); }
        }
        return val;
    }

    private void reportBot(String action) {
        OrchestratorGuard.LiveOrchestratorState.get().botStarted("Browser Agent", "\uD83C\uDF10 Browser Agent", action, 0, 1);
    }

    private static void awaitQuiet(CountDownLatch l, int sec) {
        try { l.await(sec, TimeUnit.SECONDS); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }

    private static void sleepQuiet(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }

    // ================= v4.9.32: Open & Tap-Through Browser =================
    private EditText tapGoal;
    private TextView tapLog, tapLogToggle;
    private android.widget.ScrollView tapLogScroll;
    private final StringBuilder tapLogText = new StringBuilder();
    volatile TapThroughPilot.Planner tapPlanner;
    volatile String keyService = "";
    private volatile Thread tapThread;

    private LinearLayout buildTapThroughBar() {
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(0xFF000000);
        bar.setPadding(Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 6));

        tapLogToggle = new TextView(a);
        tapLogToggle.setText("\u25B8 Tap log");
        tapLogToggle.setTextColor(0xFF67E8F9);
        tapLogToggle.setTextSize(15);
        tapLog = new TextView(a);
        tapLog.setTextColor(0xFF4ADE80);
        tapLog.setTextSize(15);
        tapLog.setTypeface(Typeface.MONOSPACE);
        tapLogScroll = new android.widget.ScrollView(a);
        tapLogScroll.addView(tapLog);
        tapLogScroll.setVisibility(View.GONE);
        tapLogToggle.setOnClickListener(v -> {
            boolean show = tapLogScroll.getVisibility() != View.VISIBLE;
            tapLogScroll.setVisibility(show ? View.VISIBLE : View.GONE);
            tapLogToggle.setText((show ? "\u25BE" : "\u25B8") + " Tap log");
        });
        bar.addView(tapLogToggle);
        bar.addView(tapLogScroll, new LinearLayout.LayoutParams(-1, Ui.dp(a, 90)));

        tapGoal = new EditText(a);
        tapGoal.setHint("Tell CallVars what to tap or do on this page...");
        tapGoal.setHintTextColor(0xFFD1D5DB);
        tapGoal.setTextColor(Color.WHITE);
        tapGoal.setTextSize(18);
        tapGoal.setBackgroundColor(0xFF111827);
        tapGoal.setMinLines(1);
        tapGoal.setMaxLines(3);
        bar.addView(tapGoal, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button tap = bigBtn("\uD83D\uDC46 Tap Through", 0xFF15803D, v -> {
            String g = tapGoal.getText().toString().trim();
            if (g.isEmpty()) { Toast.makeText(a, "Type what CallVars should do on this page", Toast.LENGTH_SHORT).show(); return; }
            startTapThrough(g);
        });
        Button read = bigBtn("\uD83D\uDD0D Read Page", 0xFF1D4ED8, v -> new Thread(() -> {
            String t = pageTextForCapture();
            String txt = t == null ? "" : t.trim();
            tapLog("Page: " + (currentTitle.isEmpty() ? currentUrl : currentTitle));
            postChat("\uD83C\uDF10 " + (currentTitle.isEmpty() ? currentUrl : currentTitle) + "\n" + (txt.length() > 3000 ? txt.substring(0, 3000) + "..." : txt));
        }).start());
        Button list = bigBtn("\uD83D\uDCCB List Buttons", 0xFF6D28D9, v -> new Thread(() -> {
            String s = inspect();
            int i = s.indexOf("Interactive Elements:");
            int j = s.indexOf("Visible Text:");
            String l = i >= 0 ? s.substring(i, j > i ? j : s.length()).trim() : s;
            tapLog(l);
            a.runOnUiThread(() -> { tapLogScroll.setVisibility(View.VISIBLE); tapLogToggle.setText("\u25BE Tap log"); });
        }).start());
        Button stopB = bigBtn("\u25A0 Stop", 0xFFB91C1C, v -> { if (tapPilot != null) tapPilot.stop = true; });
        for (Button b : new Button[]{tap, read, list, stopB}) {
            b.setMinWidth(0); b.setMinimumWidth(0);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, Ui.dp(a, 56), b == tap ? 1.6f : 1f);
            bp.setMargins(Ui.dp(a, 2), Ui.dp(a, 4), Ui.dp(a, 2), 0);
            row.addView(b, bp);
        }
        bar.addView(row);
        Button cap = bigBtn("\uD83D\uDD11 Capture & Save Key to CallVars", 0xFFB45309, v -> new Thread(() -> captureKey(null)).start());
        bar.addView(cap, new LinearLayout.LayoutParams(-1, Ui.dp(a, 56)));
        return bar;
    }

    private volatile TapThroughPilot tapPilot;
    java.util.function.BiConsumer<String, String> chatPoster;

    void postChat(String text) {
        if (chatPoster != null) try { chatPoster.accept("CallVars", text); } catch (Exception ignored) { }
    }

    void tapLog(String line) {
        a.runOnUiThread(() -> {
            tapLogText.append("\u2022 ").append(line).append('\n');
            if (tapLog != null) tapLog.setText(tapLogText.toString());
            if (tapLogScroll != null) tapLogScroll.post(() -> tapLogScroll.fullScroll(View.FOCUS_DOWN));
        });
    }

    /** Opens the Tap-Through Browser visibly (optionally loading a URL). */
    void showTapThrough(String url) {
        a.runOnUiThread(() -> {
            ensureDialog();
            if (!dlg.isShowing()) dlg.show();
            if (url != null && !url.trim().isEmpty()) { String u = normalizeUrl(url); urlBox.setText(u); web.loadUrl(u); }
            else if (web.getUrl() == null) web.loadUrl("https://duckduckgo.com/");
            setBanner("\uD83C\uDF10 Open & Tap-Through Browser: tap, scroll and type yourself, or tell CallVars what to do below", 0xFF0E7490);
        });
    }

    String currentUrlNow() { return currentUrl; }

    void highlight(String target) {
        String q = JSONObject.quote(target == null ? "" : target.trim());
        evalJsSync("(function(){var t=" + q + ";var el=document.querySelector('[data-cv-id=\"'+t.replace('#','')+'\"]');"
                + "if(!el){var low=t.toLowerCase();var all=document.querySelectorAll('a,button,input,textarea,[role=button]');for(var i=0;i<all.length;i++){var x=(all[i].innerText||all[i].value||all[i].placeholder||all[i].getAttribute('aria-label')||'').toLowerCase();if(low&&x.indexOf(low)>=0){el=all[i];break;}}}"
                + "if(el){el.scrollIntoView({block:'center'});var o=el.style.outline;el.style.outline='5px solid #f59e0b';el.style.boxShadow='0 0 0 6px rgba(245,158,11,.5)';setTimeout(function(){el.style.outline=o;el.style.boxShadow='';},1800);}return 'ok';})();", 4);
    }

    /** Runs the autonomous multi-step loop in the background. */
    void startTapThrough(String goal) {
        Thread t = tapThread;
        if (t != null && t.isAlive()) { tapLog("Already working on a goal; tap Stop first."); return; }
        tapThread = new Thread(() -> {
            String r = runTapThrough(goal);
            postChat("\uD83D\uDC46 Tap-through: " + goal + "\n" + r);
        });
        tapThread.start();
    }

    String runTapThrough(String goal) {
        showTapThrough(null);
        sleepQuiet(600);
        userPaused = false;
        tapLog("Goal: " + goal);
        TapThroughPilot p = new TapThroughPilot(new TapThroughPilot.Driver() {
            public String inspect() { return AgentBrowser.this.inspect(); }
            public String click(String target) { return AgentBrowser.this.click(target); }
            public String type(String target, String text, boolean submit) { return AgentBrowser.this.type(target, text, submit); }
            public String scroll(String dir) { return AgentBrowser.this.scroll(dir); }
            public String open(String url) { return AgentBrowser.this.open(url); }
            public String pageText() { return pageTextForCapture(); }
            public String currentUrl() { return currentUrl; }
            public boolean isOpen() { return AgentBrowser.this.isOpen(); }
            public void log(String line) { tapLog(line); }
            public void highlight(String target) { AgentBrowser.this.highlight(target); }
        }, tapPlanner);
        tapPilot = p;
        String r = p.run(goal);
        setBannerSafe("\uD83D\uDC46 " + (r.length() > 160 ? r.substring(0, 160) + "..." : r));
        return r;
    }

    private void setBannerSafe(String m) { a.runOnUiThread(() -> setBanner(m, 0xFF0E7490)); }

    /** Opens a key portal and taps through to its API keys section. */
    String getKey(String service) {
        String[] p = ScreenIntents.portal(service == null ? "" : service);
        keyService = p != null ? p[0] : (service == null ? "" : service);
        String url = p != null ? p[1] : "";
        showTapThrough(url.isEmpty() ? null : url);
        final String svc = keyService;
        new Thread(() -> {
            sleepQuiet(2500);
            if (!url.isEmpty()) runTapThrough("go to the API keys section for " + svc + " and click API keys");
            tapLog("When your key is visible or copied, tap \uD83D\uDD11 Capture & Save Key to CallVars.");
        }).start();
        if (url.isEmpty()) return "Opened the Open & Tap-Through Browser" + (svc.isEmpty() ? "" : " for " + svc) + ". I don't have that service's key page saved, so tell me the site and I'll open it. When the key shows or is copied, tap Capture & Save Key to CallVars.";
        return "Opened the " + svc + " API key page in the Open & Tap-Through Browser and I'm going to its API Keys section. If it asks you to sign in, do that right there; then tap \uD83D\uDD11 Capture & Save Key to CallVars and I'll save it to My Keys & Health.";
    }

    String clipboardText() {
        try {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence c = cm.getPrimaryClip().getItemAt(0).coerceToText(a);
                return c == null ? "" : c.toString();
            }
        } catch (Exception ignored) { }
        return "";
    }

    /** Captures a key from the page or clipboard and saves it to My Keys & Health. Never shows the full key. */
    String captureKey(String service) {
        String svc = service != null && !service.isEmpty() ? service : keyService;
        if (svc == null || svc.isEmpty()) {
            String[] p = ScreenIntents.portal(currentUrl);
            if (p == null) {
                String u = currentUrl.toLowerCase(Locale.ROOT);
                if (u.contains("kalshi")) svc = "kalshi"; else if (u.contains("openai")) svc = "openai"; else if (u.contains("elevenlabs")) svc = "elevenlabs";
                else if (u.contains("replicate")) svc = "replicate"; else if (u.contains("github")) svc = "github"; else if (u.contains("odds-api") || u.contains("rundown")) svc = "odds";
            } else svc = p[0];
        }
        String page = pageTextForCapture();
        java.util.Map<String, String> found = TapThroughPilot.findKeys(svc, page);
        if (found.isEmpty()) found = TapThroughPilot.findKeys(svc, clipboardText());
        if (found.isEmpty()) {
            String m = "No key found on this page or in the clipboard yet. Create or copy the key on the page, then tap Capture & Save Key again.";
            tapLog(m);
            return m;
        }
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : found.entrySet()) {
            String canon = KeyGuard.canonicalStoreKey(e.getKey());
            String detected = KeyGuard.detectProvider(e.getValue());
            String targetId = KeyGuard.providerIdForStoreKey(canon);
            if (detected != null && targetId != null && !detected.equals(targetId)
                    && !"litellm".equals(targetId) && !"apimart".equals(targetId)) {
                canon = KeyGuard.canonicalStoreKey(detected);
                targetId = detected;
            }
            if (Secrets.OPENAI_KEY.equals(canon) || Secrets.GEMINI_KEY.equals(canon)) {
                Secrets.put(a, canon, e.getValue());
            } else {
                SecureStore.get(a).edit().putString(canon, e.getValue()).apply();
            }
            String label = targetId != null ? KeyGuard.displayName(targetId) : canon.replace('_', ' ');
            sb.append("Saved ").append(label).append(" key (ending ").append(TapThroughPilot.mask(e.getValue())).append(") to My Keys & Health. ");
        }
        String m = sb.toString().trim();
        tapLog("\u2705 " + m);
        postChat("\uD83D\uDD11 " + m);
        return m;
    }
}
