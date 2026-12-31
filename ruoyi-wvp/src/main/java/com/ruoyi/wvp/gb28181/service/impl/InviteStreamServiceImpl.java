package com.ruoyi.wvp.gb28181.service.impl;

import com.alibaba.fastjson2.JSON;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.ruoyi.wvp.common.*;
import com.ruoyi.wvp.conf.UserSetting;
import com.ruoyi.wvp.gb28181.service.IInviteStreamService;
import com.ruoyi.wvp.mapper.DeviceChannelMapper;
import com.ruoyi.wvp.service.bean.ErrorCallback;
import com.ruoyi.wvp.service.bean.InviteErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import com.ruoyi.media.domain.StreamInfo;
import com.ruoyi.wvp.common.VideoManagerConstants;

@Slf4j
@Service
@DS("master")
public class InviteStreamServiceImpl implements IInviteStreamService {

    /** 点播等待上下文：key = type:channelId[:stream]，保存认领时间和等待回调 */
    private final Map<String, InviteCallbackHolder> inviteCallbackMap = new ConcurrentHashMap<>();

    private static final class InviteCallbackHolder {

        private final long createTime;
        private final InviteSessionType type;
        private final Integer channelId;
        private final String stream;
        private final List<ErrorCallback<StreamInfo>> callbacks = new CopyOnWriteArrayList<>();

        private InviteCallbackHolder(InviteSessionType type, Integer channelId, String stream) {
            this.createTime = System.currentTimeMillis();
            this.type = type;
            this.channelId = channelId;
            this.stream = stream;
        }
    }

    @Autowired
    private RedisTemplate<Object, Object> redisTemplate;

    @Autowired
    private UserSetting userSetting;

    @Autowired
    private DeviceChannelMapper deviceChannelMapper;

    @Override
    public void updateInviteInfo(InviteInfo inviteInfo) {
        if (InviteSessionStatus.ready == inviteInfo.getStatus()) {
            updateInviteInfo(inviteInfo, Long.valueOf(userSetting.getPlayTimeout()) * 2);
        } else {
            updateInviteInfo(inviteInfo, null);
        }
    }

    @Override
    public void setInviteInfoCleanTime(InviteInfo inviteInfo, long keepTimeMs) {
        if (inviteInfo == null || inviteInfo.getType() == null || inviteInfo.getChannelId() == null
                || inviteInfo.getStream() == null || keepTimeMs <= 0) {
            log.warn("[设置Invite保留窗口]，参数不全： {}", JSON.toJSON(inviteInfo));
            return;
        }
        InviteInfo inviteInfoInRedis = getInviteInfo(inviteInfo.getType(), inviteInfo.getChannelId(), inviteInfo.getStream());
        if (inviteInfoInRedis == null) {
            log.warn("[设置Invite保留窗口]，未从缓存中读取到Invite信息： deviceId: {}, channel: {}, stream: {}",
                    inviteInfo.getDeviceId(), inviteInfo.getChannelId(), inviteInfo.getStream());
            return;
        }
        inviteInfoInRedis.setCleanTime(System.currentTimeMillis() + keepTimeMs);
        if (inviteInfoInRedis.getCreateTime() == null) {
            inviteInfoInRedis.setCreateTime(System.currentTimeMillis());
        }
        String key = VideoManagerConstants.INVITE_PREFIX;
        String objectKey = inviteInfoInRedis.getType() +
                ":" + inviteInfoInRedis.getChannelId() +
                ":" + inviteInfoInRedis.getStream();
        redisTemplate.opsForHash().put(key, objectKey, inviteInfoInRedis);
    }

