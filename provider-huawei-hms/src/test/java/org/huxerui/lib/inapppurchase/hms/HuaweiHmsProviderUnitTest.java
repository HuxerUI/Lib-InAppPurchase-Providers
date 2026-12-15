package org.huxerui.lib.inapppurchase.hms;

import com.huawei.hms.iap.IapClient;
import com.huawei.hms.iap.entity.OrderStatusCode;

import org.huxerui.lib.inapppurchase.InAppPurchaseProvider;
import org.huxerui.lib.inapppurchase.InAppPurchaseProviderRegistry;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public final class HuaweiHmsProviderUnitTest {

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
    public void serviceLoaderDiscoversHuaweiHmsProvider() {
        InAppPurchaseProvider provider =
                InAppPurchaseProviderRegistry.select(HuaweiHmsInAppPurchaseProvider.PROVIDER_ID);
        assertNotNull(provider);
        assertEquals("huawei.hms", provider.getProviderId());
        assertEquals(90, provider.getPriority());
    }

    @Test
    public void priceTypeConversionRoundTrips() {
        assertEquals(IapClient.PriceType.IN_APP_CONSUMABLE,
                HuaweiHmsInAppPurchaseProvider.toPriceType("consumable"));
        assertEquals(IapClient.PriceType.IN_APP_NONCONSUMABLE,
                HuaweiHmsInAppPurchaseProvider.toPriceType("non-consumable"));
        assertEquals(IapClient.PriceType.IN_APP_SUBSCRIPTION,
                HuaweiHmsInAppPurchaseProvider.toPriceType("auto-renewable"));

        assertEquals("consumable",
                HuaweiHmsInAppPurchaseProvider.fromPriceType(IapClient.PriceType.IN_APP_CONSUMABLE));
        assertEquals("non-consumable",
                HuaweiHmsInAppPurchaseProvider.fromPriceType(IapClient.PriceType.IN_APP_NONCONSUMABLE));
        assertEquals("auto-renewable",
                HuaweiHmsInAppPurchaseProvider.fromPriceType(IapClient.PriceType.IN_APP_SUBSCRIPTION));
    }

    @Test
    public void orderStatusCodeMappingAndPeriodParsing() {
        assertEquals("user-canceled",
                HuaweiHmsInAppPurchaseProvider.mapOrderStatusCode(OrderStatusCode.ORDER_STATE_CANCEL));
        assertEquals("network-error",
                HuaweiHmsInAppPurchaseProvider.mapOrderStatusCode(OrderStatusCode.ORDER_STATE_NET_ERROR));
        assertEquals("already-owned",
                HuaweiHmsInAppPurchaseProvider.mapOrderStatusCode(OrderStatusCode.ORDER_PRODUCT_OWNED));
        assertEquals("billing-unavailable",
                HuaweiHmsInAppPurchaseProvider.mapOrderStatusCode(OrderStatusCode.ORDER_HWID_NOT_LOGIN));

        assertTrue(HuaweiHmsInAppPurchaseProvider.isRetryable(OrderStatusCode.ORDER_STATE_NET_ERROR));
        assertFalse(HuaweiHmsInAppPurchaseProvider.isRetryable(OrderStatusCode.ORDER_STATE_CANCEL));

        assertEquals("week", HuaweiHmsInAppPurchaseProvider.parseIsoPeriod("P1W").unit);
        assertEquals(1, HuaweiHmsInAppPurchaseProvider.parseIsoPeriod("P1W").value);
        assertEquals("year", HuaweiHmsInAppPurchaseProvider.parseIsoPeriod("P1Y").unit);
    }
}
