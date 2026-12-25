package com.snjackson.callvars;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.List;

import static org.junit.Assert.*;

/** v4.9.31: Kalshi Trading Bot signing, guardrails, endpoints, and BetMGM odds math. Throwaway test keys only. */
public class TradingOddsHubTest {

    static final String RSA_PKCS8 = "-----BEGIN PRIVATE KEY-----\nMIIEvwIBADANBgkqhkiG9w0BAQEFAASCBKkwggSlAgEAAoIBAQDCdPcbV7rGyJCv\n7OG6VTCccun5iajx/fh5UUbdluOmOGA0Acy9l0DfgljbcXsrrQ7GmNvL+Ei6d0yG\nXyqM/9sgk+9czBLFLh5ZShJ3LMNKTjv5JclWTYRcAnNis7F7+1IfYRselxQxA4OV\nsjP8arfetc5GdRqQgH7ZsEGn4J5oWiP2PlSlcvPstmqlMtgtZGfcBZ5AINfLLOWj\nzuh5S0wpyhhe1BfAgkDPxSn9CAevrZHdKJSk1I5VnRTWX9N0lUxCfhyrdS0TGL+S\njmCQoO6VMNj4e3oky6TySLgwe3chiqJDoi3CTaesa9Execz2KcTZJE+bF+DLuPYV\n1wfyeCaZAgMBAAECggEAFi0kqTeeE2F4LrgDHi7s9kqcqFqsq7xdA+ji/g5hM+ml\n/whdgxmmylahL5WHiHmZ/8ga+O39zVYhoglkXuQm51Y3rAuR8G7MAz7RUEoIk4bM\njCNlDLSWba/R3OXFTfBhczat0xVDtjtCXGYQS68X/Qwa1Coyt1wQG19gfXa+WgQK\nwvAhnRti/pWVspXa5LqkuqxtJcmQAeK6DcMZdbihKaATOLlm1vYhxqzCeQ+GbFo6\nf6PHRM49FrqK3+oQOvqbcBxD8ieqWFFJT9QkeepV3zVeHYWER3d1rsXopP5EGL31\nSaVwyuqqDk8bNcGoWAUgdffws+7xwnZmKGQfeWtdIQKBgQDj+pApNrBcAYXD8c6g\nolqVcPNVMnVIW2q2Jhnbo///z5Ja6BcdNZefWnwHR0njl83UQ9FmiW1LRB+Giq4C\naguadY68MbEEUQeydsEB3l1mxkmejpON0QVGrCCql4OjAfmwCp9WeL4Mpy/DQc/r\nOaNT10kVh6Lf10p1v41T4sVN9QKBgQDaW5/Dz91gBTOn3AeeAVxjU/IpvVvlojiQ\nEK15CqfitdV55C+88enaFVyNK+mXHaytBobT74JTIjfVC3ldO8N/bOcEdc5q7wSY\nnQUNp2mOviVQ681rO1PtTYAZ1DFnPFYIFs12EVZwlUJOBsnNILJEgrLsZYl/Om/8\ntqnjRr9LlQKBgQCUqLu+lDHWHQwL5K7XYmbtEdUqlheSUkI4eoncBooVVlZaPwNr\ngZnYSJmd6WeOKFwIcRyn3y9MqCRiiCXF3z6nvsaPg1ups+jv/64FuOlw7hXtdY1U\nKZtmJTG768bj0ZLur06NhXhwKcjkaxLYkSImtriqeGLF0c51D65pp/L+zQKBgQCb\nNo/dR49rpqbuReggN4VtkYlMhC6jj2k3drNom9t0up4RM9N/MlJxU8fjDXjQkyZg\nI4iJc/GmmGcpiCtvy4COvmGEeR0OQ/J3bP3fk8Xj0mOCHut4ssZYo0NQmNW5NVlO\nDK9lorNX+bEU95xQtFIjgugeQ5q2FlruPwWJ6Ysm9QKBgQCcEi1qsX8+hxDt7kkd\nLbUrnoWuhbBGlcZA4e57TSHz2EgXeCjz34y2/re6hGL9BARHIfd1Ial23apzLGzo\nmHAgEFoh+shFnMwfevJTazs7TKiiAlTbDr5Lu9KGa0CDIhXP4BP4zq1iMWT3/HN/\ne6ORwfZDuecFPUEi8fWQqI1uaw==\n-----END PRIVATE KEY-----\n";
    static final String RSA_PKCS1 = "-----BEGIN RSA PRIVATE KEY-----\nMIIEpQIBAAKCAQEAwnT3G1e6xsiQr+zhulUwnHLp+Ymo8f34eVFG3ZbjpjhgNAHM\nvZdA34JY23F7K60Oxpjby/hIundMhl8qjP/bIJPvXMwSxS4eWUoSdyzDSk47+SXJ\nVk2EXAJzYrOxe/tSH2EbHpcUMQODlbIz/Gq33rXORnUakIB+2bBBp+CeaFoj9j5U\npXLz7LZqpTLYLWRn3AWeQCDXyyzlo87oeUtMKcoYXtQXwIJAz8Up/QgHr62R3SiU\npNSOVZ0U1l/TdJVMQn4cq3UtExi/ko5gkKDulTDY+Ht6JMuk8ki4MHt3IYqiQ6It\nwk2nrGvRMXnM9inE2SRPmxfgy7j2FdcH8ngmmQIDAQABAoIBABYtJKk3nhNheC64\nAx4u7PZKnKharKu8XQPo4v4OYTPppf8IXYMZpspWoS+Vh4h5mf/IGvjt/c1WIaIJ\nZF7kJudWN6wLkfBuzAM+0VBKCJOGzIwjZQy0lm2v0dzlxU3wYXM2rdMVQ7Y7Qlxm\nEEuvF/0MGtQqMrdcEBtfYH12vloECsLwIZ0bYv6VlbKV2uS6pLqsbSXJkAHiug3D\nGXW4oSmgEzi5Ztb2IcaswnkPhmxaOn+jx0TOPRa6it/qEDr6m3AcQ/InqlhRSU/U\nJHnqVd81Xh2FhEd3da7F6KT+RBi99UmlcMrqqg5PGzXBqFgFIHX38LPu8cJ2Zihk\nH3lrXSECgYEA4/qQKTawXAGFw/HOoKJalXDzVTJ1SFtqtiYZ26P//8+SWugXHTWX\nn1p8B0dJ45fN1EPRZoltS0QfhoquAmoLmnWOvDGxBFEHsnbBAd5dZsZJno6TjdEF\nRqwgqpeDowH5sAqfVni+DKcvw0HP6zmjU9dJFYei39dKdb+NU+LFTfUCgYEA2luf\nw8/dYAUzp9wHngFcY1PyKb1b5aI4kBCteQqn4rXVeeQvvPHp2hVcjSvplx2srQaG\n0++CUyI31Qt5XTvDf2znBHXOau8EmJ0FDadpjr4lUOvNaztT7U2AGdQxZzxWCBbN\ndhFWcJVCTgbJzSCyRIKy7GWJfzpv/Lap40a/S5UCgYEAlKi7vpQx1h0MC+Su12Jm\n7RHVKpYXklJCOHqJ3AaKFVZWWj8Da4GZ2EiZnelnjihcCHEcp98vTKgkYoglxd8+\np77Gj4NbqbPo7/+uBbjpcO4V7XWNVCmbZiUxu+vG49GS7q9OjYV4cCnI5GsS2JEi\nJra4qnhixdHOdQ+uaafy/s0CgYEAmzaP3UePa6am7kXoIDeFbZGJTIQuo49pN3az\naJvbdLqeETPTfzJScVPH4w140JMmYCOIiXPxpphnKYgrb8uAjr5hhHkdDkPyd2z9\n35PF49Jjgh7reLLGWKNDUJjVuTVZTgyvZaKzV/mxFPecULRSI4LoHkOathZa7j8F\niemLJvUCgYEAnBItarF/PocQ7e5JHS21K56FroWwRpXGQOHue00h89hIF3go89+M\ntv63uoRi/QQERyH3dSGpdt2qcyxs6JhwIBBaIfrIRZzMH3ryU2s7O0yoogJU2w6+\nS7vShmtAgyIVz+AT+M6tYjFk9/xzf3ujkcH2Q7nnBT1BIvH1kKiNbms=\n-----END RSA PRIVATE KEY-----\n";
    static final String ED25519 = "-----BEGIN PRIVATE KEY-----\nMC4CAQAwBQYDK2VwBCIEILBUtW0OMcKY6xXqsvpc2UF7SxzMzeXK3t1DuZIF+Out\n-----END PRIVATE KEY-----\n";
    static final String RSA_PUB_B64 = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAwnT3G1e6xsiQr+zhulUwnHLp+Ymo8f34eVFG3ZbjpjhgNAHMvZdA34JY23F7K60Oxpjby/hIundMhl8qjP/bIJPvXMwSxS4eWUoSdyzDSk47+SXJVk2EXAJzYrOxe/tSH2EbHpcUMQODlbIz/Gq33rXORnUakIB+2bBBp+CeaFoj9j5UpXLz7LZqpTLYLWRn3AWeQCDXyyzlo87oeUtMKcoYXtQXwIJAz8Up/QgHr62R3SiUpNSOVZ0U1l/TdJVMQn4cq3UtExi/ko5gkKDulTDY+Ht6JMuk8ki4MHt3IYqiQ6Itwk2nrGvRMXnM9inE2SRPmxfgy7j2FdcH8ngmmQIDAQAB";
    static final String ED_PUB_HEX = "a03ceeb9724e5750e8eccebe4655c18b09aff237878a5fb9762ce6759046b8c3";
    static final String MSG = "1700000000000GET/trade-api/v2/portfolio/balance";
    static final String OPENSSL_ED_SIG = "SiRBmZ6xWxZQeVo53HbnIMwEbUrQXdd+wJMbY7VD4Q0KxGMV6vVM3rvIVsQ9dLFnYV5eoD2Ne4OgvUC+6JzoDQ==";