    @Override
    public void updateInviteInfo(InviteInfo inviteInfo, Long time) {
        if (inviteInfo == null || (inviteInfo.getDeviceId() == null || inviteInfo.getChannelId() == null)) {
            log.warn("[更新Invite信息]，参数不全： {}", JSON.toJSON(inviteInfo));
            return;
        }
        InviteInfo inviteInfoForUpdate;

        if (InviteSessionStatus.ready == inviteInfo.getStatus()) {
            if (inviteInfo.getDeviceId() == null || inviteInfo.getChannelId() == null
                    || inviteInfo.getType() == null || inviteInfo.getStream() == null
            ) {
                return;
            }
            inviteInfoForUpdate = inviteInfo;
        } else {
            InviteInfo inviteInfoInRedis = getInviteInfo(inviteInfo.getType(), inviteInfo.getChannelId(), inviteInfo.getStream());
            if (inviteInfoInRedis == null) {
                log.warn("[更新Invite信息]，未从缓存中读取到Invite信息： deviceId: {}, channel: {}, stream: {}",
                        inviteInfo.getDeviceId(), inviteInfo.getChannelId(), inviteInfo.getStream());
                return;
            }
            if (inviteInfo.getStreamInfo() != null) {
                inviteInfoInRedis.setStreamInfo(inviteInfo.getStreamInfo());
            }
            if (inviteInfo.getSsrcInfo() != null) {
                inviteInfoInRedis.setSsrcInfo(inviteInfo.getSsrcInfo());
            }
            if (inviteInfo.getStreamMode() != null) {
                inviteInfoInRedis.setStreamMode(inviteInfo.getStreamMode());
            }
            if (inviteInfo.getReceiveIp() != null) {
                inviteInfoInRedis.setReceiveIp(inviteInfo.getReceiveIp());
            }
            if (inviteInfo.getReceivePort() != null) {
                inviteInfoInRedis.setReceivePort(inviteInfo.getReceivePort());
            }
            if (inviteInfo.getStatus() != null) {
                inviteInfoInRedis.setStatus(inviteInfo.getStatus());
                if (InviteSessionStatus.ok == inviteInfo.getStatus()) {
                    // 已建立的会话由流离开/停止流程回收，避免被定时任务按 ready 超时误删
                    inviteInfoInRedis.setExpirationTime(null);
                }
            }

            inviteInfoForUpdate = inviteInfoInRedis;

        }
        if (inviteInfoForUpdate.getCreateTime() == null) {
            inviteInfoForUpdate.setCreateTime(System.currentTimeMillis());
        }
        String key = VideoManagerConstants.INVITE_PREFIX;
        String objectKey = inviteInfoForUpdate.getType() +
                ":" + inviteInfoForUpdate.getChannelId() +
                ":" + inviteInfoForUpdate.getStream();
        if (time != null && time > 0) {
            inviteInfoForUpdate.setExpirationTime(time);
        }
        redisTemplate.opsForHash().put(key, objectKey, inviteInfoForUpdate);
    }

    @Override
    public InviteInfo updateInviteInfoForStream(InviteInfo inviteInfo, String stream) {

        InviteInfo inviteInfoInDb = getInviteInfo(inviteInfo.getType(), inviteInfo.getChannelId(), inviteInfo.getStream());
        if (inviteInfoInDb == null) {
            return null;
        }
        removeInviteInfo(inviteInfoInDb);
        String key = VideoManagerConstants.INVITE_PREFIX;
        String objectKey = inviteInfo.getType() +
                ":" + inviteInfo.getChannelId() +
                ":" + stream;
        inviteInfoInDb.setStream(stream);
        if (inviteInfoInDb.getSsrcInfo() != null) {
            inviteInfoInDb.getSsrcInfo().setStream(stream);
        }
        if (InviteSessionStatus.ready == inviteInfo.getStatus()) {
            inviteInfoInDb.setExpirationTime((long) (userSetting.getPlayTimeout() * 2));
        }
        if (inviteInfoInDb.getCreateTime() == null) {
            inviteInfoInDb.setCreateTime(System.currentTimeMillis());
        }
        redisTemplate.opsForHash().put(key, objectKey, inviteInfoInDb);
        return inviteInfoInDb;
    }

