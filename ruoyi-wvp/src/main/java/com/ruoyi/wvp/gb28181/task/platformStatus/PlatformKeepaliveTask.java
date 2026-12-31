package com.ruoyi.wvp.gb28181.task.platformStatus;

import com.ruoyi.wvp.gb28181.bean.PlatformKeepaliveCallback;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.Delayed;
import java.util.concurrent.TimeUnit;

/** 平台心跳到期任务 */
@Slf4j
public class PlatformKeepaliveTask implements Delayed {

    @Getter
    private final String platformServerGbId;

    /** 到期时间（毫秒时间戳） */
    @Getter
    @Setter
    private long delayTime;

    /** 到期回调 */
    @Getter
    private final PlatformKeepaliveCallback callback;

    /** 心跳发送失败次数 */
    @Getter
    @Setter
    private int failCount;

    public PlatformKeepaliveTask(String platformServerGbId, long delayTime, PlatformKeepaliveCallback callback) {
        this.platformServerGbId = platformServerGbId;
        this.delayTime = System.currentTimeMillis() + delayTime;
        this.callback = callback;
    }

    public void expired() {
        if (callback == null) {
            log.info("[平台心跳到期] 未找到到期处理回调， 平台上级编号： {}", platformServerGbId);
            return;
        }
        callback.run(platformServerGbId, failCount);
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
