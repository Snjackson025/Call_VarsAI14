package com.snjackson.callvars;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** v4.9.8: decodes a QR code from a picked picture, fully on-device. */
final class PaymentQrScanner {
    private PaymentQrScanner() {}

    static Bitmap load(Context c, Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, bounds); }
        int max = Math.max(bounds.outWidth, bounds.outHeight);
        int sample = 1;
        while (max / sample > 1600) sample *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) { return BitmapFactory.decodeStream(in, null, o); }
    }

    static String decode(Bitmap bmp) {
        if (bmp == null) return null;
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        LuminanceSource src = new RGBLuminanceSource(w, h, px);
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        LuminanceSource[] sources = {src, src.invert()};
        for (LuminanceSource s : sources) {
            for (int pass = 0; pass < 2; pass++) {
                try {
                    BinaryBitmap bb = new BinaryBitmap(pass == 0 ? new HybridBinarizer(s) : new GlobalHistogramBinarizer(s));
                    Result r = new MultiFormatReader().decode(bb, hints);
                    if (r != null && r.getText() != null) return r.getText();
                } catch (Exception ignored) { }
            }
        }
        return null;
    }

    static File savedImage(Context c, String provider) {
        return new File(new File(c.getFilesDir(), "payment_qr"), provider + ".png");
    }

    static void saveImage(Context c, Bitmap bmp, String provider) {
        try {
            File dir = new File(c.getFilesDir(), "payment_qr");
            if (!dir.exists()) dir.mkdirs();
            try (FileOutputStream out = new FileOutputStream(savedImage(c, provider))) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
        } catch (Exception ignored) { }
    }
}