    static byte[] hex(String h) { byte[] b = new byte[h.length() / 2]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(h.substring(2 * i, 2 * i + 2), 16); return b; }
    static String toHex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }

    static PublicKey rsaPub() throws Exception {
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(RSA_PUB_B64)));
    }

    @Test public void preSignStringStripsQueryAndKeepsApiPath() {
        assertEquals("/trade-api/v2/portfolio/orders", KalshiSigner.signPath("/trade-api/v2/portfolio/orders?limit=5&status=resting"));
        assertEquals("/trade-api/v2/portfolio/balance", KalshiSigner.signPath("/portfolio/balance"));
        assertEquals("/trade-api/v2/markets", KalshiSigner.signPath("https://external-api-read.demo.kalshi.co/trade-api/v2/markets?status=open&limit=25"));
        assertEquals("/trade-api/v2/portfolio/events/orders/abc", KalshiSigner.signPath("/trade-api/v2/portfolio/events/orders/abc?x=1"));
        assertEquals(MSG, KalshiSigner.preSign("1700000000000", "get", "/trade-api/v2/portfolio/balance?subaccount=0"));
        assertEquals("1700000000000DELETE/trade-api/v2/portfolio/events/orders/o1", KalshiSigner.preSign("1700000000000", "DELETE", "/portfolio/events/orders/o1"));
    }

    @Test public void rsaPssSignaturesVerifyWithPublicKey() throws Exception {
        for (String pem : new String[]{RSA_PKCS8, RSA_PKCS1}) {
            KalshiSigner.LoadedKey k = KalshiSigner.load(pem);
            assertEquals(KalshiSigner.KeyType.RSA, k.type);
            String sig = KalshiSigner.sign(k, MSG);
            assertTrue(KalshiSigner.verify(rsaPub(), null, MSG, sig));
            assertFalse(KalshiSigner.verify(rsaPub(), null, MSG + "x", sig));
        }
        assertEquals("RSA-PSS", KalshiSigner.keyTypeName(RSA_PKCS1));
        assertEquals(KalshiSigner.KeyType.RSA, KalshiSigner.load(RSA_PKCS1.replace("\n", "\\n")).type);
    }

    @Test public void ed25519SignatureMatchesOpenSslAndVerifies() throws Exception {
        KalshiSigner.LoadedKey k = KalshiSigner.load(ED25519);
        assertEquals(KalshiSigner.KeyType.ED25519, k.type);
        String sig = KalshiSigner.sign(k, MSG);
        assertEquals(OPENSSL_ED_SIG, sig);
        assertTrue(KalshiSigner.verify(null, hex(ED_PUB_HEX), MSG, sig));
        assertFalse(KalshiSigner.verify(null, hex(ED_PUB_HEX), "1700000000001GET/trade-api/v2/portfolio/balance", sig));
        assertArrayEquals(hex(ED_PUB_HEX), KalshiSigner.Ed25519.publicKey(k.edSeed));
    }

    @Test public void ed25519Rfc8032TestVectors() throws Exception {
        byte[] seed = hex("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60");
        byte[] pub = hex("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a");
        byte[] sig = KalshiSigner.Ed25519.sign(seed, new byte[0]);
        assertEquals("e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b", toHex(sig));
        assertArrayEquals(pub, KalshiSigner.Ed25519.publicKey(seed));
        assertTrue(KalshiSigner.Ed25519.verify(pub, new byte[0], sig));
        byte[] seed2 = hex("4ccd089b28ff96da9db6c346ec114e0f5b8a319f35aba624da8cf6ed4fb8a6fb");
        byte[] sig2 = KalshiSigner.Ed25519.sign(seed2, new byte[]{0x72});
        assertEquals("92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00", toHex(sig2));
    }

    @Test public void demoIsDefaultAndEndpointsRouteByMethod() {
        assertEquals(KalshiClient.DEMO_READ, KalshiClient.base(false, "GET"));
        assertEquals(KalshiClient.DEMO_TRADE, KalshiClient.base(false, "POST"));
        assertEquals(KalshiClient.DEMO_TRADE, KalshiClient.base(false, "DELETE"));
        assertEquals(KalshiClient.PROD_READ, KalshiClient.base(true, "GET"));
        assertEquals(KalshiClient.PROD_TRADE, KalshiClient.base(true, "POST"));
        assertEquals(KalshiClient.PROD_TRADE, KalshiClient.base(true, "PUT"));
        assertEquals("https://external-api-read.demo.kalshi.co/trade-api/v2", KalshiClient.DEMO_READ);
        assertEquals("https://external-api.kalshi.com/trade-api/v2", KalshiClient.PROD_TRADE);
    }

    @Test public void botGuardrailsBlockUnsafeOrders() {
        long now = 1_000_000_000L;
        assertNull(KalshiClient.guard(false, 4.0, 5.0, 0, 25, 0, now, 30));
        assertTrue(KalshiClient.guard(true, 1.0, 5.0, 0, 25, 0, now, 30).contains("KILL SWITCH"));
        assertTrue(KalshiClient.guard(false, 5.01, 5.0, 0, 25, 0, now, 30).contains("max spend per trade"));
        assertNull(KalshiClient.guard(false, 5.0, 5.0, 0, 25, 0, now, 30));
        assertTrue(KalshiClient.guard(false, 3.0, 5.0, 23.0, 25, 0, now, 30).contains("daily spend cap"));
        assertNull(KalshiClient.guard(false, 2.0, 5.0, 23.0, 25, 0, now, 30));
        assertTrue(KalshiClient.guard(false, 1.0, 5.0, 0, 25, now - 10_000, now, 30).contains("cooldown"));
        assertNull(KalshiClient.guard(false, 1.0, 5.0, 0, 25, now - 31_000, now, 30));
    }

    @Test public void rulesTriggerOnLivePricesAndMapToOrders() throws Exception {
        JSONObject m = new JSONObject().put("ticker", "T").put("title", "Test").put("yes_bid_dollars", "0.3800").put("yes_ask_dollars", "0.4000")
                .put("no_bid_dollars", "0.6000").put("no_ask_dollars", "0.6200").put("volume_fp", "100.00");
        KalshiClient.Market mk = KalshiClient.parseMarket(m);
        assertEquals(40, KalshiClient.cents(mk.yesAsk));
        KalshiClient.Rule r = new KalshiClient.Rule();
        r.ticker = "T"; r.cents = 40; r.count = 2;
        assertTrue(KalshiClient.triggers(r, mk));
        r.cents = 39; assertFalse(KalshiClient.triggers(r, mk));
        r.type = "buy_no_below"; r.cents = 62; assertTrue(KalshiClient.triggers(r, mk));
        assertArrayEquals(new String[]{"buy", "no"}, KalshiClient.orderFor(r));
        r.type = "take_profit_yes"; r.cents = 38; assertTrue(KalshiClient.triggers(r, mk));
        r.cents = 39; assertFalse(KalshiClient.triggers(r, mk));
        assertArrayEquals(new String[]{"sell", "yes"}, KalshiClient.orderFor(r));
        r.type = "stop_loss_yes"; r.cents = 38; assertTrue(KalshiClient.triggers(r, mk));
        assertTrue(r.describe().contains("Stop-loss"));
        KalshiClient.Rule back = KalshiClient.Rule.from(r.toJson());
        assertEquals(r.type, back.type); assertEquals(r.cents, back.cents);
        assertEquals(0.80, KalshiClient.orderCost("buy", 40, 2), 1e-9);
        assertTrue(KalshiClient.costText("buy", "yes", 40, 2).contains("$0.80"));
    }

    @Test public void orderBodyQuotesFromYesSide() throws Exception {
        JSONObject buyYes = KalshiClient.orderBody("T", "buy", "yes", 40, 2);
        assertEquals("bid", buyYes.getString("side")); assertEquals("0.4000", buyYes.getString("price")); assertEquals("2.00", buyYes.getString("count"));
        JSONObject buyNo = KalshiClient.orderBody("T", "buy", "no", 30, 1);
        assertEquals("ask", buyNo.getString("side")); assertEquals("0.7000", buyNo.getString("price"));
        JSONObject sellNo = KalshiClient.orderBody("T", "sell", "no", 30, 1);
        assertEquals("bid", sellNo.getString("side")); assertEquals("0.7000", sellNo.getString("price"));
        JSONObject sellYes = KalshiClient.orderBody("T", "sell", "yes", 55, 1);
        assertEquals("ask", sellYes.getString("side")); assertEquals("0.5500", sellYes.getString("price"));
    }

    @Test public void americanOddsImpliedProbability() {
        assertEquals(0.5, BetMgmOdds.implied(100), 1e-9);
        assertEquals(0.5, BetMgmOdds.implied(-100), 1e-9);
        assertEquals(2.0 / 3.0, BetMgmOdds.implied(-200), 1e-9);
        assertEquals(100.0 / 250.0, BetMgmOdds.implied(150), 1e-9);
        assertEquals(1.909090, BetMgmOdds.decimal(-110), 1e-5);
        assertEquals(2.5, BetMgmOdds.decimal(150), 1e-9);
        assertEquals(-150.0, BetMgmOdds.toAmerican(0.6), 1e-6);
        assertEquals(150.0, BetMgmOdds.toAmerican(0.4), 1e-6);
        assertEquals(0.5, BetMgmOdds.devig(BetMgmOdds.implied(-110), BetMgmOdds.implied(-110)), 1e-9);
        assertTrue(BetMgmOdds.meets(150, 140));
        assertFalse(BetMgmOdds.meets(-150, -120));
        assertTrue(BetMgmOdds.meets(-110, -120));
    }

    @Test public void oddsApiParsingAndEdgeCalculation() throws Exception {
        String json = "[{\"id\":\"g1\",\"sport_key\":\"americanfootball_nfl\",\"sport_title\":\"NFL\",\"commence_time\":\"2026-12-27T18:00:00Z\","
                + "\"home_team\":\"Kansas City Chiefs\",\"away_team\":\"Buffalo Bills\",\"bookmakers\":["
                + "{\"key\":\"betmgm\",\"title\":\"BetMGM\",\"markets\":[{\"key\":\"h2h\",\"outcomes\":[{\"name\":\"Kansas City Chiefs\",\"price\":150},{\"name\":\"Buffalo Bills\",\"price\":-160}]}]},"
                + "{\"key\":\"draftkings\",\"title\":\"DraftKings\",\"markets\":[{\"key\":\"h2h\",\"outcomes\":[{\"name\":\"Kansas City Chiefs\",\"price\":120},{\"name\":\"Buffalo Bills\",\"price\":-140}]}]},"
                + "{\"key\":\"fanduel\",\"title\":\"FanDuel\",\"markets\":[{\"key\":\"h2h\",\"outcomes\":[{\"name\":\"Kansas City Chiefs\",\"price\":125},{\"name\":\"Buffalo Bills\",\"price\":-145}]}]}]}]";
        List<BetMgmOdds.Game> games = BetMgmOdds.parseOddsApi(json);
        assertEquals(1, games.size());
        BetMgmOdds.Game g = games.get(0);
        assertEquals("Buffalo Bills @ Kansas City Chiefs", g.title());
        BetMgmOdds.Outcome chiefs = g.find("h2h", "Kansas City Chiefs");
        assertNotNull(chiefs);
        assertNotNull(chiefs.betmgm);
        assertEquals(150, chiefs.betmgm.price, 0);
        assertEquals(3, chiefs.quotes.size());
        double fair = BetMgmOdds.consensusFair(g, chiefs);
        double dk = BetMgmOdds.devig(BetMgmOdds.implied(120), BetMgmOdds.implied(-140));
        double fd = BetMgmOdds.devig(BetMgmOdds.implied(125), BetMgmOdds.implied(-145));
        assertEquals((dk + fd) / 2, fair, 1e-9);
        assertTrue("BetMGM +150 should be +EV vs consensus", BetMgmOdds.ev(150, fair) > 0.05);
        assertTrue(BetMgmOdds.ev(-160, 1 - fair) < 0);
        assertEquals(fair - 0.35, BetMgmOdds.kalshiEdge(fair, 0.35), 1e-9);
        assertTrue(BetMgmOdds.kalshiEdge(fair, 0.35) > 0);
        assertTrue(BetMgmOdds.arbMargin(150, 110) > 0);
        assertTrue(BetMgmOdds.arbMargin(-110, -110) < 0);
        assertEquals(150, BetMgmOdds.best(chiefs).price, 0);
    }

    @Test public void rundownParsingFindsBetMgmAffiliate22() throws Exception {
        String json = "{\"events\":[{\"event_id\":\"e1\",\"sport_id\":4,\"event_date\":\"2026-12-26T00:00:00Z\","
                + "\"teams\":[{\"name\":\"Boston\",\"mascot\":\"Celtics\"},{\"name\":\"Miami\",\"mascot\":\"Heat\"}],"
                + "\"markets\":[{\"market_id\":1,\"period_id\":0,\"participants\":["
                + "{\"id\":1,\"name\":\"Boston Celtics\",\"lines\":[{\"id\":\"l1\",\"prices\":{\"22\":{\"price\":-130},\"19\":{\"price\":-140}}}]},"
                + "{\"id\":2,\"name\":\"Miami Heat\",\"lines\":[{\"id\":\"l2\",\"prices\":{\"22\":{\"price\":115},\"19\":{\"price\":120}}}]}]}]}]}";
        java.util.Map<String, String> names = new java.util.HashMap<>();
        names.put("22", "BetMGM"); names.put("19", "DraftKings");
        List<BetMgmOdds.Game> games = BetMgmOdds.parseRundown(json, names);
        assertEquals(1, games.size());
        assertEquals("Boston Celtics @ Miami Heat", games.get(0).title());
        BetMgmOdds.Outcome heat = games.get(0).find("h2h", "Miami Heat");
        assertNotNull(heat.betmgm);
        assertEquals(115, heat.betmgm.price, 0);
        assertEquals(2, heat.quotes.size());
    }

    static String read(String rel) throws Exception {
        File f = new File(rel);
        if (!f.exists()) f = new File("app/" + rel);
        if (!f.exists()) f = new File("../" + rel);
        return new String(Files.readAllBytes(f.toPath()), "UTF-8");
    }

    @Test public void versionHubAndKeysAreWired() throws Exception {
        String g = read("build.gradle");
        assertTrue(g.contains("versionCode 64"));
        assertTrue(g.contains("versionName '4.9.33'"));
        String feat = read("src/main/java/com/snjackson/callvars/Features.java");
        assertTrue(feat.contains("Trading & Odds Hub (Kalshi + BetMGM)"));
        assertTrue(feat.contains("tradingHubIntercept"));
        String keys = read("src/main/java/com/snjackson/callvars/KeyInventoryUi.java");
        assertTrue(keys.contains("Kalshi Key ID"));
        assertTrue(keys.contains("Kalshi Private Key (PEM)"));
        assertTrue(keys.contains("TheRundown / Odds API Key"));
        String ui = read("src/main/java/com/snjackson/callvars/TradingHubUi.java");
        assertTrue(ui.contains("STOP / KILL SWITCH"));
        assertTrue(ui.contains("Switch to PRODUCTION (Live Money)?"));
        assertTrue(ui.contains("https://demo.kalshi.co"));
        String ip = read("../iphone/index.html");
        assertTrue(ip.contains("4.9.33"));
        assertTrue(ip.contains("Trading & Odds Hub"));
        assertFalse(ip.contains("v4.9.30</title>"));
    }
}
