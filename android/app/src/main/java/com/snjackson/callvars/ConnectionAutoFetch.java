package com.snjackson.callvars;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v4.9.2 Auto-Fetch Keys with the Browser Agent.
 * Opens the provider's real key dashboard in the visible AgentBrowser, scans the page (and clipboard)
 * for that provider's key patterns, saves matches encrypted, fills smart defaults, and runs a live test.
 * Never logs or displays full key values.
 */
final class ConnectionAutoFetch {

    static final class ProviderFetchSpec {
        final String id, name, url;
        final String[] targetKeys;
        ProviderFetchSpec(String id, String name, String url, String... targetKeys) {
            this.id = id; this.name = name; this.url = url; this.targetKeys = targetKeys;
        }
    }

    static final String SF_DOMAIN = "biz_salesforce_domain_url";
    static final String SF_CONSUMER_KEY = "biz_salesforce_consumer_key";
    static final String SF_CONSUMER_SECRET = "biz_salesforce_consumer_secret";
    static final String GITHUB_REPO_URL = "biz_github_repo_url";
    static final String API_BASE_URL = "api_custom_base_url";
    static final String CLOUDINARY_URL = "biz_cloudinary_url";

    static final List<ProviderFetchSpec> SPECS = Collections.unmodifiableList(Arrays.asList(
            new ProviderFetchSpec("plaid", "Plaid Banking", "https://dashboard.plaid.com/developers/keys",
                    RealBusinessConnectors.K_PLAID_CLIENT_ID, RealBusinessConnectors.K_PLAID_SECRET,
                    RealBusinessConnectors.K_PLAID_ACCESS_TOKEN, RealBusinessConnectors.K_PLAID_ENV),
            new ProviderFetchSpec("mercury", "Mercury Business Checking", "https://app.mercury.com/settings/tokens",
                    RealBusinessConnectors.K_MERCURY_TOKEN),
            new ProviderFetchSpec("stripe", "Stripe Payments & Customers", "https://dashboard.stripe.com/apikeys",
                    RealBusinessConnectors.K_STRIPE_KEY),
            new ProviderFetchSpec("hubspot", "HubSpot CRM", "https://app.hubspot.com/private-apps",
                    RealBusinessConnectors.K_HUBSPOT_TOKEN),
            new ProviderFetchSpec("twilio", "Twilio VoIP & SMS", "https://console.twilio.com/",
                    RealBusinessConnectors.K_TWILIO_SID, RealBusinessConnectors.K_TWILIO_TOKEN, RealBusinessConnectors.K_TWILIO_FROM),
            new ProviderFetchSpec("vapi", "Vapi AI Voice Answering", "https://dashboard.vapi.ai/org/api-keys",
                    RealBusinessConnectors.K_VAPI_KEY, RealBusinessConnectors.K_VAPI_ASSISTANT_ID, RealBusinessConnectors.K_VAPI_PHONE_ID),
            new ProviderFetchSpec("email_api", "Resend / SendGrid Email", "https://resend.com/api-keys",
                    RealBusinessConnectors.K_RESEND_KEY, RealBusinessConnectors.K_SENDGRID_KEY),
            new ProviderFetchSpec("github", "GitHub Downloads & Releases", "https://github.com/settings/tokens",
                    RealBusinessConnectors.K_GITHUB_TOKEN),
            new ProviderFetchSpec("cloudinary", "Cloudinary Media Uploads", "https://console.cloudinary.com/settings/api-keys",
                    RealBusinessConnectors.K_CLOUDINARY_CLOUD),
            new ProviderFetchSpec("gmail", "Gmail / IMAP Email", "https://myaccount.google.com/apppasswords",
                    "mail_pass", "mail_host"),
            new ProviderFetchSpec("salesforce", "Salesforce CRM", "https://login.salesforce.com/",
                    SF_DOMAIN, SF_CONSUMER_KEY, SF_CONSUMER_SECRET),
            new ProviderFetchSpec("square", "Square Payments & POS", "https://developer.squareup.com/apps",
                    RealBusinessConnectors.K_SQUARE_TOKEN, RealBusinessConnectors.K_SQUARE_LOCATION),
            new ProviderFetchSpec("paypal", "PayPal", "https://developer.paypal.com/dashboard/applications/live",
                    RealBusinessConnectors.K_PAYPAL_CLIENT_ID, RealBusinessConnectors.K_PAYPAL_SECRET, RealBusinessConnectors.K_PAYPAL_ME),
            new ProviderFetchSpec("cashapp", "Cash App", "https://cash.app/",
                    RealBusinessConnectors.K_CASHAPP_TAG),
            new ProviderFetchSpec("venmo", "Venmo", "https://account.venmo.com/",
                    RealBusinessConnectors.K_VENMO_HANDLE),
            new ProviderFetchSpec("chime", "Chime", "https://app.chime.com/",
                    RealBusinessConnectors.K_CHIME_TAG),
            new ProviderFetchSpec("webhook", "Custom Webhook / HTTP Flow", "https://zapier.com/app/zaps",
                    RealBusinessConnectors.K_WEBHOOK_URL)
    ));

