package com.ruoyi.wvp.common;

import com.ruoyi.wvp.gb28181.bean.SipTransactionInfo;

/** 设备订阅到期回调 */
public interface SubscribeCallback {

    void run(String deviceId, SipTransactionInfo transactionInfo);
}