    @Override
    public InviteInfo getInviteInfo(InviteSessionType type, Integer channelId, String stream) {
        String key = VideoManagerConstants.INVITE_PREFIX;
        if (type != null && channelId != null && stream != null) {
            String objectKey = type + ":" + channelId + ":" + stream;
            try {
                Object value = redisTemplate.opsForHash().get(key, objectKey);
                if (value instanceof InviteInfo) {
                    return (InviteInfo) value;
                }
                if (value != null) {
                    log.warn("[Redis-InviteInfo] 发现脏数据并清理: key={}, value={}", objectKey, value);
                    redisTemplate.opsForHash().delete(key, objectKey);
                }
            } catch (Exception e) {
                log.error("[Redis-InviteInfo] 查询异常: ", e);
            }
            return null;
        }
        String keyPattern = (type != null ? type : "*") +
                ":" + (channelId != null ? channelId : "*") +
                ":" + (stream != null ? stream : "*");
        ScanOptions options = ScanOptions.scanOptions().match(keyPattern).count(20).build();
        try (Cursor<Map.Entry<Object, Object>> cursor = redisTemplate.opsForHash().scan(key, options)) {
            if (cursor.hasNext()) {
                Map.Entry<Object, Object> entry = cursor.next();
                cursor.close();
                if (entry.getValue() instanceof InviteInfo) {
                    return (InviteInfo) entry.getValue();
                } else {
                    log.warn("[Redis-InviteInfo] 发现脏数据并清理: key={}, value={}", entry.getKey(), entry.getValue());
                    redisTemplate.opsForHash().delete(key, entry.getKey());
                }
            }
        } catch (Exception e) {
            log.error("[Redis-InviteInfo] 查询异常: ", e);
        }
        return null;
    }

    @Override
    public List<InviteInfo> getAllInviteInfo() {
        List<InviteInfo> result = new ArrayList<>();
        String key = VideoManagerConstants.INVITE_PREFIX;
        List<Object> values = redisTemplate.opsForHash().values(key);
        if(values.isEmpty()) {
            return result;
        }
        for (Object value : values) {
            result.add((InviteInfo)value);
        }
        return result;
    }

    @Override
    public InviteInfo getInviteInfoByDeviceAndChannel(InviteSessionType type, Integer channelId) {
        return getInviteInfo(type, channelId, null);
    }

    @Override
    public InviteInfo getInviteInfoByStream(InviteSessionType type, String stream) {
        return getInviteInfo(type, null, stream);
    }

    @Override
    public InviteInfo getInviteInfoByStreamPreferPlay(String stream) {
        InviteInfo inviteInfo = getInviteInfo(InviteSessionType.PLAY, null, stream);
        if (inviteInfo != null) {
            return inviteInfo;
        }
        inviteInfo = getInviteInfo(InviteSessionType.PLAYBACK, null, stream);
        if (inviteInfo != null) {
            return inviteInfo;
        }
        return getInviteInfoByStream(null, stream);
    }

    @Override
    public void removeInviteInfo(InviteSessionType type, Integer channelId, String stream) {
        // 这里不清理 inviteCallbackMap，等待认领统一由 call() 和兜底清理释放
        String key = VideoManagerConstants.INVITE_PREFIX;
        if (type == null && channelId == null && stream == null) {
            redisTemplate.delete(key);
            return;
        }
        String keyPattern = (type != null ? type : "*") + ":" + (channelId != null ? channelId : "*") + ":" + (stream != null ? stream : "*");
        ScanOptions options = ScanOptions.scanOptions().match(keyPattern).count(20).build();
        List<Object> objectKeys = new ArrayList<>();
        try (Cursor<Map.Entry<Object, Object>> cursor = redisTemplate.opsForHash().scan(key, options)) {
            while (cursor.hasNext()) {
                objectKeys.add(cursor.next().getKey());
            }
        } catch (Exception e) {
            log.error("[Redis-InviteInfo] 删除异常: ", e);
        }
        if (!objectKeys.isEmpty()) {
            redisTemplate.opsForHash().delete(key, objectKeys.toArray());
        }
    }