    // ---------- Pure JVM-testable helpers ----------

    static ProviderFetchSpec find(String raw) {
        if (raw == null) return null;
        String q = raw.trim().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        if (q.isEmpty()) return null;
        for (ProviderFetchSpec s : SPECS) if (s.id.equals(q)) return s;
        if (q.contains("plaid")) return find("plaid");
        if (q.contains("mercury")) return find("mercury");
        if (q.contains("stripe")) return find("stripe");
        if (q.contains("hubspot")) return find("hubspot");
        if (q.contains("twilio")) return find("twilio");
        if (q.contains("vapi")) return find("vapi");
        if (q.contains("resend") || q.contains("sendgrid") || q.equals("email")) return find("email_api");
        if (q.contains("github")) return find("github");
        if (q.contains("cloudinary")) return find("cloudinary");
        if (q.contains("gmail") || q.contains("imap") || q.contains("app_password")) return find("gmail");
        if (q.contains("salesforce")) return find("salesforce");
        if (q.contains("square")) return find("square");
        if (q.contains("paypal")) return find("paypal");
        if (q.contains("cash")) return find("cashapp");
        if (q.contains("venmo")) return find("venmo");
        if (q.contains("chime")) return find("chime");
        if (q.contains("webhook") || q.contains("zapier") || q.contains("make") || q.contains("n8n") || q.contains("upload")) return find("webhook");
        return null;
    }

    /** v4.9.4: detect the provider from the website currently open, so scanning works whichever button opened the browser. */
    static String detectProviderFromUrl(String url, String fallback) {
        if (url == null || url.trim().isEmpty()) return fallback;
        String u = url.toLowerCase(Locale.ROOT);
        String host = u.replaceFirst("^https?://", "");
        int sl = host.indexOf('/');
        String path = sl >= 0 ? host.substring(sl) : "";
        host = sl >= 0 ? host.substring(0, sl) : host;
        if (host.endsWith("plaid.com")) {
            if (path.contains("/webhooks") && "webhook".equals(fallback)) return "webhook";
            return "plaid";
        }
        if (host.endsWith("stripe.com")) return "stripe";
        if (host.endsWith("mercury.com")) return "mercury";
        if (host.endsWith("hubspot.com")) return "hubspot";
        if (host.endsWith("twilio.com")) return "twilio";
        if (host.endsWith("vapi.ai")) return "vapi";
        if (host.endsWith("resend.com") || host.endsWith("sendgrid.com")) return "email_api";
        if (host.equals("github.com") || host.endsWith(".github.com")) return "github";
        if (host.endsWith("cloudinary.com")) return "cloudinary";
        if (host.equals("myaccount.google.com") && path.contains("apppasswords")) return "gmail";
        if (host.endsWith("salesforce.com") || host.endsWith("force.com")) return "salesforce";
        if (host.endsWith("squareup.com") || host.endsWith("square.link") || host.endsWith("square.site")) return "square";
        if (host.endsWith("paypal.com") || host.endsWith("paypal.me")) return "paypal";
        if (host.endsWith("cash.app")) return "cashapp";
        if (host.endsWith("venmo.com")) return "venmo";
        if (host.endsWith("chime.com")) return "chime";
        return fallback;
    }

    /** Resolves the provider for the page currently open and updates the banner label if it changed. */
    String resolveProviderForCurrentPage() {
        String detected = detectProviderFromUrl(browser.currentUrl(), activeProvider);
        if (detected != null && !detected.isEmpty() && !detected.equals(activeProvider)) {
            ProviderFetchSpec spec = find(detected);
            if (spec != null) {
                activeProvider = spec.id;
                browser.updateAutoFetchProvider(spec.id, spec.name);
            }
        }
        return activeProvider;
    }

    /** Maps a Connections card id to its auto-fetch spec id. */
    static String specForCard(String cardId) {
        if (cardId == null) return null;
        if ("email".equals(cardId)) return "email_api";
        if ("upload".equals(cardId)) return "webhook";
        return find(cardId) == null ? null : find(cardId).id;
    }

