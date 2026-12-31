package com.ruoyi.alarms.task;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ruoyi.alarms.domain.AlarmPushAddr;
import com.ruoyi.alarms.domain.AlarmPushConfig;
import com.ruoyi.alarms.domain.AlarmPushTask;
import com.ruoyi.alarms.mapper.AlarmPushAddrMapper;
import com.ruoyi.alarms.mapper.AlarmPushConfigMapper;
import com.ruoyi.alarms.mapper.AlarmPushTaskMapper;
import com.ruoyi.alarms.support.AlarmPushHttpSender;
import com.ruoyi.common.utils.StringUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 报警推送调度器：定时扫描 wvp_alarm_push_task 到期任务并异步 POST 到第三方。
 * <p>
 * 任务状态用「条件更新」领取（0 待推送 -> 1 推送中），多实例部署不会重复推送；
 * 首次写入即到期立即推送；失败后按 1 分钟、5 分钟、15 分钟各重试一次，三次重试仍失败则标记失败。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AlarmPushDispatcher {

    /** 失败后的重试延迟：第 1 次 +1 分钟，第 2 次 +5 分钟，第 3 次 +15 分钟 */
    private static final long[] RETRY_DELAY_MS = {60_000L, 300_000L, 900_000L};

    private static final int BATCH_SIZE = 20;

    private static final int MAX_DISPATCH_ROUNDS = 5;

    /** 推送中超过该时长视为实例异常退出，回收为待推送 */
    private static final long STUCK_RECLAIM_MS = 60_000L;

    private static final long RECLAIM_INTERVAL_MS = 30_000L;

    private static final long CLEANUP_INTERVAL_MS = 3_600_000L;

    /** 成功/失败记录保留天数 */
    private static final int RETAIN_DAYS = 30;

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AlarmPushTaskMapper taskMapper;
    private final AlarmPushConfigMapper configMapper;
    private final AlarmPushAddrMapper addrMapper;
    private final AlarmPushHttpSender httpSender;

    private final AtomicBoolean dispatching = new AtomicBoolean(false);
    private final AtomicLong lastReclaim = new AtomicLong(0L);
    private final AtomicLong lastCleanup = new AtomicLong(0L);

    private final ThreadPoolExecutor pushExecutor = new ThreadPoolExecutor(
            2, 8, 60L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(500),
            r -> {
                Thread t = new Thread(r, "alarm-push-worker");
                t.setDaemon(true);
                return t;
            },
            new ThreadPoolExecutor.AbortPolicy());

    private final ExecutorService triggerExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "alarm-push-trigger");
        t.setDaemon(true);
        return t;
    });

    /** 新任务入库后唤醒调度（异步，不阻塞报警入库线程） */
    public void wakeup() {
        try {
            triggerExecutor.execute(this::dispatchSafely);
        } catch (Exception e) {
            log.debug("[报警推送] 唤醒调度失败，等待定时扫描: {}", e.getMessage());
        }
    }

    /** 定时兜底扫描，处理重试到期任务与多实例场景 */
    @Scheduled(fixedDelay = 1000L)
    public void poll() {
        dispatchSafely();
    }

    private void dispatchSafely() {
        try {
            dispatch();
        } catch (Exception e) {
            log.error("[报警推送] 调度异常", e);
        }
    }

    private void dispatch() {
        if (!dispatching.compareAndSet(false, true)) {
            return;
        }
        try {
            doDispatch();
        } finally {
            dispatching.set(false);
        }
    }

    private void doDispatch() {
        long now = System.currentTimeMillis();
        AlarmPushConfig config = loadEnabledConfig();
        if (config == null) {
            return;
        }
        reclaimStuck(now);
        cleanupHistory(now);
        for (int round = 0; round < MAX_DISPATCH_ROUNDS; round++) {
            List<AlarmPushTask> due = selectDue(now);
            if (due.isEmpty()) {
                return;
            }
            int submitted = 0;
            for (AlarmPushTask task : due) {
                String claimTime = formatNow(now);
                if (claim(task, claimTime) <= 0) {
                    continue;
                }
                task.setStatus(AlarmPushTask.STATUS_PUSHING);
                task.setUpdateTime(claimTime);
                try {
                    pushExecutor.execute(() -> execute(task, config));
                    submitted++;
                } catch (RejectedExecutionException e) {
                    releaseClaim(task.getId());
                    log.warn("[报警推送] 推送线程池已满，任务保持待推送 id={}", task.getId());
                    return;
                }
            }
            if (submitted == 0 || due.size() < BATCH_SIZE) {
                return;
            }
        }
    }

    /** 读取启用中的推送配置；未启用、地址为空或配置表未初始化时返回 null */
    private AlarmPushConfig loadEnabledConfig() {
        try {
            List<AlarmPushConfig> list = configMapper.selectList(null);
            if (list == null || list.isEmpty()) {
                return null;
            }
            AlarmPushConfig config = list.get(0);
            if (config == null || !Boolean.TRUE.equals(config.getEnabled())) {
                return null;
            }
            return config;
        } catch (Exception e) {
            log.debug("[报警推送] 读取推送配置失败（请确认已执行报警推送配置表 SQL）: {}", e.getMessage());
            return null;
        }
    }

    private List<AlarmPushTask> selectDue(long now) {
        try {
            LambdaQueryWrapper<AlarmPushTask> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(AlarmPushTask::getStatus, AlarmPushTask.STATUS_PENDING)
                    .le(AlarmPushTask::getNextPushTime, now)
                    .orderByAsc(AlarmPushTask::getNextPushTime)
                    .orderByAsc(AlarmPushTask::getId);
            Page<AlarmPushTask> page = new Page<>(1, BATCH_SIZE, false);
            Page<AlarmPushTask> result = taskMapper.selectPage(page, wrapper);
            if (result == null || result.getRecords() == null) {
                return Collections.emptyList();
            }
            return result.getRecords();
        } catch (Exception e) {
            log.debug("[报警推送] 查询待推送任务失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /** 条件更新领取任务，避免多实例/定时扫描与立即推送并发重复发送 */
    private int claim(AlarmPushTask task, String claimTime) {
        int retryCount = task.getRetryCount() == null ? 0 : task.getRetryCount();
        LambdaUpdateWrapper<AlarmPushTask> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(AlarmPushTask::getId, task.getId())
                .eq(AlarmPushTask::getStatus, AlarmPushTask.STATUS_PENDING)
                .eq(AlarmPushTask::getRetryCount, retryCount)
                .set(AlarmPushTask::getStatus, AlarmPushTask.STATUS_PUSHING)
                .set(AlarmPushTask::getUpdateTime, claimTime);
        return taskMapper.update(null, wrapper);
    }

    /** 线程池拒绝时把已领取任务放回待推送 */
    private void releaseClaim(Long id) {
        try {
            LambdaUpdateWrapper<AlarmPushTask> wrapper = new LambdaUpdateWrapper<>();
            wrapper.eq(AlarmPushTask::getId, id)
                    .eq(AlarmPushTask::getStatus, AlarmPushTask.STATUS_PUSHING)
                    .set(AlarmPushTask::getStatus, AlarmPushTask.STATUS_PENDING)
                    .set(AlarmPushTask::getUpdateTime, formatNow(System.currentTimeMillis()));
            taskMapper.update(null, wrapper);
        } catch (Exception e) {
            log.warn("[报警推送] 释放推送任务领取状态失败 id={}: {}", id, e.getMessage());
        }
    }

    private void execute(AlarmPushTask task, AlarmPushConfig config) {
        try {
            String nowStr = formatNow(System.currentTimeMillis());
            // 执行时读取地址配置：请求方式/请求头以该地址当前配置为准，地址被删除或停用则任务标记失败
            AlarmPushAddr addr = task.getAddrId() == null ? null : addrMapper.selectById(task.getAddrId());
            if (addr == null || !Boolean.TRUE.equals(addr.getEnabled())) {
                LambdaUpdateWrapper<AlarmPushTask> wrapper = new LambdaUpdateWrapper<>();
                wrapper.eq(AlarmPushTask::getId, task.getId())
                        .eq(AlarmPushTask::getStatus, AlarmPushTask.STATUS_PUSHING)
                        .set(AlarmPushTask::getStatus, AlarmPushTask.STATUS_FAILED)
                        .set(AlarmPushTask::getLastPushTime, nowStr)
                        .set(AlarmPushTask::getLastResponse, "推送地址已删除或已停用")
                        .set(AlarmPushTask::getUpdateTime, nowStr);
                taskMapper.update(null, wrapper);
                log.warn("[报警推送] 地址已删除或停用，任务标记失败 id={}, addrId={}", task.getId(), task.getAddrId());
                return;
            }
            AlarmPushHttpSender.SendResult result = httpSender.send(addr.getPushUrl(), addr.getRequestMethod(),
                    addr.getHeaders(), config.getTimeoutMs(), task.getEventId(), task.getPayload());
            nowStr = formatNow(System.currentTimeMillis());
            int retry = task.getRetryCount() == null ? 0 : task.getRetryCount();
            LambdaUpdateWrapper<AlarmPushTask> wrapper = new LambdaUpdateWrapper<>();
            wrapper.eq(AlarmPushTask::getId, task.getId())
                    .eq(AlarmPushTask::getStatus, AlarmPushTask.STATUS_PUSHING)
                    .set(AlarmPushTask::getLastPushTime, nowStr)
                    .set(AlarmPushTask::getLastHttpStatus, result.getHttpStatus() == null ? 0 : result.getHttpStatus())
                    .set(AlarmPushTask::getLastResponse, truncate(detailOf(result), 500))
                    .set(AlarmPushTask::getUpdateTime, nowStr);
            if (result.isSuccess()) {
                wrapper.set(AlarmPushTask::getStatus, AlarmPushTask.STATUS_SUCCESS);
                taskMapper.update(null, wrapper);
                log.debug("[报警推送] 推送成功 id={}, eventId={}", task.getId(), task.getEventId());
                return;
            }
            if (retry < AlarmPushTask.MAX_RETRY) {
                long delay = RETRY_DELAY_MS[retry];
                wrapper.set(AlarmPushTask::getStatus, AlarmPushTask.STATUS_PENDING)
                        .set(AlarmPushTask::getRetryCount, retry + 1)
                        .set(AlarmPushTask::getNextPushTime, System.currentTimeMillis() + delay);
                taskMapper.update(null, wrapper);
                log.warn("[报警推送] 推送失败，{} 秒后重试（第 {}/{} 次重试） id={}, eventId={}, 原因={}",
                        delay / 1000, retry + 1, AlarmPushTask.MAX_RETRY, task.getId(), task.getEventId(),
                        detailOf(result));
            } else {
                wrapper.set(AlarmPushTask::getStatus, AlarmPushTask.STATUS_FAILED);
                taskMapper.update(null, wrapper);
                log.warn("[报警推送] 重试耗尽，标记失败 id={}, eventId={}, 原因={}",
                        task.getId(), task.getEventId(), detailOf(result));
            }
        } catch (Exception e) {
            // 状态停留在推送中，超时后由回收逻辑放回待推送重新执行
            log.error("[报警推送] 推送任务执行异常 id={}", task.getId(), e);
        }
    }

    private String detailOf(AlarmPushHttpSender.SendResult result) {
        if (StringUtils.isNotBlank(result.getError())) {
            return result.getError();
        }
        return result.getResponse() == null ? "" : result.getResponse();
    }

    /** 回收实例崩溃/线程异常导致的长期推送中任务 */
    private void reclaimStuck(long now) {
        long last = lastReclaim.get();
        if (now - last < RECLAIM_INTERVAL_MS) {
            return;
        }
        if (!lastReclaim.compareAndSet(last, now)) {
            return;
        }
        try {
            LambdaUpdateWrapper<AlarmPushTask> wrapper = new LambdaUpdateWrapper<>();
            wrapper.eq(AlarmPushTask::getStatus, AlarmPushTask.STATUS_PUSHING)
                    .lt(AlarmPushTask::getUpdateTime, formatNow(now - STUCK_RECLAIM_MS))
                    .set(AlarmPushTask::getStatus, AlarmPushTask.STATUS_PENDING)
                    .set(AlarmPushTask::getUpdateTime, formatNow(now));
            int rows = taskMapper.update(null, wrapper);
            if (rows > 0) {
                log.warn("[报警推送] 回收超时未完成的推送任务 {} 条", rows);
            }
        } catch (Exception e) {
            log.debug("[报警推送] 回收推送中任务失败: {}", e.getMessage());
        }
    }

    /** 清理过期历史记录（成功/失败超过保留天数） */
    private void cleanupHistory(long now) {
        long last = lastCleanup.get();
        if (now - last < CLEANUP_INTERVAL_MS) {
            return;
        }
        if (!lastCleanup.compareAndSet(last, now)) {
            return;
        }
        try {
            String cutoff = formatNow(now - RETAIN_DAYS * 24L * 3600L * 1000L);
            LambdaQueryWrapper<AlarmPushTask> wrapper = new LambdaQueryWrapper<>();
            wrapper.in(AlarmPushTask::getStatus, AlarmPushTask.STATUS_SUCCESS, AlarmPushTask.STATUS_FAILED)
                    .lt(AlarmPushTask::getCreateTime, cutoff);
            taskMapper.delete(wrapper);
        } catch (Exception e) {
            log.debug("[报警推送] 清理历史推送记录失败: {}", e.getMessage());
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() > maxLength ? value.substring(0, maxLength) : value;
    }

    private String formatNow(long millis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()).format(FORMATTER);
    }

    @PreDestroy
    public void shutdown() {
        triggerExecutor.shutdownNow();
        pushExecutor.shutdownNow();
    }
}