    @Override
    public void removeInviteInfoByDeviceAndChannel(InviteSessionType inviteSessionType, Integer channelId) {
        removeInviteInfo(inviteSessionType, channelId, null);
    }

    @Override
    public void removeInviteInfo(InviteInfo inviteInfo) {
        removeInviteInfo(inviteInfo.getType(), inviteInfo.getChannelId(), inviteInfo.getStream());
    }

    @Override
    public void once(InviteSessionType type, Integer channelId, String stream, ErrorCallback<StreamInfo> callback) {
        registerCallback(type, channelId, stream, callback, null);
    }

    @Override
    public boolean onceAndFirst(InviteSessionType type, Integer channelId, String stream, ErrorCallback<StreamInfo> callback) {
        AtomicBoolean first = new AtomicBoolean(false);
        registerCallback(type, channelId, stream, callback, first);
        return first.get();
    }

    /** 通过 compute 原子注册回调，避免回调加到已被移除的列表上 */
    private void registerCallback(InviteSessionType type, Integer channelId, String stream,
                                  ErrorCallback<StreamInfo> callback, AtomicBoolean first) {
        String key = buildKey(type, channelId, stream);
        inviteCallbackMap.compute(key, (k, holder) -> {
            if (holder == null) {
                holder = new InviteCallbackHolder(type, channelId, stream);
                if (first != null) {
                    first.set(true);
                }
            }
            holder.callbacks.add(callback);
            return holder;
        });
    }

    private String buildKey(InviteSessionType type, Integer channelId, String stream) {
        String key = type + ":" + channelId;
        // 如果ssrc未null那么可以实现一个通道只能一次操作，ssrc不为null则可以支持一个通道多次invite
        if (stream != null) {
            key += (":" + stream);
        }
        return key;
    }


    @Override
    public void clearInviteInfo(String deviceId) {
        List<InviteInfo> inviteInfoList = getAllInviteInfo();
        for (InviteInfo inviteInfo : inviteInfoList) {
            if (inviteInfo.getDeviceId().equals(deviceId)) {
                removeInviteInfo(inviteInfo);
            }
        }
    }

    @Override
    public int getStreamInfoCount(String mediaServerId) {
        return getInviteInfoList(mediaServerId).size();
    }

    @Override
    public List<InviteInfo> getInviteInfoList(String mediaServerId) {
        List<InviteInfo> result = new ArrayList<>();
        String key = VideoManagerConstants.INVITE_PREFIX;
        List<Object> values = redisTemplate.opsForHash().values(key);
        if (values.isEmpty()) {
            return result;
        }
        for (Object value : values) {
            if (!(value instanceof InviteInfo)) {
                continue;
            }
            InviteInfo inviteInfo = (InviteInfo) value;
            if (inviteInfo.getChannelId() == null
                    || inviteInfo.getStreamInfo() == null
                    || inviteInfo.getStreamInfo().getMediaServer() == null
                    || inviteInfo.getStreamInfo().getMediaServer().getId() == null
                    || !inviteInfo.getStreamInfo().getMediaServer().getId().equals(mediaServerId)) {
                continue;
            }
            if (InviteSessionType.DOWNLOAD.equals(inviteInfo.getType())
                    && inviteInfo.getStreamInfo().getProgress() == 1) {
                continue;
            }
            result.add(inviteInfo);
        }
        return result;
    }

    @Override
    public void call(InviteSessionType type, Integer channelId, String stream, int code, String msg, StreamInfo data) {
        notifyAndRemove(buildKey(type, channelId, stream), code, msg, data);
    }

    /** 先移除 Holder 再通知，保证 call() 与兜底清理不会重复通知 */
    private void notifyAndRemove(String key, int code, String msg, StreamInfo data) {
        InviteCallbackHolder holder = inviteCallbackMap.remove(key);
        if (holder == null) {
            return;
        }
        notifyCallbacks(key, holder, code, msg, data);
    }

