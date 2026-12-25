package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** v4.9.31: "Trading & Odds Hub (Kalshi + BetMGM)" - Kalshi Trading Bot and BetMGM Odds & Line Scanner. High contrast. */
final class TradingHubUi {
    final Activity a;
    Dialog dialog;
    LinearLayout body;
    String tab = "kalshi";
    final Handler main = new Handler(Looper.getMainLooper());
    volatile boolean botRunning;
    Thread botThread;
    TextView botLog;
    TextView botState;
    BetMgmOdds.Fetch lastFetch;
    int lastSport;

    TradingHubUi(Activity a) { this.a = a; }

    int dp(int v) { return Ui.dp(a, v); }
    void ui(Runnable r) { a.runOnUiThread(r); }
    void toast(String s) { android.widget.Toast.makeText(a, s, android.widget.Toast.LENGTH_LONG).show(); }

    TextView tv(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextIsSelectable(true);
        return t;
    }
    TextView button(String s, int color, View.OnClickListener l) {
        TextView b = ElevenKeyUi.bigButton(a, s, color, l);
        b.setMinHeight(dp(56));
        return b;
    }
    LinearLayout.LayoutParams top() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(8); return p; }
    LinearLayout card() {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF0F172A); g.setCornerRadius(dp(14)); g.setStroke(dp(2), 0xFF38BDF8);
        c.setBackground(g);
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        return c;
    }
    EditText input(String hint, boolean multi) {
        EditText e = ElevenKeyUi.keyField(a);
        e.setHint(hint);
        e.setTextSize(18);
        e.setHintTextColor(0xFFD1D5DB);
        if (multi) { e.setSingleLine(false); e.setMinLines(3); e.setGravity(Gravity.TOP | Gravity.START); e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); }
        return e;
    }
    EditText number(String hint) {
        EditText e = input(hint, false);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
        return e;
    }
    LinearLayout labeled(String label, View v) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        TextView l = tv(label, 18, 0xFFFDE047, true);   // bright yellow labels for low vision
        wrap.addView(l);
        wrap.addView(v, top());
        return wrap;
    }
    TextView output() {
        TextView t = tv("", 16, Color.WHITE, false);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF000000); g.setCornerRadius(dp(10)); g.setStroke(dp(1), 0xFF38BDF8);
        t.setBackground(g); t.setPadding(dp(10), dp(10), dp(10), dp(10));
        t.setVisibility(View.GONE);
        return t;
    }
    void setOut(TextView t, String s) { ui(() -> { if (t == null) return; t.setText(s); t.setVisibility(s == null || s.isEmpty() ? View.GONE : View.VISIBLE); }); }
    String val(EditText e) { return e == null ? "" : e.getText().toString().trim(); }
    double num(EditText e, double def) { try { return Double.parseDouble(val(e)); } catch (Exception x) { return def; } }
    void openUrl(String url) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { toast("Could not open " + url); }
    }
    void work(Runnable r) { new Thread(r).start(); }

    Spinner spinner(String[] items) {
        Spinner s = new Spinner(a);
        ArrayAdapter<String> ad = new ArrayAdapter<String>(a, android.R.layout.simple_spinner_item, items) {
            @Override public View getView(int pos, View cv, android.view.ViewGroup parent) {
                TextView t = (TextView) super.getView(pos, cv, parent);
                t.setTextColor(Color.WHITE); t.setTextSize(18); t.setBackgroundColor(0xFF1A2233); t.setPadding(dp(10), dp(12), dp(10), dp(12));
                return t;
            }
            @Override public View getDropDownView(int pos, View cv, android.view.ViewGroup parent) {
                TextView t = (TextView) super.getDropDownView(pos, cv, parent);
                t.setTextColor(Color.WHITE); t.setTextSize(18); t.setBackgroundColor(0xFF1A2233); t.setPadding(dp(10), dp(14), dp(10), dp(14));
                return t;
            }
        };
        s.setAdapter(ad);
        s.setBackgroundColor(0xFF1A2233);
        s.setMinimumHeight(dp(52));
        return s;
    }

    void show() { show("kalshi"); }

    void show(String which) {
        if (dialog == null || !dialog.isShowing()) {
            Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            dialog = d;
            LinearLayout page = new LinearLayout(a);
            page.setOrientation(LinearLayout.VERTICAL);
            page.setBackgroundColor(0xFF000000);
            page.setPadding(dp(10), dp(8), dp(10), 0);
            LinearLayout topBar = new LinearLayout(a);
            topBar.setGravity(Gravity.CENTER_VERTICAL);
            topBar.addView(button("\u2715 Close", 0xFF3A3A3C, v -> d.dismiss()));
            TextView title = tv("\uD83D\uDCC8 Trading & Odds Hub", 20, Color.WHITE, true);
            title.setPadding(dp(12), 0, 0, 0);
            topBar.addView(title);
            page.addView(topBar);
            HorizontalScrollView hs = new HorizontalScrollView(a);
            LinearLayout tabs = new LinearLayout(a);
            String[][] ts = {{"kalshi", "\uD83E\uDD16 Kalshi Trading Bot"}, {"betmgm", "\uD83C\uDFC8 BetMGM Odds Scanner"}};
            for (String[] t : ts) {
                final String id = t[0];
                TextView b = button(t[1], 0xFF1E3A8A, v -> render(id));
                b.setTextSize(17);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.setMargins(dp(3), dp(6), dp(3), 0);
                tabs.addView(b, lp);
            }
            hs.addView(tabs);
            page.addView(hs);
            ScrollView sv = new ScrollView(a);
            body = new LinearLayout(a);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(0, dp(6), 0, dp(30));
            sv.addView(body);
            page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
            d.setContentView(Ui.safe(page));
            ElevenKeyUi.keyboardFriendly(d.getWindow());
            d.show();
        }
        render(which);
    }

    void render(String which) {
        tab = which;
        body.removeAllViews();
        if ("betmgm".equals(which)) renderBetMgm(); else renderKalshi();
    }

    // ================================================================== Kalshi

    TextView envBanner;

    void renderKalshi() {
        boolean prod = KalshiClient.isProd(a);
        envBanner = tv("", 19, Color.WHITE, true);
        envBanner.setPadding(dp(12), dp(12), dp(12), dp(12));
        body.addView(envBanner, top());
        updateEnvBanner();
        LinearLayout envRow = new LinearLayout(a);
        envRow.addView(button("\uD83E\uDDEA Demo (Paper Trading)", 0xFF15803D, v -> { KalshiClient.setEnv(a, false); render("kalshi"); }), new LinearLayout.LayoutParams(0, -2, 1f));
        envRow.addView(button("\uD83D\uDCB5 Production (Live Money)", 0xFFB91C1C, v -> confirmProd()), new LinearLayout.LayoutParams(0, -2, 1f));
        body.addView(envRow, top());
        LinearLayout links = new LinearLayout(a);
        links.addView(button("\uD83D\uDD11 Get Kalshi API Key", 0xFF1E3A8A, v -> openUrl("https://kalshi.com/account/profile")), new LinearLayout.LayoutParams(0, -2, 1f));
        links.addView(button("\uD83E\uDDEA Open Kalshi Demo", 0xFF1E3A8A, v -> openUrl("https://demo.kalshi.co")), new LinearLayout.LayoutParams(0, -2, 1f));
        body.addView(links, top());

        // keys
        LinearLayout kc = card();
        kc.addView(tv("Kalshi API Keys", 20, Color.WHITE, true));
        kc.addView(tv(KalshiClient.hasKeys(a) ? "Keys saved (" + KalshiSigner.keyTypeName(KalshiClient.pem(a)) + " key). Also editable in My Keys & Health." : "No Kalshi keys saved yet. Market browsing works without keys; portfolio, orders and the bot need them.", 16, 0xFFE5E7EB, false));
        EditText kid = input("Kalshi Key ID", false);
        EditText pem = input("Paste private key PEM (BEGIN ... PRIVATE KEY)", true);
        kc.addView(labeled("Kalshi Key ID", kid), top());
        kc.addView(labeled("Kalshi Private Key (PEM) - RSA or Ed25519", pem), top());
        kc.addView(button("\uD83D\uDCBE Save Kalshi Keys", 0xFF15803D, v -> {
            android.content.SharedPreferences.Editor ed = KalshiClient.prefs(a).edit();
            if (!val(kid).isEmpty()) ed.putString(KalshiClient.K_KEY_ID, val(kid));
            if (!val(pem).isEmpty()) ed.putString(KalshiClient.K_PEM, val(pem).replace("\\n", "\n"));
            ed.apply();
            if (!val(pem).isEmpty()) {
                try { KalshiSigner.load(val(pem)); toast("Saved. Key type: " + KalshiSigner.keyTypeName(val(pem))); }
                catch (Exception e) { toast("Saved, but the key could not be read: " + e.getMessage()); }
            } else toast("Saved.");
            render("kalshi");
        }), top());
        body.addView(kc, top());

        // market browser
        LinearLayout mc = card();
        mc.addView(tv("\uD83D\uDD0E Public Market Browser (no keys needed)", 20, Color.WHITE, true));
        EditText q = input("Search, e.g. NFL, bitcoin, pope (blank = open markets)", false);
        mc.addView(labeled("Search open markets", q), top());
        TextView mout = output();
        LinearLayout mlist = new LinearLayout(a); mlist.setOrientation(LinearLayout.VERTICAL);
        mc.addView(button("\uD83D\uDCC8 Load Open Markets", 0xFF2563EB, v -> {
            setOut(mout, "Loading live Kalshi markets...");
            work(() -> {
                try {
                    List<KalshiClient.Market> ms = KalshiClient.markets(a, val(q), 200);
                    ui(() -> { mlist.removeAllViews(); setOut(mout, ms.size() + " markets" + (val(q).isEmpty() ? "" : " matching \"" + val(q) + "\"") + " (" + KalshiClient.envName(KalshiClient.isProd(a)) + ")"); });
                    int n = 0;
                    for (KalshiClient.Market m : ms) {
                        if (n++ >= 40) break;
                        ui(() -> {
                            LinearLayout c = card();
                            c.addView(tv(KalshiClient.marketLine(m), 16, Color.WHITE, false));
                            LinearLayout row = new LinearLayout(a);
                            row.addView(button("Order Book", 0xFF1E3A8A, x -> work(() -> { try { String ob = KalshiClient.orderbook(a, m.ticker); ui(() -> new AlertDialog.Builder(a).setTitle("Order book").setMessage(ob).setPositiveButton("OK", null).show()); } catch (Exception e) { toast(e.getMessage()); } })), new LinearLayout.LayoutParams(0, -2, 1f));
                            row.addView(button("Use in Ticket", 0xFF7C3AED, x -> { if (ticketTicker != null) { ticketTicker.setText(m.ticker); toast("Ticker put in the order ticket below."); } }), new LinearLayout.LayoutParams(0, -2, 1f));
                            c.addView(row, top());
                            mlist.addView(c, top());
                        });
                    }
                } catch (Exception e) { setOut(mout, "Could not load markets: " + e.getMessage()); }
            });
        }), top());
        mc.addView(mout, top());
        mc.addView(mlist);
        body.addView(mc, top());

        // portfolio
        LinearLayout pc = card();
        pc.addView(tv("\uD83D\uDCBC Portfolio & Orders", 20, Color.WHITE, true));
        TextView pout = output();
        LinearLayout plist = new LinearLayout(a); plist.setOrientation(LinearLayout.VERTICAL);
        LinearLayout pr = new LinearLayout(a);
        pr.addView(button("Balance", 0xFF2563EB, v -> { setOut(pout, "Loading..."); work(() -> { try { setOut(pout, KalshiClient.balance(a)); } catch (Exception e) { setOut(pout, e.getMessage()); } }); }), new LinearLayout.LayoutParams(0, -2, 1f));
        pr.addView(button("Positions", 0xFF2563EB, v -> { setOut(pout, "Loading..."); work(() -> { try { setOut(pout, KalshiClient.positions(a)); } catch (Exception e) { setOut(pout, e.getMessage()); } }); }), new LinearLayout.LayoutParams(0, -2, 1f));
        pc.addView(pr, top());
        pc.addView(button("\uD83D\uDCCB Open Orders", 0xFF2563EB, v -> {
            setOut(pout, "Loading...");
            work(() -> {
                try {
                    List<KalshiClient.Order> os = KalshiClient.orders(a, "resting");
                    ui(() -> {
                        plist.removeAllViews();
                        setOut(pout, os.isEmpty() ? "No open (resting) orders." : "OPEN ORDERS (" + os.size() + ")");
                        for (KalshiClient.Order o : os) {
                            LinearLayout c = card();
                            c.addView(tv(o.ticker + "  " + o.action + " " + o.side.toUpperCase(Locale.ROOT) + "\nYES price $" + o.price + "  remaining " + o.remaining + "\nid " + o.id, 16, Color.WHITE, false));
                            c.addView(button("\u274C Cancel Order", 0xFFB91C1C, x -> new AlertDialog.Builder(a).setTitle("Cancel this order?")
                                    .setMessage(o.ticker + " (" + KalshiClient.envName(KalshiClient.isProd(a)) + ")")
                                    .setPositiveButton("Cancel order", (dd, w) -> work(() -> { try { String r = KalshiClient.cancel(a, o.id); setOut(pout, r); } catch (Exception e) { setOut(pout, "Cancel failed: " + e.getMessage()); } }))
                                    .setNegativeButton("Keep", null).show()), top());
                            plist.addView(c, top());
                        }
                    });
                } catch (Exception e) { setOut(pout, e.getMessage()); }
            });
        }), top());
        pc.addView(pout, top());
        pc.addView(plist);
        body.addView(pc, top());

        // order ticket
        LinearLayout tc = card();
        tc.addView(tv("\uD83C\uDFAB Manual Order Ticket (limit orders)", 20, Color.WHITE, true));
        ticketTicker = input("e.g. KXNEWPOPE-70-PPAR", false);
        Spinner act = spinner(new String[]{"Buy", "Sell"});
        Spinner side = spinner(new String[]{"YES", "NO"});
        EditText price = number("1 - 99");
        EditText count = number("1");
        tc.addView(labeled("Market ticker", ticketTicker), top());
        tc.addView(labeled("Action", act), top());
        tc.addView(labeled("Side", side), top());
        tc.addView(labeled("Limit price (cents)", price), top());
        tc.addView(labeled("Contracts", count), top());
        TextView tout = output();
        tc.addView(button("\uD83E\uDDEE Show Exact Cost", 0xFF3A3A3C, v -> setOut(tout, KalshiClient.costText(act.getSelectedItemPosition() == 0 ? "buy" : "sell", side.getSelectedItemPosition() == 0 ? "yes" : "no", (int) num(price, 0), num(count, 0)))), top());
        tc.addView(button("\u2705 Review & Place Order", 0xFF15803D, v -> {
            String action = act.getSelectedItemPosition() == 0 ? "buy" : "sell";
            String sd = side.getSelectedItemPosition() == 0 ? "yes" : "no";
            int pc2 = (int) num(price, 0); double cnt = num(count, 0);
            String tk = val(ticketTicker);
            if (tk.isEmpty() || pc2 < 1 || pc2 > 99 || cnt <= 0) { setOut(tout, "Enter a ticker, a price from 1 to 99 cents, and a contract count."); return; }
            boolean live = KalshiClient.isProd(a);
            new AlertDialog.Builder(a).setTitle(live ? "LIVE MONEY order" : "Demo paper order")
                    .setMessage(KalshiClient.envName(live) + "\n\n" + tk + "\n" + KalshiClient.costText(action, sd, pc2, cnt) + "\n\nPlace this order?")
                    .setPositiveButton(live ? "Place LIVE order" : "Place demo order", (dd, w) -> { setOut(tout, "Sending order..."); work(() -> { try { setOut(tout, KalshiClient.placeOrder(a, tk, action, sd, pc2, cnt)); } catch (Exception e) { setOut(tout, "Order failed: " + e.getMessage()); } }); })
                    .setNegativeButton("Cancel", null).show();
        }), top());
        tc.addView(tout, top());
        body.addView(tc, top());

        // bot
        LinearLayout bc = card();
        bc.addView(tv("\uD83E\uDD16 Automated Rule Bot", 20, Color.WHITE, true));
        bc.addView(tv("Rules are saved on this phone. The bot checks them on a timer while this hub is open, and every order passes the safety limits below.", 16, 0xFFE5E7EB, false));
        EditText rt = input("Market ticker", false);
        Spinner rtype = spinner(new String[]{"Buy YES when YES ask <= price", "Buy NO when NO ask <= price", "Take-profit: sell YES when YES bid >= price", "Stop-loss: sell YES when YES bid <= price"});
        EditText rc = number("cents, e.g. 40");
        EditText rn = number("contracts, e.g. 2");
        bc.addView(labeled("Rule market ticker", rt), top());
        bc.addView(labeled("Rule type", rtype), top());
        bc.addView(labeled("Price (cents)", rc), top());
        bc.addView(labeled("Contracts", rn), top());
        LinearLayout rlist = new LinearLayout(a); rlist.setOrientation(LinearLayout.VERTICAL);
        bc.addView(button("\u2795 Save Rule", 0xFF15803D, v -> {
            if (val(rt).isEmpty() || num(rc, 0) < 1 || num(rc, 0) > 99 || num(rn, 0) <= 0) { toast("Enter a ticker, cents 1-99 and contracts."); return; }
            KalshiClient.Rule r = new KalshiClient.Rule();
            r.ticker = val(rt);
            r.type = new String[]{"buy_yes_below", "buy_no_below", "take_profit_yes", "stop_loss_yes"}[rtype.getSelectedItemPosition()];
            r.cents = (int) num(rc, 50); r.count = num(rn, 1);
            List<KalshiClient.Rule> rs = KalshiClient.rules(a); rs.add(r); KalshiClient.saveRules(a, rs);
            toast("Rule saved: " + r.describe());
            showRules(rlist);
        }), top());
        bc.addView(rlist, top());
        showRules(rlist);

        bc.addView(tv("Safety guardrails", 19, 0xFFFDE047, true), top());
        EditText mt = number("5"); mt.setText(String.valueOf(KalshiClient.maxTrade(a)));
        EditText md = number("25"); md.setText(String.valueOf(KalshiClient.maxDay(a)));
        EditText cd = number("30"); cd.setText(String.valueOf(KalshiClient.cooldownSec(a)));
        EditText iv = number("60"); iv.setText(String.valueOf(KalshiClient.intervalSec(a)));
        bc.addView(labeled("Max spend per trade ($)", mt), top());
        bc.addView(labeled("Max daily spend cap ($)", md), top());
        bc.addView(labeled("Cooldown between orders (seconds)", cd), top());
        bc.addView(labeled("Check every (seconds, min 15)", iv), top());
        bc.addView(button("\uD83D\uDCBE Save Safety Limits", 0xFF1E3A8A, v -> {
            KalshiClient.prefs(a).edit()
                    .putLong(KalshiClient.K_MAX_TRADE, Double.doubleToLongBits(Math.max(0, num(mt, 5))))
                    .putLong(KalshiClient.K_MAX_DAY, Double.doubleToLongBits(Math.max(0, num(md, 25))))
                    .putInt(KalshiClient.K_COOLDOWN, (int) Math.max(0, num(cd, 30)))
                    .putInt(KalshiClient.K_INTERVAL, (int) Math.max(15, num(iv, 60)))
                    .apply();
            toast("Safety limits saved.");
        }), top());

        botState = tv("", 18, Color.WHITE, true);
        bc.addView(botState, top());
        LinearLayout br = new LinearLayout(a);
        br.addView(button("\u25B6\uFE0F Start Bot", 0xFF15803D, v -> startBot()), new LinearLayout.LayoutParams(0, -2, 1f));
        br.addView(button("\u23F8 Pause Bot", 0xFF3A3A3C, v -> { stopBot(); KalshiClient.log(a, "Bot paused."); refreshBot(); }), new LinearLayout.LayoutParams(0, -2, 1f));
        bc.addView(br, top());
        bc.addView(button("\uD83D\uDED1 STOP / KILL SWITCH", 0xFFDC2626, v -> {
            KalshiClient.setKilled(a, true); stopBot();
            KalshiClient.log(a, "KILL SWITCH pressed. Bot stopped; no orders will be sent.");
            refreshBot(); toast("Kill switch ON. Bot stopped.");
        }), top());
        bc.addView(button("\u267B\uFE0F Reset Kill Switch", 0xFFB45309, v -> { KalshiClient.setKilled(a, false); KalshiClient.log(a, "Kill switch reset."); refreshBot(); }), top());
        bc.addView(button("\uD83D\uDD04 Run One Check Now", 0xFF2563EB, v -> work(() -> { KalshiClient.runBotOnce(a); refreshBot(); })), top());
        botLog = output();
        bc.addView(tv("Activity log", 18, Color.WHITE, true), top());
        bc.addView(botLog, top());
        bc.addView(button("\uD83E\uDDF9 Clear Log", 0xFF3A3A3C, v -> { KalshiClient.prefs(a).edit().putString(KalshiClient.K_LOG, "").apply(); refreshBot(); }), top());
        body.addView(bc, top());
        refreshBot();
    }

    EditText ticketTicker;

    void updateEnvBanner() {
        if (envBanner == null) return;
        boolean prod = KalshiClient.isProd(a);
        envBanner.setText(prod ? "\u26A0\uFE0F PRODUCTION - LIVE MONEY. Orders use real funds." : "\uD83E\uDDEA DEMO - Paper Trading (default). No real money.");
        GradientDrawable g = new GradientDrawable();
        g.setColor(prod ? 0xFF7F1D1D : 0xFF14532D); g.setCornerRadius(dp(12)); g.setStroke(dp(3), prod ? 0xFFFCA5A5 : 0xFF86EFAC);
        envBanner.setBackground(g);
    }

    void confirmProd() {
        new AlertDialog.Builder(a).setTitle("Switch to PRODUCTION (Live Money)?")
                .setMessage("Production orders use REAL money from your Kalshi account. Production needs API keys created on kalshi.com (Demo keys do not work there).\n\nSwitch to Production?")
                .setPositiveButton("Yes, use LIVE money", (d, w) -> { KalshiClient.setEnv(a, true); KalshiClient.log(a, "Switched to PRODUCTION (live money)."); render("kalshi"); })
                .setNegativeButton("Stay on Demo", null).show();
    }

    void showRules(LinearLayout list) {
        list.removeAllViews();
        List<KalshiClient.Rule> rs = KalshiClient.rules(a);
        if (rs.isEmpty()) { list.addView(tv("No rules yet.", 16, 0xFFD1D5DB, false)); return; }
        for (KalshiClient.Rule r : rs) {
            LinearLayout c = card();
            c.addView(tv((r.done ? "[DONE] " : r.enabled ? "[ON] " : "[OFF] ") + r.describe(), 16, Color.WHITE, false));
            LinearLayout row = new LinearLayout(a);
            row.addView(button(r.enabled ? "Turn Off" : "Turn On", 0xFF1E3A8A, v -> { List<KalshiClient.Rule> all = KalshiClient.rules(a); for (KalshiClient.Rule x : all) if (x.id.equals(r.id)) { x.enabled = !x.enabled; x.done = false; } KalshiClient.saveRules(a, all); showRules(list); }), new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(button("Delete", 0xFFB91C1C, v -> { List<KalshiClient.Rule> all = KalshiClient.rules(a); all.removeIf(x -> x.id.equals(r.id)); KalshiClient.saveRules(a, all); showRules(list); }), new LinearLayout.LayoutParams(0, -2, 1f));
            c.addView(row, top());
            list.addView(c, top());
        }
    }

    void refreshBot() {
        ui(() -> {
            if (botState != null) botState.setText("Bot: " + (botRunning ? "RUNNING" : "stopped") + (KalshiClient.killed(a) ? "  |  KILL SWITCH ON" : "")
                    + "  |  " + (KalshiClient.isProd(a) ? "LIVE" : "DEMO") + String.format(Locale.US, "  |  spent today $%.2f of $%.2f", KalshiClient.spentToday(a), KalshiClient.maxDay(a)));
            setOut(botLog, KalshiClient.logText(a));
        });
    }

    void startBot() {
        if (KalshiClient.killed(a)) { toast("Kill switch is ON. Tap Reset Kill Switch first."); return; }
        if (botRunning) { toast("Bot is already running."); return; }
        Runnable go = () -> {
            botRunning = true;
            KalshiClient.log(a, "Bot started (" + (KalshiClient.isProd(a) ? "LIVE" : "DEMO") + "), checking every " + KalshiClient.intervalSec(a) + "s.");
            refreshBot();
            botThread = new Thread(() -> {
                while (botRunning && !KalshiClient.killed(a)) {
                    KalshiClient.runBotOnce(a);
                    refreshBot();
                    int wait = Math.max(15, KalshiClient.intervalSec(a));
                    for (int i = 0; i < wait && botRunning; i++) try { Thread.sleep(1000); } catch (InterruptedException e) { return; }
                }
                botRunning = false;
                refreshBot();
            });
            botThread.start();
        };
        if (KalshiClient.isProd(a)) {
            new AlertDialog.Builder(a).setTitle("Start bot on PRODUCTION (Live Money)?")
                    .setMessage("The bot will place REAL orders when rules trigger, within your safety limits.")
                    .setPositiveButton("Start LIVE bot", (d, w) -> go.run()).setNegativeButton("Cancel", null).show();
        } else go.run();
    }

    void stopBot() { botRunning = false; if (botThread != null) botThread.interrupt(); }

    // ================================================================== BetMGM

    void renderBetMgm() {
        LinearLayout banner = card();
        banner.addView(tv("\uD83C\uDFC8 BetMGM Odds & Line Scanner", 21, Color.WHITE, true));
        banner.addView(tv("Odds scanner only. BetMGM does not allow automated bot bet placement, so this scans live BetMGM odds, finds line moves, +EV edges and arbitrage against other books and Kalshi, then opens BetMGM so you can place the wager yourself.", 16, 0xFFFDE047, false));
        body.addView(banner, top());

        LinearLayout kc = card();
        kc.addView(tv("Odds API Key", 20, Color.WHITE, true));
        kc.addView(tv(BetMgmOdds.key(a).isEmpty() ? "No odds key saved yet." : "Odds key saved (also in My Keys & Health).", 16, 0xFFE5E7EB, false));
        EditText key = input("Paste The Odds API key or TheRundown key", false);
        kc.addView(labeled("TheRundown / Odds API Key", key), top());
        Spinner prov = spinner(new String[]{"Auto (The Odds API, then TheRundown)", "The Odds API", "TheRundown", "TheRundown via RapidAPI"});
        String p = SecureStore.get(a).getString(BetMgmOdds.K_PROVIDER, "auto");
        prov.setSelection(p.equals("oddsapi") ? 1 : p.equals("rundown") ? 2 : p.equals("rundown_rapid") ? 3 : 0);
        kc.addView(labeled("Provider", prov), top());
        kc.addView(button("\uD83D\uDCBE Save Odds Key & Provider", 0xFF15803D, v -> {
            android.content.SharedPreferences.Editor ed = SecureStore.get(a).edit();
            if (!val(key).isEmpty()) ed.putString(BetMgmOdds.K_ODDS_KEY, val(key));
            ed.putString(BetMgmOdds.K_PROVIDER, new String[]{"auto", "oddsapi", "rundown", "rundown_rapid"}[prov.getSelectedItemPosition()]).apply();
            toast("Saved.");
        }), top());
        LinearLayout links = new LinearLayout(a);
        links.setOrientation(LinearLayout.VERTICAL);
        links.addView(button("\uD83D\uDD11 Get free TheRundown key", 0xFF1E3A8A, v -> openUrl("https://therundown.io/betmgm-odds-api")), top());
        links.addView(button("\uD83D\uDD11 Get free The Odds API key", 0xFF1E3A8A, v -> openUrl("https://the-odds-api.com/")), top());
        links.addView(button("\uD83C\uDFC8 Open BetMGM", 0xFFB45309, v -> openUrl("https://sports.betmgm.com")), top());
        kc.addView(links);
        body.addView(kc, top());

        LinearLayout sc = card();
        sc.addView(tv("\uD83D\uDCE1 Live BetMGM Odds & Edge Scan", 20, Color.WHITE, true));
        String[] names = new String[BetMgmOdds.ODDS_API_SPORTS.length];
        for (int i = 0; i < names.length; i++) names[i] = BetMgmOdds.ODDS_API_SPORTS[i][1];
        Spinner sport = spinner(names);
        sc.addView(labeled("Sport", sport), top());
        EditText date = input("YYYY-MM-DD (TheRundown only)", false);
        date.setText(new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date()));
        sc.addView(labeled("Date", date), top());
        TextView sout = output();
        CheckBox speak = new CheckBox(a);
        speak.setText("Speak triggered alerts out loud"); speak.setTextColor(Color.WHITE); speak.setTextSize(17);
        sc.addView(button("\uD83D\uDD0E Scan BetMGM Odds", 0xFF2563EB, v -> {
            setOut(sout, "Scanning live BetMGM odds...");
            int idx = sport.getSelectedItemPosition();
            work(() -> {
                try {
                    BetMgmOdds.Fetch f = BetMgmOdds.fetch(a, idx, val(date));
                    lastFetch = f; lastSport = idx;
                    String txt = BetMgmOdds.analyze(a, f, names[idx]);
                    String al = BetMgmOdds.checkAlerts(a, f, names[idx]);
                    setOut(sout, txt + "\n\n" + al);
                    if (speak.isChecked() && al.startsWith("ALERT")) speakOut(al);
                } catch (Exception e) { setOut(sout, "Scan failed: " + e.getMessage()); }
            });
        }), top());
        sc.addView(button("\u2696\uFE0F Compare BetMGM vs Kalshi", 0xFF7C3AED, v -> {
            if (lastFetch == null) { setOut(sout, "Run a BetMGM scan first."); return; }
            setOut(sout, "Comparing with Kalshi markets...");
            work(() -> setOut(sout, BetMgmOdds.kalshiCompare(a, lastFetch)));
        }), top());
        sc.addView(speak, top());
        sc.addView(sout, top());
        body.addView(sc, top());

        LinearLayout ac = card();
        ac.addView(tv("\uD83D\uDD14 Watch Alerts", 20, Color.WHITE, true));
        ac.addView(tv("Example: NFL, Chiefs, alert when BetMGM moneyline is +150 or better.", 16, 0xFFE5E7EB, false));
        Spinner asp = spinner(names);
        EditText team = input("Team or game, e.g. Chiefs", false);
        Spinner mk = spinner(new String[]{"Moneyline", "Spread", "Total"});
        EditText thr = number("e.g. +150 or -120");
        ac.addView(labeled("Sport", asp), top());
        ac.addView(labeled("Team / game", team), top());
        ac.addView(labeled("Market", mk), top());
        ac.addView(labeled("Target American odds (or better)", thr), top());
        TextView aout = output();
        LinearLayout alist = new LinearLayout(a); alist.setOrientation(LinearLayout.VERTICAL);
        ac.addView(button("\u2795 Save Watch Alert", 0xFF15803D, v -> {
            if (val(team).isEmpty() || num(thr, 0) == 0) { toast("Enter a team and target odds."); return; }
            try {
                JSONArray arr = BetMgmOdds.alerts(a);
                arr.put(new JSONObject().put("sport", names[asp.getSelectedItemPosition()]).put("team", val(team))
                        .put("market", new String[]{"h2h", "spreads", "totals"}[mk.getSelectedItemPosition()]).put("threshold", num(thr, 0)));
                BetMgmOdds.saveAlerts(a, arr);
                toast("Alert saved.");
                showAlerts(alist);
            } catch (Exception e) { toast(e.getMessage()); }
        }), top());
        ac.addView(alist, top());
        showAlerts(alist);
        ac.addView(button("\uD83D\uDD14 Check Alerts on Last Scan", 0xFF2563EB, v -> {
            if (lastFetch == null) { setOut(aout, "Run a BetMGM scan first."); return; }
            String r = BetMgmOdds.checkAlerts(a, lastFetch, names[lastSport]);
            setOut(aout, r + "\n\n" + BetMgmOdds.alertLog(a));
            if (speak.isChecked() && r.startsWith("ALERT")) speakOut(r);
        }), top());
        ac.addView(button("\uD83D\uDCDC Triggered Alert Log", 0xFF3A3A3C, v -> setOut(aout, BetMgmOdds.alertLog(a))), top());
        ac.addView(aout, top());
        body.addView(ac, top());
    }

    void showAlerts(LinearLayout list) {
        list.removeAllViews();
        JSONArray arr = BetMgmOdds.alerts(a);
        list.addView(tv(BetMgmOdds.alertsText(a), 16, Color.WHITE, false));
        if (arr.length() > 0) list.addView(button("\uD83D\uDDD1 Delete All Alerts", 0xFFB91C1C, v -> { BetMgmOdds.saveAlerts(a, new JSONArray()); showAlerts(list); }), top());
    }

    void speakOut(String text) {
        ui(() -> {
            try {
                android.speech.tts.TextToSpeech[] t = new android.speech.tts.TextToSpeech[1];
                t[0] = new android.speech.tts.TextToSpeech(a, st -> { if (st == android.speech.tts.TextToSpeech.SUCCESS) t[0].speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "betmgm"); });
            } catch (Exception ignored) { }
        });
    }
}
