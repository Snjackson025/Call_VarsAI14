package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * v4.9.27 Pack 1: Teachable Skills Engine. Pure JVM logic (no Android classes) so it is unit-testable.
 * Skills are saved as JSON in <workspace>/skills/skills.json; every run is logged in <workspace>/skills/skill-runs.log.
 */
final class SkillsEngine {
    static final class Skill {
        String id, name = "", goal = "", triggerPhrase = "", createdAt = "", updatedAt = "";
        List<String> steps = new ArrayList<>();
        List<String> linkedRepos = new ArrayList<>();

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id); o.put("name", name); o.put("goal", goal); o.put("triggerPhrase", triggerPhrase);
            o.put("steps", new JSONArray(steps)); o.put("linkedRepos", new JSONArray(linkedRepos));
            o.put("createdAt", createdAt); o.put("updatedAt", updatedAt);
            return o;
        }

        static Skill fromJson(JSONObject o) {
            Skill s = new Skill();
            s.id = o.optString("id", "");
            s.name = o.optString("name", "");
            s.goal = o.optString("goal", "");
            s.triggerPhrase = o.optString("triggerPhrase", "");
            s.createdAt = o.optString("createdAt", "");
            s.updatedAt = o.optString("updatedAt", "");
            JSONArray st = o.optJSONArray("steps");
            if (st != null) for (int i = 0; i < st.length(); i++) { String x = st.optString(i, "").trim(); if (!x.isEmpty()) s.steps.add(x); }
            JSONArray lr = o.optJSONArray("linkedRepos");
            if (lr != null) for (int i = 0; i < lr.length(); i++) { String x = lr.optString(i, "").trim(); if (!x.isEmpty() && !s.linkedRepos.contains(x)) s.linkedRepos.add(x); }
            return s;
        }
    }

    final File dir;
    final File file;
    final List<Skill> skills = new ArrayList<>();

    SkillsEngine(File workspace) {
        dir = new File(workspace, "skills");
        file = new File(dir, "skills.json");
    }

    static String now() { return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()); }
    static String newId() { return "sk_" + UUID.randomUUID().toString().substring(0, 8); }

    static String slug(String s) {
        String x = (s == null ? "" : s).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return x.isEmpty() ? "skill" : (x.length() > 60 ? x.substring(0, 60) : x);
    }

    static void writeAtomic(File f, String text) throws Exception {
        File p = f.getParentFile(); if (p != null) p.mkdirs();
        File tmp = new File(f.getPath() + ".tmp");
        Files.write(tmp.toPath(), text.getBytes(StandardCharsets.UTF_8));
        try { Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (Exception e) { Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING); }
    }

    static String read(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    /** Loads saved skills. On first use, installs the 3 starter templates. */
    void load() throws Exception {
        skills.clear();
        if (!file.exists()) {
            for (Skill s : starters()) skills.add(s);
            save();
            return;
        }
        parseInto(read(file), skills, false);
    }

    static int parseInto(String json, List<Skill> out, boolean newIds) throws Exception {
        String t = json == null ? "" : json.trim();
        JSONArray arr;
        if (t.startsWith("[")) arr = new JSONArray(t);
        else {
            JSONObject o = new JSONObject(t);
            arr = o.optJSONArray("skills");
            if (arr == null && o.has("name")) { arr = new JSONArray(); arr.put(o); }
            if (arr == null) throw new Exception("No \"skills\" list found in that JSON.");
        }
        int n = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Skill s = Skill.fromJson(o);
            if (s.name.trim().isEmpty()) continue;
            if (newIds || s.id.isEmpty()) s.id = newId();
            if (s.createdAt.isEmpty()) s.createdAt = now();
            if (s.updatedAt.isEmpty()) s.updatedAt = s.createdAt;
            out.add(s); n++;
        }
        return n;
    }

    String exportJson() throws Exception { return exportJson(skills); }

    static String exportJson(List<Skill> list) throws Exception {
        JSONObject o = new JSONObject();
        o.put("app", "CallVarsAI214");
        o.put("type", "teachable-skills");
        o.put("version", 1);
        o.put("exportedAt", now());
        JSONArray a = new JSONArray();
        for (Skill s : list) a.put(s.toJson());
        o.put("skills", a);
        return o.toString(2);
    }

    void save() throws Exception { writeAtomic(file, exportJson()); }

    /** Imports skills from JSON text; imported skills always get fresh ids so nothing is overwritten. Returns count. */
    int importJson(String json) throws Exception {
        List<Skill> in = new ArrayList<>();
        int n = parseInto(json, in, true);
        skills.addAll(in);
        save();
        return n;
    }

    Skill find(String id) { for (Skill s : skills) if (s.id.equals(id)) return s; return null; }

    Skill findByName(String name) {
        String n = norm(name);
        if (n.isEmpty()) return null;
        for (Skill s : skills) if (norm(s.name).equals(n)) return s;
        for (Skill s : skills) if (norm(s.name).contains(n)) return s;
        return null;
    }

    /** Create or update. Returns the saved skill. */
    Skill upsert(Skill s) throws Exception {
        if (s.name == null || s.name.trim().isEmpty()) throw new Exception("Give the skill a name.");
        s.name = s.name.trim();
        String t = now();
        Skill old = s.id == null ? null : find(s.id);
        if (old == null) {
            s.id = newId(); s.createdAt = t; s.updatedAt = t;
            skills.add(s);
        } else {
            old.name = s.name; old.goal = s.goal; old.triggerPhrase = s.triggerPhrase;
            old.steps = new ArrayList<>(s.steps); old.linkedRepos = new ArrayList<>(s.linkedRepos);
            old.updatedAt = t;
            s = old;
        }
        save();
        return s;
    }

    boolean delete(String id) throws Exception {
        Skill s = find(id);
        if (s == null) return false;
        skills.remove(s);
        save();
        return true;
    }

    List<Skill> search(String q) {
        List<Skill> out = new ArrayList<>();
        String n = norm(q);
        for (Skill s : skills) {
            if (n.isEmpty()) { out.add(s); continue; }
            StringBuilder hay = new StringBuilder(s.name + " " + s.goal + " " + s.triggerPhrase + " " + String.join(" ", s.steps) + " " + String.join(" ", s.linkedRepos));
            if (norm(hay.toString()).contains(n)) out.add(s);
        }
        return out;
    }

    boolean linkRepo(String skillId, String repoFullName) throws Exception {
        Skill s = find(skillId);
        if (s == null || repoFullName == null || repoFullName.trim().isEmpty()) return false;
        String r = repoFullName.trim();
        if (!s.linkedRepos.contains(r)) s.linkedRepos.add(r);
        s.updatedAt = now();
        save();
        return true;
    }

    static String norm(String s) { return (s == null ? "" : s).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim(); }

    /** Finds a skill whose trigger phrase is spoken/typed, e.g. "run my n8n webhook automator". */
    Skill matchTrigger(String heard) {
        String h = " " + norm(heard) + " ";
        Skill best = null;
        for (Skill s : skills) {
            String tp = norm(s.triggerPhrase);
            if (tp.isEmpty()) continue;
            if (h.contains(" " + tp + " ") && (best == null || tp.length() > norm(best.triggerPhrase).length())) best = s;
        }
        return best;
    }

    /** The instruction handed to the CallVars assistant/orchestrator when a skill runs. */
    static String runPrompt(Skill s) {
        StringBuilder b = new StringBuilder();
        b.append("Run my saved CallVars skill \"").append(s.name).append("\".\n");
        if (!s.goal.isEmpty()) b.append("Goal: ").append(s.goal).append("\n");
        b.append("Follow these steps in order, do each one for real, and tell me the result of each step:\n");
        for (int i = 0; i < s.steps.size(); i++) b.append(i + 1).append(". ").append(s.steps.get(i)).append("\n");
        if (!s.linkedRepos.isEmpty()) b.append("Linked GitHub repos: ").append(String.join(", ", s.linkedRepos)).append("\n");
        b.append("Ask me before anything is sent, posted, paid or deleted.");
        return b.toString();
    }

    void logRun(Skill s, String via) {
        try {
            dir.mkdirs();
            File log = new File(dir, "skill-runs.log");
            String line = "[" + now() + "] run \"" + s.name + "\" (" + s.id + ") via " + via + ", " + s.steps.size() + " steps\n";
            Files.write(log.toPath(), line.getBytes(StandardCharsets.UTF_8), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception ignored) { }
    }

    String runLog() { try { File l = new File(dir, "skill-runs.log"); return l.exists() ? read(l) : ""; } catch (Exception e) { return ""; } }

    static Skill mk(String name, String goal, String trigger, String... steps) {
        Skill s = new Skill();
        s.id = newId(); s.name = name; s.goal = goal; s.triggerPhrase = trigger;
        for (String x : steps) s.steps.add(x);
        s.createdAt = now(); s.updatedAt = s.createdAt;
        return s;
    }

    static List<Skill> starters() {
        List<Skill> l = new ArrayList<>();
        l.add(mk("n8n Webhook Automator", "Turn a repeat task into an n8n workflow that starts from a webhook.", "n8n webhook automator",
                "Ask me what should start the workflow (a webhook call or a schedule) and what it should do.",
                "Open More > Skills, n8n & Dev Lab > n8n and generate an importable n8n workflow JSON.",
                "Tell me where the <slug>.n8n.json file was saved in Workspace so I can import it into n8n.",
                "If my n8n URL and API key are saved, list my n8n workflows to confirm the connection.",
                "Summarize what the workflow does and what I should check before turning it on."));
        l.add(mk("GitHub Tool Evaluator", "Find and compare high-quality GitHub repos for a workflow I want to build.", "github tool evaluator",
                "Ask me what workflow or capability I want to build.",
                "Search GitHub for the best matching repositories, sorted by stars.",
                "Compare the top results by stars, license, language and last update.",
                "Recommend the best one and explain why, including its license.",
                "Offer to download its README and file list into Workspace."));
        l.add(mk("Client Intake Checklist", "Collect the key facts from a new client before starting work.", "client intake checklist",
                "Ask the client's name and what they need help with.",
                "Ask when it started and what they have tried so far.",
                "Ask what a good outcome looks like and any deadline or budget.",
                "Ask if there is anything else I should know.",
                "Write a short intake summary and save it to Workspace. Do not send it anywhere without my approval."));
        return l;
    }
}
