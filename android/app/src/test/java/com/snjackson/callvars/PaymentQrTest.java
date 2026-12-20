package com.snjackson.callvars;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeWriter;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.*;

/** v4.9.8 payment links, QR parser, and QR encode/decode. Synthetic values only. */
public class PaymentQrTest {

    @Test public void normalizesHandlesAndAmounts() {
        assertEquals("ShopTag", PaymentLinks.cashTag("https://cash.app/$ShopTag"));
        assertEquals("https://cash.app/$ShopTag/25", PaymentLinks.cashAppUrl("$ShopTag", "25"));
        assertEquals("seller", PaymentLinks.venmoHandle("@seller"));
        assertEquals("https://venmo.com/u/seller?txn=pay&amount=25&note=Lunch", PaymentLinks.venmoUrl("https://venmo.com/u/seller", "25", "Lunch"));
        assertEquals("MyShop", PaymentLinks.paypalHandle("https://paypal.me/MyShop"));
        assertEquals("https://paypal.me/MyShop/10", PaymentLinks.paypalMeUrl("paypal.me/MyShop", "10"));
        assertEquals("https://www.chime.com/pay/$MySign", PaymentLinks.chimeUrl("$MySign"));
        assertEquals("https://square.link/u/abc", PaymentLinks.squarePayUrl("square.link/u/abc"));
    }

    @Test public void abaChecksum() {
        assertTrue(PaymentLinks.validAbaRouting("031101279"));
        assertTrue(PaymentLinks.validAbaRouting("103100195"));
        assertFalse(PaymentLinks.validAbaRouting("031101278"));
        assertFalse(PaymentLinks.validAbaRouting("12345"));
    }

    @Test public void qrMatrixIsSquare() {
        BitMatrix m = PaymentLinks.qrMatrix("https://cash.app/$ShopTag", 400);
        assertNotNull(m);
        assertEquals(m.getWidth(), m.getHeight());
        assertTrue(m.getWidth() > 20);
    }

    @Test public void parsesPaymentQrPayloads() {
        PaymentQrParser.Parsed cash = PaymentQrParser.parse("https://cash.app/$ShopTag", "");
        assertEquals("cashapp", cash.provider);
        assertEquals("ShopTag", cash.value);

        PaymentQrParser.Parsed venmoU = PaymentQrParser.parse("https://venmo.com/u/seller", "");
        assertEquals("venmo", venmoU.provider);
        assertEquals("seller", venmoU.value);

        PaymentQrParser.Parsed venmoCode = PaymentQrParser.parse("https://venmo.com/code?user_id=1234567890", "");
        assertEquals("venmo", venmoCode.provider);
        assertEquals("https://venmo.com/code?user_id=1234567890", venmoCode.url);

        PaymentQrParser.Parsed pp = PaymentQrParser.parse("https://paypal.me/MyShop", "");
        assertEquals("paypal", pp.provider);
        assertEquals("MyShop", pp.value);

        PaymentQrParser.Parsed ppQr = PaymentQrParser.parse("https://www.paypal.com/qrcodes/managed/abc123", "");
        assertEquals("paypal", ppQr.provider);
        assertEquals("https://www.paypal.com/qrcodes/managed/abc123", ppQr.url);

        PaymentQrParser.Parsed chime = PaymentQrParser.parse("https://www.chime.com/pay/$MySign", "");
        assertEquals("chime", chime.provider);

        PaymentQrParser.Parsed sign = PaymentQrParser.parse("$MySign", "chime");
        assertEquals("chime", sign.provider);

        PaymentQrParser.Parsed sq = PaymentQrParser.parse("https://square.link/u/abc123", "");
        assertEquals("square", sq.provider);
        assertEquals("https://square.link/u/abc123", sq.url);

        PaymentQrParser.Parsed custom = PaymentQrParser.parse("https://bank.example.com/pay/qr/xyz", "chime");
        assertEquals("chime", custom.provider);
        assertEquals("https://bank.example.com/pay/qr/xyz", custom.url);

        PaymentQrParser.Parsed unknown = PaymentQrParser.parse("https://example.com/hello", "");
        assertFalse(unknown.known());
    }

    @Test public void qrEncodeDecodeRoundTrip() throws Exception {
        String payload = "https://cash.app/$ShopTag";
        BitMatrix m = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 320, 320);
        int w = m.getWidth(), h = m.getHeight();
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = m.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
        RGBLuminanceSource src = new RGBLuminanceSource(w, h, px);
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        Result hybrid = new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(src)), hints);
        assertEquals(payload, hybrid.getText());
        Result hist = new MultiFormatReader().decode(new BinaryBitmap(new GlobalHistogramBinarizer(src)), hints);
        assertEquals(payload, hist.getText());
        assertEquals("cashapp", PaymentQrParser.parse(hybrid.getText(), "").provider);
    }

    @Test public void paymentCardsAreRecognizedAndSaved() throws Exception {
        String ui = new String(Files.readAllBytes(Paths.get("src/main/java/com/snjackson/callvars/RealBusinessUi.java")), StandardCharsets.UTF_8);
        Set<String> ids = new LinkedHashSet<>();
        Matcher m = Pattern.compile("add(?:Conn|Payment)Card\\(root, \"[^\"]+\", \"([a-z_]+)\"").matcher(ui);
        while (m.find()) ids.add(m.group(1));
        for (String need : new String[]{"square", "paypal", "cashapp", "venmo", "chime"}) assertTrue(need, ids.contains(need));
        assertTrue(ui.contains("Upload QR Pic"));
        assertTrue(ui.contains("Scan Payment QR Pic to Auto-Connect"));
        RealBusinessConnectors biz = new RealBusinessConnectors(RealBusinessConnectors.fromMap(new HashMap<>()),
                new RealBusinessConnectors.CrmStore(Files.createTempDirectory("crm").toFile()));
        for (String id : ids) {
            RealBusinessConnectors.Result r = biz.testConnection(id);
            assertFalse(id + " -> " + r.formatted(), r.formatted().contains("Unknown connector"));
        }
        assertEquals("cashapp", biz.savePaymentQr(PaymentQrParser.parse("https://cash.app/$ShopTag", "")));
        assertTrue(biz.isCashAppConnected());
        assertEquals("https://cash.app/$ShopTag", biz.paymentLinkFor("cashapp"));
        assertEquals("venmo", biz.savePaymentQr(PaymentQrParser.parse("https://venmo.com/code?user_id=99", "")));
        assertEquals("https://venmo.com/code?user_id=99", biz.paymentLinkFor("venmo"));
    }
}