    private static String first(String text, String regex, int group) {
        Matcher m = Pattern.compile(regex).matcher(text);
        return m.find() ? m.group(group) : null;
    }

    private static List<String> all(String text, String regex, int group) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile(regex).matcher(text);
        while (m.find()) out.add(m.group(group));
        return out;
    }

    /** Extracts this provider's keys from page text / input values / clipboard text. Keys are store keys. */
    static Map<String, String> extract(String providerId, String text) {
        Map<String, String> out = new LinkedHashMap<>();
        if (text == null || text.isEmpty()) return out;
        ProviderFetchSpec spec = find(providerId);
        if (spec == null) return out;
        switch (spec.id) {
            case "plaid": {
                String access = first(text, "\\b(access-(?:production|sandbox|development)-[0-9a-fA-F-]{36})\\b", 1);
                if (access != null) {
                    out.put(RealBusinessConnectors.K_PLAID_ACCESS_TOKEN, access);
                    out.put(RealBusinessConnectors.K_PLAID_ENV, access.startsWith("access-sandbox") ? "sandbox" : "production");
                }
                String client = null;
                List<String> hex24 = all(text, "(?<![0-9a-fA-F])([0-9a-f]{24})(?![0-9a-fA-F])", 1);
                String labeledClient = first(text, "(?i)client[ _-]?id(?:[^0-9a-fA-F]|client[ _-]?id){0,60}?([0-9a-fA-F]{24})(?![0-9a-fA-F])", 1);
                if (labeledClient != null) labeledClient = labeledClient.toLowerCase(Locale.ROOT);
                client = labeledClient != null ? labeledClient : (hex24.isEmpty() ? null : hex24.get(0));
                if (client != null) out.put(RealBusinessConnectors.K_PLAID_CLIENT_ID, client);
                String labeledSecret = first(text, "(?i)sandbox\\s+secret[^0-9a-fA-F]{0,60}([0-9a-f]{30})(?![0-9a-fA-F])", 1);
                if (labeledSecret == null) labeledSecret = first(text, "(?i)production\\s+secret[^0-9a-fA-F]{0,60}([0-9a-f]{30})(?![0-9a-fA-F])", 1);
                if (labeledSecret == null) labeledSecret = first(text, "(?i)secret[^0-9a-fA-F]{0,60}([0-9a-f]{30})(?![0-9a-fA-F])", 1);
                if (labeledSecret == null) {
                    for (String h : all(text, "(?<![0-9a-fA-F])([0-9a-f]{30})(?![0-9a-fA-F])", 1)) { labeledSecret = h; break; }
                }
                if (labeledSecret != null) out.put(RealBusinessConnectors.K_PLAID_SECRET, labeledSecret);
                if (!out.containsKey(RealBusinessConnectors.K_PLAID_ENV) && !out.isEmpty()) {
                    String low = text.toLowerCase(Locale.ROOT);
                    boolean sandboxSecret = Pattern.compile("(?i)sandbox\\s+secret[\\s\\S]{0,80}?(?<![0-9a-fA-F])[0-9a-f]{30}(?![0-9a-fA-F])").matcher(text).find();
                    boolean prodSecret = Pattern.compile("(?i)production\\s+secret[\\s\\S]{0,80}?(?<![0-9a-fA-F])[0-9a-f]{30}(?![0-9a-fA-F])").matcher(text).find();
                    if (sandboxSecret && !prodSecret) out.put(RealBusinessConnectors.K_PLAID_ENV, "sandbox");
                    else if (prodSecret) out.put(RealBusinessConnectors.K_PLAID_ENV, "production");
                    else out.put(RealBusinessConnectors.K_PLAID_ENV, low.contains("sandbox secret") ? "sandbox" : "production");
                }
                break;
            }
            case "mercury": {
                String tok = first(text, "(secret-token:[A-Za-z0-9_\\-=+/]{20,})", 1);
                if (tok != null) out.put(RealBusinessConnectors.K_MERCURY_TOKEN, tok);
                break;
            }
            case "stripe": {
                String sk = first(text, "\\b((?:sk|rk)_(?:live|test)_[A-Za-z0-9]{16,})\\b", 1);
                if (sk != null) out.put(RealBusinessConnectors.K_STRIPE_KEY, sk);
                break;
            }
            case "hubspot": {
                String pat = first(text, "\\b(pat-[a-z]{2}\\d-[A-Za-z0-9-]{20,})\\b", 1);
                if (pat != null) out.put(RealBusinessConnectors.K_HUBSPOT_TOKEN, pat);
                break;
            }
            case "twilio": {
                String sid = first(text, "\\b(AC[0-9a-fA-F]{32})\\b", 1);
                if (sid != null) out.put(RealBusinessConnectors.K_TWILIO_SID, sid);
                String auth = first(text, "(?i)auth[ _-]?token[^0-9a-fA-F]{0,60}([0-9a-f]{32})(?![0-9a-fA-F])", 1);
                if (auth == null) {
                    for (String h : all(text, "(?<![0-9a-fA-F])([0-9a-f]{32})(?![0-9a-fA-F])", 1)) {
                        if (sid == null || !sid.toLowerCase(Locale.ROOT).contains(h.toLowerCase(Locale.ROOT))) { auth = h; break; }
                    }
                }
                if (auth != null) out.put(RealBusinessConnectors.K_TWILIO_TOKEN, auth);
                String phone = first(text, "(\\+[1-9]\\d{7,14})\\b", 1);
                if (phone != null) out.put(RealBusinessConnectors.K_TWILIO_FROM, phone);
                break;
            }
            case "vapi": {
                String labeled = first(text, "(?i)private[^0-9a-fA-F]{0,80}([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})", 1);
                List<String> uuids = all(text, "\\b([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})\\b", 1);
                String key = labeled != null ? labeled : (uuids.isEmpty() ? null : uuids.get(0));
                if (key != null) out.put(RealBusinessConnectors.K_VAPI_KEY, key);
                String asst = first(text, "(?i)assistant[^0-9a-fA-F]{0,60}([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})", 1);
                if (asst != null) out.put(RealBusinessConnectors.K_VAPI_ASSISTANT_ID, asst);
                break;
            }
            case "email_api": {
                String re = first(text, "\\b(re_[A-Za-z0-9_]{16,})\\b", 1);
                if (re != null) out.put(RealBusinessConnectors.K_RESEND_KEY, re);
                String sg = first(text, "\\b(SG\\.[A-Za-z0-9_-]{16,}\\.[A-Za-z0-9_-]{16,})\\b", 1);
                if (sg != null) out.put(RealBusinessConnectors.K_SENDGRID_KEY, sg);
                break;
            }
            case "github": {
                String gh = first(text, "\\b(ghp_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,}|gho_[A-Za-z0-9]{30,})\\b", 1);
                if (gh != null) out.put(RealBusinessConnectors.K_GITHUB_TOKEN, gh);
                break;
            }
            case "cloudinary": {
                String cloud = first(text, "cloudinary://[^:@\\s]+:[^@\\s]+@([A-Za-z0-9_-]+)", 1);
                if (cloud == null) cloud = first(text, "(?i)cloud[ _-]?name[^A-Za-z0-9_-]{0,30}([A-Za-z0-9_-]{2,60})", 1);
                if (cloud != null) out.put(RealBusinessConnectors.K_CLOUDINARY_CLOUD, cloud);
                break;
            }
            case "gmail": {
                String grouped = first(text, "(?<![A-Za-z])([a-z]{4}[\\s\\u00A0]+[a-z]{4}[\\s\\u00A0]+[a-z]{4}[\\s\\u00A0]+[a-z]{4})(?![A-Za-z])", 1);
                if (grouped != null) {
                    out.put("mail_pass", Tools.cleanMailPassword(grouped));
                    out.put("mail_host", "gmail.com");
                }
                break;
            }
            case "square": {
                String tok = first(text, "\\b(EAAA[A-Za-z0-9_-]{20,})\\b", 1);
                if (tok != null) out.put(RealBusinessConnectors.K_SQUARE_TOKEN, tok);
                String loc = first(text, "\\b(L[A-Z0-9]{10,14})\\b", 1);
                if (loc != null) out.put(RealBusinessConnectors.K_SQUARE_LOCATION, loc);
                String pay = first(text, "(https://(?:square\\.link|checkout\\.square\\.site)/[^\\s<>]+)", 1);
                if (pay != null) out.put(RealBusinessConnectors.K_SQUARE_PAY_URL, pay);
                break;
            }
            case "paypal": {
                String cid = first(text, "(?i)client\\s*id[^A-Za-z0-9]{0,20}([A-Za-z0-9_-]{40,120})", 1);
                if (cid != null) out.put(RealBusinessConnectors.K_PAYPAL_CLIENT_ID, cid);
                String sec = first(text, "(?i)secret[^A-Za-z0-9]{0,20}([A-Za-z0-9_-]{40,120})", 1);
                if (sec != null && !sec.equals(cid)) out.put(RealBusinessConnectors.K_PAYPAL_SECRET, sec);
                String me = first(text, "(?i)paypal\\.me/([A-Za-z0-9_.-]{2,40})", 1);
                if (me != null) out.put(RealBusinessConnectors.K_PAYPAL_ME, me);
                break;
            }
            case "cashapp": {
                String tag = first(text, "cash\\.app/\\$([A-Za-z0-9_]{1,20})", 1);
                if (tag == null) tag = first(text, "\\$([A-Za-z][A-Za-z0-9_]{1,19})\\b", 1);
                if (tag != null) out.put(RealBusinessConnectors.K_CASHAPP_TAG, tag);
                break;
            }
            case "venmo": {
                String h = first(text, "venmo\\.com/u/([A-Za-z0-9_-]{2,40})", 1);
                if (h == null) h = first(text, "@([A-Za-z][A-Za-z0-9_-]{2,30})\\b", 1);
                if (h != null) out.put(RealBusinessConnectors.K_VENMO_HANDLE, h);
                break;
            }
            case "chime": {
                String tag = first(text, "(?:chime\\.com/pay/)?\\$([A-Za-z][A-Za-z0-9_-]{1,30})", 1);
                if (tag != null) out.put(RealBusinessConnectors.K_CHIME_TAG, "$" + tag);
                break;
            }
            case "salesforce": {
                String domain = first(text, "(https://[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.my\\.salesforce\\.com)", 1);
                if (domain != null) out.put(SF_DOMAIN, domain);
                String ck = first(text, "(?i)consumer[ _-]?key[^A-Za-z0-9]{0,40}([A-Za-z0-9._]{40,})", 1);
                if (ck != null) out.put(SF_CONSUMER_KEY, ck);
                String cs = first(text, "(?i)consumer[ _-]?secret[^A-Za-z0-9]{0,40}([A-Za-z0-9]{10,})", 1);
                if (cs != null) out.put(SF_CONSUMER_SECRET, cs);
                break;
            }
            case "webhook": {
                String hook = firstWebhook(text);
                if (hook != null) out.put(RealBusinessConnectors.K_WEBHOOK_URL, hook);
                break;
            }
            default:
                break;
        }
        // v4.9.2: also auto-detect URLs (Salesforce My Domain, webhooks, API base URLs, RTMP(S), GitHub repos, Cloudinary).
        for (Map.Entry<String, String> e : extractUrls(text).entrySet()) {
            if (!out.containsKey(e.getKey())) out.put(e.getKey(), e.getValue());
            else if (spec.id.equals("salesforce") && e.getKey().equals(SF_DOMAIN)) out.put(e.getKey(), e.getValue());
        }
        if (spec.id.equals("plaid")) {
            String low = text.toLowerCase(Locale.ROOT);
            boolean labeledSandbox = Pattern.compile("(?i)sandbox\\s+secret[\\s\\S]{0,80}?(?<![0-9a-fA-F])[0-9a-f]{30}(?![0-9a-fA-F])").matcher(text).find();
            boolean labeledProd = Pattern.compile("(?i)production\\s+secret[\\s\\S]{0,80}?(?<![0-9a-fA-F])[0-9a-f]{30}(?![0-9a-fA-F])").matcher(text).find();
            boolean prodNoAccess = Pattern.compile("(?i)production\\s+secret[\\s\\S]{0,60}?you don.?t have access").matcher(text).find();
            // v4.9.5: a visible Sandbox secret (or Production "You don't have access") wins over host names mentioned on the page.
            if (labeledSandbox && !labeledProd) out.put(RealBusinessConnectors.K_PLAID_ENV, "sandbox");
            else if (prodNoAccess && !labeledProd) out.put(RealBusinessConnectors.K_PLAID_ENV, "sandbox");
            else if (labeledProd) out.put(RealBusinessConnectors.K_PLAID_ENV, "production");
            else if (low.contains("sandbox.plaid.com") && !low.contains("production.plaid.com")) out.put(RealBusinessConnectors.K_PLAID_ENV, "sandbox");
        }
        return out;
    }

    static String firstWebhook(String text) {
        String hook = first(text, "(https://(?:hooks\\.zapier\\.com|hook\\.[a-z0-9.-]*make\\.com|[A-Za-z0-9.-]*n8n[A-Za-z0-9.-]*|hooks\\.slack\\.com|(?:discord|discordapp)\\.com/api/webhooks)/[^\\s\"'<>)]+)", 1);
        if (hook == null) hook = first(text, "(?i)(https://[^\\s\"'<>)]*webhook[^\\s\"'<>)]*)", 1);
        return hook;
    }

    /** Detects provider URLs in page text, the current page URL, or clipboard text. */
    static Map<String, String> extractUrls(String text) {
        Map<String, String> out = new LinkedHashMap<>();
        if (text == null || text.isEmpty()) return out;
        String sf = first(text, "(https://[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.my\\.salesforce\\.com)", 1);
        if (sf == null) sf = first(text, "(https://[A-Za-z0-9-]+\\.(?:lightning\\.force|salesforce)\\.com)", 1);
        if (sf != null && !sf.contains("//login.salesforce.com") && !sf.contains("//www.salesforce.com") && !sf.contains("//help.salesforce.com")) out.put(SF_DOMAIN, sf);
        String hook = firstWebhook(text);
        if (hook != null) out.put(RealBusinessConnectors.K_WEBHOOK_URL, hook);
        String rtmp = first(text, "\\b(rtmps?://[^\\s\"'<>]+)", 1);
        if (rtmp != null) {
            while (rtmp.endsWith(".") || rtmp.endsWith(",") || rtmp.endsWith(")")) rtmp = rtmp.substring(0, rtmp.length() - 1);
            out.put("live_url_" + streamPlatformFor(rtmp), rtmp);
        }
        String gh = first(text, "(https://github\\.com/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)", 1);
        if (gh != null) {
            String owner = gh.substring("https://github.com/".length()).split("/")[0].toLowerCase(Locale.ROOT);
            if (!Arrays.asList("settings", "orgs", "login", "features", "marketplace", "apps", "notifications").contains(owner)) {
                if (gh.endsWith(".git")) gh = gh.substring(0, gh.length() - 4);
                out.put(GITHUB_REPO_URL, gh);
            }
        }
        String cl = first(text, "(cloudinary://[^\\s:@/]+:[^\\s@/]+@[A-Za-z0-9_-]+)", 1);
        if (cl != null) {
            out.put(CLOUDINARY_URL, cl);
            out.put(RealBusinessConnectors.K_CLOUDINARY_CLOUD, cl.substring(cl.lastIndexOf('@') + 1));
        }
        String base = first(text, "(https://(?:openrouter\\.ai/api/v1|api\\.openai\\.com/v1|api\\.groq\\.com/openai/v1|api\\.x\\.ai/v1|api\\.deepseek\\.com(?:/v1)?|generativelanguage\\.googleapis\\.com/v1beta/openai|[A-Za-z0-9.-]+/v1))(?![A-Za-z0-9])", 1);
        if (base != null && !base.contains("github.com")) out.put(API_BASE_URL, base);
        return out;
    }

    static String streamPlatformFor(String rtmp) {
        String h = rtmp.toLowerCase(Locale.ROOT);
        if (h.contains("youtube")) return "youtube";
        if (h.contains("twitch")) return "twitch";
        if (h.contains("tiktok")) return "tiktok";
        if (h.contains("kick")) return "kick";
        if (h.contains("facebook")) return "facebook";
        if (h.contains("instagram")) return "instagram";
        if (h.contains("live-video.net")) return "kick";
        if (h.contains("pscp.tv") || h.contains("twitter") || h.contains("x.com")) return "x";
        if (h.contains("fbcdn") || h.contains("facebook")) return "facebook";
        return "custom";
    }

    static boolean isUrlKey(String k) {
        return k.endsWith("_url") || k.startsWith("live_url_") || k.equals(SF_DOMAIN);
    }

    static String mask(String v) {
        if (v == null || v.isEmpty()) return "";
        return v.length() <= 4 ? "\u2022\u2022\u2022\u2022" : "\u2022\u2022\u2022\u2022" + v.substring(v.length() - 4);
    }

    static String label(String storeKey) {
        String k = storeKey.replace("biz_", "").replace('_', ' ');
        return k.substring(0, 1).toUpperCase(Locale.ROOT) + k.substring(1);
    }

    // ---------- Runtime ----------

    private final Activity a;
    private final AgentBrowser browser;
    private final RealBusinessConnectors biz;
    private final Runnable onSaved;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile String activeProvider = "";
    private volatile boolean scanning;
    private final Map<String, String> sessionFound = new LinkedHashMap<>();
    AutonomousBrowserRunner runner;

    ConnectionAutoFetch(Activity a, AgentBrowser browser, RealBusinessConnectors biz, Runnable onSaved) {
        this.a = a;
        this.browser = browser;
        this.biz = biz;
        this.onSaved = onSaved;
    }

    String activeProvider() { return activeProvider; }

    /** AI tool + UI entry: opens the provider dashboard in the Browser Agent and starts auto scanning. */
    String start(String provider) {
        ProviderFetchSpec spec = find(provider);
        if (spec == null) {
            StringBuilder sb = new StringBuilder("Unknown provider '" + provider + "'. Auto-Fetch supports: ");
            for (ProviderFetchSpec s : SPECS) sb.append(s.id).append(" (").append(s.name).append("), ");
            return sb.toString();
        }
        synchronized (sessionFound) { sessionFound.clear(); }
        activeProvider = spec.id;
        browser.setAutoFetch(spec.id, spec.name, this::scanNow, this::captureClipboard, this::useCurrentPageUrl);
        String snap = browser.open(spec.url);
        scheduleScan(2500);
        if (runner != null) browser.startAutopilotForProvider(spec.id);
        return "AUTO_FETCH_STARTED: " + spec.name + " dashboard opened in the Browser Agent at [" + spec.name + " keys](" + spec.url + "). "
                + "Sign in or complete 2FA if asked; CallVars scans the page automatically. Use 'Scan Page Now & Save Keys' or "
                + "'Capture from Clipboard' on the browser bar after tapping the provider's Copy button.\n\n" + snap;
    }

    private void scheduleScan(long delayMs) {
        main.postDelayed(() -> {
            if (!activeProvider.isEmpty() && browser.isOpen()) {
                scanNow(false);
                scheduleScan(4000);
            }
        }, delayMs);
    }

    void scanNow() { scanNow(true); }

    private void scanNow(boolean manual) {
        if (activeProvider.isEmpty() || scanning) return;
        scanning = true;
        new Thread(() -> {
            try {
                String provider = resolveProviderForCurrentPage();
                String text = browser.currentUrl() + "\n" + browser.pageTextForCapture();
                Map<String, String> found = extract(provider, text);
                if (!found.isEmpty()) applyFound(provider, found, manual);
                else if (manual) toast("No " + find(provider).name + " key found on this page yet. Sign in, reveal/copy the key, then scan again.");
            } finally {
                scanning = false;
            }
        }).start();
    }

    /** 1-Tap "Use Current Page URL": captures URLs from the active browser address (plus page text). */
    void useCurrentPageUrl() {
        if (activeProvider.isEmpty()) return;
        new Thread(() -> {
            final String provider = resolveProviderForCurrentPage();
            String cur = browser.currentUrl();
            Map<String, String> found = extract(provider, cur == null ? "" : cur);
            if (found.isEmpty()) found = extract(provider, (cur == null ? "" : cur) + "\n" + browser.pageTextForCapture());
            if (found.isEmpty()) toast("No matching URL or key on the current page" + (cur == null || cur.isEmpty() ? "" : " (" + cur + ")") + ". Open the provider dashboard, webhook, or My Domain page first.");
            else applyFound(provider, found, true);
        }).start();
    }

    void captureClipboard() {
        if (activeProvider.isEmpty()) return;
        final String provider = resolveProviderForCurrentPage();
        a.runOnUiThread(() -> {
            String clip = "";
            try {
                ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData cd = cm == null ? null : cm.getPrimaryClip();
                if (cd != null && cd.getItemCount() > 0 && cd.getItemAt(0).getText() != null) clip = cd.getItemAt(0).getText().toString();
            } catch (Exception ignored) { }
            final String text = clip;
            new Thread(() -> {
                Map<String, String> found = extract(provider, text);
                if (found.isEmpty() && "gmail".equals(provider)) {
                    String cleaned = Tools.cleanMailPassword(text);
                    if (cleaned.matches("[a-z]{16}")) {
                        found.put("mail_pass", cleaned);
                        found.put("mail_host", "gmail.com");
                    }
                }
                if (found.isEmpty()) toast("Clipboard doesn't contain a " + find(provider).name + " key. Tap the provider's Copy button first.");
                else applyFound(provider, found, true);
            }).start();
        });
    }

    /** v4.9.5: which of this provider's fields are saved vs missing. Never includes secret values. */
    String[][] getProviderProgress(String providerId) {
        ProviderFetchSpec spec = find(providerId);
        java.util.List<String> saved = new ArrayList<>(), missing = new ArrayList<>();
        if (spec != null) {
            SharedPreferences prefs = a.getSharedPreferences("callvars", Context.MODE_PRIVATE);
            for (String k : spec.targetKeys) {
                String v;
                if ("mail_pass".equals(k)) v = Secrets.get(a, Secrets.MAIL_PASS);
                else if ("mail_host".equals(k)) v = prefs.getString("mail_host", "");
                else v = biz.creds().get(k);
                if (k.equals(RealBusinessConnectors.K_PLAID_ENV) || "mail_host".equals(k)) {
                    if (v != null && !v.trim().isEmpty()) saved.add(label(k) + " = " + v.trim());
                    continue;
                }
                if (v != null && !v.trim().isEmpty()) saved.add(label(k)); else missing.add(label(k));
            }
        }
        return new String[][]{saved.toArray(new String[0]), missing.toArray(new String[0])};
    }

    String savedPlaidEnv() { return biz.creds().get(RealBusinessConnectors.K_PLAID_ENV); }

    /** Synchronous capture used by the Auto-Pilot: saves and live-tests if the provider's keys/URLs are on the page. */
    boolean captureIfFound(String provider, String text) {
        ConnectionAutoFetch.ProviderFetchSpec spec = find(provider);
        if (spec == null) return false;
        Map<String, String> found = extract(spec.id, text);
        // Only finish when a real secret/key (not just a default env/host) is present.
        boolean meaningful = false;
        for (String k : found.keySet()) {
            if (!k.endsWith("_env") && !"mail_host".equals(k) && !k.equals(RealBusinessConnectors.K_PLAID_CLIENT_ID)) meaningful = true;
        }
        if (!meaningful) return false;
        int before;
        synchronized (sessionFound) { before = sessionFound.size(); }
        applyFound(spec.id, found, false);
        synchronized (sessionFound) { return sessionFound.size() >= before && !sessionFound.isEmpty(); }
    }

    private void applyFound(String provider, Map<String, String> found, boolean manual) {
        List<String> newly = new ArrayList<>();
        SharedPreferences prefs = a.getSharedPreferences("callvars", Context.MODE_PRIVATE);
        synchronized (sessionFound) {
            for (Map.Entry<String, String> e : found.entrySet()) {
                String k = e.getKey(), v = e.getValue();
                if (v == null || v.isEmpty() || v.equals(sessionFound.get(k))) continue;
                if ("mail_pass".equals(k)) {
                    Secrets.put(a, Secrets.MAIL_PASS, Tools.cleanMailPassword(v));
                } else if ("mail_host".equals(k)) {
                    prefs.edit().putString("mail_host", v).apply();
                } else {
                    biz.creds().put(k, v);
                }
                sessionFound.put(k, v);
                newly.add(label(k) + " " + ("mail_host".equals(k) || k.endsWith("_env") || (isUrlKey(k) && !CLOUDINARY_URL.equals(k)) ? "= " + v : mask(v)));
            }
        }
        if (newly.isEmpty()) {
            if (manual) toast("Keys and URLs already captured and saved.");
            return;
        }
        String test = liveTest(provider);
        String msg = "\u2705 Auto-Fetch saved " + find(provider).name + ": " + String.join(", ", newly)
                + (test.isEmpty() ? "" : "\n" + test);
        browser.setAutoFetchStatus(msg.replace('\n', ' '));
        a.runOnUiThread(() -> {
            Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
            if (onSaved != null) onSaved.run();
        });
    }

    private String liveTest(String provider) {
        try {
            switch (provider) {
                case "gmail": return Tools.testSavedEmail(a);
                case "plaid": return biz.isPlaidConnected() ? biz.testConnection("plaid").formatted() : "";
                case "mercury": return biz.testConnection("mercury").formatted();
                case "stripe": return biz.testConnection("stripe").formatted();
                case "hubspot": return biz.testConnection("hubspot").formatted();
                case "twilio": return biz.isTwilioConnected() ? biz.testConnection("twilio").formatted() : "";
                case "vapi": return biz.testConnection("vapi").formatted();
                case "email_api": return biz.isEmailConnected() ? biz.testConnection("email").formatted() : "";
                case "github": return biz.testConnection("github").formatted();
                case "webhook": return biz.isWebhookConnected() ? biz.testConnection("webhook").formatted() : "";
                default: return "";
            }
        } catch (Exception e) {
            return "Live test error: " + e.getMessage();
        }
    }

    private void toast(String s) {
        a.runOnUiThread(() -> Toast.makeText(a, s, Toast.LENGTH_LONG).show());
        browser.setAutoFetchStatus(s);
    }
}
