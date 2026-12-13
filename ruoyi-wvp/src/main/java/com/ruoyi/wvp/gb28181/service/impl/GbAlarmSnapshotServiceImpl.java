package com.ruoyi.wvp.gb28181.service.impl;

import com.ruoyi.alarms.mapper.AlarmRecordMapper;
import com.ruoyi.common.config.RuoYiConfig;
import com.ruoyi.common.constant.Constants;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.media.domain.MediaInfo;
import com.ruoyi.media.domain.MediaServer;
import com.ruoyi.media.domain.StreamInfo;
import com.ruoyi.wvp.common.InviteInfo;
import com.ruoyi.wvp.common.InviteSessionType;
import com.ruoyi.wvp.common.SnapImageUtils;
import com.ruoyi.wvp.common.SnapTarget;
import com.ruoyi.wvp.conf.GbAlarmSnapshotProperties;
import com.ruoyi.wvp.conf.UserSetting;
import com.ruoyi.wvp.gb28181.bean.Device;
import com.ruoyi.wvp.gb28181.bean.DeviceAlarm;
import com.ruoyi.wvp.gb28181.bean.DeviceChannel;
import com.ruoyi.wvp.gb28181.bean.RecordInfo;
import com.ruoyi.wvp.gb28181.bean.RecordItem;
import com.ruoyi.wvp.gb28181.service.IDeviceChannelService;
import com.ruoyi.wvp.gb28181.service.IDeviceService;
import com.ruoyi.wvp.gb28181.service.IGbAlarmSnapshotService;
import com.ruoyi.wvp.gb28181.service.IInviteStreamService;
import com.ruoyi.wvp.gb28181.service.IPlayService;
import com.ruoyi.wvp.gb28181.transmit.callback.DeferredResultHolder;
import com.ruoyi.wvp.gb28181.transmit.callback.RequestMessage;
import com.ruoyi.wvp.gb28181.transmit.cmd.ISIPCommander;
import com.ruoyi.wvp.media.service.IMediaServerService;
import com.ruoyi.wvp.service.bean.InviteErrorCode;
import com.ruoyi.wvp.utils.DateUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.async.DeferredResult;

