package com.snjackson.callvars;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * v4.9.32: Terminal, Kernel & Switch Server engine.
 * - Local Phone Kernel: real Linux shell via /system/bin/sh -c in the Workspace folder, with timeout and live output.
 * - Remote servers (CallVars Server 1 / Server 2 / NGINX Load Balancer / Termux Local / Custom): health, metrics,
 *   jobs (/api/jobs with the saved backend token) and HTTP GET checks.
 * - The active server selection is persisted so the Terminal and CallVars AI share it.
 */
final class TerminalEngine {
    interface Store { String get(String k, String def); void put(String k, String v); }
    interface Sink { void line(String s); }

    static final class MemStore implements Store {
        final Map<String, String> m = new HashMap<>();
        public String get(String k, String def) { String v = m.get(k); return v == null ? def : v; }
        public void put(String k, String v) { m.put(k, v); }
    }

    static final String LOCAL = "local", SERVER1 = "server1", SERVER2 = "server2", LB = "lb", TERMUX = "termux", CUSTOM = "custom";
    static final String[] IDS = {LOCAL, SERVER1, SERVER2, LB, TERMUX, CUSTOM};
    static final String[] LABELS = {"Local Phone Kernel (/system/bin/sh)", "CallVars Server 1", "CallVars Server 2",
            "NGINX Load Balancer", "Termux Local (127.0.0.1:8080)", "Custom Server URL"};
    static final String K_ACTIVE = "term_active_server";

    final Store store;
    final File workspace;
    /** Configured Cloud Stack URL (callvars_backend_url) and token; token is never printed. */
    String backendUrl = "", backendToken = "";
    volatile Process current;

    TerminalEngine(Store store, File workspace) { this.store = store; this.workspace = workspace; }

    // ---------- Switch Server ----------

