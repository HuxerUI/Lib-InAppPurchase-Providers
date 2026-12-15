package org.huxerui.lib.inapppurchase.hms;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;

import com.huawei.hmf.tasks.Task;
import com.huawei.hms.iap.Iap;
import com.huawei.hms.iap.IapApiException;
import com.huawei.hms.iap.IapClient;
import com.huawei.hms.iap.entity.ConsumeOwnedPurchaseReq;
import com.huawei.hms.iap.entity.InAppPurchaseData;
import com.huawei.hms.iap.entity.IsEnvReadyResult;
import com.huawei.hms.iap.entity.OrderStatusCode;
import com.huawei.hms.iap.entity.OwnedPurchasesReq;
import com.huawei.hms.iap.entity.OwnedPurchasesResult;
import com.huawei.hms.iap.entity.ProductInfo;
import com.huawei.hms.iap.entity.ProductInfoReq;
import com.huawei.hms.iap.entity.ProductInfoResult;
import com.huawei.hms.iap.entity.PurchaseIntentReq;
import com.huawei.hms.iap.entity.PurchaseIntentResult;
import com.huawei.hms.iap.entity.PurchaseResultInfo;
import com.huawei.hms.iap.entity.StartIapActivityReq;
import com.huawei.hms.iap.entity.StartIapActivityResult;
import com.huawei.hms.support.api.client.Status;

import org.huxerui.lib.inapppurchase.InAppPurchaseHost;
import org.huxerui.lib.inapppurchase.InAppPurchaseProvider;
import org.huxerui.lib.inapppurchase.ProviderCallback;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Huawei HMS Core In-App Purchases (IAP) provider implementing {@link InAppPurchaseProvider}.
 *
 * <p>Supports consumables, non-consumables, auto-renewable subscriptions, anti-loss unfinished purchase replay,
 * explicit consumption, entitlement queries, and native subscription management through Huawei HMS IAP.
 * Discovered automatically via {@code META-INF/services} when {@code :provider-huawei-hms} is included.
 */
public final class HuaweiHmsInAppPurchaseProvider implements InAppPurchaseProvider {
    public static final String PROVIDER_ID = "huawei.hms";

    private final Map<String, String> productKindHints = new ConcurrentHashMap<>();
    private Context appContext;
    private InAppPurchaseHost host;
    private IapClient iapClient;
    private volatile boolean observing = false;
    private volatile boolean disposed = false;

    @Override
    public String getProviderId() {
        return PROVIDER_ID;
    }

    @Override
    public int getPriority() {
        return 90;
    }

    @Override
    public void initialize(Context applicationContext, InAppPurchaseHost host) {
        this.appContext = applicationContext.getApplicationContext();
        this.host = host;
        this.iapClient = Iap.getIapClient(this.appContext);
        this.disposed = false;
    }

    @Override
    public void queryCapabilities(ProviderCallback<Map<String, Object>> callback) {
        if (disposed || iapClient == null) {
            callback.onFailure("closed", "Huawei HMS IAP provider is not initialized", null, false);
            return;
        }
        iapClient.isEnvReady().addOnSuccessListener(result -> {
            Map<String, Object> caps = new LinkedHashMap<>();
            caps.put("availability", "available");
            caps.put("providerId", PROVIDER_ID);
            caps.put("providerDisplayName", "Huawei AppGallery (HMS IAP)");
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
            caps.put("supportsManageSubscriptionsUi", true);
            caps.put("supportsOfferCodeRedemptionUi", false);
            caps.put("supportsStorefrontQuery", result != null && result.getCountry() != null && !result.getCountry().isEmpty());
            callback.onSuccess(caps);
        }).addOnFailureListener(error -> {
            Map<String, Object> caps = new LinkedHashMap<>();
            caps.put("availability", "billing-unavailable");
            caps.put("providerId", PROVIDER_ID);
            caps.put("providerDisplayName", "Huawei AppGallery (HMS IAP)");
            callback.onSuccess(caps);
        });
    }

    @Override
    public void queryStorefront(ProviderCallback<Map<String, Object>> callback) {
        if (disposed || iapClient == null) {
            callback.onFailure("closed", "Huawei HMS IAP provider is not initialized", null, false);
            return;
        }
        iapClient.isEnvReady().addOnSuccessListener((IsEnvReadyResult result) -> {
            String country = result != null && result.getCountry() != null ? result.getCountry() : "";
            if (country.isEmpty()) {
                callback.onFailure("billing-unavailable", "Huawei HMS IAP storefront country is unavailable", null, true);
                return;
            }
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("countryCode", country);
            info.put("currencyCode", "");
            callback.onSuccess(info);
        }).addOnFailureListener(error -> reportException(error, callback));
    }

