package com.snjackson.callvars;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** v4.9.20: parses screenplays (INT./EXT. headings, speaker cues, parentheticals, V.O., title cards) and casts ElevenLabs voices. */
final class ScreenplayStudio {
    private ScreenplayStudio() {}

    static final class Line {
        String speaker;      // null for action
        String delivery = ""; // parenthetical, e.g. "whispers"
        String text;
        int scene;
        boolean dialogue;
    }

    static final class Scene {
        String heading = "";
        final List<String> action = new ArrayList<>();
        final List<Line> lines = new ArrayList<>();
    }

    static final class Script {
        String title = "";
        String titleCard = "";
        final List<Scene> scenes = new ArrayList<>();
        final List<String> characters = new ArrayList<>();
        boolean screenplayFormat;
        List<Line> allLines() { List<Line> out = new ArrayList<>(); for (Scene s : scenes) out.addAll(s.lines); return out; }
    }

    static final Pattern HEADING = Pattern.compile("^\\s*(INT\\.|EXT\\.|INT/EXT\\.?|INT\\./EXT\\.?|I/E\\.?|EST\\.)\\s*.*", Pattern.CASE_INSENSITIVE);
    static final Pattern TRANSITION = Pattern.compile("^\\s*(FADE (IN|OUT|TO BLACK)\\.?|CUT TO:|DISSOLVE TO:|SMASH CUT.*|THE END\\.?|END\\.?)\\s*$", Pattern.CASE_INSENSITIVE);
    static final Pattern TITLE_CARD = Pattern.compile("^\\s*title card\\s*:\\s*(.+)$", Pattern.CASE_INSENSITIVE);
    static final Pattern PAREN = Pattern.compile("^\\s*\\((.*)\\)\\s*$");

    static String unquote(String s) {
        return s.trim().replaceAll("^[\"\u201C\u201D']+|[\"\u201C\u201D':]+$", "").trim();
    }

    static boolean isSpeakerCue(String line) {
        String t = line.trim();
        if (t.isEmpty() || t.length() > 60) return false;
        if (HEADING.matcher(t).matches() || TRANSITION.matcher(t).matches() || TITLE_CARD.matcher(t).matches()) return false;
        String base = t.replaceAll("\\([^)]*\\)", "").trim();
        if (base.isEmpty() || !base.matches("[A-Z0-9 .,'\u2019\\-#&/]+")) return false;
        if (!base.matches(".*[A-Z].*")) return false;
        if (base.split("\\s+").length > 6) return false;
        // action lines in caps usually end with punctuation
        return !base.endsWith(".") || t.contains("(");
    }

    static String speakerName(String cue) {
        return cue.replaceAll("\\([^)]*\\)", "").replaceAll("\\s+", " ").trim().replaceAll(":$", "").trim();
    }

    static Script parseScreenplay(String text) {
        Script sc = new Script();
        if (text == null) return sc;
        String[] raw = text.replace("\r", "").split("\n");
        List<String> lines = new ArrayList<>();
        for (String l : raw) lines.add(l.trim());
        for (String l : lines) if (HEADING.matcher(l).matches()) { sc.screenplayFormat = true; break; }
        Scene cur = null;
        int i = 0;
        // title: first non-empty line if it isn't a heading/cue-with-dialogue structure start
        while (i < lines.size() && lines.get(i).isEmpty()) i++;
        if (i < lines.size()) {
            String f = lines.get(i);
            String u = unquote(f);
            boolean quoted = f.startsWith("\"") || f.startsWith("\u201C") || f.toLowerCase(Locale.ROOT).startsWith("title:");
            if (quoted || (!HEADING.matcher(f).matches() && !isSpeakerCue(f) && u.split("\\s+").length <= 12 && i + 1 < lines.size())) {
                if (quoted || looksLikeTitle(lines, i)) {
                    sc.title = u.replaceFirst("(?i)^title:\\s*", "");
                    i++;
                }
            }
        }
        for (; i < lines.size(); i++) {
            String l = lines.get(i);
            if (l.isEmpty()) continue;
            Matcher tc = TITLE_CARD.matcher(l);
            if (tc.matches()) { sc.titleCard = unquote(tc.group(1)); continue; }
            if (TRANSITION.matcher(l).matches()) continue;
            if (HEADING.matcher(l).matches()) {
                cur = new Scene();
                cur.heading = l;
                sc.scenes.add(cur);
                continue;
            }
            if (cur == null) { cur = new Scene(); sc.scenes.add(cur); }
            if (isSpeakerCue(l) && hasDialogueAfter(lines, i)) {
                String speaker = speakerName(l);
                String delivery = "";
                Matcher pm = Pattern.compile("\\(([^)]*)\\)").matcher(l);
                while (pm.find()) { String p = pm.group(1).trim(); if (!p.matches("(?i)v\\.o\\.|o\\.s\\.|o\\.c\\.|cont'd|continuing")) delivery = p; }
                StringBuilder d = new StringBuilder();
                int j = i + 1;
                while (j < lines.size()) {
                    String n = lines.get(j);
                    if (n.isEmpty()) { if (d.length() > 0) break; j++; continue; }
                    Matcher np = PAREN.matcher(n);
                    if (np.matches()) { if (delivery.isEmpty()) delivery = np.group(1).trim(); j++; continue; }
                    if (HEADING.matcher(n).matches() || TRANSITION.matcher(n).matches() || TITLE_CARD.matcher(n).matches()) break;
                    if (isSpeakerCue(n) && hasDialogueAfter(lines, j)) break;
                    if (d.length() > 0) d.append(' ');
                    d.append(n);
                    j++;
                }
                if (d.length() > 0) {
                    Line ln = new Line();
                    ln.speaker = speaker; ln.delivery = delivery; ln.text = d.toString(); ln.dialogue = true; ln.scene = sc.scenes.indexOf(cur);
                    cur.lines.add(ln);
                    if (!sc.characters.contains(speaker)) sc.characters.add(speaker);
                    i = j - 1;
                    continue;
                }
            }
            cur.action.add(l);
        }
        if (sc.title.isEmpty()) sc.title = sc.titleCard.isEmpty() ? "Screenplay film" : sc.titleCard;
        return sc;
    }

