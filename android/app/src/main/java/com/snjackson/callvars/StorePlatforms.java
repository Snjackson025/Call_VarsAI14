package com.snjackson.callvars;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 4.0: the store platforms the agent can connect to, the keys each needs (stored encrypted with {@link SecureStore}),
 * where to get them, and spoken help. The Practice store needs nothing and is the default.
 */
final class StorePlatforms {
    private StorePlatforms() {}

    static final String PRACTICE = "practice";

    static final class Field {
        final String key, label;
        final boolean secret, optional;
        Field(String key, String label, boolean secret, boolean optional) { this.key = key; this.label = label; this.secret = secret; this.optional = optional; }
    }

    static final class Platform {
        final String id, name, signUp, keysUrl, help, fees;
        final Field[] fields;
        Platform(String id, String name, String signUp, String keysUrl, String fees, String help, Field... fields) {
            this.id = id; this.name = name; this.signUp = signUp; this.keysUrl = keysUrl; this.fees = fees; this.help = help; this.fields = fields;
        }
    }

    private static Field f(String k, String l) { return new Field(k, l, false, false); }
    private static Field s(String k, String l) { return new Field(k, l, true, false); }
    private static Field o(String k, String l) { return new Field(k, l, false, true); }
    private static Field os(String k, String l) { return new Field(k, l, true, true); }

    static final Map<String, Platform> ALL = new LinkedHashMap<>();

    private static void add(Platform p) { ALL.put(p.id, p); }

