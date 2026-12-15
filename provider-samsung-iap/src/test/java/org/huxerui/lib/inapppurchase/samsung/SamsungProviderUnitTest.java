package org.huxerui.lib.inapppurchase.samsung;

import com.samsung.android.sdk.iap.lib.helper.IapHelper;

import org.huxerui.lib.inapppurchase.InAppPurchaseProvider;
import org.huxerui.lib.inapppurchase.InAppPurchaseProviderRegistry;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public final class SamsungProviderUnitTest {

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
    public void serviceLoaderDiscoversSamsungProvider() {
        InAppPurchaseProvider provider =
                InAppPurchaseProviderRegistry.select(SamsungInAppPurchaseProvider.PROVIDER_ID);
        assertNotNull(provider);
        assertEquals("samsung.iap", provider.getProviderId());
        assertEquals(70, provider.getPriority());
    }

    @Test
    public void errorAndPeriodMappingMatchContract() {
        assertEquals("user-canceled",
                SamsungInAppPurchaseProvider.mapErrorCode(IapHelper.IAP_PAYMENT_IS_CANCELED));
        assertEquals("already-owned",
                SamsungInAppPurchaseProvider.mapErrorCode(IapHelper.IAP_ERROR_ALREADY_PURCHASED));
        assertEquals("product-not-found",
                SamsungInAppPurchaseProvider.mapErrorCode(IapHelper.IAP_ERROR_PRODUCT_DOES_NOT_EXIST));
        assertEquals("network-error",
                SamsungInAppPurchaseProvider.mapErrorCode(IapHelper.IAP_ERROR_NETWORK_NOT_AVAILABLE));
        assertEquals("billing-unavailable",
                SamsungInAppPurchaseProvider.mapErrorCode(IapHelper.IAP_ERROR_NEED_SA_LOGIN));

        assertTrue(SamsungInAppPurchaseProvider.isRetryable(IapHelper.IAP_ERROR_SOCKET_TIMEOUT));
        assertFalse(SamsungInAppPurchaseProvider.isRetryable(IapHelper.IAP_PAYMENT_IS_CANCELED));

        assertEquals("day", SamsungInAppPurchaseProvider.mapDurationUnit("D"));
        assertEquals("week", SamsungInAppPurchaseProvider.mapDurationUnit("W"));
        assertEquals("month", SamsungInAppPurchaseProvider.mapDurationUnit("M"));
        assertEquals("year", SamsungInAppPurchaseProvider.mapDurationUnit("Y"));
        assertEquals("auto-renewable", SamsungInAppPurchaseProvider.fromSamsungType("subscription"));
        assertEquals("non-consumable", SamsungInAppPurchaseProvider.fromSamsungType("item"));
    }
}
