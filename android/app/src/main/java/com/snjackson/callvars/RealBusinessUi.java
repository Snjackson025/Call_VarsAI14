package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Live UI tabs for Real Business Automation inside the Orchestrator:
 * - Connections (Plaid, Mercury, Stripe, HubSpot, Twilio, Vapi, Resend/SendGrid, Webhook, GitHub, Cloudinary, Upload)
 * - Real CRM (zero fake seed data; live sync from Stripe/HubSpot + Add/Call/Email real customers)
 * - Real Dialer & AI Answering Service (Phone ACTION_DIAL, Twilio Call/SMS, Vapi AI Call/Logs/Transcripts)
 * - Live Flows, Real Upload & Real Download (GitHub-auth aware streaming downloads, multi-step webhooks, live uploads)
 */
final class RealBusinessUi {
    private final Activity a;
    private final RealBusinessConnectors biz;
    private final Runnable onRefresh;
    private final ExecutorService io = Executors.newFixedThreadPool(4);
    /** v4.9.2: starts Auto-Fetch Keys with the Browser Agent for a provider spec id. */
    java.util.function.Consumer<String> autoFetch;

    RealBusinessUi(Activity a, RealBusinessConnectors biz, Runnable onRefresh) {
        this.a = a;
        this.biz = biz;
        this.onRefresh = onRefresh;
    }

    void release() {
        io.shutdownNow();
    }

    // ---------- TAB 1: CONNECTIONS ----------

    void renderConnections(LinearLayout root) { renderConnections(root, null); }

