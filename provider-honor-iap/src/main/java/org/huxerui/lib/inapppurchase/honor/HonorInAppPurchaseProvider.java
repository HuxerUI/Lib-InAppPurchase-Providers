package org.huxerui.lib.inapppurchase.honor;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import com.hihonor.iap.framework.data.ApiException;
import com.hihonor.iap.sdk.Iap;
import com.hihonor.iap.sdk.IapClient;
import com.hihonor.iap.sdk.bean.ConsumeReq;
import com.hihonor.iap.sdk.bean.IsEnvReadyResult;
import com.hihonor.iap.sdk.bean.OrderStatusCode;
import com.hihonor.iap.sdk.bean.OwnedPurchasesReq;
import com.hihonor.iap.sdk.bean.OwnedPurchasesResult;
import com.hihonor.iap.sdk.bean.ProductInfo;
import com.hihonor.iap.sdk.bean.ProductInfoReq;
import com.hihonor.iap.sdk.bean.ProductInfoResult;
import com.hihonor.iap.sdk.bean.ProductOrderIntentReq;
import com.hihonor.iap.sdk.bean.ProductOrderIntentResult;
import com.hihonor.iap.sdk.bean.ProductType;
import com.hihonor.iap.sdk.bean.PurchaseResultInfo;
import com.hihonor.iap.sdk.utils.IapUtil;

