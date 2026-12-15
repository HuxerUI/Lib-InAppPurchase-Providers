package com.samsung.android.sdk.iap.lib.vo;

public class ProductVo {
    private String itemId = "";
    private String itemName = "";
    private Double itemPrice = 0.0;
    private String itemPriceString = "";
    private String currencyCode = "";
    private String itemDesc = "";
    private String type = "";
    private String subscriptionDurationUnit = "";
    private String subscriptionDurationMultiplier = "";

    public String getItemId() { return itemId; }
    public void setItemId(String itemId) { this.itemId = itemId; }
    public String getItemName() { return itemName; }
    public void setItemName(String itemName) { this.itemName = itemName; }
    public Double getItemPrice() { return itemPrice; }
    public void setItemPrice(Double itemPrice) { this.itemPrice = itemPrice; }
    public String getItemPriceString() { return itemPriceString; }
    public void setItemPriceString(String itemPriceString) { this.itemPriceString = itemPriceString; }
    public String getCurrencyCode() { return currencyCode; }
    public void setCurrencyCode(String currencyCode) { this.currencyCode = currencyCode; }
    public String getItemDesc() { return itemDesc; }
    public void setItemDesc(String itemDesc) { this.itemDesc = itemDesc; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getSubscriptionDurationUnit() { return subscriptionDurationUnit; }
    public void setSubscriptionDurationUnit(String subscriptionDurationUnit) { this.subscriptionDurationUnit = subscriptionDurationUnit; }
    public String getSubscriptionDurationMultiplier() { return subscriptionDurationMultiplier; }
    public void setSubscriptionDurationMultiplier(String subscriptionDurationMultiplier) { this.subscriptionDurationMultiplier = subscriptionDurationMultiplier; }
}
