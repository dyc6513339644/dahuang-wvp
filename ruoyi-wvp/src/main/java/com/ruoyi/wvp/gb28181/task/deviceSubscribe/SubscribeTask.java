package com.ruoyi.wvp.gb28181.task.deviceSubscribe;

import com.ruoyi.wvp.common.SubscribeCallback;
import com.ruoyi.wvp.gb28181.bean.SipTransactionInfo;
import lombok.Data;

import java.util.concurrent.Delayed;
import java.util.concurrent.TimeUnit;

/** 设备订阅到期任务基类 */
@Data
public abstract class SubscribeTask implements Delayed {

    private String deviceId;

    private SubscribeCallback callback;

    private SipTransactionInfo transactionInfo;

    /** 超时时间(毫秒) */
    private long delayTime;

    public abstract void expired();

    public abstract String getKey();

    public abstract String getName();

    @Override
    public long getDelay(TimeUnit unit) {
        return unit.convert(delayTime - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
    }

    @Override
    public int compareTo(Delayed o) {
        return Long.compare(this.getDelay(TimeUnit.MILLISECONDS), o.getDelay(TimeUnit.MILLISECONDS));
    }

    public SubscribeTaskInfo getInfo() {
        SubscribeTaskInfo subscribeTaskInfo = new SubscribeTaskInfo();
        subscribeTaskInfo.setName(getName());
        subscribeTaskInfo.setTransactionInfo(transactionInfo);
        subscribeTaskInfo.setDeviceId(deviceId);
        subscribeTaskInfo.setKey(getKey());
        return subscribeTaskInfo;
    }
}
