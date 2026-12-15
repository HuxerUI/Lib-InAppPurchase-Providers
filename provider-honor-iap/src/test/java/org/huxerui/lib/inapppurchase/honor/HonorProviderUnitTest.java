package org.huxerui.lib.inapppurchase.honor;

import com.hihonor.iap.sdk.bean.OrderStatusCode;
import com.hihonor.iap.sdk.bean.ProductType;

import org.huxerui.lib.inapppurchase.InAppPurchaseProvider;
import org.huxerui.lib.inapppurchase.InAppPurchaseProviderRegistry;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public final class HonorProviderUnitTest {

    @Before
    public void setUp() {
        InAppPurchaseProviderRegistry.clear();
        InAppPurchaseProviderRegistry.setServiceLoaderEnabled(true);
    }

    @After
    public void tearDown() {
        InAppPurchaseProviderRegistry.clear();
    }

    @Test
    public void serviceLoaderDiscoversHonorProvider() {
        InAppPurchaseProvider provider =
                InAppPurchaseProviderRegistry.select(HonorInAppPurchaseProvider.PROVIDER_ID);
        assertNotNull(provider);
        assertEquals("honor.iap", provider.getProviderId());
        assertEquals(85, provider.getPriority());
    }

    @Test
    public void productTypeAndStatusMappingMatchContract() {
        assertEquals(ProductType.CONSUME, HonorInAppPurchaseProvider.toProductType("consumable"));
        assertEquals(ProductType.PERMANENT, HonorInAppPurchaseProvider.toProductType("non-consumable"));
        assertEquals(ProductType.SUBSCRIPTION, HonorInAppPurchaseProvider.toProductType("auto-renewable"));

        assertEquals("user-canceled",
                HonorInAppPurchaseProvider.mapOrderStatusCode(OrderStatusCode.ORDER_STATE_CANCEL));
        assertEquals("product-not-found",
                HonorInAppPurchaseProvider.mapOrderStatusCode(OrderStatusCode.ORDER_STATE_PRODUCT_NOT_EXIST_ERROR));
        assertEquals("network-error",
                HonorInAppPurchaseProvider.mapOrderStatusCode(OrderStatusCode.ORDER_STATE_ERROR_SERVICE_TIME_OUT));
        assertEquals("billing-unavailable",
                HonorInAppPurchaseProvider.mapOrderStatusCode(OrderStatusCode.ORDER_STATE_HNID_NOT_LOGIN));

        assertTrue(HonorInAppPurchaseProvider.isRetryable(OrderStatusCode.ORDER_STATE_ERROR_SERVICE_TIME_OUT));
        assertFalse(HonorInAppPurchaseProvider.isRetryable(OrderStatusCode.ORDER_STATE_CANCEL));

        assertEquals("day", HonorInAppPurchaseProvider.mapPeriodUnit("D"));
        assertEquals("week", HonorInAppPurchaseProvider.mapPeriodUnit("W"));
        assertEquals("year", HonorInAppPurchaseProvider.mapPeriodUnit("Y"));
    }
}
