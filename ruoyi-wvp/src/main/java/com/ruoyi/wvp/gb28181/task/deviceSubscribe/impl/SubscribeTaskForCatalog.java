package com.ruoyi.wvp.gb28181.task.deviceSubscribe.impl;

import com.ruoyi.wvp.common.SubscribeCallback;
import com.ruoyi.wvp.gb28181.bean.Device;
import com.ruoyi.wvp.gb28181.bean.SipTransactionInfo;
import com.ruoyi.wvp.gb28181.task.deviceSubscribe.SubscribeTask;
import lombok.extern.slf4j.Slf4j;

/** 目录订阅到期任务 */
@Slf4j
public class SubscribeTaskForCatalog extends SubscribeTask {

    public static final String name = "catalog";

    public static SubscribeTask getInstance(Device device, SubscribeCallback callback, SipTransactionInfo transactionInfo) {
        if (device.getSubscribeCycleForCatalog() <= 0) {
            return null;
        }
        SubscribeTaskForCatalog subscribeTaskForCatalog = new SubscribeTaskForCatalog();
        subscribeTaskForCatalog.setDelayTime((device.getSubscribeCycleForCatalog() * 1000L - 500L) + System.currentTimeMillis());
        subscribeTaskForCatalog.setDeviceId(device.getDeviceId());
        subscribeTaskForCatalog.setCallback(callback);
        subscribeTaskForCatalog.setTransactionInfo(transactionInfo);
        return subscribeTaskForCatalog;
    }

    @Override
    public void expired() {
        if (super.getCallback() == null) {
            log.info("[设备订阅到期] 目录订阅 未找到到期处理回调， 编号： {}", getDeviceId());
            return;
        }
        getCallback().run(getDeviceId(), getTransactionInfo());
    }

    @Override
    public String getKey() {
        return String.format("%s_%s", name, getDeviceId());
    }

    @Override
    public String getName() {
        return name;
    }

    public static String getKey(Device device) {
        return String.format("%s_%s", SubscribeTaskForCatalog.name, device.getDeviceId());
    }
}
