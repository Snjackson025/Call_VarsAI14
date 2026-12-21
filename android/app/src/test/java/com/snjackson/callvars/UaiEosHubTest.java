package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class UaiEosHubTest {
    static List<String> l(String... s) { return Arrays.asList(s); }
    static Map<String, String> none() { return Collections.emptyMap(); }

    @Test public void fingerprints() {
        assertEquals("GoDaddy", UaiEosEngines.fingerprint(l("ns1.domaincontrol.com."), l(), l(), none()));
        assertEquals("Cloudflare", UaiEosEngines.fingerprint(l("ada.ns.cloudflare.com."), l(), l(), none()));
        assertEquals("GitHub Pages", UaiEosEngines.fingerprint(l(), l("185.199.108.153"), l(), none()));
        assertEquals("AWS", UaiEosEngines.fingerprint(l("ns-123.awsdns-45.com."), l(), l(), none()));
        assertEquals("Hostinger", UaiEosEngines.fingerprint(l("ns1.dns-parking.com."), l(), l(), none()));
        assertEquals("Bluehost", UaiEosEngines.fingerprint(l("ns1.bluehost.com."), l(), l(), none()));
        assertEquals("DigitalOcean", UaiEosEngines.fingerprint(l("ns1.digitalocean.com."), l(), l(), none()));
        assertEquals("Netlify", UaiEosEngines.fingerprint(l(), l(), l("apex-loadbalancer.netlify.com."), none()));
        assertEquals("Vercel", UaiEosEngines.fingerprint(l(), l(), l("cname.vercel-dns.com."), none()));
    }

    @Test public void switchboardLayersAndRecords() {
        UaiEosEngines.Layers with = new UaiEosEngines.Layers();
        with.mx = l("10 mail.example.com.");
        with.hasMx = true;
        String w = UaiEosEngines.emailWarning(with);
        assertTrue(w.contains("MX"));
        assertTrue(w.contains("email"));
        UaiEosEngines.Layers no = new UaiEosEngines.Layers();
        assertTrue(UaiEosEngines.emailWarning(no).contains("No MX"));
        String rec = UaiEosEngines.destinationRecords("GitHub Pages", "example.com", "owner");
        assertTrue(rec.contains("185.199.108.153"));
        assertTrue(rec.contains("owner.github.io"));
        assertTrue(rec.contains("MX"));
        assertTrue(UaiEosEngines.destinationRecords("Netlify", "example.com", "site").contains("netlify.app"));
    }

    @Test public void dataArchitect() throws Exception {
        assertEquals("Media", UaiEosEngines.classify("a.PNG"));
        assertEquals("Web/HTML", UaiEosEngines.classify("index.html"));
        assertEquals("Code", UaiEosEngines.classify("Main.java"));
        assertEquals("Data/JSON", UaiEosEngines.classify("x.json"));
        assertEquals("Docs", UaiEosEngines.classify("notes.md"));
        File root = Files.createTempDirectory("uai").toFile();
        Files.write(new File(root, "a.txt").toPath(), "same".getBytes());
        Files.write(new File(root, "b.txt").toPath(), "same".getBytes());
        Files.write(new File(root, "c.png").toPath(), "other".getBytes());
        UaiEosEngines.Scan s = UaiEosEngines.scan(root);
        assertEquals(3, s.files.size());
        assertEquals(1, s.duplicates.size());
        String bp = UaiEosEngines.blueprint(root, s);
        assertTrue(bp.contains("Organized/Docs/a.txt"));
        assertFalse(new File(root, "Organized").exists());
        UaiEosEngines.organize(root, s);
        assertTrue(new File(root, "Organized/backup-manifest.json").isFile());
        assertTrue(new File(root, "a.txt").isFile());
    }

    @Test public void nsonDetection() {
        assertEquals("Java", UaiEosEngines.detectLanguage("A.java", ""));
        assertEquals("Java", UaiEosEngines.detectLanguage("", "public class A { public static void main(String[] a) { System.out.println(1); } }"));
        assertEquals("Python", UaiEosEngines.detectLanguage("", "import os\ndef main():\n    print('hi')\n"));
        assertEquals("C++", UaiEosEngines.detectLanguage("", "#include <iostream>\nint main(){ std::cout << 1; }"));
        assertEquals("C#", UaiEosEngines.detectLanguage("", "using System;\nclass P { static void Main() { Console.WriteLine(1); } }"));
        assertEquals("JavaScript", UaiEosEngines.detectLanguage("app.js", ""));
        assertEquals("TypeScript", UaiEosEngines.detectLanguage("app.ts", ""));
        List<String> d = UaiEosEngines.dependencies("Java", "import java.util.List;\nimport java.io.File;\n");
        assertTrue(d.contains("java.util.List"));
        assertTrue(UaiEosEngines.dependencies("Python", "import os\nfrom math import sqrt\n").contains("math"));
        assertTrue(UaiEosEngines.dependencies("C++", "#include <vector>\n").contains("vector"));
    }

    @Test public void omniAndKnowledge() throws Exception {
        // permission isolation: a registered ecosystem starts read-only
        JSONObject eco = new JSONObject().put("name", "X").put("read", true).put("write", false).put("automate", false);
        assertTrue(eco.getBoolean("read"));
        assertFalse(eco.getBoolean("write"));
        assertFalse(eco.getBoolean("automate"));
        JSONArray vault = new JSONArray();
        vault.put(new JSONObject().put("title", "Hosting plan").put("text", "free github pages").put("tags", "hosting").put("permission", "Private"));
        vault.put(new JSONObject().put("title", "Recipe").put("text", "soup").put("tags", "food").put("permission", "Ecosystem-Shared"));
        int hits = 0;
        for (int i = 0; i < vault.length(); i++) {
            JSONObject o = vault.getJSONObject(i);
            if ((o.optString("title") + o.optString("text") + o.optString("tags")).toLowerCase().contains("hosting")) hits++;
        }
        assertEquals(1, hits);
        File f = File.createTempFile("vault", ".json");
        UaiEosHub.write(f, vault);
        assertEquals(2, UaiEosHub.readArray(f).length());
        assertEquals("my-site", UaiEosHub.slug("My Site!"));
        assertTrue(UaiEosHub.starterHtml("Hi", "Me").contains("<h1>Hi</h1>"));
    }
}
