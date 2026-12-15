package com.samsung.android.sdk.iap.lib.vo;

public class ConsumeVo {
    private String purchaseId = "";
    private String statusString = "";
    private int statusCode;

    public String getPurchaseId() { return purchaseId; }
    public void setPurchaseId(String purchaseId) { this.purchaseId = purchaseId; }
    public String getStatusString() { return statusString; }
    public void setStatusString(String statusString) { this.statusString = statusString; }
    public int getStatusCode() { return statusCode; }
    public void setStatusCode(int statusCode) { this.statusCode = statusCode; }
}
