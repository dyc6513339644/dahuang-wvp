package com.ruoyi.wvp.gb28181.bean;

/** 平台心跳到期回调 */
public interface PlatformKeepaliveCallback {

    void run(String platformServerGbId, int failCount);
}
