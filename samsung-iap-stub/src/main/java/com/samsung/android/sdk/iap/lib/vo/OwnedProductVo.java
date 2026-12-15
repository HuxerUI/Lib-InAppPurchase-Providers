package com.samsung.android.sdk.iap.lib.vo;

public class OwnedProductVo {
    private String itemId = "";
    private String paymentId = "";
    private String purchaseId = "";
    private String purchaseDate = "";
    private String passThroughParam = "";
    private String type = "";
    private String jsonString = "";
    private Boolean consumable = Boolean.FALSE;
    private String subscriptionEndDate = "";

    public String getItemId() { return itemId; }
    public void setItemId(String itemId) { this.itemId = itemId; }
    public String getPaymentId() { return paymentId; }
    public void setPaymentId(String paymentId) { this.paymentId = paymentId; }
    public String getPurchaseId() { return purchaseId; }
    public void setPurchaseId(String purchaseId) { this.purchaseId = purchaseId; }
    public String getPurchaseDate() { return purchaseDate; }
    public void setPurchaseDate(String purchaseDate) { this.purchaseDate = purchaseDate; }
    public String getPassThroughParam() { return passThroughParam; }
    public void setPassThroughParam(String passThroughParam) { this.passThroughParam = passThroughParam; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getJsonString() { return jsonString; }
    public void setJsonString(String jsonString) { this.jsonString = jsonString; }
    public Boolean getIsConsumable() { return consumable; }
    public void setIsConsumable(Boolean consumable) { this.consumable = consumable; }
    public String getSubscriptionEndDate() { return subscriptionEndDate; }
    public void setSubscriptionEndDate(String subscriptionEndDate) { this.subscriptionEndDate = subscriptionEndDate; }
}