import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 国标报警联动抓图实现。
 * <p>
 * 取图策略按优先级三级降级，任一级拿到图即返回：
 * <ol>
 *   <li><b>实时流</b>：通道当前存在点播会话且媒体节点已出帧 —— 直接对实时流截图，最快且不产生额外信令；</li>
 *   <li><b>设备录像</b>：查设备在报警时刻前后的录像，命中则发起回放（PLAYBACK）开流，出帧后截图；</li>
 *   <li><b>实时点播</b>：以上都没有，才发起实时点播（PLAY）开流截图。</li>
 * </ol>
 * 后两级为抓图临时开的流，默认截完即停，避免白占带宽和 RTP 端口。
 * <p>
 * 与报警入库的关系：图片地址在入库前就生成好并随报警一起落库（{@link #prepareTarget}），
 * 抓图只把文件写到这个地址对应的位置。抓到图数据库不用改，抓不到就把地址清空，
 * 所以报警列表既不受抓图耗时影响，也不会出现「有地址没文件」的死链。
 *
 * @author ruoyi
 */
@Slf4j
@Service
public class GbAlarmSnapshotServiceImpl implements IGbAlarmSnapshotService {

    /** 国标媒体流统一 app */
    private static final String APP = "rtp";

    private static final DateTimeFormatter TIME_FORMATTER = DateUtil.formatter;

    /** 节流表上限，超过直接清空，避免长期运行无限增长 */
    private static final int THROTTLE_MAX_SIZE = 4096;

    @Autowired
    private GbAlarmSnapshotProperties properties;

    @Autowired
    private UserSetting userSetting;

    @Autowired
    private IDeviceService deviceService;

    @Autowired
    private IDeviceChannelService deviceChannelService;

    @Autowired
    private IInviteStreamService inviteStreamService;

    @Autowired
    private IPlayService playService;

    @Autowired
    private IMediaServerService mediaServerService;

    @Autowired
    private ISIPCommander sipCommander;

    @Autowired
    private DeferredResultHolder deferredResultHolder;

    @Autowired
    private AlarmRecordMapper alarmRecordMapper;

    @Autowired
    @Qualifier("gbAlarmSnapshotExecutor")
    private ThreadPoolTaskExecutor snapshotExecutor;

    /** 设备#通道 → 上次抓图时间戳，用于报警风暴节流 */
    private final Map<String, Long> lastCaptureAt = new ConcurrentHashMap<>(64);

    @Override
    public SnapTarget prepareTarget(DeviceAlarm alarm) {
        if (!properties.isEnabled() || alarm == null) {
            return null;
        }
        if (StringUtils.isBlank(alarm.getDeviceId()) || StringUtils.isBlank(alarm.getChannelId())) {
            // 缺设备号或通道号时连文件名都定不下来，按无图入库
            return null;
        }
        String deviceId = alarm.getDeviceId().trim();
        String channelCode = alarm.getChannelId().trim();
        String subDir = normalizeSubDir(properties.getSubDir());
        String fileName = "alarm_" + channelCode + "_" + System.currentTimeMillis()
                + "_" + (int) (Math.random() * 900 + 100) + ".jpg";
        return new SnapTarget(RuoYiConfig.getProfile() + subDir + deviceId, fileName,
                buildImageUrl(subDir + deviceId + "/" + fileName));
    }

    @Override
    public void captureAsync(DeviceAlarm alarm, SnapTarget target) {
        if (target == null || alarm == null || StringUtils.isBlank(alarm.getDeviceId())) {
            return;
        }
        try {
            snapshotExecutor.execute(() -> captureQuietly(alarm, target));
        } catch (Exception e) {
            // 队列满（DiscardPolicy 不会抛，这里兜住 RejectedExecutionException 等意外）
            log.warn("[国标报警抓图] 提交任务失败，清空预生成地址 deviceId={}", alarm.getDeviceId(), e);
            clearImageUrl(target);
        }
    }

    /** 抓图主流程，任何异常都在这里终止，不影响报警入库；没出图一律清空预生成地址 */
    private void captureQuietly(DeviceAlarm alarm, SnapTarget target) {
        long begin = System.currentTimeMillis();
        boolean captured = false;
        try {
            Device device = deviceService.getDeviceByDeviceId(alarm.getDeviceId());
            if (device == null) {
                log.debug("[国标报警抓图] 设备不存在，跳过 deviceId={}", alarm.getDeviceId());
                return;
            }
            String channelCode = StringUtils.isBlank(alarm.getChannelId())
                    ? null : alarm.getChannelId().trim();
            if (channelCode == null) {
                log.debug("[国标报警抓图] 报警未带通道，跳过 deviceId={}", alarm.getDeviceId());
                return;
            }
            DeviceChannel channel = deviceChannelService.getOne(device.getDeviceId(), channelCode);
            if (channel == null && channelCode.equals(device.getDeviceId())) {
                // 设备级报警：DeviceID 报的是设备编号而不是通道编号，退化为该设备首个通道
                channel = firstChannelOf(device.getDeviceId());
            }
            if (channel == null) {
                log.debug("[国标报警抓图] 通道不存在，跳过 deviceId={}, channelId={}",
                        device.getDeviceId(), channelCode);
                return;
            }
            // 通道确定后统一用国标通道号为基准，后续节流键、文件名都按它走
            channelCode = channel.getDeviceId();
            if (!acquirePermit(device.getDeviceId(), channelCode)) {
                log.debug("[国标报警抓图] 命中节流，跳过 deviceId={}, channelId={}",
                        device.getDeviceId(), channelCode);
                return;
            }

            String imageUrl = captureByLiveStream(device, channel, target);
            String source = "实时流";
            if (imageUrl == null) {
                imageUrl = captureByDeviceRecord(device, channel, alarm, target);
                source = "设备录像";
            }
            if (imageUrl == null) {
                imageUrl = captureByInvite(device, channel, target);
                source = "实时点播";
            }
            if (imageUrl == null) {
                log.info("[国标报警抓图] 三级取图均失败，清空预生成地址 deviceId={}, channelId={}, 耗时={}ms",
                        device.getDeviceId(), channelCode, System.currentTimeMillis() - begin);
                return;
            }
            captured = true;
            log.info("[国标报警抓图] 取图成功，来源={}，deviceId={}, channelId={}, 耗时={}ms, url={}",
                    source, device.getDeviceId(), channelCode, System.currentTimeMillis() - begin, imageUrl);
        } catch (Throwable e) {
            log.warn("[国标报警抓图] 异常终止 deviceId={}, channelId={}",
                    alarm.getDeviceId(), alarm.getChannelId(), e);
        } finally {
            // 没出图就把入库时写进去的地址清掉，否则前端会拿到一个指向空文件的死链
            if (!captured) {
                clearImageUrl(target);
            }
        }
    }

    // ------------------------------------------------------------------ 一级：实时流

    /**
     * 通道当前有实时点播流时，直接对已有流截图。
     * 这一级只读不改：不新开流，也不会停掉别人的流。
     */
    private String captureByLiveStream(Device device, DeviceChannel channel, SnapTarget target) {
        try {
            InviteInfo inviteInfo = inviteStreamService
                    .getInviteInfoByDeviceAndChannel(InviteSessionType.PLAY, channel.getId());
            if (inviteInfo == null || inviteInfo.getStreamInfo() == null) {
                return null;
            }
            StreamInfo streamInfo = inviteInfo.getStreamInfo();
            MediaServer mediaServer = streamInfo.getMediaServer();
            String stream = streamInfo.getStream();
            if (mediaServer == null || StringUtils.isBlank(stream)) {
                return null;
            }
            if (!Boolean.TRUE.equals(mediaServerService.isStreamReady(mediaServer, APP, stream))) {
                log.debug("[国标报警抓图] 实时流已过期，跳过 deviceId={}, channelId={}, stream={}",
                        device.getDeviceId(), channel.getDeviceId(), stream);
                return null;
            }
            return snapToProfile(mediaServer, stream, target);
        } catch (Exception e) {
            log.debug("[国标报警抓图] 实时流截图异常 deviceId={}, channelId={}",
                    device.getDeviceId(), channel.getDeviceId(), e);
            return null;
        }
    }

    // ------------------------------------------------------------------ 二级：设备录像开回放流

    /**
     * 查设备录像，命中则发起回放开流后截图。
     * 设备录像查询走 SIP，通常要几秒，超时按“无录像”降级到实时点播。
     */
    private String captureByDeviceRecord(Device device, DeviceChannel channel, DeviceAlarm alarm, SnapTarget target) {
        if (!properties.isRecordCheckEnabled()) {
            return null;
        }
        LocalDateTime alarmTime = parseAlarmTime(alarm.getAlarmTime());
        if (alarmTime == null) {
            return null;
        }
        int lookback = Math.max(properties.getRecordLookbackSeconds(), 0);
        String queryStart = TIME_FORMATTER.format(alarmTime.minusSeconds(lookback));
        // 查询窗口右边界给一点余量，避免报警时间与设备时钟存在几秒偏差时漏查
        String queryEnd = TIME_FORMATTER.format(alarmTime.plusSeconds(lookback));

        List<RecordItem> itemList = queryDeviceRecords(device, channel, queryStart, queryEnd);
        if (itemList.isEmpty()) {
            log.debug("[国标报警抓图] 未查到设备录像 deviceId={}, channelId={}",
                    device.getDeviceId(), channel.getDeviceId());
            return null;
        }
        String[] range = pickPlaybackRange(itemList, alarmTime);
        if (range == null) {
            log.debug("[国标报警抓图] 录像不在回溯窗口内 deviceId={}, channelId={}",
                    device.getDeviceId(), channel.getDeviceId());
            return null;
        }
        log.info("[国标报警抓图] 命中设备录像，开回放流截图 deviceId={}, channelId={}, 回放区间={} ~ {}",
                device.getDeviceId(), channel.getDeviceId(), range[0], range[1]);
        return playbackAndSnap(device, channel, range[0], range[1], target);
    }

    /** 发起回放并等待出帧截图，截完按配置停流 */
    private String playbackAndSnap(Device device, DeviceChannel channel, String startTime, String endTime,
                                   SnapTarget target) {
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<StreamInfo> holder = new AtomicReference<>();
        try {
            playService.playBack(device, channel, startTime, endTime, (code, msg, data) -> {
                if (code == InviteErrorCode.SUCCESS.getCode() && data != null) {
                    holder.set(data);
                }
                latch.countDown();
            });
            if (!latch.await(inviteWaitMillis(), TimeUnit.MILLISECONDS)) {
                log.warn("[国标报警抓图] 回放超时 deviceId={}, channelId={}",
                        device.getDeviceId(), channel.getDeviceId());
                return null;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.warn("[国标报警抓图] 回放发起失败 deviceId={}, channelId={}",
                    device.getDeviceId(), channel.getDeviceId(), e);
            return null;
        }

        StreamInfo streamInfo = holder.get();
        if (streamInfo == null) {
            return null;
        }
        String imageUrl = null;
        try {
            if (waitStreamReady(streamInfo.getMediaServer(), streamInfo.getStream())) {
                imageUrl = snapToProfile(streamInfo.getMediaServer(), streamInfo.getStream(), target);
            } else {
                log.warn("[国标报警抓图] 回放流未出帧 deviceId={}, channelId={}, stream={}",
                        device.getDeviceId(), channel.getDeviceId(), streamInfo.getStream());
            }
        } finally {
            if (properties.isStopStreamAfterSnap()) {
                stopQuietly(InviteSessionType.PLAYBACK, device, channel, streamInfo.getStream());
            }
        }
        return imageUrl;
    }

    /**
     * 从录像列表里挑出要回放的时间区间。
     * <p>
     * 起点固定为“报警时刻 + recordDelaySeconds”（默认 1 秒），往后只取 recordClipSeconds（默认 5 秒），
     * 即默认回放 [报警+1s, 报警+6s]，这样截到的画面落在这场报警真正开始动作之后。
     * <p>
     * 优先用覆盖抓图基准点（或报警时刻）的那一段；都没有则退而取回溯窗口内最晚的一段尾部，
     * 应对“报警时录像还在写、尚未封段”的情况。
     *
     * @return {开始时间, 结束时间}，无法定位返回 null
     */
    private String[] pickPlaybackRange(List<RecordItem> itemList, LocalDateTime alarmTime) {
        int delay = Math.max(properties.getRecordDelaySeconds(), 0);
        int clip = Math.max(properties.getRecordClipSeconds(), 1);
        LocalDateTime earliest = alarmTime.minusSeconds(Math.max(properties.getRecordLookbackSeconds(), 0));
        // 抓图基准点：报警时刻往后延迟 delay 秒，等设备侧动作真正发生后再抓帧
        LocalDateTime snapPoint = alarmTime.plusSeconds(delay);

        LocalDateTime coverStart = null;
        LocalDateTime coverEnd = null;
        LocalDateTime latestStart = null;
        LocalDateTime latestEnd = null;
        for (RecordItem item : itemList) {
            if (item == null) {
                continue;
            }
            LocalDateTime start = parseTime(item.getStartTime());
            LocalDateTime end = parseTime(item.getEndTime());
            if (start == null || end == null || !end.isAfter(start)) {
                continue;
            }
            boolean coversAlarm = !start.isAfter(alarmTime) && !end.isBefore(alarmTime);
            boolean coversSnap = !start.isAfter(snapPoint) && !end.isBefore(snapPoint);
            if (coversAlarm || coversSnap) {
                coverStart = start;
                coverEnd = end;
                break;
            }
            if (!end.isBefore(earliest) && (latestEnd == null || end.isAfter(latestEnd))) {
                latestStart = start;
                latestEnd = end;
            }
        }

        LocalDateTime start;
        LocalDateTime end;
        if (coverStart != null) {
            start = snapPoint.isAfter(coverStart) ? snapPoint : coverStart;
            if (!start.isBefore(coverEnd)) {
                // 报警刚发生录像就结束（基准点已越过段尾），退化为该段最后 clip 秒
                start = coverEnd.minusSeconds(clip);
                if (start.isBefore(coverStart)) {
                    start = coverStart;
                }
            }
            end = start.plusSeconds(clip);
            if (end.isAfter(coverEnd)) {
                end = coverEnd;
            }
        } else if (latestStart != null) {
            // 报警时刻不在任何一段录像内（可能还没封段），取窗口内最晚一段的尾部
            end = latestEnd;
            LocalDateTime candidate = end.minusSeconds(clip);
            start = latestStart.isAfter(candidate) ? latestStart : candidate;
        } else {
            return null;
        }
        if (!end.isAfter(start)) {
            return null;
        }
        return new String[]{TIME_FORMATTER.format(start), TIME_FORMATTER.format(end)};
    }

    /**
     * 通过 SIP RecordInfo 查询设备录像。
     * <p>
     * 结果由 {@code RecordInfoResponseMessageHandler} 经 DeferredResultHolder 回投，
     * 这里用 CountDownLatch 把异步结果转成同步等待，超时后主动清理 holder 条目。
     */
    private List<RecordItem> queryDeviceRecords(Device device, DeviceChannel channel,
                                                String startTime, String endTime) {
        int sn = (int) ((Math.random() * 9 + 1) * 100000);
        String key = DeferredResultHolder.CALLBACK_CMD_RECORDINFO + device.getDeviceId() + sn;
        String id = UUID.randomUUID().toString();
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<RecordInfo> holder = new AtomicReference<>();
        DeferredResult<Object> deferredResult = new DeferredResult<>(
                (long) properties.getRecordQueryTimeoutMs() + 2000L);
        deferredResult.setResultHandler(result -> {
            if (result instanceof RecordInfo) {
                holder.set((RecordInfo) result);
            }
            latch.countDown();
        });
        deferredResultHolder.put(key, id, deferredResult);

        try {
            sipCommander.recordInfoQuery(device, channel.getDeviceId(), startTime, endTime, sn,
                    null, null, null, eventResult -> log.warn(
                            "[国标报警抓图] 录像查询信令失败 deviceId={}, channelId={}, status={}",
                            device.getDeviceId(), channel.getDeviceId(), eventResult.statusCode));
            if (!latch.await(properties.getRecordQueryTimeoutMs(), TimeUnit.MILLISECONDS)) {
                log.debug("[国标报警抓图] 录像查询超时 deviceId={}, channelId={}",
                        device.getDeviceId(), channel.getDeviceId());
                return Collections.emptyList();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Collections.emptyList();
        } catch (Exception e) {
            log.warn("[国标报警抓图] 录像查询异常 deviceId={}, channelId={}",
                    device.getDeviceId(), channel.getDeviceId(), e);
            return Collections.emptyList();
        } finally {
            // 超时路径不会有人来释放，这里主动清掉，避免 holder 里残留
            releaseRecordQuery(key, id);
        }

        RecordInfo recordInfo = holder.get();
        if (recordInfo == null || recordInfo.getRecordList() == null) {
            return Collections.emptyList();
        }
        return new ArrayList<>(recordInfo.getRecordList());
    }

    /** 释放录像查询占位：正常返回时 holder 已自行清理，仅超时路径需要这里兜底 */
    private void releaseRecordQuery(String key, String id) {
        try {
            if (deferredResultHolder.exist(key, id)) {
                RequestMessage msg = new RequestMessage();
                msg.setKey(key);
                msg.setId(id);
                deferredResultHolder.invokeResult(msg);
            }
        } catch (Exception e) {
            log.debug("[国标报警抓图] 释放录像查询占位失败 key={}", key, e);
        }
    }

    // ------------------------------------------------------------------ 三级：实时点播开流

    /** 兜底：发起实时点播开流，出帧后截图，截完按配置停流 */
    private String captureByInvite(Device device, DeviceChannel channel, SnapTarget target) {
        // 点播前再确认一次：前面的录像查询耗时期间，可能已经有人打开了实时流
        String existUrl = captureByLiveStream(device, channel, target);
        if (existUrl != null) {
            return existUrl;
        }
        MediaServer mediaServer = playService.getNewMediaServerItem(device);
        if (mediaServer == null) {
            log.warn("[国标报警抓图] 未找到可用媒体节点 deviceId={}", device.getDeviceId());
            return null;
        }

        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<StreamInfo> holder = new AtomicReference<>();
        try {
            playService.play(mediaServer, device.getDeviceId(), channel.getDeviceId(), null,
                    (code, msg, data) -> {
                        if (code == InviteErrorCode.SUCCESS.getCode() && data != null) {
                            holder.set(data);
                        }
                        latch.countDown();
                    });
            if (!latch.await(inviteWaitMillis(), TimeUnit.MILLISECONDS)) {
                log.warn("[国标报警抓图] 点播超时 deviceId={}, channelId={}",
                        device.getDeviceId(), channel.getDeviceId());
                return null;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.warn("[国标报警抓图] 点播发起失败 deviceId={}, channelId={}",
                    device.getDeviceId(), channel.getDeviceId(), e);
            return null;
        }

        StreamInfo streamInfo = holder.get();
        String stream = streamInfo != null && StringUtils.isNotBlank(streamInfo.getStream())
                ? streamInfo.getStream() : buildPlayStreamId(device, channel);
        MediaServer inUse = streamInfo != null && streamInfo.getMediaServer() != null
                ? streamInfo.getMediaServer() : mediaServer;
        String imageUrl = null;
        try {
            if (waitStreamReady(inUse, stream)) {
                imageUrl = snapToProfile(inUse, stream, target);
            } else {
                log.warn("[国标报警抓图] 点播流未出帧 deviceId={}, channelId={}, stream={}",
                        device.getDeviceId(), channel.getDeviceId(), stream);
            }
        } finally {
            if (properties.isStopStreamAfterSnap()) {
                stopQuietly(InviteSessionType.PLAY, device, channel, stream);
            }
        }
        return imageUrl;
    }

    // ------------------------------------------------------------------ 通用能力

    /** 过期快照清理：每天凌晨 3:30 扫描抓图目录，按文件修改时间删除超保留期的图片 */
    @Scheduled(cron = "0 30 3 * * ?")
    public void cleanExpiredSnapshots() {
        int keepDays = properties.getKeepDays();
        if (keepDays <= 0) {
            return;
        }
        String absoluteDir = RuoYiConfig.getProfile() + normalizeSubDir(properties.getSubDir());
        File root = new File(absoluteDir);
        if (!root.exists() || !root.isDirectory()) {
            return;
        }
        long expireBefore = System.currentTimeMillis() - keepDays * 24L * 3600L * 1000L;
        int[] counter = new int[2];
        cleanDirectory(root, expireBefore, counter);
        if (counter[0] > 0 || counter[1] > 0) {
            log.info("[国标报警抓图] 过期快照清理完成，保留天数={}，删除={}，失败={}",
                    keepDays, counter[0], counter[1]);
        }
    }

    private void cleanDirectory(File dir, long expireBefore, int[] counter) {
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (file.isDirectory()) {
                cleanDirectory(file, expireBefore, counter);
                continue;
            }
            if (file.lastModified() >= expireBefore) {
                continue;
            }
            if (file.delete()) {
                counter[0]++;
            } else {
                counter[1]++;
                log.warn("[国标报警抓图] 删除过期快照失败 path={}", file.getAbsolutePath());
            }
        }
    }

    /** 取设备下第一个通道，用于设备级报警的兜底取图 */
    private DeviceChannel firstChannelOf(String deviceId) {
        try {
            List<DeviceChannel> channelList = deviceChannelService.queryChaneListByDeviceId(deviceId);
            if (channelList == null || channelList.isEmpty()) {
                return null;
            }
            return channelList.get(0);
        } catch (Exception e) {
            log.debug("[国标报警抓图] 查询设备通道失败 deviceId={}", deviceId, e);
            return null;
        }
    }

    /** 轮询等待媒体节点出帧 */
    /**
     * 等流里真正有可解码的视频帧。
     * <p>
     * 不能用 {@code isStreamReady}：它只判断 getMediaInfo 能返回对象，也就是「流已注册」。
     * 而 ZLM 的 getSnap 取的是内存 ring 里的帧，刚开流、I 帧还没到时 ring 是空的，
     * ZLM 不会等待，直接返回内置 logo 默认图（HTTP 200）。
     */
    private boolean waitStreamReady(MediaServer mediaServer, String stream) {
        if (mediaServer == null || StringUtils.isBlank(stream)) {
            return false;
        }
        long deadline = System.currentTimeMillis() + Math.max(properties.getStreamReadyTimeoutMs(), 1000);
        long interval = Math.max(properties.getStreamReadyIntervalMs(), 100);
        while (System.currentTimeMillis() < deadline) {
            try {
                MediaInfo mediaInfo = mediaServerService.getMediaInfo(mediaServer, APP, stream);
                // videoCodec 有值说明已解析出视频轨道，此时 ring 里才有可截的帧
                if (mediaInfo != null && StringUtils.isNotBlank(mediaInfo.getVideoCodec())) {
                    log.debug("[国标报警抓图] 流已出视频帧 stream={}, codec={}, {}x{}, alive={}s",
                            stream, mediaInfo.getVideoCodec(), mediaInfo.getWidth(),
                            mediaInfo.getHeight(), mediaInfo.getAliveSecond());
                    return true;
                }
                Thread.sleep(interval);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    /**
     * 请求 ZLM 截图并写到入库时预生成的位置，成功返回库里已经存着的图片地址。
     * <p>
     * 关键点：ZLM 截不到画面时<strong>不会报错，也不会等待</strong>，直接返回 HTTP 200 + 内置 logo 图
     * （PNG，47255 字节）。所以「流里还没 I 帧」和「地址不通」在 ZLM 那侧表现完全一样，
     * 只能靠轮询把两种情况分开：只要还返回默认图，说明地址通、流也在，只是帧没到，继续等；
     * 只有连图片都拿不到（JSON/空文件）才说明这个地址不通，换下一个候选。
     * 刚开流时设备通常要 1~3 秒才推出首个 I 帧，轮询窗口必须覆盖，否则就是「有图但图是 logo」。
     */
    private String snapToProfile(MediaServer mediaServer, String stream, SnapTarget target) {
        File dir = new File(target.getAbsoluteDir());
        if (!dir.exists() && !dir.mkdirs()) {
            log.warn("[国标报警抓图] 截图目录创建失败 {}", target.getAbsoluteDir());
            return null;
        }
        File file = new File(dir, target.getFileName());
        int timeoutSec = Math.max(properties.getSnapTimeoutSec(), 5);
        List<String> streamUrls = new ArrayList<>(buildStreamUrls(mediaServer, stream));
        if (streamUrls.isEmpty()) {
            log.warn("[国标报警抓图] 媒体节点未配置 RTSP/HTTP 端口，无法截图 mediaServer={}", mediaServer.getId());
            return null;
        }
        // 设备从开流到推出首个 I 帧常要 1~3 秒，轮询窗口按 10 轮 × 600ms 留足；
        // 但单次 getSnap 可能被 ZLM 等满 timeout_sec（拉不到流时），所以另加总时长预算兜底
        int maxAttempts = 10;
        long deadline = System.currentTimeMillis() + 15000L;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (System.currentTimeMillis() > deadline) {
                log.debug("[国标报警抓图] 已达总时长预算，放弃轮询 stream={}", stream);
                break;
            }
            // 首次给足等待（流不存在时 ZLM 会自己拉流，timeout_sec 才生效）；重试压短，靠轮询覆盖出帧
            int attemptTimeout = attempt == 1 ? timeoutSec : Math.min(timeoutSec, 3);
            // 本轮是否已命中流：拿到默认图就说明地址通、流在，只是没帧，不必再试别的地址
            boolean hitStream = false;
            for (String streamUrl : streamUrls) {
                SnapImageUtils.deleteQuietly(file);
                try {
                    mediaServerService.getSnap(mediaServer, streamUrl, attemptTimeout, 1,
                            target.getAbsoluteDir(), target.getFileName());
                } catch (Exception e) {
                    log.warn("[国标报警抓图] 截图请求异常 url={}, file={}", streamUrl, target.getFileName(), e);
                    continue;
                }
                if (!file.exists() || file.length() <= 0) {
                    // 连图片都没返回（ZLM 报错或参数不认），换下一个候选地址
                    continue;
                }
                hitStream = true;
                if (!SnapImageUtils.isDefaultSnap(file)) {
                    if (attempt > 1) {
                        log.info("[国标报警抓图] 第 {} 轮取到真实画面 stream={}", attempt, stream);
                    }
                    return target.getUrl();
                }
                break;
            }
            if (attempt < maxAttempts) {
                sleepQuietly(hitStream ? 600L : 200L);
            }
        }
        SnapImageUtils.deleteQuietly(file);
        // 失败时把流的真实状态打出来：能区分「流没数据」和「有数据但 ZLM 解不出图」
        // （H265 通道在部分 ZLM 版本上 getSnap 会一直返回默认图，bytesSpeed 正常即为此类）
        MediaInfo diag = mediaServerService.getMediaInfo(mediaServer, APP, stream);
        if (diag == null) {
            log.warn("[国标报警抓图] 未取到真实画面，流已不存在 stream={}, file={}",
                    stream, target.getFileName());
        } else {
            log.warn("[国标报警抓图] 未取到真实画面 stream={}, codec={}, {}x{}, alive={}s, bytesSpeed={}, file={}",
                    stream, diag.getVideoCodec(), diag.getWidth(), diag.getHeight(),
                    diag.getAliveSecond(), diag.getBytesSpeed(), target.getFileName());
        }
        return null;
    }

    /** 重试间隔，被打断就结束等待 */
    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * ZLM 截图用的流地址候选，按官方 WVP 的做法拼装（RTSP 优先，未开 RTSP 端口时退回 HTTP）。
     * <p>
     * 但有一处必须和官方不同：主机不能用 127.0.0.1。这个地址是<strong>ZLM 自己去拉</strong>的，
     * 不是本服务去拉；ZLM 一旦跑在 Docker 容器里，容器内的 127.0.0.1 就不是宿主机，
     * 拉流必然失败，而 ZLM 拉不到流时不报错，直接回吐内置 logo 默认图（HTTP 200 + PNG）。
     * 这里统一用媒体节点的对外 IP，并且把 RTSP / HTTP-FLV 两个地址都作为候选，
     * 避免某个端口在容器场景下被映射成别的宿主端口而失效。
     */
    private List<String> buildStreamUrls(MediaServer mediaServer, String stream) {
        String host = StringUtils.isNotBlank(mediaServer.getIp()) ? mediaServer.getIp().trim() : "127.0.0.1";
        List<String> urls = new ArrayList<>(2);
        if (mediaServer.getRtspPort() != 0) {
            urls.add(String.format("rtsp://%s:%s/%s/%s", host, mediaServer.getRtspPort(), APP, stream));
        }
        if (mediaServer.getHttpPort() != 0) {
            urls.add(String.format("http://%s:%s/%s/%s.live.flv", host, mediaServer.getHttpPort(), APP, stream));
        }
        return urls;
    }

    /** 图片地址：配了域名用绝对地址，否则给 /profile 开头的相对地址由前端补前缀 */
    private String buildImageUrl(String relativePath) {
        String domain = properties.getFileDomain();
        StringBuilder sb = new StringBuilder();
        if (StringUtils.isNotBlank(domain)) {
            sb.append(domain.trim());
            while (sb.length() > 0 && sb.charAt(sb.length() - 1) == '/') {
                sb.setLength(sb.length() - 1);
            }
        }
        return sb.append(Constants.RESOURCE_PREFIX).append(relativePath).toString();
    }

    /** 目录统一成 /a/b/ 形式，兼容配置里漏写前后斜杠 */
    private String normalizeSubDir(String subDir) {
        String value = StringUtils.isBlank(subDir) ? "/gb28181/alarm_snapshot/" : subDir.trim();
        if (value.charAt(0) != '/') {
            value = "/" + value;
        }
        if (value.charAt(value.length() - 1) != '/') {
            value = value + "/";
        }
        return value;
    }

    /** 点播流的 streamId 规则：设备编号_通道编号 */
    private String buildPlayStreamId(Device device, DeviceChannel channel) {
        return device.getDeviceId() + "_" + channel.getDeviceId();
    }

    /** 等 INVITE 结果的上限：取用户配置的点播超时再加 2 秒余量 */
    private long inviteWaitMillis() {
        Integer playTimeout = userSetting.getPlayTimeout();
        return (playTimeout == null ? 10000L : playTimeout.longValue()) + 2000L;
    }

    private void stopQuietly(InviteSessionType type, Device device, DeviceChannel channel, String stream) {
        try {
            playService.stop(type, device, channel, stream);
        } catch (Exception e) {
            log.debug("[国标报警抓图] 停流失败 type={}, stream={}", type, stream, e);
        }
    }

    /**
     * 同设备同通道节流：报警风暴时只抓第一张。
     * 被节流的任务不刷新时间戳，保证间隔从真正抓图的那一刻开始算。
     */
    private boolean acquirePermit(String deviceId, String channelCode) {
        int intervalSec = Math.max(properties.getIntervalSeconds(), 0);
        if (intervalSec <= 0) {
            return true;
        }
        if (lastCaptureAt.size() > THROTTLE_MAX_SIZE) {
            lastCaptureAt.clear();
        }
        String throttleKey = deviceId + "#" + channelCode;
        long now = System.currentTimeMillis();
        long intervalMs = intervalSec * 1000L;
        final boolean[] allowed = {false};
        lastCaptureAt.compute(throttleKey, (key, previous) -> {
            if (previous != null && now - previous < intervalMs) {
                return previous;
            }
            allowed[0] = true;
            return now;
        });
        return allowed[0];
    }

    /**
     * 抓图失败后清空入库时预生成的地址，避免前端拿到指向空文件的死链。
     * <p>
     * 报警走 Redis Stream 异步入库，抓图可能比入库还快，所以带几次重试等记录落库；
     * 重试后仍然更新不到行，说明这条报警被去重过滤掉了，图片文件本身就是孤儿。
     */
    private void clearImageUrl(SnapTarget target) {
        // 消费者是 200ms 轮询 + 批量入库，留 5 次 × 500ms 足够覆盖绝大多数堆积情况；
        // 清不掉就意味着记录根本没入库（被去重过滤），前端也不会看到死链
        for (int attempt = 0; attempt < 5; attempt++) {
            try {
                if (alarmRecordMapper.updateImageUrlByUrl(target.getUrl(), null) > 0) {
                    log.debug("[国标报警抓图] 已清空未出图的预生成地址 url={}", target.getUrl());
                    return;
                }
            } catch (Exception e) {
                log.warn("[国标报警抓图] 清空图片地址失败 url={}", target.getUrl(), e);
                return;
            }
            try {
                // 报警还没落库，等一轮 Stream 消费后再试
                Thread.sleep(500L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        log.warn("[国标报警抓图] 清空图片地址找不到对应记录（可能被去重过滤），url={}", target.getUrl());
    }

    /** 报警时间解析，失败返回 null（按无录像时间基准处理，直接走实时点播） */
    private LocalDateTime parseAlarmTime(String alarmTime) {
        if (StringUtils.isBlank(alarmTime)) {
            return null;
        }
        try {
            return LocalDateTime.parse(alarmTime.trim(), TIME_FORMATTER);
        } catch (Exception e) {
            log.debug("[国标报警抓图] 报警时间格式异常 alarmTime={}", alarmTime);
            return null;
        }
    }

    private LocalDateTime parseTime(String time) {
        if (StringUtils.isBlank(time)) {
            return null;
        }
        try {
            return LocalDateTime.parse(time.trim(), TIME_FORMATTER);
        } catch (Exception e) {
            return null;
        }
    }
}