    @Override
    public void queryProducts(
            List<Map<String, Object>> descriptors, ProviderCallback<Map<String, Object>> callback) {
        if (disposed || iapClient == null) {
            callback.onFailure("closed", "Huawei HMS IAP provider is not initialized", null, false);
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
            int priceType = toPriceType(kind);
            buckets.computeIfAbsent(priceType, k -> new ArrayList<>()).add(id);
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
        List<Exception> failures = Collections.synchronizedList(new ArrayList<>());

        Runnable maybeFinish = () -> {
            if (remaining.decrementAndGet() != 0) {
                return;
            }
            if (!failures.isEmpty() && resolved.isEmpty()) {
                reportException(failures.get(0), callback);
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
            req.setPriceType(entry.getKey());
            req.setProductIds(entry.getValue());
            iapClient.obtainProductInfo(req)
                    .addOnSuccessListener((ProductInfoResult result) -> {
                        if (result != null && result.getProductInfoList() != null) {
                            for (ProductInfo info : result.getProductInfoList()) {
                                if (info != null && info.getProductId() != null) {
                                    resolved.put(info.getProductId(), info);
                                }
                            }
                        }
                        maybeFinish.run();
                    })
                    .addOnFailureListener(error -> {
                        failures.add(error);
                        maybeFinish.run();
                    });
        }
    }

    @Override
    public void purchase(
            Activity activity, Map<String, Object> request, ProviderCallback<Map<String, Object>> callback) {
        if (disposed || iapClient == null || host == null) {
            callback.onFailure("closed", "Huawei HMS IAP provider is not initialized", null, false);
            return;
        }
        String productId = asString(request.get("productId"));
        String productKind = asString(request.get("productKind"));
        String accountToken = asString(request.get("accountToken"));
        productKindHints.put(productId, productKind);

        PurchaseIntentReq req = new PurchaseIntentReq();
        req.setProductId(productId);
        req.setPriceType(toPriceType(productKind));
        if (!accountToken.isEmpty()) {
            req.setDeveloperPayload(accountToken);
        }

        IapClient client = activity != null ? Iap.getIapClient(activity) : iapClient;
        Task<PurchaseIntentResult> task = client.createPurchaseIntent(req);
        task.addOnSuccessListener(result -> {
            if (result == null || result.getStatus() == null) {
                callback.onFailure("platform-failure", "Huawei HMS IAP returned an empty purchase intent", null, false);
                return;
            }
            Status status = result.getStatus();
            if (!status.hasResolution() || status.getResolution() == null) {
                callback.onFailure(
                        mapOrderStatusCode(status.getStatusCode()),
                        status.getStatusMessage() != null ? status.getStatusMessage() : "HMS IAP resolution unavailable",
                        (long) status.getStatusCode(),
                        isRetryable(status.getStatusCode()));
                return;
            }
            IntentSender sender = status.getResolution().getIntentSender();
            host.launchIntentSenderForResult(sender, (resultCode, data) ->
                    handlePurchaseActivityResult(data, productKind, callback));
        }).addOnFailureListener(error -> reportException(error, callback));
    }

    private void handlePurchaseActivityResult(
            Intent data, String kindHint, ProviderCallback<Map<String, Object>> callback) {
        if (data == null) {
            callback.onFailure("user-canceled", "Huawei HMS IAP checkout returned no result", null, false);
            return;
        }
        PurchaseResultInfo info = iapClient.parsePurchaseResultInfoFromIntent(data);
        int returnCode = info.getReturnCode();
        if (returnCode != OrderStatusCode.ORDER_STATE_SUCCESS) {
            callback.onFailure(
                    mapOrderStatusCode(returnCode),
                    info.getErrMsg() != null && !info.getErrMsg().isEmpty()
                            ? info.getErrMsg()
                            : "Huawei HMS IAP purchase failed with code " + returnCode,
                    (long) returnCode,
                    isRetryable(returnCode));
            return;
        }

        String purchaseJson = info.getInAppPurchaseData();
        String signature = info.getInAppDataSignature();
        String algorithm = info.getSignatureAlgorithm();
        Map<String, Object> tx = encodePurchaseData(purchaseJson, signature, algorithm, kindHint);
        if (tx == null) {
            callback.onFailure("verification-failed", "Failed to parse Huawei HMS InAppPurchaseData JSON", null, false);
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
        queryOwnedByPriceType(IapClient.PriceType.IN_APP_CONSUMABLE, "consumable", false, callback);
    }

    @Override
    public void finishTransaction(
            Map<String, Object> transaction, String finishMode, ProviderCallback<Void> callback) {
        if (disposed || iapClient == null) {
            callback.onFailure("closed", "Huawei HMS IAP provider is not initialized", null, false);
            return;
        }
        // Huawei HMS IAP only requires explicit consumption for consumables; non-consumables and subscriptions do
        // not require a separate client-side acknowledge call.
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
            callback.onFailure("invalid-argument", "Huawei HMS finishTransaction requires purchaseToken", null, false);
            return;
        }
        ConsumeOwnedPurchaseReq req = new ConsumeOwnedPurchaseReq();
        req.setPurchaseToken(purchaseToken);
        iapClient.consumeOwnedPurchase(req)
                .addOnSuccessListener(result -> callback.onSuccess(null))
                .addOnFailureListener(error -> {
                    if (error instanceof IapApiException) {
                        int code = ((IapApiException) error).getStatusCode();
                        if (code == OrderStatusCode.ORDER_PRODUCT_NOT_OWNED
                                || code == OrderStatusCode.ORDER_PRODUCT_CONSUMED) {
                            callback.onSuccess(null);
                            return;
                        }
                    }
                    reportException(error, callback);
                });
    }

    @Override
    public void queryEntitlements(ProviderCallback<List<Map<String, Object>>> callback) {
        if (disposed || iapClient == null) {
            callback.onFailure("closed", "Huawei HMS IAP provider is not initialized", null, false);
            return;
        }
        AtomicInteger remaining = new AtomicInteger(2);
        List<Map<String, Object>> combined = Collections.synchronizedList(new ArrayList<>());
        List<Exception> failures = Collections.synchronizedList(new ArrayList<>());

        Runnable done = () -> {
            if (remaining.decrementAndGet() != 0) {
                return;
            }
            if (!failures.isEmpty() && combined.isEmpty()) {
                reportException(failures.get(0), callback);
            } else {
                callback.onSuccess(combined);
            }
        };

        queryOwnedRaw(IapClient.PriceType.IN_APP_NONCONSUMABLE, "non-consumable", true, combined, failures, done);
        queryOwnedRaw(IapClient.PriceType.IN_APP_SUBSCRIPTION, "auto-renewable", true, combined, failures, done);
    }

    @Override
    public void restorePurchases(ProviderCallback<List<Map<String, Object>>> callback) {
        queryEntitlements(callback);
    }

    @Override
    public void showManageSubscriptions(Activity activity, ProviderCallback<Void> callback) {
        if (disposed || iapClient == null) {
            callback.onFailure("closed", "Huawei HMS IAP provider is not initialized", null, false);
            return;
        }
        if (activity == null) {
            callback.onFailure(
                    "billing-unavailable",
                    "Huawei HMS IAP requires a foreground Activity to open subscription management",
                    null,
                    true);
            return;
        }
        StartIapActivityReq req = new StartIapActivityReq();
        req.setType(StartIapActivityReq.TYPE_SUBSCRIBE_MANAGER_ACTIVITY);
        Iap.getIapClient(activity).startIapActivity(req)
                .addOnSuccessListener((StartIapActivityResult result) -> {
                    if (result != null) {
                        result.startActivity(activity);
                    }
                    callback.onSuccess(null);
                })
                .addOnFailureListener(error -> reportException(error, callback));
    }

    @Override
    public void dispose() {
        disposed = true;
        observing = false;
    }

    private void queryOwnedByPriceType(
            int priceType,
            String kind,
            boolean asEntitlement,
            ProviderCallback<List<Map<String, Object>>> callback) {
        if (disposed || iapClient == null) {
            callback.onFailure("closed", "Huawei HMS IAP provider is not initialized", null, false);
            return;
        }
        List<Map<String, Object>> collected = Collections.synchronizedList(new ArrayList<>());
        List<Exception> failures = Collections.synchronizedList(new ArrayList<>());
        queryOwnedRaw(priceType, kind, asEntitlement, collected, failures, () -> {
            if (!failures.isEmpty() && collected.isEmpty()) {
                reportException(failures.get(0), callback);
            } else {
                callback.onSuccess(collected);
            }
        });
    }

    private void queryOwnedRaw(
            int priceType,
            String kind,
            boolean asEntitlement,
            List<Map<String, Object>> sink,
            List<Exception> failures,
            Runnable onComplete) {
        queryOwnedPage(priceType, kind, asEntitlement, null, sink, failures, onComplete);
    }

    private void queryOwnedPage(
            int priceType,
            String kind,
            boolean asEntitlement,
            String continuationToken,
            List<Map<String, Object>> sink,
            List<Exception> failures,
            Runnable onComplete) {
        OwnedPurchasesReq req = new OwnedPurchasesReq();
        req.setPriceType(priceType);
        if (continuationToken != null && !continuationToken.isEmpty()) {
            req.setContinuationToken(continuationToken);
        }
        iapClient.obtainOwnedPurchases(req)
                .addOnSuccessListener((OwnedPurchasesResult result) -> {
                    if (result != null && result.getInAppPurchaseDataList() != null) {
                        List<String> dataList = result.getInAppPurchaseDataList();
                        List<String> sigList = result.getInAppSignature();
                        String algorithm = result.getSignatureAlgorithm();
                        for (int i = 0; i < dataList.size(); i++) {
                            String json = dataList.get(i);
                            String sig = sigList != null && i < sigList.size() ? sigList.get(i) : "";
                            Map<String, Object> item = asEntitlement
                                    ? encodeEntitlementData(json, sig, algorithm, kind)
                                    : encodePurchaseData(json, sig, algorithm, kind);
                            if (item != null) {
                                sink.add(item);
                            }
                        }
                        String nextToken = result.getContinuationToken();
                        if (nextToken != null && !nextToken.isEmpty()) {
                            queryOwnedPage(priceType, kind, asEntitlement, nextToken, sink, failures, onComplete);
                            return;
                        }
                    }
                    onComplete.run();
                })
                .addOnFailureListener(error -> {
                    failures.add(error);
                    onComplete.run();
                });
    }

    private Map<String, Object> encodeProductInfo(ProductInfo info, String kindHint) {
        String kind = kindHint != null && !kindHint.isEmpty() ? kindHint : fromPriceType(info.getPriceType());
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
            ParsedPeriod period = parseIsoPeriod(info.getSubPeriod());
            Map<String, Object> basePhase = new LinkedHashMap<>();
            basePhase.put("price", price);
            basePhase.put("periodUnit", period.unit);
            basePhase.put("periodValue", period.value);
            basePhase.put("cycleCount", 0);
            basePhase.put("recurrence", "infinite");

            List<Map<String, Object>> phases = new ArrayList<>();
            if (info.getSubSpecialPeriod() != null && !info.getSubSpecialPeriod().isEmpty()) {
                ParsedPeriod introPeriod = parseIsoPeriod(info.getSubSpecialPeriod());
                Map<String, Object> introPrice = new LinkedHashMap<>();
                introPrice.put("amountMicros", info.getSubSpecialPriceMicros());
                introPrice.put("currencyCode", info.getCurrency() != null ? info.getCurrency() : "");
                introPrice.put("formatted", info.getSubSpecialPrice() != null ? info.getSubSpecialPrice() : "");
                Map<String, Object> introPhase = new LinkedHashMap<>();
                introPhase.put("price", introPrice);
                introPhase.put("periodUnit", introPeriod.unit);
                introPhase.put("periodValue", introPeriod.value);
                introPhase.put("cycleCount", Math.max(1, info.getSubSpecialPeriodCycles()));
                introPhase.put("recurrence", "finite");
                phases.add(introPhase);
            }
            phases.add(basePhase);

            Map<String, Object> offer = new LinkedHashMap<>();
            offer.put("offerToken", info.getProductId());
            offer.put("kind", phases.size() > 1 ? "introductory" : "base-plan");
            offer.put("pricingPhases", phases);

            Map<String, Object> sub = new LinkedHashMap<>();
            sub.put("groupId", info.getSubGroupId() != null ? info.getSubGroupId() : "");
            sub.put("defaultPeriodUnit", period.unit);
            sub.put("defaultPeriodValue", period.value);
            sub.put("offers", Collections.singletonList(offer));
            product.put("subscription", sub);
        }
        return product;
    }

    private Map<String, Object> encodePurchaseData(
            String purchaseJson, String signature, String algorithm, String kindHint) {
        if (purchaseJson == null || purchaseJson.isEmpty()) {
            return null;
        }
        try {
            InAppPurchaseData data = new InAppPurchaseData(purchaseJson);
            String kind = kindHint != null && !kindHint.isEmpty() ? kindHint : fromPriceType(data.getKind());
            boolean isPurchased = data.getPurchaseState() == InAppPurchaseData.PurchaseState.PURCHASED;
            String orderId = data.getOrderID() != null ? data.getOrderID() : data.getPurchaseToken();
            String originalId = data.getOriSubscriptionId() != null && !data.getOriSubscriptionId().isEmpty()
                    ? data.getOriSubscriptionId()
                    : orderId;

            Map<String, Object> tx = new LinkedHashMap<>();
            tx.put("providerId", PROVIDER_ID);
            tx.put("transactionId", orderId);
            tx.put("originalTransactionId", originalId);
            tx.put("productId", data.getProductId() != null ? data.getProductId() : "");
            tx.put("productKind", kind);
            tx.put("quantity", Math.max(1, data.getQuantity()));
            tx.put("status", isPurchased ? "purchased" : "pending");
            tx.put("environment", data.getPurchaseType() == 0 ? "sandbox" : "production");
            tx.put("ownership", "purchased");
            if (data.getPurchaseTime() > 0) {
                tx.put("purchaseTimeMs", data.getPurchaseTime());
            }
            if (data.getExpirationDate() > 0) {
                tx.put("expirationTimeMs", data.getExpirationDate());
            }
            if (data.getDeveloperPayload() != null && !data.getDeveloperPayload().isEmpty()) {
                tx.put("accountToken", data.getDeveloperPayload());
            }
            boolean requiresFinish = isPurchased && "consumable".equals(kind) && data.getConsumptionState() == 0;
            tx.put("requiresFinish", requiresFinish);
            tx.put("verification", encodeVerification(data, purchaseJson, signature, algorithm));
            return tx;
        } catch (JSONException ex) {
            return null;
        }
    }

    private Map<String, Object> encodeEntitlementData(
            String purchaseJson, String signature, String algorithm, String kindHint) {
        if (purchaseJson == null || purchaseJson.isEmpty()) {
            return null;
        }
        try {
            InAppPurchaseData data = new InAppPurchaseData(purchaseJson);
            if (data.getPurchaseState() != InAppPurchaseData.PurchaseState.PURCHASED) {
                return null;
            }
            String kind = kindHint != null && !kindHint.isEmpty() ? kindHint : fromPriceType(data.getKind());
            if ("auto-renewable".equals(kind) && !data.isSubValid()) {
                return null;
            }
            String orderId = data.getOrderID() != null ? data.getOrderID() : data.getPurchaseToken();
            String originalId = data.getOriSubscriptionId() != null && !data.getOriSubscriptionId().isEmpty()
                    ? data.getOriSubscriptionId()
                    : orderId;

            Map<String, Object> ent = new LinkedHashMap<>();
            ent.put("providerId", PROVIDER_ID);
            ent.put("productId", data.getProductId() != null ? data.getProductId() : "");
            ent.put("productKind", kind);
            ent.put("transactionId", orderId);
            ent.put("originalTransactionId", originalId);
            ent.put("ownership", "purchased");
            ent.put("environment", data.getPurchaseType() == 0 ? "sandbox" : "production");
            if (data.getPurchaseTime() > 0) {
                ent.put("purchaseTimeMs", data.getPurchaseTime());
            }
            if (data.getExpirationDate() > 0) {
                ent.put("expirationTimeMs", data.getExpirationDate());
            }
            if ("auto-renewable".equals(kind)) {
                ent.put("autoRenewEnabled", data.isAutoRenewing());
            }
            ent.put("verification", encodeVerification(data, purchaseJson, signature, algorithm));
            return ent;
        } catch (JSONException ex) {
            return null;
        }
    }

    private Map<String, Object> encodeVerification(
            InAppPurchaseData data, String purchaseJson, String signature, String algorithm) {
        Map<String, Object> fields = new HashMap<>();
        if (data.getPackageName() != null) {
            fields.put("packageName", data.getPackageName());
        }
        if (data.getOrderID() != null) {
            fields.put("orderId", data.getOrderID());
        }
        if (data.getSubscriptionId() != null) {
            fields.put("subscriptionId", data.getSubscriptionId());
        }
        Map<String, Object> ver = new LinkedHashMap<>();
        ver.put("format", "opaque");
        ver.put("token", data.getPurchaseToken() != null ? data.getPurchaseToken() : "");
        ver.put("signedData", purchaseJson);
        ver.put("signature", signature != null ? signature : "");
        ver.put("signatureAlgorithm", algorithm != null && !algorithm.isEmpty() ? algorithm : "SHA256WithRSA");
        ver.put("localVerification", "not-checked");
        ver.put("providerFields", fields);
        return ver;
    }

    private void reportException(Exception error, ProviderCallback<?> callback) {
        if (error instanceof IapApiException) {
            IapApiException iapEx = (IapApiException) error;
            int code = iapEx.getStatusCode();
            callback.onFailure(
                    mapOrderStatusCode(code),
                    iapEx.getMessage() != null ? iapEx.getMessage() : "Huawei HMS IAP error " + code,
                    (long) code,
                    isRetryable(code));
            return;
        }
        callback.onFailure(
                "platform-failure",
                error != null && error.getMessage() != null ? error.getMessage() : "Huawei HMS IAP failure",
                null,
                false);
    }

    static int toPriceType(String kind) {
        if ("non-consumable".equals(kind)) return IapClient.PriceType.IN_APP_NONCONSUMABLE;
        if ("auto-renewable".equals(kind) || "non-renewable".equals(kind)) {
            return IapClient.PriceType.IN_APP_SUBSCRIPTION;
        }
        return IapClient.PriceType.IN_APP_CONSUMABLE;
    }

    static String fromPriceType(int priceType) {
        if (priceType == IapClient.PriceType.IN_APP_NONCONSUMABLE) return "non-consumable";
        if (priceType == IapClient.PriceType.IN_APP_SUBSCRIPTION) return "auto-renewable";
        return "consumable";
    }

    static final class ParsedPeriod {
        final String unit;
        final int value;

        ParsedPeriod(String unit, int value) {
            this.unit = unit;
            this.value = value;
        }
    }

    static ParsedPeriod parseIsoPeriod(String iso) {
        if (iso == null || iso.length() < 3 || iso.charAt(0) != 'P') {
            return new ParsedPeriod("month", 1);
        }
        char suffix = iso.charAt(iso.length() - 1);
        int amount = 1;
        try {
            amount = Integer.parseInt(iso.substring(1, iso.length() - 1));
        } catch (NumberFormatException ignored) {
        }
        switch (suffix) {
            case 'D': return new ParsedPeriod("day", Math.max(1, amount));
            case 'W': return new ParsedPeriod("week", Math.max(1, amount));
            case 'Y': return new ParsedPeriod("year", Math.max(1, amount));
            default: return new ParsedPeriod("month", Math.max(1, amount));
        }
    }

    static String mapOrderStatusCode(int code) {
        switch (code) {
            case OrderStatusCode.ORDER_STATE_CANCEL:
                return "user-canceled";
            case OrderStatusCode.ORDER_STATE_PARAM_ERROR:
                return "invalid-argument";
            case OrderStatusCode.ORDER_STATE_NET_ERROR:
                return "network-error";
            case OrderStatusCode.ORDER_PRODUCT_OWNED:
                return "already-owned";
            case OrderStatusCode.ORDER_PRODUCT_NOT_OWNED:
                return "not-owned";
            case OrderStatusCode.ORDER_PRODUCT_CONSUMED:
                return "not-owned";
            case OrderStatusCode.ORDER_ACCOUNT_AREA_NOT_SUPPORTED:
            case OrderStatusCode.ORDER_HWID_NOT_LOGIN:
            case OrderStatusCode.ORDER_NOT_ACCEPT_AGREEMENT:
                return "billing-unavailable";
            case OrderStatusCode.ORDER_HIGH_RISK_OPERATIONS:
                return "payment-declined";
            default:
                return "platform-failure";
        }
    }

    static boolean isRetryable(int code) {
        return code == OrderStatusCode.ORDER_STATE_NET_ERROR
                || code == OrderStatusCode.ORDER_STATE_FAILED;
    }

    private static String asString(Object value) {
        return value instanceof String ? (String) value : "";
    }
}
