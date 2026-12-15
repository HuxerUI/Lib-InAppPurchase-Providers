package org.huxerui.lib.inapppurchase.samsung;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import com.samsung.android.sdk.iap.lib.helper.IapHelper;
import com.samsung.android.sdk.iap.lib.vo.ConsumeVo;
import com.samsung.android.sdk.iap.lib.vo.ErrorVo;
import com.samsung.android.sdk.iap.lib.vo.OwnedProductVo;
import com.samsung.android.sdk.iap.lib.vo.ProductVo;
import com.samsung.android.sdk.iap.lib.vo.PurchaseVo;

import org.huxerui.lib.inapppurchase.InAppPurchaseHost;
import org.huxerui.lib.inapppurchase.InAppPurchaseProvider;
import org.huxerui.lib.inapppurchase.ProviderCallback;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Samsung Galaxy Store IAP (v6+) provider implementing {@link InAppPurchaseProvider}.
 *
 * <p>Uses the Bring-Your-Own-AAR pattern: this module compiles cleanly against a compile-only API stub and binds
 * directly to the official Samsung IAP v6 AAR (or {@code :IAP6Helper} module) supplied by the host application.
 * Configure test mode via {@code InstallOptions::provider_config["samsung.mode"] = "test"} when needed.
 */
public final class SamsungInAppPurchaseProvider implements InAppPurchaseProvider {
    public static final String PROVIDER_ID = "samsung.iap";

    private final Map<String, String> productKindHints = new ConcurrentHashMap<>();
    private Context appContext;
    private InAppPurchaseHost host;
    private IapHelper iapHelper;
    private boolean sdkPresent = false;
    private volatile boolean observing = false;
    private volatile boolean disposed = false;

    @Override
    public String getProviderId() {
        return PROVIDER_ID;
    }

    @Override
    public int getPriority() {
        return 70;
    }

    @Override
    public void initialize(Context applicationContext, InAppPurchaseHost host) {
        this.appContext = applicationContext.getApplicationContext();
        this.host = host;
        this.disposed = false;
        try {
            this.iapHelper = IapHelper.getInstance(this.appContext);
            String mode = host != null && host.getProviderConfig() != null
                    ? host.getProviderConfig().get("samsung.mode")
                    : null;
            if ("test".equalsIgnoreCase(mode)) {
                this.iapHelper.setOperationMode(IapHelper.OperationMode.OPERATION_MODE_TEST);
            } else if ("test-failure".equalsIgnoreCase(mode)) {
                this.iapHelper.setOperationMode(IapHelper.OperationMode.OPERATION_MODE_TEST_FAILURE);
            } else {
                this.iapHelper.setOperationMode(IapHelper.OperationMode.OPERATION_MODE_PRODUCTION);
            }
            this.sdkPresent = true;
        } catch (LinkageError | UnsupportedOperationException ex) {
            this.iapHelper = null;
            this.sdkPresent = false;
        }
    }

    @Override
    public void queryCapabilities(ProviderCallback<Map<String, Object>> callback) {
        if (disposed) {
            callback.onFailure("closed", "Samsung IAP provider is disposed", null, false);
            return;
        }
        Map<String, Object> caps = new LinkedHashMap<>();
        caps.put("providerId", PROVIDER_ID);
        caps.put("providerDisplayName", "Samsung Galaxy Store");
        if (!sdkPresent || iapHelper == null) {
            caps.put("availability", "not-configured");
            callback.onSuccess(caps);
            return;
        }
        caps.put("availability", "available");
        caps.put("supportsConsumables", true);
        caps.put("supportsNonConsumables", true);
        caps.put("supportsAutoRenewableSubscriptions", true);
        caps.put("supportsNonRenewableSubscriptions", false);
        caps.put("supportsSubscriptionOffers", true);
        caps.put("supportsSubscriptionChange", false);
        caps.put("supportsRestorePurchases", true);
        caps.put("supportsPendingTransactions", false);
        caps.put("supportsQuantity", false);
        caps.put("supportsAccountToken", true);
        caps.put("supportsManageSubscriptionsUi", true);
        caps.put("supportsOfferCodeRedemptionUi", false);
        caps.put("supportsStorefrontQuery", false);
        callback.onSuccess(caps);
    }