    static {
        add(new Platform(PRACTICE, "Practice store", "", "", "None, nothing is real",
                "The Practice store lives only on this phone. It has sample products, orders, customers, messages and expenses so you can "
                        + "try every part of the agent before you open a real store. No real money or customers. You can add your own planned "
                        + "products and suppliers, then move them to a real store later."));
        add(new Platform("shopify", "Shopify", "https://www.shopify.com/free-trial", "https://shopify.dev/docs/apps/build/dev-dashboard/create-apps-using-dev-dashboard",
                "Card payments about 2.9% + 30\u00A2 on the Basic plan (check your plan)",
                "Shopify: since January 2026 new custom apps are made in the Shopify Dev Dashboard, not in the admin. Open dev.shopify.com, "
                        + "create an app, give it the Admin API scopes read and write products, orders, inventory, fulfillments and locations, release a "
                        + "version and install it on your store. Then copy the Client ID and Client secret from the app's Settings into this page, "
                        + "with your shop domain like my-shop.myshopify.com. The app trades them for a 24 hour access token by itself. If you already "
                        + "have an older custom app with an Admin API access token starting with shpat, paste that instead.",
                f("shop", "Shop domain (my-shop.myshopify.com)"), os("token", "Admin API access token (older custom apps, shpat_...)"),
                o("client_id", "Client ID (Dev Dashboard app)"), os("client_secret", "Client secret (Dev Dashboard app)"),
                o("api_version", "API version (default 2025-10)")));
        add(new Platform("amazon", "Amazon (Selling Partner API)", "https://sell.amazon.com", "https://developer-docs.amazon.com/sp-api/docs/registering-your-application",
                "Referral fee about 15% in most categories, plus FBA fees if Amazon ships",
                "Amazon: you need a Professional seller account. In Seller Central open Apps and Services, Develop apps, register as a private "
                        + "developer, and create an app for your own account. Authorize it to get a refresh token. Copy the LWA client ID, the client "
                        + "secret and the refresh token here, plus your seller ID (Settings, Account info, Merchant token) and your marketplace ID, "
                        + "for example ATVPDKIKX0DER for the United States, and region na, eu or fe.",
                s("client_id", "LWA client ID"), s("client_secret", "LWA client secret"), s("refresh_token", "Refresh token"),
                f("seller_id", "Seller ID (merchant token)"), o("marketplace", "Marketplace ID (default ATVPDKIKX0DER, US)"), o("region", "Region na / eu / fe (default na)"),
                o("product_type", "Default product type for new listings (optional)")));
        add(new Platform("ebay", "eBay", "https://www.ebay.com/sl/sell", "https://developer.ebay.com/my/keys",
                "Final value fee about 13.6% + 40\u00A2 in most categories (varies by category)",
                "eBay: join the eBay Developers Program at developer.ebay.com, create a Production keyset to get the App ID (client ID) and "
                        + "Cert ID (client secret). Then use User Tokens, Get a Token from eBay via Your Application, sign in as your seller account, "
                        + "and copy the refresh token, which lasts 18 months. The agent uses the Sell Inventory, Fulfillment, Account and Message APIs. "
                        + "Listings you made on the eBay website before using the Inventory API may not show here.",
                s("client_id", "App ID (client ID)"), s("client_secret", "Cert ID (client secret)"), s("refresh_token", "User refresh token"),
                o("marketplace", "Marketplace (default EBAY_US)"), o("fulfillment_policy", "Fulfillment policy ID (for new listings)"),
                o("payment_policy", "Payment policy ID (for new listings)"), o("return_policy", "Return policy ID (for new listings)"),
                o("location_key", "Inventory location key (for new listings)"), o("category_id", "Default eBay category ID (for new listings)")));
        add(new Platform("etsy", "Etsy", "https://www.etsy.com/sell", "https://www.etsy.com/developers/your-apps",
                "6.5% transaction fee + 20\u00A2 listing fee + payment processing about 3% + 25\u00A2 (US)",
                "Etsy: register an app at etsy.com/developers/register, then on Your Apps copy the keystring and the shared secret. Since "
                        + "February 2026 Etsy needs both. Get an OAuth refresh token with the scopes listings read and write, shops read and "
                        + "transactions read and write, using Etsy's OAuth quick start, and paste it here with your shop ID. Etsy's API has no "
                        + "customer message inbox, so messages stay in the Etsy app.",
                s("keystring", "Keystring (API key)"), s("shared_secret", "Shared secret"), s("refresh_token", "OAuth refresh token"),
                f("shop_id", "Shop ID (number)"), o("taxonomy_id", "Default taxonomy ID (for new listings)"),
                o("shipping_profile_id", "Shipping profile ID (for new listings)")));
        add(new Platform("woocommerce", "WooCommerce", "https://woocommerce.com/start/", "https://woocommerce.com/document/woocommerce-rest-api/",
                "Your payment processor's fees, often about 2.9% + 30\u00A2",
                "WooCommerce: in your WordPress admin open WooCommerce, Settings, Advanced, REST API, Add key. Give it Read and Write "
                        + "permission and copy the consumer key, starting ck, and consumer secret, starting cs, with your site address. The site must use https.",
                f("site", "Site URL (https://mystore.com)"), s("key", "Consumer key (ck_...)"), s("secret", "Consumer secret (cs_...)")));
        add(new Platform("square", "Square Online", "https://squareup.com/signup", "https://developer.squareup.com/apps",
                "Online card payments about 2.9% + 30\u00A2",
                "Square: open developer.squareup.com, create an application, switch to Production and copy the Production access token. "
                        + "Add your location ID from the Locations page.",
                s("token", "Production access token"), o("location_id", "Location ID (default: your first location)")));
        add(new Platform("bigcommerce", "BigCommerce", "https://www.bigcommerce.com/start-your-trial/", "https://support.bigcommerce.com/s/article/Store-API-Accounts",
                "No transaction fee from BigCommerce; your payment processor's fees",
                "BigCommerce: in the control panel open Settings, Store-level API accounts, Create API account. Give products, orders and "
                        + "information read and modify access, then copy the access token and the store hash from the API path, the part after stores slash.",
                f("store_hash", "Store hash"), s("token", "Access token")));
        add(new Platform("wix", "Wix", "https://www.wix.com/ecommerce/website", "https://manage.wix.com/account/api-keys",
                "Your payment processor's fees",
                "Wix: open the API Keys manager in your Wix account, generate a key with Wix Stores and Wix eCommerce permissions, copy it and "
                        + "your site ID from your dashboard address. The agent uses Wix Stores Catalog version 1; newer catalog version 3 sites may "
                        + "show products read only.",
                s("api_key", "API key"), f("site_id", "Site ID")));
        add(new Platform("walmart", "Walmart Marketplace", "https://marketplace.walmart.com/", "https://developer.walmart.com/",
                "Referral fee about 15% in most categories",
                "Walmart: once approved as a Marketplace seller, open the Developer Portal, API Key Management, and copy your Client ID and "
                        + "Client Secret for Production. New items are set up through Walmart's item feeds in Seller Center.",
                s("client_id", "Client ID"), s("client_secret", "Client secret")));
    }

