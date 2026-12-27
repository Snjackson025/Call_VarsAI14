package com.snjackson.callvars;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * v4.9.34: Single source of truth for API key provider isolation, prefix/format validation,
 * canonical SecureStore key names, and non-destructive mismatch detection/repair.
 *
 * Prevents one provider's key (e.g. grok_ / xai- / r8_ / sk-or-) from overwriting or being sent
 * to another provider (e.g. OpenAI). Never logs raw secret values.
 */
final class KeyGuard {
    private KeyGuard() {}

    static final String PREF_ACTIVE_LLM = "active_llm_provider";

    static final class Mismatch {
        final String targetId;
        final String detectedId;
        final String detectedName;
        final String message;

        Mismatch(String targetId, String detectedId, String detectedName, String message) {
            this.targetId = targetId;
            this.detectedId = detectedId;
            this.detectedName = detectedName;
            this.message = message;
        }
    }

    static final class AuditReport {
        final List<String> migrated = new ArrayList<>();
        final List<String> repaired = new ArrayList<>();
        final List<String> flagged = new ArrayList<>();

        boolean hasChanges() { return !migrated.isEmpty() || !repaired.isEmpty() || !flagged.isEmpty(); }
    }

    private static final Map<String, String> CANONICAL_STORE = new LinkedHashMap<>();
    private static final Map<String, String[]> LEGACY_ALIASES = new LinkedHashMap<>();
    private static final Map<String, String> DISPLAY_NAMES = new LinkedHashMap<>();

    static {
        reg("openai", Secrets.OPENAI_KEY, "OpenAI", "openai_key", "api_openai_key");
        reg("gemini", Secrets.GEMINI_KEY, "Google Gemini", "api_gemini_key");
        reg("anthropic", "api_anthropic_key", "Anthropic Claude", "anthropic_key");
        reg("xai", "api_xai_key", "xAI (Grok API)", "xai_key", "grok_key");
        reg("openrouter", "api_openrouter_key", "OpenRouter", "openrouter_key");
        reg("groq", "api_groq_key", "Groq", "groq_key");
        reg("together", "api_together_key", "Together AI", "together_key");
        reg("fireworks", "api_fireworks_key", "Fireworks AI", "fireworks_key");
        reg("deepseek", "api_deepseek_key", "DeepSeek", "deepseek_key");
        reg("mistral", "api_mistral_key", "Mistral AI", "mistral_key");
        reg("perplexity", "api_perplexity_key", "Perplexity", "perplexity_key");
        reg("huggingface", "api_hf_key", "Hugging Face", "hf_token", "huggingface_token");
        reg("litellm", "api_litellm_key", "LiteLLM Gateway");
        reg("replicate", "replicate_token", "Replicate", "replicate_key", "api_replicate_key");
        reg("fal", "api_fal_key", "Fal.ai", "fal_key");
        reg("runway", "api_runway_key", "Runway", "runway_key");
        reg("luma", "api_luma_key", "Luma", "luma_key");
        reg("heygen", "api_heygen_key", "HeyGen", "heygen_key");
        reg("elevenlabs", "api_elevenlabs_key", "ElevenLabs", "elevenlabs_key");
        reg("rapidapi", "api_rapidapi_key", "RapidAPI");
        reg("apimart", "api_apimart_key", "API Mart");
        reg("github", RealBusinessConnectors.K_GITHUB_TOKEN, "GitHub");
        reg("porkbun", "porkbun_api_key", "Porkbun", "porkbun_key");
        reg("hubspot", RealBusinessConnectors.K_HUBSPOT_TOKEN, "HubSpot", "hubspot_token");
        reg("stripe", RealBusinessConnectors.K_STRIPE_KEY, "Stripe", "stripe_key");
        reg("plaid", RealBusinessConnectors.K_PLAID_SECRET, "Plaid", "plaid_secret");
        reg("resend", RealBusinessConnectors.K_RESEND_KEY, "Resend");
        reg("sendgrid", RealBusinessConnectors.K_SENDGRID_KEY, "SendGrid");
        reg("cloudflare", "cloudflare_token", "Cloudflare");
        reg("odds", "odds_api_key", "The Odds API");
    }

