package com.ruoyi.wvp.gb28181.task.deviceStatus;

import com.ruoyi.wvp.conf.UserSetting;
import com.ruoyi.wvp.gb28181.event.EventPublisher;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** 设备在线状态过期管理（Redis ZSet，到期发布离线事件） */
@Slf4j
@Component
public class DeviceStatusManager {

    @Autowired
    private RedisTemplate<Object, Object> redisTemplate;

    @Autowired
    private UserSetting userSetting;

    @Autowired
    private EventPublisher eventPublisher;

    private final String prefix = "VMP_DEVICE_EXPIRES";

    public String redisKey() {
        return String.format("%s_%s", prefix, userSetting.getServerId());
    }

    /** 状态过期检查，每秒检查一次，系统启动10秒后开始检查 */
    @Scheduled(fixedDelay = 1, initialDelay = 10, timeUnit = TimeUnit.SECONDS)
    public void expirationCheck() {
        Set<String> deviceIds = new HashSet<>();
        try {
            long now = System.currentTimeMillis();
            Set<Object> expiredIds = redisTemplate.opsForZSet().rangeByScore(redisKey(), 0, now);
            if (expiredIds == null || expiredIds.isEmpty()) {
                return;
            }
            for (Object id : expiredIds) {
                if (id == null) {
                    continue;
                }
                // 移除成功才视为本次到期，避免重复发布离线事件
                Long removed = redisTemplate.opsForZSet().remove(redisKey(), id);
                if (removed != null && removed > 0) {
                    deviceIds.add(id.toString());
                }
            }
        } catch (Exception e) {
            log.warn("[设备状态] 过期检查异常: {}", e.getMessage());
            return;
        }
        if (!deviceIds.isEmpty()) {
            eventPublisher.deviceOfflineEventPublish(deviceIds);
        }
    }

    public void add(String deviceId, long expireTime) {
        redisTemplate.opsForZSet().add(redisKey(), deviceId, expireTime);
    }

    public void remove(String deviceId) {
        redisTemplate.opsForZSet().remove(redisKey(), deviceId);
    }

    public boolean contains(String deviceId) {
        if (deviceId == null || deviceId.isEmpty()) {
            return false;
        }
        return redisTemplate.opsForZSet().score(redisKey(), deviceId) != null;
    }

    public void clear() {
        redisTemplate.delete(redisKey());
    }

    public Set<String> getAll() {
        Set<Object> values = redisTemplate.opsForZSet().rangeByScore(redisKey(), 0, Long.MAX_VALUE);
        Set<String> result = new HashSet<>();
        if (values != null) {
            for (Object value : values) {
                if (value != null) {
                    result.add(value.toString());
                }
            }
        }
        return result;
    }
}
