package com.snjackson.callvars;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

public class RealBusinessConnectorsTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private static RealBusinessConnectors.Creds mapCreds(Map<String, String> m) {
        return new RealBusinessConnectors.Creds() {
            @Override public String get(String key) { String v = m.get(key); return v == null ? "" : v; }
            @Override public void put(String key, String value) { m.put(key, value == null ? "" : value); }
        };
    }

    private RealBusinessConnectors newEmptyBiz() throws Exception {
        return new RealBusinessConnectors(
                mapCreds(new HashMap<>()),
                new RealBusinessConnectors.CrmStore(tmp.newFolder("crm")));
    }

    @Test
    public void notConnectedNeverFakesSuccess() throws Exception {
        RealBusinessConnectors biz = newEmptyBiz();

        assertFalse(biz.plaidBalances().ok);
        assertFalse(biz.plaidBalances().connected);

        assertFalse(biz.mercuryAccounts().ok);
        assertFalse(biz.mercuryAccounts().connected);

        assertFalse(biz.stripeBalance().ok);
        assertFalse(biz.stripeBalance().connected);

        assertFalse(biz.syncHubSpotContacts().ok);
        assertFalse(biz.syncHubSpotContacts().connected);

        assertFalse(biz.twilioPlaceCall("+15551234567", "hi").ok);
        assertFalse(biz.twilioPlaceCall("+15551234567", "hi").connected);

        assertFalse(biz.twilioSendSms("+15551234567", "hi").ok);
        assertFalse(biz.twilioSendSms("+15551234567", "hi").connected);

        assertFalse(biz.vapiPlaceAiCall("+15551234567", "hi").ok);
        assertFalse(biz.vapiPlaceAiCall("+15551234567", "hi").connected);

        assertFalse(biz.sendEmail("test@example.com", "Hi", "Body").ok);
        assertFalse(biz.sendEmail("test@example.com", "Hi", "Body").connected);

        assertFalse(biz.uploadGitHub("owner", "repo", "a.txt", new byte[]{1, 2}, "msg").ok);
        assertFalse(biz.uploadGitHub("owner", "repo", "a.txt", new byte[]{1, 2}, "msg").connected);

        String summary = biz.listConnectionsSummary();
        assertTrue(summary.contains("NOT_CONNECTED"));
        assertTrue(summary.contains("Plaid"));
        assertTrue(summary.contains("Twilio"));
        assertTrue(summary.contains("Vapi"));
    }

    @Test
    public void crmStartsEmptyAndPersistsRealCustomersWithoutDuplicates() throws Exception {
        File dir = tmp.newFolder("crm_persist");
        RealBusinessConnectors.CrmStore store = new RealBusinessConnectors.CrmStore(dir);
        assertEquals(0, store.loadAll().size());

        store.upsert(new RealBusinessConnectors.Customer("c1", "Alice Real", "alice@acme.com", "+15551112222", "Acme", "manual", 100L));
        store.upsert(new RealBusinessConnectors.Customer("c2", "Alice Updated", "ALICE@ACME.COM", "+15551112222", "Acme Inc", "stripe", 200L));
        store.upsert(new RealBusinessConnectors.Customer("c3", "Bob Builder", "bob@build.io", "+15553334444", "BuildCo", "hubspot", 300L));

        RealBusinessConnectors.CrmStore reloaded = new RealBusinessConnectors.CrmStore(dir);
        List<RealBusinessConnectors.Customer> all = reloaded.loadAll();
        assertEquals(2, all.size());
        assertTrue(all.stream().anyMatch(c -> "Bob Builder".equals(c.name)));
        assertTrue(all.stream().anyMatch(c -> "Alice Updated".equals(c.name) && "Acme Inc".equals(c.company)));

        reloaded.delete("bob@build.io");
        assertEquals(1, reloaded.loadAll().size());
    }

    @Test
    public void helpersWorkCorrectly() {
        assertEquals("status=200 body=ok",
                RealBusinessConnectors.substitutePrev("status={{prev.status}} body={{prev.body}}", "ok", 200));
        assertTrue(RealBusinessConnectors.isGitHubAuthHost("https://github.com/Snjackson025/Call_VarsAI14/releases/download/v1/app.apk"));
        assertTrue(RealBusinessConnectors.isGitHubAuthHost("https://api.github.com/repos/a/b"));
        assertTrue(RealBusinessConnectors.isGitHubAuthHost("https://raw.githubusercontent.com/a/b/main/README.md"));
        assertFalse(RealBusinessConnectors.isGitHubAuthHost("https://objects.githubusercontent.com/signed-s3-asset"));
        assertFalse(RealBusinessConnectors.isGitHubAuthHost("https://example.com/file.zip"));

        assertEquals("CallVarsAI214.apk",
                RealBusinessConnectors.pickDownloadFileName(null, null, "https://github.com/x/y/releases/download/tag/CallVarsAI214.apk?dl=1"));
        assertEquals("custom.pdf",
                RealBusinessConnectors.pickDownloadFileName(null, "attachment; filename=\"custom.pdf\"", "https://example.com/a"));
        assertEquals("+15551234567", RealBusinessConnectors.normalizePhone("+1 (555) 123-4567"));
    }

    @Test
    public void liveHttpWebhookMultiStepFlowUploadAndRedirectDownload() throws Exception {
        AtomicReference<String> step1Auth = new AtomicReference<>();
        AtomicReference<String> step2Body = new AtomicReference<>();
        AtomicReference<String> uploadedContent = new AtomicReference<>();
        byte[] expectedBytes = "REAL_GITHUB_RELEASE_BYTES_1234567890".getBytes(StandardCharsets.UTF_8);

        ServerSocket ss = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
        int port = ss.getLocalPort();
        String base = "http://127.0.0.1:" + port;

        Thread serverThread = new Thread(() -> {
            while (!ss.isClosed()) {
                try (Socket sock = ss.accept()) {
                    InputStream is = new BufferedInputStream(sock.getInputStream());
                    StringBuilder hdr = new StringBuilder();
                    int prev = -1, cur;
                    while ((cur = is.read()) != -1) {
                        hdr.append((char) cur);
                        int len = hdr.length();
                        if (len >= 4 && hdr.charAt(len - 4) == '\r' && hdr.charAt(len - 3) == '\n'
                                && hdr.charAt(len - 2) == '\r' && hdr.charAt(len - 1) == '\n') break;
                    }
                    String[] lines = hdr.toString().split("\r\n");
                    if (lines.length == 0) continue;
                    String[] req = lines[0].split(" ");
                    String path = req.length > 1 ? req[1] : "/";
                    int contentLength = 0;
                    String auth = "";
                    for (int i = 1; i < lines.length; i++) {
                        String low = lines[i].toLowerCase(Locale.ROOT);
                        if (low.startsWith("content-length:")) contentLength = Integer.parseInt(lines[i].split(":", 2)[1].trim());
                        if (low.startsWith("authorization:")) auth = lines[i].split(":", 2)[1].trim();
                    }
                    byte[] bodyBytes = new byte[contentLength];
                    int off = 0;
                    while (off < contentLength) {
                        int r = is.read(bodyBytes, off, contentLength - off);
                        if (r < 0) break;
                        off += r;
                    }
                    String bodyStr = new String(bodyBytes, StandardCharsets.UTF_8);
                    OutputStream os = sock.getOutputStream();

                    if ("/step1".equals(path)) {
                        step1Auth.set(auth);
                        writeResp(os, "200 OK", "text/plain", "token-xyz".getBytes(StandardCharsets.UTF_8), null);
                    } else if ("/step2".equals(path)) {
                        step2Body.set(bodyStr);
                        writeResp(os, "201 Created", "application/json", "{\"chained\":true}".getBytes(StandardCharsets.UTF_8), null);
                    } else if ("/upload".equals(path)) {
                        uploadedContent.set(bodyStr);
                        writeResp(os, "200 OK", "application/json", "{\"uploaded\":true}".getBytes(StandardCharsets.UTF_8), null);
                    } else if ("/redirect-download".equals(path)) {
                        writeResp(os, "302 Found", "text/plain", new byte[0], base + "/final-asset/CallVarsTest.bin");
                    } else if ("/final-asset/CallVarsTest.bin".equals(path)) {
                        writeResp(os, "200 OK", "application/octet-stream", expectedBytes, null);
                    } else {
                        writeResp(os, "404 Not Found", "text/plain", new byte[0], null);
                    }
                } catch (Exception ignored) { }
            }
        });
        serverThread.setDaemon(true);
        serverThread.start();

        try {
            RealBusinessConnectors biz = newEmptyBiz();

            // 1. Live multi-step flow
            RealBusinessConnectors.Result flowRes = biz.runFlow(Arrays.asList(
                    new RealBusinessConnectors.FlowStep("AuthStep", "POST", base + "/step1", "{\"init\":1}", "Bearer secret-123"),
                    new RealBusinessConnectors.FlowStep("ChainStep", "POST", base + "/step2", "{\"status\":{{prev.status}},\"tok\":\"{{prev.body}}\"}", "")
            ));
            assertTrue(flowRes.ok);
            assertEquals(201, flowRes.httpCode);
            assertEquals("Bearer secret-123", step1Auth.get());
            assertEquals("{\"status\":200,\"tok\":\"token-xyz\"}", step2Body.get());

            // 2. Live multipart file upload
            File upFile = tmp.newFile("report.txt");
            try (FileOutputStream fos = new FileOutputStream(upFile)) {
                fos.write("REAL_UPLOAD_PAYLOAD".getBytes(StandardCharsets.UTF_8));
            }
            RealBusinessConnectors.Result upRes = biz.uploadMultipart(base + "/upload", "", upFile, "file");
            assertTrue(upRes.ok);
            assertEquals(200, upRes.httpCode);
            assertTrue(uploadedContent.get().contains("REAL_UPLOAD_PAYLOAD"));
            assertTrue(uploadedContent.get().contains("filename=\"report.txt\""));

            // 3. Live streaming download with 302 redirect
            File dlDir = tmp.newFolder("downloads");
            RealBusinessConnectors.Result dlRes = biz.downloadFile(base + "/redirect-download", dlDir, "");
            assertTrue(dlRes.ok);
            assertEquals(200, dlRes.httpCode);
            File saved = new File(dlRes.rawBody);
            assertTrue(saved.isFile());
            assertEquals("CallVarsTest.bin", saved.getName());
            assertArrayEquals(expectedBytes, Files.readAllBytes(saved.toPath()));
        } finally {
            ss.close();
        }
    }

    private static void writeResp(OutputStream os, String status, String ct, byte[] body, String location) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append("HTTP/1.1 ").append(status).append("\r\n");
        sb.append("Content-Type: ").append(ct).append("\r\n");
        sb.append("Content-Length: ").append(body.length).append("\r\n");
        if (location != null) sb.append("Location: ").append(location).append("\r\n");
        sb.append("Connection: close\r\n\r\n");
        os.write(sb.toString().getBytes(StandardCharsets.ISO_8859_1));
        os.write(body);
        os.flush();
    }
}
