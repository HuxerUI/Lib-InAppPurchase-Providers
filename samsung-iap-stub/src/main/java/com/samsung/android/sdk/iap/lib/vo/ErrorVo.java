package com.samsung.android.sdk.iap.lib.vo;

public class ErrorVo {
    private int errorCode;
    private String errorString = "";
    private String extraString = "";

    public int getErrorCode() { return errorCode; }
    public void setErrorCode(int errorCode) { this.errorCode = errorCode; }
    public String getErrorString() { return errorString; }
    public void setErrorString(String errorString) { this.errorString = errorString; }
    public String getExtraString() { return extraString; }
    public void setExtraString(String extraString) { this.extraString = extraString; }
}
