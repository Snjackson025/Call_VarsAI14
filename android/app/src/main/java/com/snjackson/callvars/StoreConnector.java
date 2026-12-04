package com.snjackson.callvars;

import java.util.List;
import java.util.Map;

/**
 * 4.0: one interface for every store (Practice store, Shopify, Amazon, eBay, Etsy, WooCommerce, Square, BigCommerce, Wix,
 * Walmart). A method the platform's API can't do throws {@link StoreModels.Unsupported} with the honest reason; a failed
 * call throws its error. Callers log success only when a method returns normally.
 */
interface StoreConnector {
    String id();
    String name();
    boolean practice();
    /** Every Cap with "yes", "limited: ..." or "no: ...". */
    Map<StoreModels.Cap, String> caps();

    /** A short line about the store ("Connected to My Shop (my-shop.myshopify.com)"). */
    String test() throws Exception;
    List<StoreModels.Product> listProducts(int max) throws Exception;
    /** Applies the change; returns what the platform confirmed. */
    String updateProduct(StoreModels.Product current, StoreModels.ProductChange change) throws Exception;
    /** Creates a new product (used to move practice products to a real store); returns its new id. */
    String createProduct(StoreModels.Product p) throws Exception;
    List<StoreModels.Order> listOrders(int days, int max) throws Exception;
    StoreModels.Order orderDetail(String orderId) throws Exception;
    String addTracking(StoreModels.Order o, String carrier, String tracking) throws Exception;
    /** sku or product id -> units available. */
    Map<String, Integer> inventory(List<StoreModels.Product> products) throws Exception;
    List<StoreModels.Message> listMessages(int max) throws Exception;
    String reply(StoreModels.Message m, String text) throws Exception;
    String refund(StoreModels.Order o, double amount, String reason) throws Exception;
}