    static String normalizeId(String s) {
        if (s == null) return null;
        String h = s.toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ').trim();
        if (h.isEmpty()) return null;
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(h.replace(" ", ""))) return IDS[i];
        if (h.matches(".*\\b(local|phone|kernel|device)\\b.*") && !h.contains("termux")) return LOCAL;
        if (h.contains("termux")) return TERMUX;
        if (h.contains("load balancer") || h.contains("nginx") || h.matches(".*\\blb\\b.*") || h.contains("balancer")) return LB;
        if (h.contains("custom")) return CUSTOM;
        if (h.matches(".*\\b(server 2|server two|2nd server|second server|server2)\\b.*")) return SERVER2;
        if (h.matches(".*\\b(server 1|server one|1st server|first server|server1|cloud|backend)\\b.*")) return SERVER1;
        if (h.matches(".*\\b(server|callvars server)\\b.*")) return SERVER1;
        return null;
    }

    String active() {
        String a = store.get(K_ACTIVE, LOCAL);
        for (String id : IDS) if (id.equals(a)) return a;
        return LOCAL;
    }

    static String label(String id) { for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return LABELS[i]; return id; }

    /** Switches and persists. Returns a status line. */
    String switchTo(String which) {
        String id = normalizeId(which);
        if (id == null) return "Unknown server \"" + which + "\". Choose: local, server 1, server 2, load balancer, termux, custom.";
        store.put(K_ACTIVE, id);
        String u = urlFor(id);
        return "Active server: " + label(id) + (LOCAL.equals(id) ? "" : u.isEmpty() ? " (no URL saved yet; enter one below)" : " at " + u);
    }

    String urlFor(String id) {
        switch (id) {
            case SERVER1: { String u = store.get("term_url_server1", "").trim(); return norm(u.isEmpty() ? backendUrl : u); }
            case SERVER2: return norm(store.get("term_url_server2", ""));
            case LB: { String u = store.get("term_url_lb", "").trim(); return norm(u.isEmpty() ? backendUrl : u); }
            case TERMUX: { String u = store.get("term_url_termux", "").trim(); return norm(u.isEmpty() ? "http://127.0.0.1:8080" : u); }
            case CUSTOM: return norm(store.get("term_url_custom", ""));
            default: return "";
        }
    }

    void setUrl(String id, String url) {
        if (id == null || LOCAL.equals(id)) return;
        store.put("term_url_" + id, url == null ? "" : url.trim());
    }

    static String norm(String u) {
        if (u == null) return "";
        u = u.trim();
        if (u.isEmpty()) return "";
        if (!u.matches("(?i)^https?://.*")) u = (u.startsWith("127.") || u.startsWith("localhost") || u.startsWith("192.168.") || u.startsWith("10.")) ? "http://" + u : "https://" + u;
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    // ---------- Kernel info ----------

    String kernelBar() {
        StringBuilder sb = new StringBuilder();
        sb.append("Kernel: ").append(shellOnce("uname -sr", 4).trim());
        sb.append("\nCPU: ").append(System.getProperty("os.arch", "?")).append(" \u00B7 ").append(Runtime.getRuntime().availableProcessors()).append(" cores");
        String mem = shellOnce("grep -E 'MemAvailable|MemTotal' /proc/meminfo", 4).trim().replaceAll("\\s+", " ");
        sb.append("\nRAM: ").append(mem.isEmpty() ? "?" : mem);
        if (workspace != null) {
            long free = workspace.getUsableSpace(), total = workspace.getTotalSpace();
            sb.append("\nWorkspace: ").append(free / 1048576).append(" MB free of ").append(total / 1048576).append(" MB");
        }
        String act = active();
        sb.append("\nActive Server: ").append(label(act));
        String u = urlFor(act);
        if (!u.isEmpty()) sb.append(" (").append(u).append(")");
        return sb.toString();
    }

    static String shellPath() { return new File("/system/bin/sh").exists() ? "/system/bin/sh" : "/bin/sh"; }

    String shellOnce(String cmd, int timeoutSec) {
        StringBuilder sb = new StringBuilder();
        runLocal(cmd, timeoutSec, sb::append);
        return sb.toString();
    }

    // ---------- Run ----------

    /** Runs a command on the active server. Returns the full output. */
    String run(String cmd, int timeoutSec, Sink sink) {
        if (cmd == null) cmd = "";
        cmd = cmd.trim();
        StringBuilder all = new StringBuilder();
        Sink both = s -> { all.append(s); if (sink != null) sink.line(s); };
        if (cmd.isEmpty()) return "";
        String low = cmd.toLowerCase(Locale.ROOT);
        if (low.equals("help")) { both.line(help()); return all.toString(); }
        if (low.startsWith("switch ") || low.startsWith("switch-server ") || low.startsWith("switch_server ")) {
            both.line(switchTo(cmd.substring(cmd.indexOf(' ') + 1)) + "\n");
            return all.toString();
        }
        String act = active();
        if (LOCAL.equals(act)) runLocal(cmd, timeoutSec, both);
        else runRemote(act, cmd, timeoutSec, both);
        return all.toString();
    }

    static String help() {
        return "Built-in: help, switch <local|server 1|server 2|load balancer|termux|custom>, health, metrics, jobs <type> [json], curl <url>, kernel.\n"
                + "Local Phone Kernel runs real Linux shell commands (uname -a, ls -la, df -h, cat /proc/meminfo, ip addr, uptime, ...).\n"
                + "Remote servers answer health / metrics / jobs and 'curl <path or url>'.\n";
    }

    void stop() { Process p = current; if (p != null) p.destroy(); }

    void runLocal(String cmd, int timeoutSec, Sink sink) {
        if ("kernel".equalsIgnoreCase(cmd.trim())) { sink.line(kernelBar() + "\n"); return; }
        Process p = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(shellPath(), "-c", cmd);
            if (workspace != null) { workspace.mkdirs(); pb.directory(workspace); }
            pb.redirectErrorStream(true);
            p = pb.start();
            current = p;
            final Process fp = p;
            StringBuilder out = new StringBuilder();
            Thread reader = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(fp.getInputStream(), StandardCharsets.UTF_8))) {
                    char[] buf = new char[2048];
                    int n;
                    while ((n = r.read(buf)) > 0) {
                        String s = new String(buf, 0, n);
                        synchronized (out) { out.append(s); }
                        sink.line(s);
                    }
                } catch (Exception ignored) { }
            });
            reader.setDaemon(true);
            reader.start();
            boolean done = p.waitFor(Math.max(1, timeoutSec), TimeUnit.SECONDS);
            if (!done) {
                p.destroy();
                if (!p.waitFor(1, TimeUnit.SECONDS)) p.destroyForcibly();
                sink.line("\n[stopped: command ran longer than " + timeoutSec + " seconds]\n");
            }
            reader.join(1500);
            int code = done ? p.exitValue() : -1;
            sink.line("[exit " + code + "]\n");
        } catch (Exception e) {
            sink.line("[error: " + e.getMessage() + "]\n");
        } finally {
            current = null;
        }
    }

    void runRemote(String id, String cmd, int timeoutSec, Sink sink) {
        String base = urlFor(id);
        String low = cmd.toLowerCase(Locale.ROOT).trim();
        if (low.equals("kernel")) { sink.line(kernelBar() + "\n"); return; }
        if (base.isEmpty()) { sink.line(label(id) + " has no URL saved. Enter its URL in the Switch Server bar (or save the CallVars Backend URL in My Keys & Health).\n"); return; }
        try {
            if (low.equals("health") || low.equals("ping") || low.equals("status")) {
                sink.line(http("GET", base + "/health", null, false, timeoutSec));
            } else if (low.equals("metrics")) {
                sink.line(http("GET", base + "/metrics", null, false, timeoutSec));
            } else if (low.startsWith("jobs")) {
                String rest = cmd.trim().substring(4).trim();
                String type = rest, extra = "";
                int sp = rest.indexOf(' ');
                if (sp > 0) { type = rest.substring(0, sp); extra = rest.substring(sp + 1).trim(); }
                JSONObject body = new JSONObject();
                if (extra.startsWith("{")) { try { body = new JSONObject(extra); } catch (Exception ignored) { } }
                else if (!extra.isEmpty()) body.put("text", extra);
                if (!type.isEmpty()) body.put("type", type);
                if (type.isEmpty()) { sink.line("Usage: jobs <sha256|json_transform|code_transform|domain_check> [json]\n"); return; }
                sink.line(http("POST", base + "/api/jobs", body.toString(), true, timeoutSec));
            } else if (low.startsWith("curl ") || low.startsWith("get ")) {
                String u = cmd.trim().substring(cmd.trim().indexOf(' ') + 1).trim().replaceAll("^['\"]|['\"]$", "");
                if (u.startsWith("/")) u = base + u;
                else if (!u.matches("(?i)^https?://.*")) u = base + "/" + u;
                sink.line(http("GET", u, null, false, timeoutSec));
            } else if (low.startsWith("uname") || low.startsWith("uptime") || low.equals("df -h") || low.startsWith("ls")) {
                sink.line(label(id) + " is remote: showing its live /health instead of a shell (remote shell is not exposed by the CallVars server).\n");
                sink.line(http("GET", base + "/health", null, false, timeoutSec));
            } else {
                sink.line("On " + label(id) + " use: health, metrics, jobs <type> [json], curl <path|url>, switch local. Got: " + cmd + "\n");
            }
        } catch (Exception e) {
            sink.line("[could not reach " + label(id) + ": " + e.getClass().getSimpleName() + " " + (e.getMessage() == null ? "" : e.getMessage()) + "]\n");
        }
    }

    String ping(int timeoutSec) {
        String act = active();
        if (LOCAL.equals(act)) return shellOnce("echo local kernel ok; uname -sr", timeoutSec);
        String base = urlFor(act);
        if (base.isEmpty()) return label(act) + " has no URL saved.";
        long t0 = System.currentTimeMillis();
        try {
            String r = http("GET", base + "/health", null, false, timeoutSec);
            return label(act) + " responded in " + (System.currentTimeMillis() - t0) + " ms\n" + r;
        } catch (Exception e) {
            return label(act) + " did not answer: " + e.getClass().getSimpleName() + " " + (e.getMessage() == null ? "" : e.getMessage());
        }
    }

    String http(String method, String url, String body, boolean auth, int timeoutSec) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(Math.max(1, timeoutSec) * 1000);
        c.setReadTimeout(Math.max(1, timeoutSec) * 1000);
        c.setRequestProperty("Accept", "application/json, text/plain, */*");
        c.setRequestProperty("User-Agent", "CallVarsTerminal/4.9.32");
        if (auth && backendToken != null && !backendToken.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + backendToken);
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
        }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        if (in != null) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
        }
        String served = c.getHeaderField("X-Served-By"), lb = c.getHeaderField("X-Load-Balancer"), up = c.getHeaderField("X-Upstream-Server");
        StringBuilder sb = new StringBuilder("HTTP " + code + " " + method + " " + url + "\n");
        if (lb != null) sb.append("X-Load-Balancer: ").append(lb).append('\n');
        if (up != null) sb.append("X-Upstream-Server: ").append(up).append('\n');
        if (served != null) sb.append("X-Served-By: ").append(served).append('\n');
        String txt = bo.toString("UTF-8");
        try { txt = new JSONObject(txt).toString(2); } catch (Exception ignored) { }
        sb.append(txt).append('\n');
        if (code == 401) sb.append("(The server needs the CallVars Backend token saved in My Keys & Health.)\n");
        c.disconnect();
        return sb.toString();
    }

    final List<String> history = new ArrayList<>();
    int histPos = 0;
    void remember(String cmd) { if (cmd != null && !cmd.trim().isEmpty() && (history.isEmpty() || !history.get(history.size() - 1).equals(cmd))) history.add(cmd); histPos = history.size(); }
    String histPrev() { if (history.isEmpty()) return ""; histPos = Math.max(0, histPos - 1); return history.get(histPos); }
    String histNext() { if (history.isEmpty()) return ""; histPos = Math.min(history.size(), histPos + 1); return histPos >= history.size() ? "" : history.get(histPos); }
}
