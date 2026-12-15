package com.samsung.android.sdk.iap.lib.helper;

import com.samsung.android.sdk.iap.lib.listener.OnConsumePurchasedItemsListener;
import com.samsung.android.sdk.iap.lib.listener.OnGetOwnedListListener;
import com.samsung.android.sdk.iap.lib.listener.OnGetProductsDetailsListener;
import com.samsung.android.sdk.iap.lib.listener.OnPaymentListener;

/**
 * Compile-only API stub mirroring the official Samsung Galaxy Store IAP SDK v6 {@code IapHelper} surface.
 */
public class IapHelper {
    public static final int IAP_ERROR_NONE = 0;
    public static final int IAP_PAYMENT_IS_CANCELED = 1;
    public static final int IAP_ERROR_INITIALIZATION = -1000;
    public static final int IAP_ERROR_NEED_APP_UPGRADE = -1001;
    public static final int IAP_ERROR_COMMON = -1002;
    public static final int IAP_ERROR_ALREADY_PURCHASED = -1003;
    public static final int IAP_ERROR_WHILE_RUNNING = -1004;
    public static final int IAP_ERROR_PRODUCT_DOES_NOT_EXIST = -1005;
    public static final int IAP_ERROR_CONFIRM_INBOX = -1006;
    public static final int IAP_ERROR_ITEM_GROUP_DOES_NOT_EXIST = -1007;
    public static final int IAP_ERROR_NETWORK_NOT_AVAILABLE = -1008;
    public static final int IAP_ERROR_IOEXCEPTION_ERROR = -1009;
    public static final int IAP_ERROR_SOCKET_TIMEOUT = -1010;
    public static final int IAP_ERROR_CONNECT_TIMEOUT = -1011;
    public static final int IAP_ERROR_NOT_EXIST_LOCAL_PRICE = -1012;
    public static final int IAP_ERROR_NOT_AVAILABLE_SHOP = -1013;
    public static final int IAP_ERROR_NEED_SA_LOGIN = -1014;

    public static final String PRODUCT_TYPE_ITEM = "item";
    public static final String PRODUCT_TYPE_SUBSCRIPTION = "subscription";
    public static final String PRODUCT_TYPE_ALL = "all";

    public enum OperationMode {
        OPERATION_MODE_TEST,
        OPERATION_MODE_PRODUCTION,
        OPERATION_MODE_TEST_FAILURE
    }

    public static IapHelper getInstance(Object context) {
        throw new UnsupportedOperationException("Compile-only Samsung IAP v6 stub; link official Samsung IAP AAR at runtime.");
    }

    public void setOperationMode(OperationMode mode) {
        throw new UnsupportedOperationException("Compile-only Samsung IAP v6 stub.");
    }

    public boolean getProductsDetails(String productIds, OnGetProductsDetailsListener listener) {
        throw new UnsupportedOperationException("Compile-only Samsung IAP v6 stub.");
    }

    public boolean startPayment(String itemId, String passThroughParam, OnPaymentListener listener) {
        throw new UnsupportedOperationException("Compile-only Samsung IAP v6 stub.");
    }

    public boolean getOwnedList(String productType, OnGetOwnedListListener listener) {
        throw new UnsupportedOperationException("Compile-only Samsung IAP v6 stub.");
    }

    public boolean consumePurchasedItems(String purchaseIds, OnConsumePurchasedItemsListener listener) {
        throw new UnsupportedOperationException("Compile-only Samsung IAP v6 stub.");
    }

    public void dispose() {}
}