    private static void reg(String id, String canonical, String name, String... aliases) {
        CANONICAL_STORE.put(id, canonical);
        DISPLAY_NAMES.put(id, name);
        if (aliases != null && aliases.length > 0) LEGACY_ALIASES.put(id, aliases);
    }

    static String displayName(String providerId) {
        if (providerId == null) return "Unknown provider";
        String n = DISPLAY_NAMES.get(providerId.trim().toLowerCase(Locale.ROOT));
        return n != null ? n : providerId;
    }

    /** Returns the canonical SecureStore key name for a provider ID or legacy alias. */
    static String canonicalStoreKey(String providerOrStoreKey) {
        if (providerOrStoreKey == null) return "";
        String k = providerOrStoreKey.trim();
        String low = k.toLowerCase(Locale.ROOT);
        if (CANONICAL_STORE.containsKey(low)) return CANONICAL_STORE.get(low);
        for (Map.Entry<String, String[]> e : LEGACY_ALIASES.entrySet()) {
            for (String alias : e.getValue()) {
                if (alias.equalsIgnoreCase(k)) return CANONICAL_STORE.get(e.getKey());
            }
        }
        return k;
    }

    /** Reverse lookup: maps a canonical or legacy SecureStore key name back to its provider ID (or null). */
    static String providerIdForStoreKey(String storeKey) {
        if (storeKey == null || storeKey.trim().isEmpty()) return null;
        String k = storeKey.trim();
        for (Map.Entry<String, String> e : CANONICAL_STORE.entrySet()) {
            if (e.getValue().equals(k)) return e.getKey();
        }
        for (Map.Entry<String, String[]> e : LEGACY_ALIASES.entrySet()) {
            for (String alias : e.getValue()) {
                if (alias.equals(k)) return e.getKey();
            }
        }
        return null;
    }

    /**
     * Pure prefix/format detection of which provider a raw API key unmistakably belongs to.
     * Returns canonical provider id (e.g. "xai", "openai", "replicate", "anthropic") or null if ambiguous.
     */
    static String detectProvider(String rawKey) {
        if (rawKey == null) return null;
        String k = rawKey.trim();
        if (k.length() < 8) return null;
        String low = k.toLowerCase(Locale.ROOT);

        if (low.startsWith("grok_") || low.startsWith("xai-")) return "xai";
        if (low.startsWith("sk-ant-")) return "anthropic";
        if (low.startsWith("sk-or-")) return "openrouter";
        if (low.startsWith("gsk_")) return "groq";
        if (low.startsWith("r8_")) return "replicate";
        if (k.startsWith("AIza") && k.length() >= 25) return "gemini";
        if (low.startsWith("hf_")) return "huggingface";
        if (low.startsWith("pplx-")) return "perplexity";
        if (low.startsWith("fw_")) return "fireworks";
        if (low.startsWith("sk_live_") || low.startsWith("sk_test_")
                || low.startsWith("rk_live_") || low.startsWith("rk_test_")) return "stripe";
        if (low.startsWith("sk_") && k.length() >= 20) return "elevenlabs";
        if (low.startsWith("ghp_") || low.startsWith("github_pat_") || low.startsWith("gho_")) return "github";
        if (low.startsWith("re_") && k.length() >= 20) return "resend";
        if (k.startsWith("SG.") && k.length() >= 25) return "sendgrid";
        if (low.startsWith("pat-")) return "hubspot";
        if (low.startsWith("sk-proj-") || low.startsWith("sk-svcacct-") || low.startsWith("sk-admin-")) return "openai";
        // Generic sk-... (not sk-ant-, sk-or-, sk_...) with typical OpenAI key length
        if (low.startsWith("sk-") && k.length() >= 24) return "openai";
        return null;
    }