    static boolean looksLikeTitle(List<String> lines, int i) {
        // a short first line followed later by a heading or a speaker cue
        String f = lines.get(i);
        if (f.endsWith(".") || f.endsWith(",") || f.length() > 70) return false;
        for (int k = i + 1; k < lines.size(); k++) if (HEADING.matcher(lines.get(k)).matches()) return true;
        return false;
    }

    static boolean hasDialogueAfter(List<String> lines, int i) {
        for (int j = i + 1; j < lines.size(); j++) {
            String n = lines.get(j);
            if (n.isEmpty()) continue;
            if (HEADING.matcher(n).matches() || TRANSITION.matcher(n).matches() || TITLE_CARD.matcher(n).matches()) return false;
            if (isSpeakerCue(n) && !PAREN.matcher(n).matches()) return false;
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ casting

    static final class Cast {
        final String label, voiceId; final boolean female;
        Cast(String l, String v, boolean f) { label = l; voiceId = v; female = f; }
    }

    static final Cast NARRATOR = new Cast("Deep Narrator (Adam)", "pNInz6obpgDQGcFmaJgB", false);
    static final Cast HEAVEN = new Cast("Deep Voice from Heaven (Callum)", "N2lVS1w4EtoT3dr4eOWO", false);
    static final Cast COMMANDING = new Cast("Commanding Male (Arnold)", "VR6AewLTigWG4xSOukaG", false);
    static final Cast REFLECTIVE = new Cast("Reflective Male (Antoni)", "ErXwobaYiN019PkySvjV", false);
    static final Cast EMOTIONAL = new Cast("Emotional Male (Sam)", "yoZ06aMxZJJ28mfd3POQ", false);
    static final Cast BOLD = new Cast("Bold Male (Josh)", "TxGEqnHWrfWFTfGW9XjX", false);
    static final Cast REGAL_F = new Cast("Regal Female (Bella)", "EXAVITQu4vr4xnSDxMaL", true);
    static final Cast WARM_F = new Cast("Warm Female (Rachel)", "21m00Tcm4TlvDq8ikWAM", true);
    static final Cast[] ALL_CAST = {NARRATOR, HEAVEN, COMMANDING, REFLECTIVE, EMOTIONAL, BOLD, REGAL_F, WARM_F};

    static String[] castLabels() { String[] s = new String[ALL_CAST.length]; for (int i = 0; i < s.length; i++) s[i] = ALL_CAST[i].label; return s; }

    static boolean femaleName(String n) {
        String t = " " + n.toLowerCase(Locale.ROOT) + " ";
        return t.matches(".*(cleopatra|queen|princess|woman|girl|mother|wife|lady|sister|daughter| goddess |priestess|mrs|ms |nefertiti|mary|sarah|anna|emma|female|she ).*");
    }

    /** Auto-casts every character; rulers get distinct male voices. */
    static Map<String, Cast> cast(List<String> characters) {
        Map<String, Cast> out = new LinkedHashMap<>();
        Cast[] males = {COMMANDING, REFLECTIVE, EMOTIONAL, BOLD};
        int mi = 0, fi = 0;
        for (String c : characters) {
            String u = c.toUpperCase(Locale.ROOT);
            Cast pick;
            if (u.contains("HEAVEN") || u.matches(".*\\bGOD\\b.*") || u.contains("ALMIGHTY")) pick = HEAVEN;
            else if (u.contains("NARRATOR")) pick = NARRATOR;
            else if (femaleName(u)) pick = (fi++ % 2 == 0) ? REGAL_F : WARM_F;
            else pick = males[mi++ % males.length];
            out.put(c, pick);
        }
        return out;
    }

    /** Adjusts stability/style for a parenthetical delivery. Returns {stability, style}. */
    static double[] deliverySettings(String delivery, double stability, double style) {
        String d = delivery == null ? "" : delivery.toLowerCase(Locale.ROOT);
        if (d.contains("whisper")) return new double[]{0.75, 0.15};
        if (d.contains("solemn")) return new double[]{0.70, 0.30};
        if (d.contains("weep") || d.contains("cry") || d.contains("tear")) return new double[]{0.35, 0.65};
        if (d.contains("shout") || d.contains("angry") || d.contains("yell")) return new double[]{0.30, 0.70};
        return new double[]{stability, style};
    }

    // ------------------------------------------------------------------ scoped key health

    /** True when a 401 is only a missing scope (scoped key), not a bad key. */
    static boolean scopedPermissionDenied(int code, String body) {
        if (code != 401 && code != 403) return false;
        String b = body == null ? "" : body.toLowerCase(Locale.ROOT);
        return b.contains("missing_permissions") || b.contains("user_read") || b.contains("voices_read") || b.contains("missing the permission");
    }

    static String invalidKeyHint(String key, String body) {
        String k = key == null ? "" : key.trim();
        String b = body == null ? "" : body.toLowerCase(Locale.ROOT);
        if (!k.startsWith("sk_") && (k.length() == 32 || b.contains("invalid_api_key")))
            return "Invalid key \u2014 ElevenLabs API keys start with sk_ (51 chars).";
        return null;
    }

    /** Splits long subtitle text is not needed here. */
    static String subtitle(Line l) {
        return l.speaker == null ? l.text : l.speaker + ": " + l.text;
    }
}
