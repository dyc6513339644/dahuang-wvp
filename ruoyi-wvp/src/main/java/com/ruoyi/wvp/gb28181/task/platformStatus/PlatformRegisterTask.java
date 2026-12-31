package com.ruoyi.wvp.gb28181.task.platformStatus;

import com.ruoyi.wvp.common.CommonCallback;
import com.ruoyi.wvp.gb28181.bean.SipTransactionInfo;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.Delayed;
import java.util.concurrent.TimeUnit;

/** 平台注册到期任务 */
@Slf4j
public class PlatformRegisterTask implements Delayed {

    @Getter
    private final String platformServerGbId;

    /** 到期时间（毫秒时间戳） */
    @Getter
    @Setter
    private long delayTime;

    @Getter
    private final SipTransactionInfo sipTransactionInfo;

    /** 到期回调 */
    @Getter
    private final CommonCallback<String> callback;

    public PlatformRegisterTask(String platformServerGbId, long delayTime, SipTransactionInfo sipTransactionInfo, CommonCallback<String> callback) {
        this.platformServerGbId = platformServerGbId;
        this.delayTime = System.currentTimeMillis() + delayTime;
        this.callback = callback;
        this.sipTransactionInfo = sipTransactionInfo;
    }

    public void expired() {
        if (callback == null) {
            log.info("[平台注册到期] 未找到到期处理回调， 平台上级编号： {}", platformServerGbId);
            return;
        }
        callback.run(platformServerGbId);
    }

    @Override
    public long getDelay(@NotNull TimeUnit unit) {
        return unit.convert(delayTime - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
    }

    @Override
    public int compareTo(@NotNull Delayed o) {
        return (int) (this.getDelay(TimeUnit.MILLISECONDS) - o.getDelay(TimeUnit.MILLISECONDS));
    }
}
