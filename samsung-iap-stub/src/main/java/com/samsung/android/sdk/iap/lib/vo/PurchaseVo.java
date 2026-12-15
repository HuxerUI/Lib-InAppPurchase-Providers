package com.samsung.android.sdk.iap.lib.vo;

public class PurchaseVo {
    private String itemId = "";
    private String paymentId = "";
    private String orderId = "";
    private String purchaseId = "";
    private String purchaseDate = "";
    private String passThroughParam = "";
    private String jsonString = "";
    private Boolean consumable = Boolean.TRUE;

    public String getItemId() { return itemId; }
    public void setItemId(String itemId) { this.itemId = itemId; }
    public String getPaymentId() { return paymentId; }
    public void setPaymentId(String paymentId) { this.paymentId = paymentId; }
    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getPurchaseId() { return purchaseId; }
    public void setPurchaseId(String purchaseId) { this.purchaseId = purchaseId; }
    public String getPurchaseDate() { return purchaseDate; }
    public void setPurchaseDate(String purchaseDate) { this.purchaseDate = purchaseDate; }
    public String getPassThroughParam() { return passThroughParam; }
    public void setPassThroughParam(String passThroughParam) { this.passThroughParam = passThroughParam; }
    public String getJsonString() { return jsonString; }
    public void setJsonString(String jsonString) { this.jsonString = jsonString; }
    public Boolean getIsConsumable() { return consumable; }
    public void setIsConsumable(Boolean consumable) { this.consumable = consumable; }
}