    void renderConnections(LinearLayout root, Runnable onHubSpotDevSetup) {
        Ui.note(root, "Every connection below makes REAL live HTTPS requests using your encrypted keys in SecureStore (zero fake/play mode). "
                + "Tap Configure to save keys, then Test Live to verify real HTTP status and live data.");
        root.addView(KeyInventoryUi.big(a, "\uD83D\uDD11 My Keys & Health", 0xFF0F766E, v -> KeyInventoryUi.show(a)));

        addConnCard(root, "Plaid Banking (Checking & Transactions)", "plaid", biz.isPlaidConnected(),
                "Real checking/savings balances and transaction sync via Plaid API.",
                new String[][]{
                        {RealBusinessConnectors.K_PLAID_CLIENT_ID, "Plaid Client ID", "0"},
                        {RealBusinessConnectors.K_PLAID_SECRET, "Plaid Secret", "1"},
                        {RealBusinessConnectors.K_PLAID_ACCESS_TOKEN, "Plaid Access Token", "1"},
                        {RealBusinessConnectors.K_PLAID_ENV, "Environment (production / sandbox)", "0"}
                });

        addConnCard(root, "Mercury Business Checking", "mercury", biz.isMercuryConnected(),
                "Real business checking account balances via api.mercury.com.",
                new String[][]{{RealBusinessConnectors.K_MERCURY_TOKEN, "Mercury API Token", "1"}});

        addConnCard(root, "Stripe Payments & Customers", "stripe", biz.isStripeConnected(),
                "Real live Stripe balances, payment links, and paying customer sync.",
                new String[][]{{RealBusinessConnectors.K_STRIPE_KEY, "Stripe Secret Key (sk_live_... or sk_test_...)", "1"}});

        if (onHubSpotDevSetup != null) {
            LinearLayout hsBanner = cardBox();
            hsBanner.addView(Ui.label(a, "🤖 Autonomous Browser Agent — Guided Account Setup", 14, 0xFF111111));
            hsBanner.addView(Ui.buttonRow(a, Ui.pill(a, "🚀 Set Up HubSpot Developer Account (Live Agent)", 0xFFFF7A59, v -> onHubSpotDevSetup.run())));
            root.addView(hsBanner, cardParams());
        }
        addConnCard(root, "HubSpot CRM", "hubspot", biz.isHubSpotConnected(),
                "Sync and create real CRM contacts via HubSpot API v3.",
                new String[][]{{RealBusinessConnectors.K_HUBSPOT_TOKEN, "HubSpot Private App Access Token", "1"}});

        addConnCard(root, "Twilio Cloud Dialer & SMS", "twilio", biz.isTwilioConnected(),
                "Place real outbound voice calls, send real SMS, and pull call logs.",
                new String[][]{
                        {RealBusinessConnectors.K_TWILIO_SID, "Twilio Account SID (AC...)", "0"},
                        {RealBusinessConnectors.K_TWILIO_TOKEN, "Twilio Auth Token", "1"},
                        {RealBusinessConnectors.K_TWILIO_FROM, "Twilio From Number (+1...)", "0"},
                        {RealBusinessConnectors.K_TWILIO_TWIML_URL, "Optional TwiML Webhook URL", "0"}
                });

        addConnCard(root, "Vapi AI Answering Service", "vapi", biz.isVapiConnected(),
                "Real AI-voiced inbound/outbound phone answering, transcripts, and caller-to-CRM sync.",
                new String[][]{
                        {RealBusinessConnectors.K_VAPI_KEY, "Vapi API Key", "1"},
                        {RealBusinessConnectors.K_VAPI_ASSISTANT_ID, "Vapi Assistant ID", "0"},
                        {RealBusinessConnectors.K_VAPI_PHONE_ID, "Vapi Phone Number ID", "0"}
                });

        addConnCard(root, "Real Email (Resend / SendGrid)", "email", biz.isEmailConnected(),
                "Send real transactional & outreach emails via Resend or SendGrid.",
                new String[][]{
                        {RealBusinessConnectors.K_RESEND_KEY, "Resend API Key (re_...)", "1"},
                        {RealBusinessConnectors.K_RESEND_FROM, "Resend From Email", "0"},
                        {RealBusinessConnectors.K_SENDGRID_KEY, "SendGrid API Key (SG...)", "1"},
                        {RealBusinessConnectors.K_SENDGRID_FROM, "SendGrid From Email", "0"}
                });

        addMailCard(root);

        addConnCard(root, "Live Webhook / Flow (Zapier, Make, n8n, Slack)", "webhook", biz.isWebhookConnected(),
                "Trigger real multi-step HTTP/Webhook automations.",
                new String[][]{
                        {RealBusinessConnectors.K_WEBHOOK_URL, "Default Webhook URL (https://...)", "0"},
                        {RealBusinessConnectors.K_WEBHOOK_AUTH, "Optional Auth Header (Bearer ... or Header: Value)", "1"}
                });

        addConnCard(root, "GitHub (Uploads & Private Downloads)", "github", biz.isGitHubConnected(),
                "Upload files to GitHub repos and download private/public GitHub releases.",
                new String[][]{{RealBusinessConnectors.K_GITHUB_TOKEN, "GitHub Personal Access Token (ghp_...)", "1"}});

        addConnCard(root, "Cloudinary Media Upload", "cloudinary", biz.isCloudinaryConnected(),
                "Upload images, audio, and video to live HTTPS Cloudinary URLs.",
                new String[][]{
                        {RealBusinessConnectors.K_CLOUDINARY_CLOUD, "Cloudinary Cloud Name", "0"},
                        {RealBusinessConnectors.K_CLOUDINARY_PRESET, "Unsigned Upload Preset", "0"}
                });

        addConnCard(root, "Salesforce CRM", "salesforce",
                biz.isSalesforceConnected(),
                "Salesforce External Client App / Connected App Consumer Key & Secret.",
                new String[][]{
                        {ConnectionAutoFetch.SF_DOMAIN, "Salesforce Domain URL (https://...my.salesforce.com)", "0"},
                        {ConnectionAutoFetch.SF_CONSUMER_KEY, "Consumer Key", "1"},
                        {ConnectionAutoFetch.SF_CONSUMER_SECRET, "Consumer Secret", "1"}
                });

        LinearLayout scanBanner = cardBox();
        scanBanner.addView(Ui.label(a, "\uD83C\uDFE6 Payment & Bank Accounts \u2014 pick a photo or screenshot of your payment QR code and CallVars reads it, saves it, and tests it live.", 13, 0xFF111111));
        android.widget.Button scanAll = Ui.pill(a, "\uD83D\uDCF7 Scan Payment QR Pic to Auto-Connect", 0xFF7C3AED, v -> pickQrImage(""));
        styleBtn(scanAll);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 52));
        sp.setMargins(0, Ui.dp(a, 8), 0, 0);
        scanBanner.addView(scanAll, sp);
        root.addView(scanBanner, cardParams());

        addPaymentCard(root, "Square Payments & POS", "square", biz.isSquareConnected(),
                "Real Square locations & payments via Square API. QR uses your Square Payment Link URL.",
                new String[][]{
                        {RealBusinessConnectors.K_SQUARE_TOKEN, "Square Access Token", "1"},
                        {RealBusinessConnectors.K_SQUARE_LOCATION, "Location ID (optional, auto-detected)", "0"},
                        {RealBusinessConnectors.K_SQUARE_ENV, "Environment (production / sandbox)", "0"},
                        {RealBusinessConnectors.K_SQUARE_PAY_URL, "Square Payment Link URL (for QR)", "0"}
                });

        addPaymentCard(root, "PayPal Business & Payouts", "paypal", biz.isPaypalConnected(),
                "Real PayPal REST API login with Client ID & Secret, plus PayPal.Me QR payment link.",
                new String[][]{
                        {RealBusinessConnectors.K_PAYPAL_CLIENT_ID, "PayPal Client ID", "0"},
                        {RealBusinessConnectors.K_PAYPAL_SECRET, "PayPal Client Secret", "1"},
                        {RealBusinessConnectors.K_PAYPAL_ENV, "Environment (live / sandbox)", "0"},
                        {RealBusinessConnectors.K_PAYPAL_ME, "PayPal.Me handle or link (for QR)", "0"}
                });

        addPaymentCard(root, "Cash App", "cashapp", biz.isCashAppConnected(),
                "Receive payments via your verified $Cashtag QR link (and Square Cash App Pay when Square is connected).",
                new String[][]{
                        {RealBusinessConnectors.K_CASHAPP_TAG, "$Cashtag (e.g. $YourTag)", "0"},
                        {RealBusinessConnectors.K_CASHAPP_NOTE, "Optional note / business name", "0"}
                });

        addPaymentCard(root, "Venmo", "venmo", biz.isVenmoConnected(),
                "Receive payments via your verified Venmo @handle QR link (and PayPal Venmo checkout when PayPal is connected).",
                new String[][]{
                        {RealBusinessConnectors.K_VENMO_HANDLE, "Venmo @handle", "0"},
                        {RealBusinessConnectors.K_VENMO_NOTE, "Optional note", "0"}
                });

        addPaymentCard(root, "Chime Banking", "chime", biz.isChimeConnected(),
                "Chime has no public personal-bank API - connect Chime live balances via Plaid, save your encrypted Chime routing/payout details, or share your $ChimeSign QR link.",
                new String[][]{
                        {RealBusinessConnectors.K_CHIME_TAG, "$ChimeSign or Chime pay link", "0"},
                        {RealBusinessConnectors.K_CHIME_ROUTING, "Routing number (9 digits)", "0"},
                        {RealBusinessConnectors.K_CHIME_LAST4, "Account last 4", "0"},
                        {RealBusinessConnectors.K_CHIME_ACCOUNT, "Full account number (optional, encrypted)", "1"}
                });

        addConnCard(root, "Custom Multipart Upload Endpoint", "upload", biz.isCustomUploadConnected(),
                "Upload any file via real multipart/form-data POST to your own server.",
                new String[][]{
                        {RealBusinessConnectors.K_UPLOAD_URL, "Upload Endpoint URL (https://...)", "0"},
                        {RealBusinessConnectors.K_UPLOAD_AUTH, "Optional Auth Header", "1"}
                });
    }

    /** v4.9.1: Gmail / IMAP email card with live test that reports the exact server result. */
    private void addMailCard(LinearLayout root) {
        android.content.SharedPreferences prefs = a.getSharedPreferences("callvars", android.content.Context.MODE_PRIVATE);
        String user = prefs.getString("mail_user", "").trim();
        String pass = Tools.cleanMailPassword(Secrets.get(a, Secrets.MAIL_PASS));
        boolean configured = !user.isEmpty() && !pass.isEmpty();
        LinearLayout card = cardBox();
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = Ui.label(a, "Gmail / IMAP Email (read & send)", 14, 0xFF111111);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(badge(configured ? "SAVED" : "NOT CONNECTED", configured ? 0xFF2D7FF9 : 0xFFF59E0B));
        card.addView(row);
        TextView d = Ui.label(a, "", 12, 0xFF555555);
        d.setPadding(0, Ui.dp(a, 3), 0, Ui.dp(a, 8));
        ChatLinks.applyClickableLinks(d, "Reads your inbox over IMAP with an app password (Gmail needs a 16-letter Google App Password: "
                + "[Get Gmail App Password](https://myaccount.google.com/apppasswords)). Set it in Settings > Accounts.",
                url -> { try { a.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))); } catch (Exception ignored) { } });
        card.addView(d);
        card.addView(stackedButtons(null,
                Ui.pill(a, "\uD83E\uDD16 Auto-Fetch Keys", 0xFF5856D6, v -> launchAutoFetch("gmail")),
                Ui.pill(a, "\u2705 Test Live Connection", 0xFF34C759, v -> {
                    Toast.makeText(a, "Testing live IMAP connection\u2026", Toast.LENGTH_SHORT).show();
                    io.execute(() -> {
                        String res;
                        try { res = Tools.testSavedEmail(a); } catch (Exception e) { res = "EMAIL_CONNECTION_FAILED: " + e; }
                        final String fr = res;
                        a.runOnUiThread(() -> new AlertDialog.Builder(a)
                                .setTitle(fr.startsWith("CONNECTED") ? "\u2705 Gmail / IMAP Email" : "\u26A0\uFE0F Gmail / IMAP Email")
                                .setMessage(fr).setPositiveButton("OK", null).show());
                    });
                })));
        root.addView(card, cardParams());
    }

    private void addConnCard(LinearLayout root, String title, String id, boolean connected, String desc, String[][] fields) {
        LinearLayout card = cardBox();
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = Ui.label(a, title, 14, 0xFF111111);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(badge(connected ? "CONNECTED" : "NOT CONNECTED", connected ? 0xFF34C759 : 0xFFF59E0B));
        card.addView(row);

        TextView d = Ui.label(a, desc, 12, 0xFF555555);
        d.setPadding(0, Ui.dp(a, 3), 0, Ui.dp(a, 8));
        card.addView(d);

        card.addView(stackedButtons(
                Ui.pill(a, "Configure Keys", 0xFF2D7FF9, v -> openCredsDialog(title, id, fields)),
                Ui.pill(a, "\uD83E\uDD16 Auto-Fetch Keys", 0xFF5856D6, v -> launchAutoFetch(id)),
                Ui.pill(a, "\u2705 Test Live Connection", 0xFF34C759, v -> runLiveAction("Test " + title, () -> biz.testConnection(id)))));
        root.addView(card, cardParams());
    }

    private void addPaymentCard(LinearLayout root, String title, String id, boolean connected, String desc, String[][] fields) {
        LinearLayout card = cardBox();
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = Ui.label(a, title, 14, 0xFF111111);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(badge(connected ? "CONNECTED" : "NOT CONNECTED", connected ? 0xFF34C759 : 0xFFF59E0B));
        card.addView(row);
        TextView d = Ui.label(a, desc, 12, 0xFF555555);
        d.setPadding(0, Ui.dp(a, 3), 0, Ui.dp(a, 8));
        card.addView(d);
        LinearLayout buttons = stackedButtons(
                Ui.pill(a, "Configure Keys", 0xFF2D7FF9, v -> openCredsDialog(title, id, fields)),
                Ui.pill(a, "\uD83E\uDD16 Auto-Fetch Keys", 0xFF5856D6, v -> launchAutoFetch(id)),
                Ui.pill(a, "\u2705 Test Live Connection", 0xFF34C759, v -> runLiveAction("Test " + title, () -> biz.testConnection(id))));
        android.widget.Button qrBtn = Ui.pill(a, "\uD83D\uDCF1 Show Payment QR", 0xFF111827, v -> PaymentQrDialog.show(a, biz, id, title));
        styleBtn(qrBtn);
        LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 48));
        qp.setMargins(0, Ui.dp(a, 8), 0, 0);
        buttons.addView(qrBtn, qp);
        android.widget.Button upBtn = Ui.pill(a, "\uD83D\uDCF7 Upload QR Pic", 0xFF7C3AED, v -> pickQrImage(id));
        styleBtn(upBtn);
        buttons.addView(upBtn, new LinearLayout.LayoutParams(qp));
        card.addView(buttons);
        root.addView(card, cardParams());
    }

    static final int REQ_PAYMENT_QR = 4981;
    private String pendingQrHint = "";

    void pickQrImage(String hint) {
        pendingQrHint = hint == null ? "" : hint;
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            a.startActivityForResult(i, REQ_PAYMENT_QR);
        } catch (Exception e) {
            try {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.setType("image/*");
                a.startActivityForResult(Intent.createChooser(i, "Pick QR picture"), REQ_PAYMENT_QR);
            } catch (Exception e2) {
                Toast.makeText(a, "No image picker available on this phone.", Toast.LENGTH_LONG).show();
            }
        }
    }

    /** Called from Features.onActivityResult. Returns true if this was the payment QR picker. */
    boolean onActivityResult(int request, int result, Intent data) {
        if (request != REQ_PAYMENT_QR) return false;
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        final Uri uri = data.getData();
        final String hint = pendingQrHint;
        Toast.makeText(a, "Reading QR code from picture\u2026", Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            String decoded;
            android.graphics.Bitmap bmp;
            try {
                bmp = PaymentQrScanner.load(a, uri);
                decoded = PaymentQrScanner.decode(bmp);
            } catch (Exception e) {
                bmp = null;
                decoded = null;
            }
            if (decoded == null) {
                a.runOnUiThread(() -> new AlertDialog.Builder(a).setTitle("\uD83D\uDCF7 Payment QR")
                        .setMessage("No QR code could be read from that picture. Try a clearer photo or a screenshot of the QR code.")
                        .setPositiveButton("OK", null).show());
                return;
            }
            PaymentQrParser.Parsed parsed = PaymentQrParser.parse(decoded, hint);
            String provider = biz.savePaymentQr(parsed);
            if (provider.isEmpty()) {
                final String d = decoded;
                a.runOnUiThread(() -> new AlertDialog.Builder(a).setTitle("\uD83D\uDCF7 Payment QR")
                        .setMessage("Read the QR code, but it isn't a Cash App, Venmo, PayPal, Chime or Square payment link:\n\n" + d
                                + "\n\nTo save it anyway, tap \uD83D\uDCF7 Upload QR Pic on the specific card it belongs to.")
                        .setPositiveButton("OK", null).show());
                return;
            }
            if (bmp != null) PaymentQrScanner.saveImage(a, bmp, provider);
            String test = biz.testConnection(provider).formatted();
            String msg = "\u2705 " + PaymentQrParser.providerName(provider) + " payment QR saved from your picture.\n"
                    + (parsed.url.isEmpty() ? "" : parsed.url + "\n") + "\n" + test;
            a.runOnUiThread(() -> {
                onRefresh.run();
                try { SpokenGuide.say(a, PaymentQrParser.providerName(provider) + " payment QR saved. " + test); } catch (Throwable ignored) { }
                new AlertDialog.Builder(a).setTitle("\uD83D\uDCF7 " + PaymentQrParser.providerName(provider) + " Connected")
                        .setMessage(msg).setPositiveButton("OK", null).show();
            });
        });
        return true;
    }

    private void launchAutoFetch(String cardId) {
        String spec = ConnectionAutoFetch.specForCard(cardId);
        if (autoFetch == null || spec == null) {
            Toast.makeText(a, "Auto-Fetch is not available for this connection.", Toast.LENGTH_SHORT).show();
            return;
        }
        autoFetch.accept(spec);
    }

    private void openCredsDialog(String title, String[][] fields) { openCredsDialog(title, null, fields); }

    private void openCredsDialog(String title, String cardId, String[][] fields) {
        LinearLayout form = new LinearLayout(a);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 8));
        List<EditText> edits = new ArrayList<>();
        for (String[] f : fields) {
            boolean secret = "1".equals(f[2]);
            edits.add(Ui.field(form, f[1], biz.creds().get(f[0]), secret));
        }
        ScrollView sv = new ScrollView(a);
        sv.addView(form);
        AlertDialog.Builder db = new AlertDialog.Builder(a)
                .setTitle(title)
                .setView(sv)
                .setPositiveButton("Save Encrypted", (d, w) -> {
                    for (int i = 0; i < fields.length; i++) {
                        biz.creds().put(fields[i][0], edits.get(i).getText().toString().trim());
                    }
                    Toast.makeText(a, "Saved encrypted credentials for " + title, Toast.LENGTH_SHORT).show();
                    onRefresh.run();
                })
                .setNegativeButton("Cancel", null);
        if (cardId != null && autoFetch != null && ConnectionAutoFetch.specForCard(cardId) != null) {
            db.setNeutralButton("\uD83E\uDD16 Auto-Fetch with Browser Agent", (d, w) -> launchAutoFetch(cardId));
        }
        db.show();
    }

    // ---------- TAB 2: REAL CRM ----------

    void renderCrm(LinearLayout root) {
        List<RealBusinessConnectors.Customer> customers = biz.crm().loadAll();
        Ui.note(root, "Real CRM (" + customers.size() + " real customer(s)). Zero fake or dummy data is ever seeded. "
                + "Sync live customers from Stripe or HubSpot, or add real customers manually.");

        root.addView(Ui.buttonRow(a,
                Ui.pill(a, "Sync Stripe", 0xFF635BFF, v -> runLiveAction("Sync Stripe CRM", biz::syncStripeCustomers)),
                Ui.pill(a, "Sync HubSpot", 0xFFFF7A59, v -> runLiveAction("Sync HubSpot CRM", biz::syncHubSpotContacts)),
                Ui.pill(a, "+ Add Customer", 0xFF34C759, v -> openAddCustomerDialog())));

        if (customers.isEmpty()) {
            LinearLayout empty = cardBox();
            empty.addView(Ui.label(a, "No customers in CRM yet.\nConnect Stripe or HubSpot in Connections and tap Sync, or tap + Add Customer.", 13, 0xFF4B5563));
            root.addView(empty, cardParams());
            return;
        }

        for (RealBusinessConnectors.Customer c : customers) {
            LinearLayout card = cardBox();
            LinearLayout top = new LinearLayout(a);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = Ui.label(a, c.name.isEmpty() ? "(Unnamed)" : c.name, 15, 0xFF111111);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            top.addView(badge(c.source.toUpperCase(), 0xFF2D7FF9));
            card.addView(top);

            StringBuilder info = new StringBuilder();
            if (!c.email.isEmpty()) info.append("Email: ").append(c.email).append('\n');
            if (!c.phone.isEmpty()) info.append("Phone: ").append(c.phone).append('\n');
            if (!c.company.isEmpty()) info.append("Company: ").append(c.company);
            TextView meta = Ui.label(a, info.toString().trim(), 12, 0xFF4B5563);
            meta.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 8));
            card.addView(meta);

            List<Button> btns = new ArrayList<>();
            if (!c.phone.isEmpty()) {
                btns.add(Ui.pill(a, "Dial", 0xFF34C759, v -> dialPhone(c.phone)));
                btns.add(Ui.pill(a, "AI Call", 0xFF2D7FF9, v -> runLiveAction("AI Call " + c.name,
                        () -> biz.placeRealCall(c.phone, "Hello " + c.name + ", calling from CallVarsAI business automation.", null))));
            }
            if (!c.email.isEmpty()) {
                btns.add(Ui.pill(a, "Email", 0xFF5856D6, v -> openQuickEmailDialog(c.email, c.name)));
            }
            btns.add(Ui.pill(a, "Remove", 0xFF8E8E93, v -> {
                biz.crm().delete(c.id.isEmpty() ? c.email : c.id);
                onRefresh.run();
            }));
            card.addView(Ui.buttonRow(a, btns.toArray(new Button[0])));
            root.addView(card, cardParams());
        }
    }

    private void openAddCustomerDialog() {
        LinearLayout form = new LinearLayout(a);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 8));
        EditText name = Ui.field(form, "Full Name", "", false);
        EditText email = Ui.field(form, "Email", "", false);
        EditText phone = Ui.field(form, "Phone (+1...)", "", false);
        EditText company = Ui.field(form, "Company", "", false);
        new AlertDialog.Builder(a)
                .setTitle("Add Real Customer")
                .setView(form)
                .setPositiveButton("Save (and Sync Live if Connected)", (d, w) -> runLiveAction("Add Customer",
                        () -> biz.addRealCustomer(name.getText().toString(), email.getText().toString(),
                                phone.getText().toString(), company.getText().toString(), true)))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openQuickEmailDialog(String to, String name) {
        LinearLayout form = new LinearLayout(a);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 8));
        EditText subj = Ui.field(form, "Subject", "Following up from CallVarsAI", false);
        EditText body = Ui.field(form, "Message", "Hi " + name + ",\n\n", false);
        body.setSingleLine(false);
        body.setMinLines(3);
        new AlertDialog.Builder(a)
                .setTitle("Send Real Email to " + to)
                .setView(form)
                .setPositiveButton("Send Live Email", (d, w) -> runLiveAction("Send Email",
                        () -> biz.sendEmail(to, subj.getText().toString(), body.getText().toString())))
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---------- TAB 3: REAL DIALER & AI ANSWERING SERVICE ----------

    void renderDialer(LinearLayout root) {
        Ui.note(root, "Real Phone Dialer (instant Android tel:), Real Cloud Dialer & SMS (Twilio), and Real AI Answering Service (Vapi).");

        LinearLayout dialCard = cardBox();
        TextView dt = Ui.label(a, "Place Real Call or SMS", 15, 0xFF111111);
        dt.setTypeface(Typeface.DEFAULT_BOLD);
        dialCard.addView(dt);
        EditText phone = Ui.field(dialCard, "Phone Number (e.g. +15551234567)", "", false);
        EditText msg = Ui.field(dialCard, "Spoken Greeting / SMS Message", "Hello, this is a live call from CallVarsAI.", false);
        dialCard.addView(Ui.buttonRow(a,
                Ui.pill(a, "\uD83D\uDCDE Phone Dialer", 0xFF34C759, v -> dialPhone(phone.getText().toString())),
                Ui.pill(a, "\uD83E\uDD16 Vapi AI Call", 0xFF2D7FF9, v -> runLiveAction("Vapi AI Call",
                        () -> biz.vapiPlaceAiCall(phone.getText().toString(), msg.getText().toString())))));
        dialCard.addView(Ui.buttonRow(a,
                Ui.pill(a, "\u260E\uFE0F Twilio Call", 0xFFF22F46, v -> runLiveAction("Twilio Call",
                        () -> biz.twilioPlaceCall(phone.getText().toString(), msg.getText().toString()))),
                Ui.pill(a, "\uD83D\uDCAC Twilio SMS", 0xFF5856D6, v -> runLiveAction("Twilio SMS",
                        () -> biz.twilioSendSms(phone.getText().toString(), msg.getText().toString())))));
        root.addView(dialCard, cardParams());

        LinearLayout logCard = cardBox();
        TextView lt = Ui.label(a, "Live Answering Logs & Transcripts", 15, 0xFF111111);
        lt.setTypeface(Typeface.DEFAULT_BOLD);
        logCard.addView(lt);
        Ui.note(logCard, "Pull real inbound/outbound answered calls, AI summaries, and transcripts from Vapi or Twilio.");
        logCard.addView(Ui.buttonRow(a,
                Ui.pill(a, "Vapi Calls & Transcripts", 0xFF2D7FF9, v -> runLiveAction("Vapi Call Logs", () -> biz.vapiListCalls(false))),
                Ui.pill(a, "Sync Callers to CRM", 0xFF34C759, v -> runLiveAction("Sync Vapi Callers to CRM", () -> biz.vapiListCalls(true)))));
        logCard.addView(Ui.buttonRow(a,
                Ui.pill(a, "Twilio Call Logs", 0xFFF22F46, v -> runLiveAction("Twilio Call Logs", biz::twilioListCalls))));
        root.addView(logCard, cardParams());
    }

    private void dialPhone(String rawNumber) {
        String n = RealBusinessConnectors.normalizePhone(rawNumber);
        if (n.isEmpty()) {
            Toast.makeText(a, "Enter a phone number first.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(n)));
            a.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(a, "Could not open phone dialer: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // ---------- TAB 4: LIVE FLOWS, REAL UPLOAD & REAL DOWNLOAD ----------

    void renderFlowsAndTransfers(LinearLayout root, SwarmModels.SwarmRun latestRun) {
        // 1. Real Download (GitHub-aware!)
        LinearLayout dlCard = cardBox();
        TextView dlt = Ui.label(a, "\u2B07\uFE0F Real Download (GitHub & HTTPS)", 15, 0xFF111111);
        dlt.setTypeface(Typeface.DEFAULT_BOLD);
        dlCard.addView(dlt);
        Ui.note(dlCard, "Downloads real files from GitHub (public or private with your GITHUB_TOKEN) or any HTTPS URL straight to app storage.");
        EditText dlUrl = Ui.field(dlCard, "Download URL (https://github.com/... or any HTTPS link)", "", false);
        EditText dlName = Ui.field(dlCard, "Optional Save Filename", "", false);
        dlCard.addView(Ui.buttonRow(a,
                Ui.pill(a, "Download Real File", 0xFF2D7FF9, v -> runLiveAction("Real Download", () -> {
                    File dir = new File(a.getCacheDir(), "exports");
                    return biz.downloadFile(dlUrl.getText().toString(), dir, dlName.getText().toString());
                }))));
        root.addView(dlCard, cardParams());

        // 2. Real Multi-Step Webhook / HTTP Flow
        LinearLayout flowCard = cardBox();
        TextView ft = Ui.label(a, "\u26A1 Live Multi-Step HTTP / Webhook Flow", 15, 0xFF111111);
        ft.setTypeface(Typeface.DEFAULT_BOLD);
        flowCard.addView(ft);
        Ui.note(flowCard, "Run real HTTPS calls to Zapier, Make, n8n, Slack, or custom APIs. Step 2 can reference {{prev.body}} and {{prev.status}}.");
        EditText step1Url = Ui.field(flowCard, "Step 1 URL (blank = saved WEBHOOK_URL)", biz.creds().get(RealBusinessConnectors.K_WEBHOOK_URL), false);
        EditText step1Body = Ui.field(flowCard, "Step 1 JSON Body", "{\"source\":\"CallVarsAI214\",\"event\":\"live_flow\"}", false);
        EditText step2Url = Ui.field(flowCard, "Optional Step 2 URL (chains after Step 1)", "", false);
        EditText step2Body = Ui.field(flowCard, "Step 2 JSON Body", "{\"prev_status\":{{prev.status}},\"data\":\"{{prev.body}}\"}", false);
        flowCard.addView(Ui.buttonRow(a,
                Ui.pill(a, "Run Live Flow", 0xFF34C759, v -> runLiveAction("Live HTTP Flow", () -> {
                    List<RealBusinessConnectors.FlowStep> steps = new ArrayList<>();
                    steps.add(new RealBusinessConnectors.FlowStep("Step 1", "POST", step1Url.getText().toString(), step1Body.getText().toString(), ""));
                    if (!step2Url.getText().toString().trim().isEmpty()) {
                        steps.add(new RealBusinessConnectors.FlowStep("Step 2", "POST", step2Url.getText().toString(), step2Body.getText().toString(), ""));
                    }
                    return biz.runFlow(steps);
                })),
                Ui.pill(a, "Check Bank Balances", 0xFF5856D6, v -> runLiveAction("Live Bank Balance Check", () -> biz.checkBankBalance("")))));
        root.addView(flowCard, cardParams());

        // 3. Real Upload (GitHub / Cloudinary / Custom Multipart)
        LinearLayout upCard = cardBox();
        TextView ut = Ui.label(a, "\u2B06\uFE0F Real Upload (GitHub / Cloudinary / Multipart)", 15, 0xFF111111);
        ut.setTypeface(Typeface.DEFAULT_BOLD);
        upCard.addView(ut);
        EditText ghRepo = Ui.field(upCard, "GitHub Repo (owner/repo)", "", false);
        EditText ghPath = Ui.field(upCard, "Repo File Path", "reports/callvars_report.md", false);
        EditText payloadText = Ui.field(upCard, "File Content (or leave blank to upload latest Swarm Report)", "", false);
        upCard.addView(Ui.buttonRow(a,
                Ui.pill(a, "Upload to GitHub", 0xFF111827, v -> runLiveAction("GitHub Upload", () -> {
                    String[] parts = ghRepo.getText().toString().trim().split("/", 2);
                    if (parts.length < 2) return new RealBusinessConnectors.Result(false, true, 0, 0, "GitHub Upload", "Enter repo as owner/repo", "");
                    String txt = payloadText.getText().toString().trim();
                    if (txt.isEmpty() && latestRun != null) txt = latestRun.toMarkdownReport();
                    if (txt.isEmpty()) txt = "# CallVarsAI214 Live Upload\nTimestamp: " + System.currentTimeMillis();
                    return biz.uploadGitHub(parts[0], parts[1], ghPath.getText().toString(), txt.getBytes(StandardCharsets.UTF_8), "Upload from CallVarsAI214");
                })),
                Ui.pill(a, "Upload Multipart", 0xFF2D7FF9, v -> runLiveAction("Multipart Upload", () -> {
                    File tmp = writeTempArtifact(payloadText.getText().toString(), latestRun);
                    return biz.uploadMultipart(null, null, tmp, "file");
                })),
                Ui.pill(a, "Cloudinary", 0xFF3448C5, v -> runLiveAction("Cloudinary Upload", () -> {
                    File tmp = writeTempArtifact(payloadText.getText().toString(), latestRun);
                    return biz.uploadCloudinary(tmp);
                }))));
        root.addView(upCard, cardParams());
    }

    private File writeTempArtifact(String text, SwarmModels.SwarmRun latestRun) throws Exception {
        File dir = new File(a.getCacheDir(), "exports");
        if (!dir.isDirectory()) dir.mkdirs();
        File f = new File(dir, "callvars_upload_" + System.currentTimeMillis() + ".md");
        String content = text != null && !text.trim().isEmpty() ? text
                : (latestRun != null ? latestRun.toMarkdownReport() : "CallVarsAI214 live upload artifact");
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        }
        return f;
    }

    // ---------- Shared Live Runner & Result Dialog ----------

    private interface Action { RealBusinessConnectors.Result run() throws Exception; }

    private void runLiveAction(String label, Action action) {
        OrchestratorGuard.LiveOrchestratorState orch = OrchestratorGuard.LiveOrchestratorState.get();
        orch.botStarted("Live Business Automation", "\u26A1 " + label, "Executing live HTTPS request\u2026", 0, 1);
        Toast.makeText(a, "Running live: " + label + "\u2026", Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            RealBusinessConnectors.Result res;
            try {
                res = action.run();
            } catch (Exception e) {
                res = new RealBusinessConnectors.Result(false, true, 0, 0, label, "Error: " + e.getMessage(), "");
            }
            RealBusinessConnectors.Result finalRes = res;
            if (finalRes.ok) {
                orch.botCompleted("\u26A1 " + label, "HTTP " + finalRes.httpCode, finalRes.summary, 1, 1);
                orch.finish(label + " succeeded (HTTP " + finalRes.httpCode + ")", true);
            } else {
                orch.botFailed("\u26A1 " + label, finalRes.summary, 0, 1);
                orch.finish(label + ": " + (finalRes.connected ? "HTTP " + finalRes.httpCode : "NOT_CONNECTED"), false);
            }
            a.runOnUiThread(() -> {
                onRefresh.run();
                AlertDialog.Builder b = new AlertDialog.Builder(a)
                        .setTitle((finalRes.ok ? "\u2705 " : finalRes.connected ? "\u26A0\uFE0F " : "\uD83D\uDD12 ") + label)
                        .setMessage(finalRes.formatted())
                        .setPositiveButton("OK", null);
                // If this was a successful file download, offer 1-tap Share / Open!
                if (finalRes.ok && "Real Download".equals(finalRes.connector) && !finalRes.rawBody.isEmpty()) {
                    File downloaded = new File(finalRes.rawBody);
                    if (downloaded.isFile()) {
                        b.setNeutralButton("Share / Open File", (d, w) -> shareDownloadedFile(downloaded));
                    }
                }
                b.show();
            });
        });
    }

    private void shareDownloadedFile(File file) {
        try {
            Uri uri = FileProvider.getUriForFile(a, a.getPackageName() + ".files", file);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(Intent.createChooser(i, "Open or Share " + file.getName()));
        } catch (Exception e) {
            Toast.makeText(a, "Saved at: " + file.getAbsolutePath(), Toast.LENGTH_LONG).show();
        }
    }

    private LinearLayout cardBox() {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(Ui.dp(a, 12));
        bg.setStroke(Ui.dp(a, 1), 0xFFE5E7EB);
        card.setBackground(bg);
        return card;
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, 0, 0, Ui.dp(a, 10));
        return p;
    }

    private TextView badge(String text, int color) {
        TextView b = new TextView(a);
        b.setText(text);
        b.setTextSize(10);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Color.WHITE);
        b.setPadding(Ui.dp(a, 8), Ui.dp(a, 3), Ui.dp(a, 8), Ui.dp(a, 3));
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(Ui.dp(a, 10));
        b.setBackground(g);
        return b;
    }

    /** v4.9.6: Configure + Auto-Fetch share the first row (equal widths); Test Live Connection gets its own full-width row. */
    private LinearLayout stackedButtons(Button configure, Button autoFetch, Button test) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        int gap = Ui.dp(a, 8);
        if (configure != null) {
            styleBtn(configure);
            top.addView(configure, new LinearLayout.LayoutParams(0, Ui.dp(a, 48), 1f));
        }
        styleBtn(autoFetch);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(0, Ui.dp(a, 48), 1f);
        if (configure != null) ap.setMargins(gap, 0, 0, 0);
        top.addView(autoFetch, ap);
        box.addView(top, new LinearLayout.LayoutParams(-1, -2));
        test.setText("\u2705 Test Live Connection");
        styleBtn(test);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 48));
        tp.setMargins(0, gap, 0, 0);
        box.addView(test, tp);
        return box;
    }

    private void styleBtn(Button b) {
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(0xFFFFFFFF);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(Ui.dp(a, 6), 0, Ui.dp(a, 6), 0);
    }
}
