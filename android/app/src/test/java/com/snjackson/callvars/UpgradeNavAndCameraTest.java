package com.snjackson.callvars;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.*;

public class UpgradeNavAndCameraTest {

    @Test
    public void appNavigatorNormalizesAllRoutesAndAliases() {
        assertEquals("home", AppNavigator.normalizeRoute("home"));
        assertEquals("home", AppNavigator.normalizeRoute(""));
        assertEquals("settings", AppNavigator.normalizeRoute("Settings"));
        assertEquals("key_vault", AppNavigator.normalizeRoute("Key Vault"));
        assertEquals("key_vault", AppNavigator.normalizeRoute("api keys"));
        assertEquals("orch_connections", AppNavigator.normalizeRoute("banking"));
        assertEquals("orch_connections", AppNavigator.normalizeRoute("email setup"));
        assertEquals("orch_crm", AppNavigator.normalizeRoute("CRM"));
        assertEquals("orch_crm", AppNavigator.normalizeRoute("customers"));
        assertEquals("orch_dialer", AppNavigator.normalizeRoute("VoIP"));
        assertEquals("orch_dialer", AppNavigator.normalizeRoute("ai answering"));
        assertEquals("orch_flows", AppNavigator.normalizeRoute("downloads"));
        assertEquals("orch_swarm", AppNavigator.normalizeRoute("campaigns"));
        assertEquals("bidirectional_camera", AppNavigator.normalizeRoute("dual camera"));
        assertEquals("bidirectional_camera", AppNavigator.normalizeRoute("front_back_camera"));
        assertEquals("live_studio", AppNavigator.normalizeRoute("Live Studio"));
        assertEquals("social_videos", AppNavigator.normalizeRoute("TikTok"));
        assertEquals("history", AppNavigator.normalizeRoute("history"));
        assertEquals("browser", AppNavigator.normalizeRoute("browser"));
        assertEquals("store", AppNavigator.normalizeRoute("store agent"));
        assertTrue(AppNavigator.normalizeRoute("nonexistent_xyz").startsWith("unknown:"));
        assertTrue(AppNavigator.ALL_ROUTES.size() >= 30);
    }

    @Test
    public void bidirectionalCameraModesAndFlipsWork() {
        assertEquals(BidirectionalCamera.Mode.BIDIRECTIONAL, BidirectionalCamera.parseMode("bidirectional"));
        assertEquals(BidirectionalCamera.Mode.BIDIRECTIONAL, BidirectionalCamera.parseMode("dual"));
        assertEquals(BidirectionalCamera.Mode.FRONT, BidirectionalCamera.parseMode("front"));
        assertEquals(BidirectionalCamera.Mode.FRONT, BidirectionalCamera.parseMode("selfie"));
        assertEquals(BidirectionalCamera.Mode.BACK, BidirectionalCamera.parseMode("back"));
        assertEquals(BidirectionalCamera.Mode.BACK, BidirectionalCamera.parseMode("rear"));
        assertEquals(BidirectionalCamera.Mode.OFF, BidirectionalCamera.parseMode("stop"));

        assertEquals(BidirectionalCamera.Mode.BACK, BidirectionalCamera.nextFlipMode(BidirectionalCamera.Mode.FRONT));
        assertEquals(BidirectionalCamera.Mode.FRONT, BidirectionalCamera.nextFlipMode(BidirectionalCamera.Mode.BACK));
        assertEquals(BidirectionalCamera.Mode.BIDIRECTIONAL, BidirectionalCamera.nextFlipMode(BidirectionalCamera.Mode.BIDIRECTIONAL));
    }

    @Test
    public void upgradePreservesOriginalPackageVersionAndKeyVaultKeys() throws Exception {
        File gradle = new File("build.gradle");
        assertTrue("app/build.gradle present", gradle.isFile());
        String gradleText = new String(Files.readAllBytes(gradle.toPath()), StandardCharsets.UTF_8);
        assertTrue("Original applicationId preserved for in-place upgrade",
                (gradleText.contains("applicationId 'com.snjackson.callvars'") || gradleText.contains("applicationId callvars214 ? 'com.snjackson.callvars214' : 'com.snjackson.callvars'")));
        assertTrue("versionCode bumped to 29", gradleText.contains("versionCode 39"));
        assertTrue("Uses repo debug.keystore", gradleText.contains("storeFile file('debug.keystore')"));

        File kv = new File("src/main/java/com/snjackson/callvars/KeyVault.java");
        String kvText = new String(Files.readAllBytes(kv.toPath()), StandardCharsets.UTF_8);
        assertTrue("OpenAI key preserved", kvText.contains("OPENAI_API_KEY"));
        assertTrue("Gemini key preserved", kvText.contains("GEMINI_API_KEY"));
        assertTrue("GitHub token preserved", kvText.contains("GITHUB_TOKEN"));
        assertTrue("Email setup keys preserved", kvText.contains("mail"));
        assertTrue("Stripe key preserved", kvText.contains("STRIPE_SECRET_KEY"));
        assertTrue("Twilio VoIP preserved", kvText.contains("TWILIO_ACCOUNT_SID"));
        assertTrue("Vapi AI answering preserved", kvText.contains("VAPI_API_KEY"));
    }
}