    /**
     * Checks whether rawKey clearly belongs to a DIFFERENT provider than targetProviderId.
     * Custom proxy gateways (litellm, apimart) accept arbitrary keys and return null.
     */
    static Mismatch mismatch(String targetProviderId, String rawKey) {
        if (targetProviderId == null || rawKey == null || rawKey.trim().isEmpty()) return null;
        String target = targetProviderId.trim().toLowerCase(Locale.ROOT);
        if ("litellm".equals(target) || "apimart".equals(target) || "custom_ai".equals(target)) return null;
        String detected = detectProvider(rawKey);
        if (detected == null || detected.equals(target)) return null;
        String detName = displayName(detected);
        String tgtName = displayName(target);
        String msg = "That key looks like a " + detName + " key (" + mask(rawKey) + "), not a " + tgtName + " key. "
                + "Keeping your " + tgtName + " slot unchanged so keys don't conflict.";
        return new Mismatch(target, detected, detName, msg);
    }

    /** Infers provider id from an OpenAI-compatible chat/base URL. */
    static String providerIdForUrl(String url) {
        if (url == null || url.trim().isEmpty()) return "openai";
        String u = url.toLowerCase(Locale.ROOT);
        if (u.contains("generativelanguage.googleapis.com")) return "gemini";
        if (u.contains("api.x.ai")) return "xai";
        if (u.contains("openrouter.ai")) return "openrouter";
        if (u.contains("api.groq.com")) return "groq";
        if (u.contains("api.together.xyz")) return "together";
        if (u.contains("api.fireworks.ai")) return "fireworks";
        if (u.contains("api.deepseek.com")) return "deepseek";
        if (u.contains("api.mistral.ai")) return "mistral";
        if (u.contains("api.perplexity.ai")) return "perplexity";
        if (u.contains("api.openai.com")) return "openai";
        return "litellm";
    }

    static String mask(String v) {
        if (v == null) return "****";
        String t = v.trim();
        return t.length() < 4 ? "****" : "..." + t.substring(t.length() - 4);
    }

    /** Reads a provider's key from its canonical SecureStore slot (checking legacy aliases as read-only fallback). */
    static String readProviderKey(Context c, String providerId) {
        if (c == null || providerId == null || providerId.trim().isEmpty()) return "";
        String id = providerId.trim().toLowerCase(Locale.ROOT);
        if ("openai".equals(id)) {
            String v = Secrets.get(c, Secrets.OPENAI_KEY).trim();
            if (!v.isEmpty()) return v;
        } else if ("gemini".equals(id)) {
            String v = Secrets.get(c, Secrets.GEMINI_KEY).trim();
            if (!v.isEmpty()) return v;
        }
        SharedPreferences s = SecureStore.get(c);
        String canon = CANONICAL_STORE.get(id);
        if (canon != null) {
            String v = s.getString(canon, "").trim();
            if (!v.isEmpty()) return v;
        }
        String[] aliases = LEGACY_ALIASES.get(id);
        if (aliases != null) {
            for (String alias : aliases) {
                String v = s.getString(alias, "").trim();
                if (!v.isEmpty()) return v;
            }
        }
        return "";
    }

    /** Writes a provider's key ONLY to its canonical SecureStore slot. */
    static void writeProviderKey(Context c, String providerId, String value) {
        if (c == null || providerId == null) return;
        String id = providerId.trim().toLowerCase(Locale.ROOT);
        String v = value == null ? "" : value.trim();
        if ("openai".equals(id)) {
            Secrets.put(c, Secrets.OPENAI_KEY, v);
            return;
        }
        if ("gemini".equals(id)) {
            Secrets.put(c, Secrets.GEMINI_KEY, v);
            return;
        }
        String canon = CANONICAL_STORE.get(id);
        if (canon == null) canon = id;
        SharedPreferences.Editor ed = SecureStore.get(c).edit();
        if (v.isEmpty()) ed.remove(canon); else ed.putString(canon, v);
        ed.apply();
    }

