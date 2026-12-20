package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.common.BitMatrix;

/** v4.9.8: large, low-vision-friendly payment QR dialog with amount, copy and share. */
final class PaymentQrDialog {
    private PaymentQrDialog() {}

    static void show(Activity a, RealBusinessConnectors biz, String id, String title) {
        String base = biz.paymentLinkFor(id);
        if (base.isEmpty()) {
            new AlertDialog.Builder(a).setTitle("\uD83D\uDCF1 " + title)
                    .setMessage("No payment link saved yet. Tap Configure Keys and enter your "
                            + ("square".equals(id) ? "Square Payment Link URL" : "paypal".equals(id) ? "PayPal.Me handle"
                            : "cashapp".equals(id) ? "$Cashtag" : "venmo".equals(id) ? "Venmo @handle" : "Chime $ChimeSign or pay link")
                            + ", then tap Show Payment QR again.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        boolean amountSupported = "paypal".equals(id) || "cashapp".equals(id) || "venmo".equals(id);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 8));

        ImageView qr = new ImageView(a);
        qr.setBackgroundColor(Color.WHITE);
        int size = Ui.dp(a, 280);
        box.addView(qr, new LinearLayout.LayoutParams(size, size));

        TextView urlText = new TextView(a);
        urlText.setTextSize(16);
        urlText.setTypeface(Typeface.DEFAULT_BOLD);
        urlText.setTextColor(0xFF111111);
        urlText.setGravity(Gravity.CENTER);
        urlText.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 6));
        urlText.setTextIsSelectable(true);
        box.addView(urlText);

        final String[] current = {base};
        Runnable render = () -> {
            String url = current[0];
            urlText.setText(url);
            java.io.File saved = PaymentQrScanner.savedImage(a, id);
            if (saved.isFile() && url.equals(base)) {
                android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(saved.getAbsolutePath());
                if (b != null) { qr.setImageBitmap(b); urlText.setText(url + "\n(your uploaded QR picture)"); return; }
            }
            BitMatrix m = PaymentLinks.qrMatrix(url, 800);
            if (m == null) { qr.setImageBitmap(null); return; }
            Bitmap bmp = Bitmap.createBitmap(m.getWidth(), m.getHeight(), Bitmap.Config.RGB_565);
            for (int y = 0; y < m.getHeight(); y++)
                for (int x = 0; x < m.getWidth(); x++)
                    bmp.setPixel(x, y, m.get(x, y) ? Color.BLACK : Color.WHITE);
            qr.setImageBitmap(bmp);
        };

        if (amountSupported) {
            EditText amount = new EditText(a);
            amount.setHint("Amount ($) optional");
            amount.setTextSize(18);
            amount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            amount.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
                @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
                @Override public void afterTextChanged(Editable s) {
                    current[0] = biz.paymentLinkFor(id, s.toString());
                    render.run();
                }
            });
            box.addView(amount, new LinearLayout.LayoutParams(-1, -2));
        }
        render.run();

        LinearLayout btns = new LinearLayout(a);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        android.widget.Button copy = Ui.pill(a, "\uD83D\uDCCB Copy Link", 0xFF5856D6, v -> {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Payment link", current[0]));
            Toast.makeText(a, "Payment link copied", Toast.LENGTH_SHORT).show();
        });
        android.widget.Button share = Ui.pill(a, "\uD83D\uDCE4 Share Link", 0xFF2D7FF9, v -> {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, current[0]);
            a.startActivity(Intent.createChooser(i, "Share payment link"));
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, Ui.dp(a, 50), 1f);
        bp.setMargins(Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 4), 0);
        btns.addView(copy, bp);
        btns.addView(share, new LinearLayout.LayoutParams(bp));
        box.addView(btns, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        new AlertDialog.Builder(a).setTitle("\uD83D\uDCF1 " + title + " Payment QR")
                .setView(sv).setPositiveButton("Close", null).show();
    }
}