import org.huxerui.lib.inapppurchase.InAppPurchaseHost;
import org.huxerui.lib.inapppurchase.InAppPurchaseProvider;
import org.huxerui.lib.inapppurchase.ProviderCallback;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Honor In-App Purchases (Honor IAP SDK) provider implementing {@link InAppPurchaseProvider}.
 *
 * <p>Supports consumables, non-consumables, auto-renewable subscriptions, anti-loss unfinished purchase replay,
 * explicit consumption, and entitlement queries. Optional {@code honor.appId} and {@code honor.cpId} entries in
 * {@code InstallOptions::provider_config} are forwarded to {@link Iap#getIapClient(Context, String, String)} when
 * provided; otherwise manifest configuration is used.
 */
public final class HonorInAppPurchaseProvider implements InAppPurchaseProvider {
    public static final String PROVIDER_ID = "honor.iap";

    private final Map<String, String> productKindHints = new ConcurrentHashMap<>();
    private Context appContext;
    private InAppPurchaseHost host;
    private IapClient iapClient;
    private boolean sandboxTest = false;
    private volatile boolean observing = false;
    private volatile boolean disposed = false;

    @Override
    public String getProviderId() {
        return PROVIDER_ID;
    }

    @Override
    public int getPriority() {
        return 85;
    }

    @Override
    public void initialize(Context applicationContext, InAppPurchaseHost host) {
        this.appContext = applicationContext.getApplicationContext();
        this.host = host;
        this.disposed = false;
        Map<String, String> config = host != null && host.getProviderConfig() != null
                ? host.getProviderConfig()
                : Collections.emptyMap();
        String appId = config.get("honor.appId");
        String cpId = config.get("honor.cpId");
        this.sandboxTest = "true".equalsIgnoreCase(config.get("honor.sandbox"));
        if (appId != null && !appId.isEmpty() && cpId != null && !cpId.isEmpty()) {
            this.iapClient = Iap.getIapClient(this.appContext, appId, cpId);
        } else {
            this.iapClient = Iap.getIapClient(this.appContext);
        }
    }

    @Override
    public void queryCapabilities(ProviderCallback<Map<String, Object>> callback) {
        if (disposed || iapClient == null) {
            callback.onFailure("closed", "Honor IAP provider is not initialized", null, false);
            return;
        }
        iapClient.checkEnvReady().addOnSuccessListener((IsEnvReadyResult result) -> {
            Map<String, Object> caps = new LinkedHashMap<>();
            caps.put("availability", "available");
            caps.put("providerId", PROVIDER_ID);
            caps.put("providerDisplayName", "Honor App Market (Honor IAP)");
            caps.put("supportsConsumables", true);
            caps.put("supportsNonConsumables", true);
            caps.put("supportsAutoRenewableSubscriptions", true);
            caps.put("supportsNonRenewableSubscriptions", false);
            caps.put("supportsSubscriptionOffers", true);
            caps.put("supportsSubscriptionChange", false);
            caps.put("supportsRestorePurchases", true);
            caps.put("supportsPendingTransactions", true);
            caps.put("supportsQuantity", false);
            caps.put("supportsAccountToken", true);
            caps.put("supportsManageSubscriptionsUi", false);
            caps.put("supportsOfferCodeRedemptionUi", false);
            caps.put("supportsStorefrontQuery", result != null && result.getCountry() != null && !result.getCountry().isEmpty());
            callback.onSuccess(caps);
        }).addOnFailureListener((ApiException error) -> {
            Map<String, Object> caps = new LinkedHashMap<>();
            caps.put("availability", "billing-unavailable");
            caps.put("providerId", PROVIDER_ID);
            caps.put("providerDisplayName", "Honor App Market (Honor IAP)");
            callback.onSuccess(caps);
        });
    }

    @Override
    public void queryStorefront(ProviderCallback<Map<String, Object>> callback) {
        if (disposed || iapClient == null) {
            callback.onFailure("closed", "Honor IAP provider is not initialized", null, false);
            return;
        }
        iapClient.checkEnvReady().addOnSuccessListener((IsEnvReadyResult result) -> {
            String country = result != null && result.getCountry() != null ? result.getCountry() : "";
            if (country.isEmpty()) {
                callback.onFailure("billing-unavailable", "Honor IAP storefront country is unavailable", null, true);
                return;
            }
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("countryCode", country);
            info.put("currencyCode", "");
            callback.onSuccess(info);
        }).addOnFailureListener(error -> reportApiException(error, callback));
    }

    @Override
    public void queryProducts(
            List<Map<String, Object>> descriptors, ProviderCallback<Map<String, Object>> callback) {
        if (disposed || iapClient == null) {
            callback.onFailure("closed", "Honor IAP provider is not initialized", null, false);
            return;
        }
        Map<Integer, List<String>> buckets = new LinkedHashMap<>();
        List<String> requestedOrder = new ArrayList<>();
        for (Map<String, Object> desc : descriptors) {
            String id = asString(desc.get("id"));
            String kind = asString(desc.get("kind"));
            if (id.isEmpty()) {
                continue;
            }
            requestedOrder.add(id);
            productKindHints.put(id, kind);
            buckets.computeIfAbsent(toProductType(kind), k -> new ArrayList<>()).add(id);
        }
        if (buckets.isEmpty()) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("products", Collections.emptyList());
            empty.put("invalidProductIds", Collections.emptyList());
            callback.onSuccess(empty);
            return;
        }

        AtomicInteger remaining = new AtomicInteger(buckets.size());
        Map<String, ProductInfo> resolved = new ConcurrentHashMap<>();
        List<ApiException> failures = Collections.synchronizedList(new ArrayList<>());

        Runnable maybeFinish = () -> {
            if (remaining.decrementAndGet() != 0) {
                return;
            }
            if (!failures.isEmpty() && resolved.isEmpty()) {
                reportApiException(failures.get(0), callback);
                return;
            }
            List<Map<String, Object>> products = new ArrayList<>();
            List<String> invalidIds = new ArrayList<>();
            for (String id : requestedOrder) {
                ProductInfo info = resolved.get(id);
                if (info != null) {
                    products.add(encodeProductInfo(info, productKindHints.get(id)));
                } else {
                    invalidIds.add(id);
                }
            }
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("products", products);
            response.put("invalidProductIds", invalidIds);
            callback.onSuccess(response);
        };

        for (Map.Entry<Integer, List<String>> entry : buckets.entrySet()) {
            ProductInfoReq req = new ProductInfoReq();
            req.setProductType(entry.getKey());
            req.setProductIds(entry.getValue());
            iapClient.getProductInfo(req)
                    .addOnSuccessListener((ProductInfoResult result) -> {
                        if (result != null && result.getProductInfos() != null) {
                            for (ProductInfo info : result.getProductInfos()) {
                                if (info != null && info.getProductId() != null) {
                                    resolved.put(info.getProductId(), info);
                                }
                            }
                        }
                        maybeFinish.run();
                    })
                    .addOnFailureListener((ApiException error) -> {
                        failures.add(error);
                        maybeFinish.run();
                    });
        }
    }

    @Override
    public void purchase(
            Activity activity, Map<String, Object> request, ProviderCallback<Map<String, Object>> callback) {
        if (disposed || iapClient == null || host == null) {
            callback.onFailure("closed", "Honor IAP provider is not initialized", null, false);
            return;
        }
        String productId = asString(request.get("productId"));
        String productKind = asString(request.get("productKind"));
        String accountToken = asString(request.get("accountToken"));
        productKindHints.put(productId, productKind);

        ProductOrderIntentReq req = new ProductOrderIntentReq();
        req.setProductId(productId);
        req.setProductType(toProductType(productKind));
        if (!accountToken.isEmpty()) {
            req.setDeveloperPayload(accountToken);
        }
        if (sandboxTest) {
            req.setNeedSandboxTest(1);
        }
        Object extrasObj = request.get("providerExtras");
        if (extrasObj instanceof Map<?, ?>) {
            String bizOrderNo = asString(((Map<?, ?>) extrasObj).get("bizOrderNo"));
            if (!bizOrderNo.isEmpty()) {
                req.setBizOrderNo(bizOrderNo);
            }
        }

        iapClient.createProductOrderIntent(req)
                .addOnSuccessListener((ProductOrderIntentResult result) -> {
                    if (result == null || result.getIntent() == null) {
                        callback.onFailure(
                                "platform-failure", "Honor IAP returned an empty checkout intent", null, false);
                        return;
                    }
                    Intent checkoutIntent = result.getIntent();
                    host.launchActivityForResult(checkoutIntent, (resultCode, data) ->
                            handlePurchaseResult(resultCode, data, productKind, callback));
                })
                .addOnFailureListener(error -> reportApiException(error, callback));
    }

    private void handlePurchaseResult(
            int resultCode, Intent data, String kindHint, ProviderCallback<Map<String, Object>> callback) {
        if (resultCode != Activity.RESULT_OK || data == null) {
            callback.onFailure("user-canceled", "User canceled the Honor IAP checkout", null, false);
            return;
        }
        PurchaseResultInfo info = IapUtil.parsePurchaseResultInfoFromIntent(data);
        if (info == null || info.getPurchaseProductInfo() == null || info.getPurchaseProductInfo().isEmpty()) {
            callback.onFailure(
                    "verification-failed", "Honor IAP returned an empty PurchaseResultInfo payload", null, false);
            return;
        }
        Map<String, Object> tx = encodePurchaseJson(
                info.getPurchaseProductInfo(),
                info.getPurchaseProductInfoSig(),
                info.getSigAlgorithm(),
                kindHint);
        if (tx == null) {
            callback.onFailure("verification-failed", "Failed to parse Honor IAP PurchaseProductInfo JSON", null, false);
            return;
        }
        String status = asString(tx.get("status"));
        Map<String, Object> outcome = new LinkedHashMap<>();
        outcome.put("status", "purchased".equals(status) ? "purchased" : "pending");
        outcome.put("transaction", tx);
        callback.onSuccess(outcome);
        if (observing && host != null) {
            host.emitTransactionUpdate(tx);
        }
    }

    @Override
    public void startObservingTransactions(ProviderCallback<Void> callback) {
        observing = true;
        queryUnfinishedTransactions(new ProviderCallback<List<Map<String, Object>>>() {
            @Override
            public void onSuccess(List<Map<String, Object>> transactions) {
                callback.onSuccess(null);
                if (observing && host != null && transactions != null) {
                    for (Map<String, Object> tx : transactions) {
                        host.emitTransactionUpdate(tx);
                    }
                }
            }

            @Override
            public void onFailure(String code, String message, Long providerCode, boolean retryable) {
                callback.onFailure(code, message, providerCode, retryable);
            }
        });
    }

    @Override
    public void stopObservingTransactions() {
        observing = false;
    }

    @Override
    public void queryUnfinishedTransactions(ProviderCallback<List<Map<String, Object>>> callback) {
        if (disposed || iapClient == null) {
            callback.onFailure("closed", "Honor IAP provider is not initialized", null, false);
            return;
        }
        List<Map<String, Object>> collected = Collections.synchronizedList(new ArrayList<>());
        List<ApiException> failures = Collections.synchronizedList(new ArrayList<>());
        queryOwnedPage(ProductType.CONSUME, "consumable", false, null, collected, failures, () -> {
            if (!failures.isEmpty() && collected.isEmpty()) {
                reportApiException(failures.get(0), callback);
            } else {
                callback.onSuccess(collected);
            }
        });
    }

    @Override
    public void finishTransaction(
            Map<String, Object> transaction, String finishMode, ProviderCallback<Void> callback) {
        if (disposed || iapClient == null) {
            callback.onFailure("closed", "Honor IAP provider is not initialized", null, false);
            return;
        }
        if (!"consume".equals(finishMode)) {
            callback.onSuccess(null);
            return;
        }
        String purchaseToken = "";
        Object verObj = transaction.get("verification");
        if (verObj instanceof Map<?, ?>) {
            purchaseToken = asString(((Map<?, ?>) verObj).get("token"));
        }
        if (purchaseToken.isEmpty()) {
            callback.onFailure("invalid-argument", "Honor IAP finishTransaction requires purchaseToken", null, false);
            return;
        }
        ConsumeReq req = new ConsumeReq();
        req.setPurchaseToken(purchaseToken);
        iapClient.consumeProduct(req)
                .addOnSuccessListener(result -> callback.onSuccess(null))
                .addOnFailureListener((ApiException error) -> {
                    if (error != null && error.getErrorCode() == OrderStatusCode.ORDER_STATE_UN_CONSUME_ERROR) {
                        callback.onSuccess(null);
                        return;
                    }
                    reportApiException(error, callback);
                });
    }

    @Override
    public void queryEntitlements(ProviderCallback<List<Map<String, Object>>> callback) {
        if (disposed || iapClient == null) {
            callback.onFailure("closed", "Honor IAP provider is not initialized", null, false);
            return;
        }
        AtomicInteger remaining = new AtomicInteger(2);
        List<Map<String, Object>> combined = Collections.synchronizedList(new ArrayList<>());
        List<ApiException> failures = Collections.synchronizedList(new ArrayList<>());

        Runnable done = () -> {
            if (remaining.decrementAndGet() != 0) {
                return;
            }
            if (!failures.isEmpty() && combined.isEmpty()) {
                reportApiException(failures.get(0), callback);
            } else {
                callback.onSuccess(combined);
            }
        };

        queryOwnedPage(ProductType.PERMANENT, "non-consumable", true, null, combined, failures, done);
        queryOwnedPage(ProductType.SUBSCRIPTION, "auto-renewable", true, null, combined, failures, done);
    }

    @Override
    public void restorePurchases(ProviderCallback<List<Map<String, Object>>> callback) {
        queryEntitlements(callback);
    }

    @Override
    public void showManageSubscriptions(Activity activity, ProviderCallback<Void> callback) {
        callback.onFailure("unsupported", "Honor IAP does not expose a native manage subscriptions intent", null, false);
    }

    @Override
    public void dispose() {
        disposed = true;
        observing = false;
    }

    private void queryOwnedPage(
            int productType,
            String kind,
            boolean asEntitlement,
            String continuationToken,
            List<Map<String, Object>> sink,
            List<ApiException> failures,
            Runnable onComplete) {
        OwnedPurchasesReq req = new OwnedPurchasesReq();
        req.setProductType(productType);
        if (continuationToken != null && !continuationToken.isEmpty()) {
            req.setContinuationToken(continuationToken);
        }
        iapClient.obtainOwnedPurchases(req)
                .addOnSuccessListener((OwnedPurchasesResult result) -> {
                    if (result != null && result.getPurchaseList() != null) {
                        List<String> list = result.getPurchaseList();
                        List<String> sigs = result.getSigList();
                        String algorithm = result.getSigAlgorithm();
                        for (int i = 0; i < list.size(); i++) {
                            String json = list.get(i);
                            String sig = sigs != null && i < sigs.size() ? sigs.get(i) : "";
                            Map<String, Object> item = asEntitlement
                                    ? encodeEntitlementJson(json, sig, algorithm, kind)
                                    : encodePurchaseJson(json, sig, algorithm, kind);
                            if (item != null) {
                                sink.add(item);
                            }
                        }
                        String nextToken = result.getContinueToken();
                        if (nextToken != null && !nextToken.isEmpty()) {
                            queryOwnedPage(productType, kind, asEntitlement, nextToken, sink, failures, onComplete);
                            return;
                        }
                    }
                    onComplete.run();
                })
                .addOnFailureListener((ApiException error) -> {
                    failures.add(error);
                    onComplete.run();
                });
    }

    private Map<String, Object> encodeProductInfo(ProductInfo info, String kindHint) {
        String kind = kindHint != null && !kindHint.isEmpty() ? kindHint : fromProductType(info.getProductType());
        Map<String, Object> price = new LinkedHashMap<>();
        price.put("amountMicros", info.getMicrosPrice());
        price.put("currencyCode", info.getCurrency() != null ? info.getCurrency() : "");
        price.put("formatted", info.getPrice() != null ? info.getPrice() : "");

        Map<String, Object> product = new LinkedHashMap<>();
        product.put("id", info.getProductId());
        product.put("kind", kind);
        product.put("title", info.getProductName() != null ? info.getProductName() : "");
        product.put("description", info.getProductDesc() != null ? info.getProductDesc() : "");
        product.put("price", price);

        if ("auto-renewable".equals(kind)) {
            String unit = mapPeriodUnit(info.getSubPeriodUnit());
            int periodValue = Math.max(1, info.getSubPeriod());
            Map<String, Object> phase = new LinkedHashMap<>();
            phase.put("price", price);
            phase.put("periodUnit", unit);
            phase.put("periodValue", periodValue);
            phase.put("cycleCount", 0);
            phase.put("recurrence", "infinite");

            Map<String, Object> offer = new LinkedHashMap<>();
            offer.put("offerToken", info.getProductId());
            offer.put("kind", "base-plan");
            offer.put("pricingPhases", Collections.singletonList(phase));

            Map<String, Object> sub = new LinkedHashMap<>();
            sub.put("groupId", info.getSubGroupId() != null ? info.getSubGroupId() : "");
            sub.put("defaultPeriodUnit", unit);
            sub.put("defaultPeriodValue", periodValue);
            sub.put("offers", Collections.singletonList(offer));
            product.put("subscription", sub);
        }
        return product;
    }

    private Map<String, Object> encodePurchaseJson(
            String json, String signature, String algorithm, String kindHint) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            JSONObject obj = new JSONObject(json);
            int pType = obj.optInt("productType", ProductType.CONSUME);
            String kind = kindHint != null && !kindHint.isEmpty() ? kindHint : fromProductType(pType);
            int purchaseState = obj.optInt("purchaseState", 0);
            boolean isPurchased = purchaseState == 0;
            String purchaseToken = obj.optString("purchaseToken", "");
            String orderId = obj.optString("orderId", purchaseToken);

            Map<String, Object> tx = new LinkedHashMap<>();
            tx.put("providerId", PROVIDER_ID);
            tx.put("transactionId", orderId);
            tx.put("originalTransactionId", orderId);
            tx.put("productId", obj.optString("productId", ""));
            tx.put("productKind", kind);
            tx.put("quantity", 1);
            tx.put("status", isPurchased ? "purchased" : "pending");
            tx.put("environment", obj.optInt("sandboxFlag", 0) == 1 ? "sandbox" : "production");
            tx.put("ownership", "purchased");
            long purchaseTime = obj.optLong("purchaseTime", 0L);
            if (purchaseTime > 0) {
                tx.put("purchaseTimeMs", purchaseTime);
            }
            String payload = obj.optString("developerPayload", "");
            if (!payload.isEmpty()) {
                tx.put("accountToken", payload);
            }
            boolean requiresFinish = isPurchased && "consumable".equals(kind) && obj.optInt("consumptionState", 0) == 0;
            tx.put("requiresFinish", requiresFinish);
            tx.put("verification", encodeVerification(obj, json, signature, algorithm));
            return tx;
        } catch (JSONException ex) {
            return null;
        }
    }

    private Map<String, Object> encodeEntitlementJson(
            String json, String signature, String algorithm, String kindHint) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            JSONObject obj = new JSONObject(json);
            if (obj.optInt("purchaseState", 0) != 0) {
                return null;
            }
            int pType = obj.optInt("productType", ProductType.PERMANENT);
            String kind = kindHint != null && !kindHint.isEmpty() ? kindHint : fromProductType(pType);
            String purchaseToken = obj.optString("purchaseToken", "");
            String orderId = obj.optString("orderId", purchaseToken);

            Map<String, Object> ent = new LinkedHashMap<>();
            ent.put("providerId", PROVIDER_ID);
            ent.put("productId", obj.optString("productId", ""));
            ent.put("productKind", kind);
            ent.put("transactionId", orderId);
            ent.put("originalTransactionId", orderId);
            ent.put("ownership", "purchased");
            ent.put("environment", obj.optInt("sandboxFlag", 0) == 1 ? "sandbox" : "production");
            long purchaseTime = obj.optLong("purchaseTime", 0L);
            if (purchaseTime > 0) {
                ent.put("purchaseTimeMs", purchaseTime);
            }
            ent.put("verification", encodeVerification(obj, json, signature, algorithm));
            return ent;
        } catch (JSONException ex) {
            return null;
        }
    }

    private Map<String, Object> encodeVerification(
            JSONObject obj, String json, String signature, String algorithm) {
        Map<String, Object> fields = new HashMap<>();
        String appId = obj.optString("appId", "");
        if (!appId.isEmpty()) {
            fields.put("appId", appId);
        }
        String orderId = obj.optString("orderId", "");
        if (!orderId.isEmpty()) {
            fields.put("orderId", orderId);
        }
        Map<String, Object> ver = new LinkedHashMap<>();
        ver.put("format", "opaque");
        ver.put("token", obj.optString("purchaseToken", ""));
        ver.put("signedData", json);
        ver.put("signature", signature != null ? signature : "");
        ver.put("signatureAlgorithm", algorithm != null && !algorithm.isEmpty() ? algorithm : "SHA256WithRSA");
        ver.put("localVerification", "not-checked");
        ver.put("providerFields", fields);
        return ver;
    }

    private void reportApiException(ApiException error, ProviderCallback<?> callback) {
        if (error == null) {
            callback.onFailure("platform-failure", "Honor IAP failed without error details", null, false);
            return;
        }
        int code = error.getErrorCode();
        String msg = error.getMessage() != null && !error.getMessage().isEmpty()
                ? error.getMessage()
                : "Honor IAP error " + code;
        callback.onFailure(mapOrderStatusCode(code), msg, (long) code, isRetryable(code));
    }

    static int toProductType(String kind) {
        if ("non-consumable".equals(kind)) return ProductType.PERMANENT;
        if ("auto-renewable".equals(kind) || "non-renewable".equals(kind)) {
            return ProductType.SUBSCRIPTION;
        }
        return ProductType.CONSUME;
    }

    static String fromProductType(int productType) {
        if (productType == ProductType.PERMANENT) return "non-consumable";
        if (productType == ProductType.SUBSCRIPTION) return "auto-renewable";
        return "consumable";
    }

    static String mapPeriodUnit(String unit) {
        if (unit == null) return "month";
        String u = unit.trim().toUpperCase();
        if ("D".equals(u) || "DAY".equals(u)) return "day";
        if ("W".equals(u) || "WEEK".equals(u)) return "week";
        if ("Y".equals(u) || "YEAR".equals(u)) return "year";
        return "month";
    }

    static String mapOrderStatusCode(int code) {
        switch (code) {
            case OrderStatusCode.ORDER_STATE_CANCEL:
            case OrderStatusCode.ORDER_QUICK_PAYMENT_CANCEL:
                return "user-canceled";
            case OrderStatusCode.ORDER_STATE_PRODUCT_NOT_EXIST_ERROR:
            case OrderStatusCode.ORDER_STATE_PRODUCT_NULL:
                return "product-not-found";
            case OrderStatusCode.ORDER_STATE_PRODUCT_REPEAT:
                return "already-owned";
            case OrderStatusCode.ORDER_STATE_UN_CONSUME_ERROR:
                return "not-owned";
            case OrderStatusCode.ORDER_STATE_FREQUENT_PURCHASES:
                return "busy";
            case OrderStatusCode.ORDER_STATE_VERIFY_FAILED:
                return "verification-failed";
            case OrderStatusCode.ORDER_STATE_ERROR_SERVICE_ARGUMENTS_INVALID:
            case OrderStatusCode.ORDER_STATE_REQUEST_ERROR:
                return "invalid-argument";
            case OrderStatusCode.ORDER_STATE_ERROR_SERVICE_TIME_OUT:
            case OrderStatusCode.ORDER_STATE_ERROR_SERVICE_DISCONNECTED:
            case OrderStatusCode.ORDER_STATE_ERROR_BIND_SERVICE:
                return "network-error";
            case OrderStatusCode.ORDER_STATE_HNID_NOT_LOGIN:
            case OrderStatusCode.ORDER_STATE_HNID_NOT_INSTALLED:
            case OrderStatusCode.ORDER_STATE_HNID_NOT_ACTIVATED:
            case OrderStatusCode.ORDER_STATE_HNID_TOO_OLD:
            case OrderStatusCode.ORDER_STATE_ERROR_SERVICE_DISABLED:
            case OrderStatusCode.ORDER_STATE_ERROR_SERVICE_MISSING:
            case OrderStatusCode.ORDER_STATE_SERVICE_OFFLINE:
            case OrderStatusCode.ORDER_STATE_DISABLE_PAYMENT:
                return "billing-unavailable";
            default:
                return "platform-failure";
        }
    }

    static boolean isRetryable(int code) {
        return code == OrderStatusCode.ORDER_STATE_ERROR_SERVICE_TIME_OUT
                || code == OrderStatusCode.ORDER_STATE_ERROR_SERVICE_DISCONNECTED
                || code == OrderStatusCode.ORDER_STATE_ERROR_BIND_SERVICE
                || code == OrderStatusCode.ORDER_STATE_UP_SERVER_ERROR;
    }

    private static String asString(Object value) {
        return value instanceof String ? (String) value : "";
    }
}