    /**
     * Non-destructive startup/restore audit:
     * 1) Migrates legacy alias keys (e.g. replicate_key -> replicate_token, openai_key -> key) if canonical is empty.
     * 2) Detects already-stored mismatched keys (e.g. grok_ sitting inside Secrets.OPENAI_KEY from older "Use as LLM"):
     *    - Preserves the user's active LLM routing if prefs "url" points to that detected provider.
     *    - Copies the key into the detected provider's canonical slot if empty so the user never loses it.
     *    - Clears the wrong key out of the OpenAI slot (or flags any other slot BROKEN) so OpenAI never receives a grok_ key.
     */
    static AuditReport auditAndRepair(Context c) {
        AuditReport rep = new AuditReport();
        if (c == null) return rep;
        try {
            SharedPreferences sec = SecureStore.get(c);
            SharedPreferences plain = c.getSharedPreferences("callvars", Context.MODE_PRIVATE);

            // 1) Migrate legacy aliases into canonical slots when canonical is empty.
            for (Map.Entry<String, String[]> e : LEGACY_ALIASES.entrySet()) {
                String id = e.getKey();
                String canon = CANONICAL_STORE.get(id);
                if (canon == null) continue;
                String cur = sec.getString(canon, "").trim();
                if (!cur.isEmpty()) continue;
                for (String alias : e.getValue()) {
                    String val = sec.getString(alias, "").trim();
                    if (!val.isEmpty() && mismatch(id, val) == null) {
                        writeProviderKey(c, id, val);
                        rep.migrated.add(id + " (" + alias + " -> " + canon + ")");
                        break;
                    }
                }
            }

            // 2) Ensure active_llm_provider is initialized if url points to a non-OpenAI gateway.
            String activeLlm = plain.getString(PREF_ACTIVE_LLM, "").trim();
            String url = plain.getString("url", "");
            if (activeLlm.isEmpty()) {
                if (Provider.gemini(plain)) {
                    activeLlm = "gemini";
                } else {
                    String inferred = providerIdForUrl(url);
                    if (!"openai".equals(inferred)) {
                        activeLlm = inferred;
                        plain.edit().putString(PREF_ACTIVE_LLM, activeLlm).apply();
                    }
                }
            }

            // 3) Scan canonical slots for mismatched keys.
            for (Map.Entry<String, String> e : CANONICAL_STORE.entrySet()) {
                String id = e.getKey();
                String val = readProviderKey(c, id);
                if (val.isEmpty()) continue;
                Mismatch m = mismatch(id, val);
                if (m == null) continue;

                // Preserve the key in its real provider's slot if that slot is empty.
                String destCur = readProviderKey(c, m.detectedId);
                if (destCur.isEmpty()) {
                    writeProviderKey(c, m.detectedId, val);
                    rep.repaired.add("Copied " + m.detectedName + " key (" + mask(val) + ") from " + displayName(id) + " to " + m.detectedName);
                }

                // If OpenAI's slot holds another provider's key (caused by old "Use as LLM"), remove it from OpenAI
                // so OpenAI image/chat calls don't send e.g. grok_... to api.openai.com.
                if ("openai".equals(id)) {
                    Secrets.put(c, Secrets.OPENAI_KEY, "");
                    rep.repaired.add("Cleared misplaced " + m.detectedName + " key (" + mask(val) + ") from OpenAI slot");
                }

                // Record clear health warning in KeyInventory metadata.
                KeyInventory.Entry en = findInventoryEntry(id);
                if (en != null) {
                    KeyInventory.recordCheck(c, en, false,
                            "Wrong key was stored here (" + m.detectedName + " " + mask(val) + "). "
                                    + (destCur.isEmpty() ? "Moved to " + m.detectedName + ". " : "")
                                    + "Add your real " + displayName(id) + " key.");
                }
                rep.flagged.add(id + " had " + m.detectedId + " key (" + mask(val) + ")");
            }
        } catch (Throwable ignored) { }
        return rep;
    }

    private static KeyInventory.Entry findInventoryEntry(String id) {
        for (KeyInventory.Entry en : KeyInventory.catalog()) {
            if (en.id.equals(id)) return en;
        }
        return null;
    }

    static Map<String, String> canonicalStoreMap() {
        return Collections.unmodifiableMap(CANONICAL_STORE);
    }
}