    @Override
    public void queryStorefront(ProviderCallback<Map<String, Object>> callback) {
        callback.onFailure("unsupported", "Samsung IAP does not expose a standalone storefront query", null, false);
    }

    @Override
    public void queryProducts(
            List<Map<String, Object>> descriptors, ProviderCallback<Map<String, Object>> callback) {
        if (!ensureReady(callback)) {
            return;
        }
        StringBuilder idsCsv = new StringBuilder();
        List<String> requestedOrder = new ArrayList<>();
        for (Map<String, Object> desc : descriptors) {
            String id = asString(desc.get("id"));
            String kind = asString(desc.get("kind"));
            if (id.isEmpty()) {
                continue;
            }
            requestedOrder.add(id);
            productKindHints.put(id, kind);
            if (idsCsv.length() > 0) {
                idsCsv.append(',');
            }
            idsCsv.append(id);
        }
        if (requestedOrder.isEmpty()) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("products", Collections.emptyList());
            empty.put("invalidProductIds", Collections.emptyList());
            callback.onSuccess(empty);
            return;
        }
        iapHelper.getProductsDetails(idsCsv.toString(), (errorVo, productList) -> {
            if (errorVo == null || errorVo.getErrorCode() != IapHelper.IAP_ERROR_NONE) {
                reportError(errorVo, callback);
                return;
            }
            Map<String, ProductVo> found = new HashMap<>();
            if (productList != null) {
                for (ProductVo vo : productList) {
                    if (vo != null && vo.getItemId() != null) {
                        found.put(vo.getItemId(), vo);
                    }
                }
            }
            List<Map<String, Object>> encoded = new ArrayList<>();
            List<String> invalidIds = new ArrayList<>();
            for (String id : requestedOrder) {
                ProductVo vo = found.get(id);
                if (vo != null) {
                    encoded.add(encodeProduct(vo, productKindHints.get(id)));
                } else {
                    invalidIds.add(id);
                }
            }
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("products", encoded);
            response.put("invalidProductIds", invalidIds);
            callback.onSuccess(response);
        });
    }

    @Override
    public void purchase(
            Activity activity, Map<String, Object> request, ProviderCallback<Map<String, Object>> callback) {
        if (!ensureReady(callback)) {
            return;
        }
        String productId = asString(request.get("productId"));
        String productKind = asString(request.get("productKind"));
        String accountToken = asString(request.get("accountToken"));
        productKindHints.put(productId, productKind);

        iapHelper.startPayment(productId, accountToken, (errorVo, purchaseVo) -> {
            if (errorVo == null || errorVo.getErrorCode() != IapHelper.IAP_ERROR_NONE) {
                reportError(errorVo, callback);
                return;
            }
            if (purchaseVo == null) {
                callback.onFailure("platform-failure", "Samsung IAP returned an empty purchase result", null, false);
                return;
            }
            Map<String, Object> tx = encodePurchase(purchaseVo, productKind);
            Map<String, Object> outcome = new LinkedHashMap<>();
            outcome.put("status", "purchased");
            outcome.put("transaction", tx);
            callback.onSuccess(outcome);
            if (observing && host != null) {
                host.emitTransactionUpdate(tx);
            }
        });
    }

    @Override
    public void startObservingTransactions(ProviderCallback<Void> callback) {
        if (!ensureReady(callback)) {
            return;
        }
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
        if (!ensureReady(callback)) {
            return;
        }
        iapHelper.getOwnedList(IapHelper.PRODUCT_TYPE_ITEM, (errorVo, ownedList) -> {
            if (errorVo == null || errorVo.getErrorCode() != IapHelper.IAP_ERROR_NONE) {
                reportError(errorVo, callback);
                return;
            }
            List<Map<String, Object>> unfinished = new ArrayList<>();
            if (ownedList != null) {
                for (OwnedProductVo vo : ownedList) {
                    if (vo != null && Boolean.TRUE.equals(vo.getIsConsumable())) {
                        unfinished.add(encodeOwnedAsTransaction(vo));
                    }
                }
            }
            callback.onSuccess(unfinished);
        });
    }

    @Override
    public void finishTransaction(
            Map<String, Object> transaction, String finishMode, ProviderCallback<Void> callback) {
        if (!ensureReady(callback)) {
            return;
        }
        if (!"consume".equals(finishMode)) {
            callback.onSuccess(null);
            return;
        }
        String purchaseId = "";
        Object verObj = transaction.get("verification");
        if (verObj instanceof Map<?, ?>) {
            purchaseId = asString(((Map<?, ?>) verObj).get("token"));
        }
        if (purchaseId.isEmpty()) {
            callback.onFailure("invalid-argument", "Samsung IAP finishTransaction requires purchaseId token", null, false);
            return;
        }
        iapHelper.consumePurchasedItems(purchaseId, (errorVo, consumeList) -> {
            if (errorVo != null && errorVo.getErrorCode() == IapHelper.IAP_ERROR_NONE) {
                if (consumeList != null && !consumeList.isEmpty()) {
                    ConsumeVo first = consumeList.get(0);
                    if (first != null && first.getStatusCode() != 0 && first.getStatusCode() != -1005) {
                        callback.onFailure(
                                mapErrorCode(first.getStatusCode()),
                                first.getStatusString() != null ? first.getStatusString() : "Samsung consume failed",
                                (long) first.getStatusCode(),
                                isRetryable(first.getStatusCode()));
                        return;
                    }
                }
                callback.onSuccess(null);
                return;
            }
            reportError(errorVo, callback);
        });
    }

    @Override
    public void queryEntitlements(ProviderCallback<List<Map<String, Object>>> callback) {
        if (!ensureReady(callback)) {
            return;
        }
        iapHelper.getOwnedList(IapHelper.PRODUCT_TYPE_ALL, (errorVo, ownedList) -> {
            if (errorVo == null || errorVo.getErrorCode() != IapHelper.IAP_ERROR_NONE) {
                reportError(errorVo, callback);
                return;
            }
            List<Map<String, Object>> entitlements = new ArrayList<>();
            if (ownedList != null) {
                for (OwnedProductVo vo : ownedList) {
                    if (vo == null || Boolean.TRUE.equals(vo.getIsConsumable())) {
                        continue;
                    }
                    entitlements.add(encodeOwnedAsEntitlement(vo));
                }
            }
            callback.onSuccess(entitlements);
        });
    }

    @Override
    public void restorePurchases(ProviderCallback<List<Map<String, Object>>> callback) {
        queryEntitlements(callback);
    }

    @Override
    public void showManageSubscriptions(Activity activity, ProviderCallback<Void> callback) {
        if (appContext == null) {
            callback.onFailure("closed", "Samsung IAP provider is not initialized", null, false);
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("samsungapps://SubscriptionList"));
        try {
            if (activity != null) {
                activity.startActivity(intent);
            } else {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                appContext.startActivity(intent);
            }
            callback.onSuccess(null);
        } catch (RuntimeException ex) {
            callback.onFailure("billing-unavailable", "Samsung Galaxy Store app is unavailable on this device", null, false);
        }
    }

    @Override
    public void dispose() {
        disposed = true;
        observing = false;
        if (iapHelper != null) {
            iapHelper.dispose();
            iapHelper = null;
        }
    }

    private boolean ensureReady(ProviderCallback<?> callback) {
        if (disposed) {
            callback.onFailure("closed", "Samsung IAP provider is disposed", null, false);
            return false;
        }
        if (!sdkPresent || iapHelper == null) {
            callback.onFailure(
                    "not-configured",
                    "Official Samsung Galaxy Store IAP v6 AAR is not linked into this application build",
                    null,
                    false);
            return false;
        }
        return true;
    }

    private Map<String, Object> encodeProduct(ProductVo vo, String kindHint) {
        String kind = kindHint != null && !kindHint.isEmpty() ? kindHint : fromSamsungType(vo.getType());
        long micros = vo.getItemPrice() != null ? Math.round(vo.getItemPrice() * 1_000_000.0) : 0L;
        Map<String, Object> price = new LinkedHashMap<>();
        price.put("amountMicros", micros);
        price.put("currencyCode", vo.getCurrencyCode() != null ? vo.getCurrencyCode() : "");
        price.put("formatted", vo.getItemPriceString() != null ? vo.getItemPriceString() : "");

        Map<String, Object> product = new LinkedHashMap<>();
        product.put("id", vo.getItemId());
        product.put("kind", kind);
        product.put("title", vo.getItemName() != null ? vo.getItemName() : "");
        product.put("description", vo.getItemDesc() != null ? vo.getItemDesc() : "");
        product.put("price", price);

        if ("auto-renewable".equals(kind)) {
            String unit = mapDurationUnit(vo.getSubscriptionDurationUnit());
            int mult = parsePositiveInt(vo.getSubscriptionDurationMultiplier(), 1);
            Map<String, Object> phase = new LinkedHashMap<>();
            phase.put("price", price);
            phase.put("periodUnit", unit);
            phase.put("periodValue", mult);
            phase.put("cycleCount", 0);
            phase.put("recurrence", "infinite");

            Map<String, Object> offer = new LinkedHashMap<>();
            offer.put("offerToken", vo.getItemId());
            offer.put("kind", "base-plan");
            offer.put("pricingPhases", Collections.singletonList(phase));

            Map<String, Object> sub = new LinkedHashMap<>();
            sub.put("groupId", "");
            sub.put("defaultPeriodUnit", unit);
            sub.put("defaultPeriodValue", mult);
            sub.put("offers", Collections.singletonList(offer));
            product.put("subscription", sub);
        }
        return product;
    }

    private Map<String, Object> encodePurchase(PurchaseVo vo, String kindHint) {
        String kind = kindHint != null && !kindHint.isEmpty()
                ? kindHint
                : (Boolean.TRUE.equals(vo.getIsConsumable()) ? "consumable" : "non-consumable");
        String txId = vo.getOrderId() != null && !vo.getOrderId().isEmpty() ? vo.getOrderId() : vo.getPaymentId();
        Map<String, Object> tx = new LinkedHashMap<>();
        tx.put("providerId", PROVIDER_ID);
        tx.put("transactionId", txId != null ? txId : "");
        tx.put("originalTransactionId", txId != null ? txId : "");
        tx.put("productId", vo.getItemId() != null ? vo.getItemId() : "");
        tx.put("productKind", kind);
        tx.put("quantity", 1);
        tx.put("status", "purchased");
        tx.put("environment", "unknown");
        tx.put("ownership", "purchased");
        if (vo.getPassThroughParam() != null && !vo.getPassThroughParam().isEmpty()) {
            tx.put("accountToken", vo.getPassThroughParam());
        }
        tx.put("requiresFinish", "consumable".equals(kind));
        tx.put("verification", encodeVerification(vo.getPurchaseId(), vo.getPaymentId(), vo.getOrderId(), vo.getJsonString()));
        return tx;
    }

    private Map<String, Object> encodeOwnedAsTransaction(OwnedProductVo vo) {
        String txId = vo.getPaymentId() != null ? vo.getPaymentId() : vo.getPurchaseId();
        Map<String, Object> tx = new LinkedHashMap<>();
        tx.put("providerId", PROVIDER_ID);
        tx.put("transactionId", txId != null ? txId : "");
        tx.put("originalTransactionId", txId != null ? txId : "");
        tx.put("productId", vo.getItemId() != null ? vo.getItemId() : "");
        tx.put("productKind", "consumable");
        tx.put("quantity", 1);
        tx.put("status", "purchased");
        tx.put("environment", "unknown");
        tx.put("ownership", "purchased");
        if (vo.getPassThroughParam() != null && !vo.getPassThroughParam().isEmpty()) {
            tx.put("accountToken", vo.getPassThroughParam());
        }
        tx.put("requiresFinish", true);
        tx.put("verification", encodeVerification(vo.getPurchaseId(), vo.getPaymentId(), "", vo.getJsonString()));
        return tx;
    }

    private Map<String, Object> encodeOwnedAsEntitlement(OwnedProductVo vo) {
        String kind = fromSamsungType(vo.getType());
        String txId = vo.getPaymentId() != null ? vo.getPaymentId() : vo.getPurchaseId();
        Map<String, Object> ent = new LinkedHashMap<>();
        ent.put("providerId", PROVIDER_ID);
        ent.put("productId", vo.getItemId() != null ? vo.getItemId() : "");
        ent.put("productKind", kind);
        ent.put("transactionId", txId != null ? txId : "");
        ent.put("originalTransactionId", txId != null ? txId : "");
        ent.put("ownership", "purchased");
        ent.put("environment", "unknown");
        ent.put("verification", encodeVerification(vo.getPurchaseId(), vo.getPaymentId(), "", vo.getJsonString()));
        return ent;
    }

    private Map<String, Object> encodeVerification(
            String purchaseId, String paymentId, String orderId, String jsonString) {
        Map<String, Object> fields = new HashMap<>();
        if (paymentId != null && !paymentId.isEmpty()) {
            fields.put("paymentId", paymentId);
        }
        if (orderId != null && !orderId.isEmpty()) {
            fields.put("orderId", orderId);
        }
        Map<String, Object> ver = new LinkedHashMap<>();
        ver.put("format", "opaque");
        ver.put("token", purchaseId != null ? purchaseId : "");
        ver.put("signedData", jsonString != null ? jsonString : "");
        ver.put("signature", "");
        ver.put("signatureAlgorithm", "");
        ver.put("localVerification", "not-checked");
        ver.put("providerFields", fields);
        return ver;
    }

    private void reportError(ErrorVo errorVo, ProviderCallback<?> callback) {
        if (errorVo == null) {
            callback.onFailure("platform-failure", "Samsung IAP failed without error details", null, false);
            return;
        }
        int code = errorVo.getErrorCode();
        String msg = errorVo.getErrorString() != null && !errorVo.getErrorString().isEmpty()
                ? errorVo.getErrorString()
                : "Samsung IAP error " + code;
        callback.onFailure(mapErrorCode(code), msg, (long) code, isRetryable(code));
    }

    static String fromSamsungType(String type) {
        if ("subscription".equalsIgnoreCase(type)) {
            return "auto-renewable";
        }
        return "non-consumable";
    }

    static String mapDurationUnit(String unit) {
        if ("D".equalsIgnoreCase(unit)) return "day";
        if ("W".equalsIgnoreCase(unit)) return "week";
        if ("Y".equalsIgnoreCase(unit)) return "year";
        return "month";
    }

    static String mapErrorCode(int code) {
        switch (code) {
            case IapHelper.IAP_PAYMENT_IS_CANCELED:
                return "user-canceled";
            case IapHelper.IAP_ERROR_ALREADY_PURCHASED:
                return "already-owned";
            case IapHelper.IAP_ERROR_PRODUCT_DOES_NOT_EXIST:
            case IapHelper.IAP_ERROR_ITEM_GROUP_DOES_NOT_EXIST:
                return "product-not-found";
            case IapHelper.IAP_ERROR_WHILE_RUNNING:
                return "busy";
            case IapHelper.IAP_ERROR_NETWORK_NOT_AVAILABLE:
            case IapHelper.IAP_ERROR_IOEXCEPTION_ERROR:
            case IapHelper.IAP_ERROR_SOCKET_TIMEOUT:
            case IapHelper.IAP_ERROR_CONNECT_TIMEOUT:
                return "network-error";
            case IapHelper.IAP_ERROR_NEED_APP_UPGRADE:
            case IapHelper.IAP_ERROR_NOT_AVAILABLE_SHOP:
            case IapHelper.IAP_ERROR_NEED_SA_LOGIN:
            case IapHelper.IAP_ERROR_NOT_EXIST_LOCAL_PRICE:
                return "billing-unavailable";
            default:
                return "platform-failure";
        }
    }

    static boolean isRetryable(int code) {
        return code == IapHelper.IAP_ERROR_NETWORK_NOT_AVAILABLE
                || code == IapHelper.IAP_ERROR_IOEXCEPTION_ERROR
                || code == IapHelper.IAP_ERROR_SOCKET_TIMEOUT
                || code == IapHelper.IAP_ERROR_CONNECT_TIMEOUT;
    }

    private static int parsePositiveInt(String text, int fallback) {
        if (text == null || text.isEmpty()) {
            return fallback;
        }
        try {
            return Math.max(1, Integer.parseInt(text.trim()));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String asString(Object value) {
        return value instanceof String ? (String) value : "";
    }
}
