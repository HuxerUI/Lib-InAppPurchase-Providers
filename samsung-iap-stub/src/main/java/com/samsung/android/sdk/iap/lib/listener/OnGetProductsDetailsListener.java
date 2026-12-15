package com.samsung.android.sdk.iap.lib.listener;

import com.samsung.android.sdk.iap.lib.vo.ErrorVo;
import com.samsung.android.sdk.iap.lib.vo.ProductVo;

import java.util.ArrayList;

public interface OnGetProductsDetailsListener {
    void onGetProducts(ErrorVo errorVo, ArrayList<ProductVo> productList);
}
