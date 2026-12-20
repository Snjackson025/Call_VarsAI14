package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.*;

/** v4.9.15: the tools array sent to the AI must stay within OpenAI's 128-tool limit, with no duplicates. */
public class ToolLimitTest {
    private static File srcDir() {
        File d = new File("src/main/java/com/snjackson/callvars");
        if (!d.isDirectory()) d = new File("app/src/main/java/com/snjackson/callvars");
        assertTrue("source dir " + d.getAbsolutePath(), d.isDirectory());
        return d;
    }

    /** Every tool declared with fn("name" in the app sources: the same list Tools.schema() builds. */
    static List<String> declaredTools() throws Exception {
        List<String> names = new ArrayList<>();
        Pattern p = Pattern.compile("fn\\(\\s*\"([a-z_0-9]+)\"");
        File[] files = srcDir().listFiles((dir, n) -> n.endsWith(".java"));
        for (File f : files) {
            Matcher m = p.matcher(new String(Files.readAllBytes(f.toPath()), "UTF-8"));
            while (m.find()) names.add(m.group(1));
        }
        return names;
    }

    @Test public void realToolListFitsAndHasNoDuplicates() throws Exception {
        List<String> names = declaredTools();
        assertTrue(names.size() > 100);
        Set<String> set = new HashSet<>(names);
        assertEquals("duplicate tool names: " + names, names.size(), set.size());
        assertTrue("tool count " + names.size(), names.size() <= 125);
        assertTrue(set.contains("manage_keys"));
        for (String gone : new String[]{"take_stock_of_keys", "check_key_for_task", "open_key_inventory", "make_song", "make_video",
                "make_music_video", "glasses_look", "glasses_pick", "glasses_take_picture", "glasses_status", "list_swarm_runs"})
            assertFalse(gone + " should be merged", set.contains(gone));
        assertTrue(set.contains("make_media"));
        assertTrue(set.contains("glasses"));
    }

    @Test public void capDeduplicatesAndNeverExceeds128() throws Exception {
        JSONArray in = new JSONArray();
        for (int i = 0; i < 140; i++) in.put(Tools.fn("tool_" + i, "d", new JSONObject(), (String[]) null));
        in.put(Tools.fn("tool_3", "dup", new JSONObject(), (String[]) null));
        in.put(Tools.fn("manage_keys", "keys", new JSONObject(), (String[]) null));
        JSONArray out = Tools.capTools(in);
        assertEquals(128, out.length());
        Set<String> names = new HashSet<>();
        for (int i = 0; i < out.length(); i++) assertTrue(names.add(out.getJSONObject(i).getJSONObject("function").getString("name")));
        assertTrue(names.contains("manage_keys"));
    }

    @Test public void capLeavesSmallListsAlone() throws Exception {
        JSONArray in = new JSONArray();
        for (String n : declaredTools()) in.put(Tools.fn(n, "d", new JSONObject(), (String[]) null));
        assertEquals(in.length(), Tools.capTools(in).length());
    }

    @Test public void manageKeysHandlesEveryAction() throws Exception {
        String f = new String(Files.readAllBytes(new File(srcDir(), "Features.java").toPath()), "UTF-8");
        int i = f.indexOf("case \"manage_keys\":");
        assertTrue(i > 0);
        String body = f.substring(i, f.indexOf("case \"take_stock_of_keys\":", i));
        assertTrue(body.contains("\"open_screen\""));
        assertTrue(body.contains("KeyInventoryUi.show"));
        assertTrue(body.contains("\"check_for_task\""));
        assertTrue(body.contains("KeyInventory.checkTask"));
        assertTrue(body.contains("\"check_all\""));
        assertTrue(body.contains("KeyInventory.check"));
        assertTrue(body.contains("\"export\""));
        assertTrue(body.contains("KeyInventory.saveExport"));
        assertTrue(body.contains("KeyInventory.exportText"));
    }
}