    /** 逐个通知等待回调，单个异常不影响其他等待者 */
    private void notifyCallbacks(String key, InviteCallbackHolder holder, int code, String msg, StreamInfo data) {
        if (holder.callbacks.isEmpty()) {
            return;
        }
        for (ErrorCallback<StreamInfo> callback : holder.callbacks) {
            if (callback == null) {
                continue;
            }
            try {
                callback.run(code, msg, data);
            } catch (Exception e) {
                log.error("[点播回调] 执行异常，已跳过该回调: key={}, code={}", key, code, e);
            }
        }
    }

    /** 兜底清理长时间未结束的点播等待，超过 playTimeout*3 后释放认领并通知等待者 */
    void cleanExpiredInviteCallbacks(long now) {
        if (inviteCallbackMap.isEmpty()) {
            return;
        }
        Integer playTimeout = userSetting.getPlayTimeout();
        long expireTime = (playTimeout == null ? 10000L : playTimeout) * 3L;
        for (Map.Entry<String, InviteCallbackHolder> entry : inviteCallbackMap.entrySet()) {
            InviteCallbackHolder holder = entry.getValue();
            long waited = now - holder.createTime;
            if (waited <= expireTime) {
                continue;
            }
            if (!inviteCallbackMap.remove(entry.getKey(), holder)) {
                continue;
            }
            log.warn("[点播等待超时] 释放长时间未结束的点播请求: type={}, channelId={}, stream={}, 已等待={}ms",
                    holder.type, holder.channelId, holder.stream, waited);
            cleanupStaleInviteState(holder, now);
            notifyCallbacks(entry.getKey(), holder,
                    InviteErrorCode.ERROR_FOR_INVITE_TIMEOUT.getCode(),
                    InviteErrorCode.ERROR_FOR_INVITE_TIMEOUT.getMsg(), null);
        }
    }

    /** 兜底释放认领后回收确认属于旧会话的残留状态 */
    private void cleanupStaleInviteState(InviteCallbackHolder holder, long now) {
        if (holder.channelId == null) {
            return;
        }
        try {
            InviteInfo inviteInfo = getInviteInfo(holder.type, holder.channelId, holder.stream);
            if (inviteInfo == null || inviteInfo.getCreateTime() == null
                    || inviteInfo.getCreateTime() >= now) {
                return;
            }
            removeInviteInfo(holder.type, holder.channelId, holder.stream);
            deviceChannelMapper.stopPlayById(holder.channelId);
            log.info("[点播等待超时] 已回收残留点播状态: type={}, channelId={}, stream={}",
                    holder.type, holder.channelId, holder.stream);
        } catch (Exception e) {
            log.error("[点播等待超时] 回收残留点播状态失败: type={}, channelId={}, stream={}",
                    holder.type, holder.channelId, holder.stream, e);
        }
    }

    @Override
    public InviteInfo getInviteInfoBySSRC(String ssrc) {
        List<InviteInfo> inviteInfoList = getAllInviteInfo();
        if (inviteInfoList.isEmpty()) {
            return null;
        }
        for (InviteInfo inviteInfo : inviteInfoList) {
            if (inviteInfo.getSsrcInfo() != null && ssrc.equals(inviteInfo.getSsrcInfo().getSsrc())) {
                return inviteInfo;
            }
        }
        return null;
    }

    @Override
    public InviteInfo updateInviteInfoForSSRC(InviteInfo inviteInfo, String ssrc) {
        InviteInfo inviteInfoInDb = getInviteInfo(inviteInfo.getType(), inviteInfo.getChannelId(), inviteInfo.getStream());
        if (inviteInfoInDb == null) {
            return null;
        }
        removeInviteInfo(inviteInfoInDb);
        String key = VideoManagerConstants.INVITE_PREFIX;
        String objectKey = inviteInfo.getType() +
                ":" + inviteInfo.getChannelId() +
                ":" + inviteInfo.getStream();
        if (inviteInfoInDb.getSsrcInfo() != null) {
            inviteInfoInDb.getSsrcInfo().setSsrc(ssrc);
        }
        redisTemplate.opsForHash().put(key, objectKey, inviteInfoInDb);
        return inviteInfoInDb;
    }

