package com.ruoyi.wvp.gb28181.task.platformStatus;

import com.ruoyi.wvp.gb28181.bean.SipTransactionInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.DelayQueue;
import java.util.concurrent.TimeUnit;

/** 国标级联平台注册/心跳到期任务管理 */
@Slf4j
@Component
public class PlatformStatusTaskRunner {

    private final Map<String, PlatformRegisterTask> registerTasks = new ConcurrentHashMap<>();

    private final DelayQueue<PlatformRegisterTask> registerDelayQueue = new DelayQueue<>();

    private final Map<String, PlatformKeepaliveTask> keepaliveTasks = new ConcurrentHashMap<>();

    private final DelayQueue<PlatformKeepaliveTask> keepaliveDelayQueue = new DelayQueue<>();

    /** 注册到期检查 */
    @Scheduled(fixedDelay = 500)
    public void expirationCheckForRegister() {
        PlatformRegisterTask take;
        while ((take = registerDelayQueue.poll()) != null) {
            try {
                // 同 id 可能已注册新任务或被移除，仅清理本次出队到的任务实例
                if (!removeRegisterTask(take.getPlatformServerGbId(), take)) {
                    continue;
                }
                take.expired();
            } catch (Exception e) {
                log.error("[平台注册到期] 到期处理时出现异常， 平台上级编号: {}", take.getPlatformServerGbId(), e);
            }
        }
    }

    /** 心跳到期检查 */
    @Scheduled(fixedDelay = 500)
    public void expirationCheckForKeepalive() {
        PlatformKeepaliveTask take;
        while ((take = keepaliveDelayQueue.poll()) != null) {
            try {
                if (!removeKeepAliveTask(take.getPlatformServerGbId(), take)) {
                    continue;
                }
                take.expired();
            } catch (Exception e) {
                log.error("[平台心跳到期] 到期处理时出现异常， 平台上级编号: {}", take.getPlatformServerGbId(), e);
            }
        }
    }

    public void addRegisterTask(PlatformRegisterTask task) {
        if (task == null) {
            return;
        }
        if (task.getDelayTime() <= System.currentTimeMillis()) {
            return;
        }
        registerTasks.put(task.getPlatformServerGbId(), task);
        registerDelayQueue.offer(task);
    }

    public boolean removeRegisterTask(String platformServerGbId) {
        if (platformServerGbId == null) {
            return false;
        }
        PlatformRegisterTask task = registerTasks.remove(platformServerGbId);
        if (task != null) {
            registerDelayQueue.remove(task);
        }
        return true;
    }

    /** 仅当 map 中仍是本次到期任务实例时清理，避免误删同 id 的新任务 */
    private boolean removeRegisterTask(String platformServerGbId, PlatformRegisterTask expected) {
        if (expected == null || !registerTasks.remove(platformServerGbId, expected)) {
            return false;
        }
        registerDelayQueue.remove(expected);
        return true;
    }

    public SipTransactionInfo getRegisterTransactionInfo(String platformServerGbId) {
        PlatformRegisterTask task = registerTasks.get(platformServerGbId);
        return task == null ? null : task.getSipTransactionInfo();
    }

    public boolean containsRegister(String platformServerGbId) {
        return platformServerGbId != null && registerTasks.containsKey(platformServerGbId);
    }

    public void addKeepAliveTask(PlatformKeepaliveTask task) {
        if (task == null) {
            return;
        }
        if (task.getDelayTime() <= System.currentTimeMillis()) {
            return;
        }
        keepaliveTasks.put(task.getPlatformServerGbId(), task);
        keepaliveDelayQueue.offer(task);
    }

    public boolean removeKeepAliveTask(String platformServerGbId) {
        if (platformServerGbId == null) {
            return false;
        }
        PlatformKeepaliveTask task = keepaliveTasks.remove(platformServerGbId);
        if (task != null) {
            keepaliveDelayQueue.remove(task);
        }
        return true;
    }

    /** 仅当 map 中仍是本次到期任务实例时清理，避免误删同 id 的新任务 */
    private boolean removeKeepAliveTask(String platformServerGbId, PlatformKeepaliveTask expected) {
        if (expected == null || !keepaliveTasks.remove(platformServerGbId, expected)) {
            return false;
        }
        keepaliveDelayQueue.remove(expected);
        return true;
    }

    public boolean containsKeepAlive(String platformServerGbId) {
        return platformServerGbId != null && keepaliveTasks.containsKey(platformServerGbId);
    }
}