    static Platform get(String id) { return ALL.get(id); }

    static String cred(Context c, String pid, String field) {
        return SecureStore.get(c).getString("store_" + pid + "_" + field, "").trim();
    }

    static void save(Context c, String pid, String field, String value) {
        SecureStore.get(c).edit().putString("store_" + pid + "_" + field, value == null ? "" : value.trim())
                .remove("store_" + pid + "__access").remove("store_" + pid + "__exp").apply();
    }

    static String label(Platform p, String field) {
        for (Field f : p.fields) if (f.key.equals(field)) return f.label;
        return field;
    }

    /** Required fields filled in (and for Shopify, a token or a client ID + secret). */
    static boolean configured(Context c, String pid) {
        if (PRACTICE.equals(pid)) return true;
        Platform p = get(pid);
        if (p == null) return false;
        if ("shopify".equals(pid)) return !cred(c, pid, "shop").isEmpty()
                && (!cred(c, pid, "token").isEmpty() || (!cred(c, pid, "client_id").isEmpty() && !cred(c, pid, "client_secret").isEmpty()));
        for (Field f : p.fields) if (!f.optional && cred(c, pid, f.key).isEmpty()) return false;
        return true;
    }

    static List<String> configuredIds(Context c) {
        List<String> out = new ArrayList<>();
        for (String id : ALL.keySet()) if (configured(c, id)) out.add(id);
        return out;
    }

    static void forget(Context c, String pid) {
        android.content.SharedPreferences.Editor e = SecureStore.get(c).edit();
        for (String k : SecureStore.get(c).getAll().keySet()) if (k.startsWith("store_" + pid + "_")) e.remove(k);
        e.apply();
    }

    static StoreConnector create(Context c, String pid) {
        Platform p = get(pid);
        switch (pid) {
            case "shopify": return new ShopifyConnector(c, p);
            case "amazon": return new AmazonConnector(c, p);
            case "ebay": return new EbayConnector(c, p);
            case "etsy": return new EtsyConnector(c, p);
            case "woocommerce": return new WooConnector(c, p);
            case "square": return new SquareConnector(c, p);
            case "bigcommerce": return new BigCommerceConnector(c, p);
            case "wix": return new WixConnector(c, p);
            case "walmart": return new WalmartConnector(c, p);
            default: return new PracticeStore(c);
        }
    }

    /** Spoken/written help for "how do I get my Shopify key". */
    static String keyHelp(String spoken) {
        String t = spoken == null ? "" : spoken.toLowerCase(java.util.Locale.ROOT);
        for (Platform p : ALL.values()) {
            String n = p.name.toLowerCase(java.util.Locale.ROOT);
            if (t.contains(p.id) || t.contains(n.split(" ")[0]) || (p.id.equals("woocommerce") && t.contains("woo"))
                    || (p.id.equals("bigcommerce") && t.contains("big commerce")))
                return p.help + (p.keysUrl.isEmpty() ? "" : " The page for keys is " + p.keysUrl + ".");
        }
        return "Tell me which platform: Shopify, Amazon, eBay, Etsy, WooCommerce, Square, BigCommerce, Wix or Walmart, and I'll explain where its keys are.";
    }
}