    @Scheduled(fixedRate = 10000)   //定时检测,清理错误的redis数据,防止因为错误数据导致的点播不可用
    public void execute(){
        // 先做内存认领兜底清理，避免下方 Redis 异常时影响释放卡死的认领
        cleanExpiredInviteCallbacks(System.currentTimeMillis());
        String key = VideoManagerConstants.INVITE_PREFIX;
        if(redisTemplate.opsForHash().size(key) == 0) {
            return;
        }
        List<Object> values = redisTemplate.opsForHash().values(key);
        for (Object value : values) {
            try {
                InviteInfo inviteInfo = (InviteInfo)value;
                if (inviteInfo.getCleanTime() != null) {
                    // 带保留窗口的会话由 cleanTime 决定回收时间
                    cleanInviteInfoByCleanTime(inviteInfo);
                    continue;
                }
                if (inviteInfo.getStreamInfo() != null) {
                    continue;
                }
                if (inviteInfo.getCreateTime() == null || inviteInfo.getExpirationTime() == null) {
                    removeInviteInfo(inviteInfo);
                    continue;
                }
                long time = inviteInfo.getCreateTime() + inviteInfo.getExpirationTime();
                if (System.currentTimeMillis() > time) {
                    removeInviteInfo(inviteInfo);
                }
            } catch (Exception e) {
                log.error("[定时清理Invite] 处理异常，尝试删除该数据: {}", value, e);
                removeInviteInfoByValue(value);
            }
        }
    }

    /** 按保留窗口条件回收条目，仅 createTime 与快照一致时才删除 */
    private void cleanInviteInfoByCleanTime(InviteInfo inviteInfo) {
        Long cleanTime = inviteInfo.getCleanTime();
        if (cleanTime == null || System.currentTimeMillis() <= cleanTime) {
            return;
        }
        InviteInfo current = getInviteInfo(inviteInfo.getType(), inviteInfo.getChannelId(), inviteInfo.getStream());
        if (current == null || !Objects.equals(current.getCreateTime(), inviteInfo.getCreateTime())) {
            return;
        }
        if (current.getCleanTime() == null || System.currentTimeMillis() <= current.getCleanTime()) {
            return;
        }
        removeInviteInfo(current);
        log.info("[定时清理Invite] 回收录像下载会话: type={}, channelId={}, stream={}",
                current.getType(), current.getChannelId(), current.getStream());
    }

    private void removeInviteInfoByValue(Object value) {
        if (value instanceof InviteInfo) {
            removeInviteInfo((InviteInfo) value);
        } else {
            String key = VideoManagerConstants.INVITE_PREFIX;
            redisTemplate.opsForHash().entries(key).forEach((k, v) -> {
                if (v.equals(value)) {
                    redisTemplate.opsForHash().delete(key, k);
                }
            });
        }
    }

    @Override
    public boolean isStaleStreamDeparture(InviteInfo inviteInfo, Long streamCreateStamp) {
        if (inviteInfo == null || inviteInfo.getCreateTime() == null || streamCreateStamp == null || streamCreateStamp <= 0) {
            return false;
        }
        long streamCreateMs = streamCreateStamp * 1000L;
        // 偏差超过 24 小时视为异常数据，不做判断
        if (Math.abs(streamCreateMs - System.currentTimeMillis()) > 24 * 3600 * 1000L) {
            return false;
        }
        // 流创建时间比当前会话早 2 秒以上，说明注销事件属于旧会话
        return inviteInfo.getCreateTime() - streamCreateMs > 2000L;
    }
}
