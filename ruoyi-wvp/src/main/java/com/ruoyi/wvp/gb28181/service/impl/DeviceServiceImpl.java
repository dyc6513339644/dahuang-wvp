package com.ruoyi.wvp.gb28181.service.impl;

import com.alibaba.fastjson2.JSON;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.ruoyi.common.annotation.DataScope;
import com.ruoyi.wvp.common.CommonCallback;
import com.ruoyi.wvp.common.enums.ChannelDataType;
import com.ruoyi.wvp.conf.UserSetting;
import com.ruoyi.common.exception.ControllerException;
import com.ruoyi.common.utils.DatabaseDialectHolder;
import com.ruoyi.wvp.gb28181.bean.*;
import com.ruoyi.media.domain.SendRtpInfo;
import com.ruoyi.wvp.gb28181.event.device.DeviceOfflineEvent;
import com.ruoyi.wvp.gb28181.service.IDeviceService;
import com.ruoyi.wvp.gb28181.service.IInviteStreamService;
import com.ruoyi.wvp.gb28181.session.AudioBroadcastManager;
import com.ruoyi.wvp.gb28181.session.SipInviteSessionManager;
import com.ruoyi.wvp.gb28181.task.deviceStatus.DeviceStatusManager;
import com.ruoyi.wvp.gb28181.task.deviceSubscribe.SubscribeTask;
import com.ruoyi.wvp.gb28181.task.deviceSubscribe.SubscribeTaskInfo;
import com.ruoyi.wvp.gb28181.task.deviceSubscribe.SubscribeTaskRunner;
import com.ruoyi.wvp.gb28181.task.deviceSubscribe.impl.SubscribeTaskForAlarm;
import com.ruoyi.wvp.gb28181.task.deviceSubscribe.impl.SubscribeTaskForCatalog;
import com.ruoyi.wvp.gb28181.task.deviceSubscribe.impl.SubscribeTaskForMobilPosition;
import com.ruoyi.wvp.gb28181.transmit.cmd.ISIPCommander;
import com.ruoyi.wvp.gb28181.transmit.event.request.impl.message.response.cmd.CatalogResponseMessageHandler;
import com.ruoyi.wvp.mapper.DeviceChannelMapper;
import com.ruoyi.wvp.mapper.DeviceMapper;
import com.ruoyi.wvp.mapper.PlatformChannelMapper;
import com.ruoyi.media.domain.MediaServer;
import com.ruoyi.wvp.media.service.IMediaServerService;
import com.ruoyi.wvp.service.ISendRtpServerService;
import com.ruoyi.wvp.storager.IRedisCatchStorage;
import com.ruoyi.wvp.utils.DateUtil;
import com.ruoyi.common.enums.ErrorCode;
import com.ruoyi.wvp.vmanager.bean.ResourceBaseInfo;
import gov.nist.javax.sip.message.SIPResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;

import javax.sip.InvalidArgumentException;
import javax.sip.ResponseEvent;
import javax.sip.SipException;
import java.text.ParseException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 设备业务（目录订阅）
 */
@Slf4j
@Service
@DS("master")
public class DeviceServiceImpl implements IDeviceService {

    @Autowired
    private SubscribeTaskRunner subscribeTaskRunner;

    @Autowired
    private DeviceStatusManager deviceStatusManager;

    @Autowired
    private ISIPCommander sipCommander;

    @Autowired
    private CatalogResponseMessageHandler catalogResponseMessageHandler;

    @Autowired
    private IRedisCatchStorage redisCatchStorage;

    @Autowired
    private IInviteStreamService inviteStreamService;

    @Autowired
    private DeviceMapper deviceMapper;

    @Autowired
    private PlatformChannelMapper platformChannelMapper;

    @Autowired
    private DeviceChannelMapper deviceChannelMapper;

    @Autowired
    private ISendRtpServerService sendRtpServerService;

    @Autowired
    private UserSetting userSetting;

    @Autowired
    private ISIPCommander commander;

    @Autowired
    private SipInviteSessionManager sessionManager;

    @Autowired
    private IMediaServerService mediaServerService;

    @Autowired
    private AudioBroadcastManager audioBroadcastManager;

    private Device getDeviceByDeviceIdFromDb(String deviceId) {
        return deviceMapper.getDeviceByDeviceId(deviceId);
    }

    /**
     * 判断是否为GB28181协议设备（兼容旧数据 protocol_type 为 null 的情况）
     */
    private boolean isGB28181Protocol(Device device) {
        return device != null && (device.getProtocolType() == null || "GB28181".equals(device.getProtocolType()));
    }

    @Override
    public void online(Device device, SipTransactionInfo sipTransactionInfo) {
        log.info("[设备上线] deviceId：{}->{}:{}", device.getDeviceId(), device.getIp(), device.getPort());
        Device deviceInRedis = redisCatchStorage.getDevice(device.getDeviceId());
        Device deviceInDb = getDeviceByDeviceIdFromDb(device.getDeviceId());

        String now = DateUtil.getNow();
        if (deviceInRedis != null && deviceInDb == null) {
            // redis 存在脏数据
            inviteStreamService.clearInviteInfo(device.getDeviceId());
        }
        device.setUpdateTime(now);
        device.setKeepaliveTime(now);
        if (device.getHeartBeatCount() == null || device.getHeartBeatCount() <= 0) {
            // 读取设备配置， 获取心跳间隔和心跳超时次数， 在次之前暂时设置为默认值
            device.setHeartBeatCount(3);
        }
        if (device.getHeartBeatInterval() == null || device.getHeartBeatInterval() <= 0) {
            device.setHeartBeatInterval(60);
        }
        if (device.getPositionCapability() == null) {
            device.setPositionCapability(0);
        }
        if (sipTransactionInfo != null) {
            device.setSipTransactionInfo(sipTransactionInfo);
        } else {
            if (deviceInRedis != null) {
                device.setSipTransactionInfo(deviceInRedis.getSipTransactionInfo());
            }
        }

        // 第一次上线 或则设备之前是离线状态--进行通道同步和设备信息查询
        if (deviceInDb == null) {
            device.setOnLine(true);
            device.setCreateTime(now);
            device.setUpdateTime(now);
            log.info("[设备上线,首次注册]: {}，查询设备信息以及通道信息", device.getDeviceId());
            deviceMapper.add(device);
            redisCatchStorage.updateDevice(device);
            try {
                commander.deviceInfoQuery(device);
                commander.deviceConfigQuery(device, null, "BasicParam", null);
            } catch (InvalidArgumentException | SipException | ParseException e) {
                log.error("[命令发送失败] 查询设备信息: {}", e.getMessage());
            }
            sync(device);
        } else {
            if (!device.isOnLine()) {
                device.setOnLine(true);
                device.setCreateTime(now);
                deviceMapper.update(device);
                redisCatchStorage.updateDevice(device);
                log.info("[设备上线,离线状态下重新注册]: {}，查询设备信息以及通道信息", device.getDeviceId());
                try {
                    commander.deviceInfoQuery(device);
                } catch (InvalidArgumentException | SipException | ParseException e) {
                    log.error("[命令发送失败] 查询设备信息: {}", e.getMessage());
                }
                sync(device);
                // TODO 如果设备下的通道级联到了其他平台，那么需要发送事件或者notify给上级平台
                // 上线添加订阅
                if (device.getSubscribeCycleForCatalog() > 0 && !subscribeTaskRunner.containsKey(SubscribeTaskForCatalog.getKey(device))) {
                    // 查询在线设备那些开启了订阅，为设备开启定时的目录订阅
                    addCatalogSubscribe(device, null);
                }
                if (device.getSubscribeCycleForMobilePosition() > 0 && !subscribeTaskRunner.containsKey(SubscribeTaskForMobilPosition.getKey(device))) {
                    addMobilePositionSubscribe(device, null);
                }
                if (device.getSubscribeCycleForAlarm() > 0 && !subscribeTaskRunner.containsKey(SubscribeTaskForAlarm.getKey(device))) {
                    addAlarmSubscribe(device, null);
                }
                if (userSetting.getDeviceStatusNotify()) {
                    // 发送redis消息
                    redisCatchStorage.sendDeviceOrChannelStatus(device.getDeviceId(), null, true);
                }

            } else {
                deviceMapper.update(device);
                redisCatchStorage.updateDevice(device);
            }
            if (deviceChannelMapper.queryChannelsByDeviceDbId(device.getId()).isEmpty()) {
                log.info("[设备上线]: {}，通道数为0,查询通道信息", device.getDeviceId());
                sync(device);
            }
        }

        // 设备状态任务添加
        deviceStatusManager.add(device.getDeviceId(), getDeviceExpireTime(device));
    }

    /** 计算设备在线状态到期时间戳（毫秒）：取注册有效期与心跳超时时间的较小值 */
    private long getDeviceExpireTime(Device device) {
        int heartBeatSecond = 180;
        if (device.getHeartBeatCount() != null && device.getHeartBeatInterval() != null
                && device.getHeartBeatCount() > 0 && device.getHeartBeatInterval() > 0) {
            heartBeatSecond = device.getHeartBeatCount() * device.getHeartBeatInterval();
        }
        int expireSecond = device.getExpires() > 0 ? Math.min(device.getExpires(), heartBeatSecond) : heartBeatSecond;
        return System.currentTimeMillis() + expireSecond * 1000L;
    }

    @Override
    public void offline(String deviceId, String reason) {
        Device device = getDeviceByDeviceIdFromDb(deviceId);
        if (device == null) {
            log.warn("[设备不存在] device：{}", deviceId);
            return;
        }
        if (!isGB28181Protocol(device)) {
            log.info("[设备离线] 非国标设备，跳过SIP离线处理: {}", deviceId);
            return;
        }
        log.info("[设备离线] {}, device：{}， 心跳间隔： {}，心跳超时次数： {}， 上次心跳时间：{}， 上次注册时间： {}", reason, deviceId, device.getHeartBeatInterval(), device.getHeartBeatCount(), device.getKeepaliveTime(), device.getRegisterTime());
        if (device.isOnLine() && userSetting.getDeviceStatusNotify()) {
            // 发送redis消息
            redisCatchStorage.sendDeviceOrChannelStatus(device.getDeviceId(), null, false);
        }
        device.setOnLine(false);
        cleanOfflineDevice(device);
        redisCatchStorage.updateDevice(device);
        deviceMapper.update(device);
        //进行通道离线
        deviceChannelMapper.offlineByDeviceId(device.getId());
    }

    /** 批量离线（在线状态到期事件 / 定时状态检查） */
    public void offline(List<Device> deviceList) {
        if (deviceList == null || deviceList.isEmpty()) {
            log.warn("[设备离线] 设备列表为空");
            return;
        }
        for (Device device : deviceList) {
            if (device == null || !isGB28181Protocol(device)) {
                continue;
            }
            log.info("[设备离线] device：{}， 心跳间隔： {}，心跳超时次数： {}", device.getDeviceId(), device.getHeartBeatInterval(), device.getHeartBeatCount());
            if (device.isOnLine() && userSetting.getDeviceStatusNotify()) {
                redisCatchStorage.sendDeviceOrChannelStatus(device.getDeviceId(), null, false);
            }
            device.setOnLine(false);
            cleanOfflineDevice(device);
            redisCatchStorage.updateDevice(device);
            deviceMapper.update(device);
            //进行通道离线
            deviceChannelMapper.offlineByDeviceId(device.getId());
        }
    }

    /** 清理离线设备缓存、订阅任务、SSRC 与语音广播 */
    private void cleanOfflineDevice(Device device) {
        if (subscribeTaskRunner.containsKey(SubscribeTaskForCatalog.getKey(device))) {
            subscribeTaskRunner.removeSubscribe(SubscribeTaskForCatalog.getKey(device));
        }
        if (subscribeTaskRunner.containsKey(SubscribeTaskForMobilPosition.getKey(device))) {
            subscribeTaskRunner.removeSubscribe(SubscribeTaskForMobilPosition.getKey(device));
        }
        if (subscribeTaskRunner.containsKey(SubscribeTaskForAlarm.getKey(device))) {
            subscribeTaskRunner.removeSubscribe(SubscribeTaskForAlarm.getKey(device));
        }
        deviceStatusManager.remove(device.getDeviceId());
        // 离线释放所有ssrc
        List<SsrcTransaction> ssrcTransactions = sessionManager.getSsrcTransactionByDeviceId(device.getDeviceId());
        if (ssrcTransactions != null && ssrcTransactions.size() > 0) {
            for (SsrcTransaction ssrcTransaction : ssrcTransactions) {
                mediaServerService.releaseSsrc(ssrcTransaction.getMediaServerId(), ssrcTransaction.getSsrc());
                mediaServerService.closeRTPServer(ssrcTransaction.getMediaServerId(), ssrcTransaction.getStream());
                sessionManager.removeByCallId(ssrcTransaction.getCallId());
            }
        }

        List<AudioBroadcastCatch> audioBroadcastCatches = audioBroadcastManager.getByDeviceId(device.getDeviceId());
        if (!audioBroadcastCatches.isEmpty()) {
            for (AudioBroadcastCatch audioBroadcastCatch : audioBroadcastCatches) {

                SendRtpInfo sendRtpItem = sendRtpServerService.queryByChannelId(audioBroadcastCatch.getChannelId(), device.getDeviceId());
                if (sendRtpItem != null) {
                    sendRtpServerService.delete(sendRtpItem);
                    MediaServer mediaInfo = mediaServerService.getOne(sendRtpItem.getMediaServerId());
                    mediaServerService.stopSendRtp(mediaInfo, sendRtpItem.getApp(), sendRtpItem.getStream(), null);
                }

                audioBroadcastManager.del(audioBroadcastCatch.getChannelId());
            }
        }
    }

    /** 启动完成后恢复 Redis 中残留的设备订阅任务 */
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        recoverSubscribeTasks();
    }

    /** 设备状态检查，每6小时检查一次 */
    @Scheduled(fixedDelay = 6, initialDelay = 6, timeUnit = TimeUnit.HOURS)
    public void dbStatusCheck() {
        Set<String> allDeviceIds = deviceStatusManager.getAll();
        List<Device> onlineDevice = getAllOnlineDevice();
        if (onlineDevice != null && !onlineDevice.isEmpty()) {
            List<Device> offlineDevices = new ArrayList<>();
            for (Device device : onlineDevice) {
                if (allDeviceIds == null || !allDeviceIds.contains(device.getDeviceId())) {
                    offlineDevices.add(device);
                }
            }
            if (!offlineDevices.isEmpty()) {
                offline(offlineDevices);
            }
        }
        recoverSubscribeTasks();
    }

    /** 从 Redis 中恢复订阅任务（进程重启后延时队列为空） */
    private void recoverSubscribeTasks() {
        List<SubscribeTaskInfo> taskInfoList = subscribeTaskRunner.getAllTaskInfo();
        if (taskInfoList == null || taskInfoList.isEmpty()) {
            return;
        }
        for (SubscribeTaskInfo taskInfo : taskInfoList) {
            if (taskInfo == null) {
                continue;
            }
            Device device = getDeviceByDeviceId(taskInfo.getDeviceId());
            if (device == null || !device.isOnLine() || taskInfo.getExpireTime() <= 0) {
                subscribeTaskRunner.removeSubscribe(taskInfo.getKey());
                continue;
            }
            SubscribeTask subscribeTask = null;
            if (SubscribeTaskForCatalog.name.equals(taskInfo.getName())) {
                subscribeTask = SubscribeTaskForCatalog.getInstance(device, this::catalogSubscribeExpire, taskInfo.getTransactionInfo());
            } else if (SubscribeTaskForMobilPosition.name.equals(taskInfo.getName())) {
                subscribeTask = SubscribeTaskForMobilPosition.getInstance(device, this::mobilPositionSubscribeExpire, taskInfo.getTransactionInfo());
            } else if (SubscribeTaskForAlarm.name.equals(taskInfo.getName())) {
                subscribeTask = SubscribeTaskForAlarm.getInstance(device, this::alarmSubscribeExpire, taskInfo.getTransactionInfo());
            }
            if (subscribeTask != null) {
                // 按剩余有效期恢复，不改动设备配置的订阅周期
                subscribeTask.setDelayTime(System.currentTimeMillis() + taskInfo.getExpireTime() * 1000L - 500L);
                subscribeTaskRunner.addSubscribe(subscribeTask);
            }
        }
    }

    /** 监听设备在线状态到期事件 */
    @Async("taskExecutor")
    @EventListener
    public void onApplicationEvent(DeviceOfflineEvent event) {
        if (event.getDeviceIds() == null || event.getDeviceIds().isEmpty()) {
            return;
        }
        log.info("[设备状态] 到期， 编号： {}", event.getDeviceIds());
        List<Device> deviceList = new ArrayList<>();
        for (String deviceId : event.getDeviceIds()) {
            Device device = redisCatchStorage.getDevice(deviceId);
            if (device == null) {
                device = getDeviceByDeviceIdFromDb(deviceId);
            }
            if (device != null) {
                deviceList.add(device);
            }
        }
        offline(deviceList);
    }

    /** 订阅丢失检查，每10秒检查一次在线设备是否缺少订阅任务 */
    @Scheduled(fixedDelay = 10, timeUnit = TimeUnit.SECONDS)
    public void lostCheckForSubscribe() {
        List<Device> deviceList = redisCatchStorage.getAllDevices();
        if (deviceList == null || deviceList.isEmpty()) {
            return;
        }
        for (Device device : deviceList) {
            if (device == null || !device.isOnLine() || !isGB28181Protocol(device)) {
                continue;
            }
            if (device.getSubscribeCycleForCatalog() > 0 && !subscribeTaskRunner.containsKey(SubscribeTaskForCatalog.getKey(device))) {
                log.debug("[订阅丢失] 目录订阅， 编号： {}, 重新发起订阅", device.getDeviceId());
                addCatalogSubscribe(device, null);
            }
            if (device.getSubscribeCycleForMobilePosition() > 0 && !subscribeTaskRunner.containsKey(SubscribeTaskForMobilPosition.getKey(device))) {
                log.debug("[订阅丢失] 移动位置订阅， 编号： {}, 重新发起订阅", device.getDeviceId());
                addMobilePositionSubscribe(device, null);
            }
            if (device.getSubscribeCycleForAlarm() > 0 && !subscribeTaskRunner.containsKey(SubscribeTaskForAlarm.getKey(device))) {
                log.debug("[订阅丢失] 报警订阅， 编号： {}, 重新发起订阅", device.getDeviceId());
                addAlarmSubscribe(device, null);
            }
        }
    }

    /** 目录订阅到期回调 */
    private void catalogSubscribeExpire(String deviceId, SipTransactionInfo transactionInfo) {
        Device device = getDeviceByDeviceId(deviceId);
        if (device == null) {
            log.info("[目录订阅] 到期， 编号： {}, 设备不存在， 忽略", deviceId);
            return;
        }
        if (device.isOnLine() && device.getSubscribeCycleForCatalog() > 0) {
            log.info("[目录订阅] 到期， 编号： {}", deviceId);
            addCatalogSubscribe(device, transactionInfo);
        }
    }

    /** 移动位置订阅到期回调 */
    private void mobilPositionSubscribeExpire(String deviceId, SipTransactionInfo transactionInfo) {
        Device device = getDeviceByDeviceId(deviceId);
        if (device == null) {
            log.info("[移动位置订阅] 到期， 编号： {}, 设备不存在， 忽略", deviceId);
            return;
        }
        if (device.isOnLine() && device.getSubscribeCycleForMobilePosition() > 0) {
            log.info("[移动位置订阅] 到期， 编号： {}", deviceId);
            addMobilePositionSubscribe(device, transactionInfo);
        }
    }

    /** 报警订阅到期回调 */
    private void alarmSubscribeExpire(String deviceId, SipTransactionInfo transactionInfo) {
        Device device = getDeviceByDeviceId(deviceId);
        if (device == null) {
            log.info("[报警订阅] 到期， 编号： {}, 设备不存在， 忽略", deviceId);
            return;
        }
        if (device.isOnLine() && device.getSubscribeCycleForAlarm() > 0) {
            log.info("[报警订阅] 到期， 编号： {}", deviceId);
            addAlarmSubscribe(device, transactionInfo);
        }
    }

    @Override
    public boolean addCatalogSubscribe(Device device) {
        return addCatalogSubscribe(device, null);
    }

    @Override
    public boolean addCatalogSubscribe(Device device, SipTransactionInfo transactionInfo) {
        if (device == null || device.getSubscribeCycleForCatalog() < 0) {
            return false;
        }
        if (!isGB28181Protocol(device)) {
            log.info("[添加目录订阅] 非国标设备，跳过: {}", device.getDeviceId());
            return false;
        }
        if (transactionInfo == null) {
            log.info("[添加目录订阅] 设备 {}", device.getDeviceId());
        } else {
            log.info("[目录订阅续期] 设备 {}", device.getDeviceId());
        }
        try {
            sipCommander.catalogSubscribe(device, transactionInfo, eventResult -> {
                ResponseEvent event = (ResponseEvent) eventResult.event;
                log.info("[目录订阅]成功： {}", device.getDeviceId());
                if (!subscribeTaskRunner.containsKey(SubscribeTaskForCatalog.getKey(device))) {
                    SIPResponse response = (SIPResponse) event.getResponse();
                    SipTransactionInfo transactionInfoForResponse = new SipTransactionInfo(response);
                    SubscribeTask subscribeTask = SubscribeTaskForCatalog.getInstance(device, this::catalogSubscribeExpire, transactionInfoForResponse);
                    if (subscribeTask != null) {
                        subscribeTaskRunner.addSubscribe(subscribeTask);
                    }
                } else {
                    subscribeTaskRunner.updateDelay(SubscribeTaskForCatalog.getKey(device), (device.getSubscribeCycleForCatalog() * 1000L - 500L) + System.currentTimeMillis());
                }
            }, eventResult -> {
                log.warn("[目录订阅]失败，信令发送失败： {}-{} ", device.getDeviceId(), eventResult.msg);
            });
        } catch (InvalidArgumentException | SipException | ParseException e) {
            log.error("[命令发送失败] 目录订阅: {}", e.getMessage());
            return false;
        }
        return true;
    }

    @Override
    public boolean removeCatalogSubscribe(Device device, CommonCallback<Boolean> callback) {
        if (device == null || device.getSubscribeCycleForCatalog() < 0) {
            if (callback != null) {
                callback.run(false);
            }
            return false;
        }
        if (!isGB28181Protocol(device)) {
            log.info("[移除目录订阅] 非国标设备，跳过: {}", device.getDeviceId());
            if (callback != null) {
                callback.run(false);
            }
            return false;
        }
        String key = SubscribeTaskForCatalog.getKey(device);
        if (subscribeTaskRunner.containsKey(key)) {
            log.info("[移除目录订阅]: {}", device.getDeviceId());
            SipTransactionInfo transactionInfo = subscribeTaskRunner.getTransactionInfo(key);
            if (transactionInfo == null) {
                log.warn("[移除目录订阅] 未找到事务信息，{}", device.getDeviceId());
            }
            try {
                device.setSubscribeCycleForCatalog(0);
                sipCommander.catalogSubscribe(device, transactionInfo, eventResult -> {
                    log.info("[取消目录订阅]成功： {}", device.getDeviceId());
                    subscribeTaskRunner.removeSubscribe(key);
                    if (callback != null) {
                        callback.run(true);
                    }
                }, eventResult -> {
                    log.warn("[取消目录订阅]失败，信令发送失败： {}-{} ", device.getDeviceId(), eventResult.msg);
                });
            } catch (Exception e) {
                log.warn("[取消目录订阅]失败： {}-{} ", device.getDeviceId(), e.getMessage());
            }
        } else {
            log.info("[移除目录订阅]失败，未找到订阅任务 : {}", device.getDeviceId());
            if (callback != null) {
                callback.run(false);
            }
        }
        return true;
    }

    @Override
    public boolean addMobilePositionSubscribe(Device device) {
        return addMobilePositionSubscribe(device, null);
    }

    @Override
    public boolean addMobilePositionSubscribe(Device device, SipTransactionInfo transactionInfo) {
        if (device == null || device.getSubscribeCycleForMobilePosition() < 0) {
            return false;
        }
        if (!isGB28181Protocol(device)) {
            log.info("[添加移动位置订阅] 非国标设备，跳过: {}", device.getDeviceId());
            return false;
        }
        if (transactionInfo == null) {
            log.info("[添加移动位置订阅] 设备 {}", device.getDeviceId());
        } else {
            log.info("[移动位置订阅续期] 设备 {}", device.getDeviceId());
        }
        try {
            sipCommander.mobilePositionSubscribe(device, transactionInfo, eventResult -> {
                ResponseEvent event = (ResponseEvent) eventResult.event;
                log.info("[移动位置订阅]成功： {}", device.getDeviceId());
                if (!subscribeTaskRunner.containsKey(SubscribeTaskForMobilPosition.getKey(device))) {
                    SIPResponse response = (SIPResponse) event.getResponse();
                    SipTransactionInfo transactionInfoForResponse = new SipTransactionInfo(response);
                    SubscribeTask subscribeTask = SubscribeTaskForMobilPosition.getInstance(device, this::mobilPositionSubscribeExpire, transactionInfoForResponse);
                    if (subscribeTask != null) {
                        subscribeTaskRunner.addSubscribe(subscribeTask);
                    }
                } else {
                    subscribeTaskRunner.updateDelay(SubscribeTaskForMobilPosition.getKey(device), (device.getSubscribeCycleForMobilePosition() * 1000L - 500L) + System.currentTimeMillis());
                }
            }, eventResult -> {
                log.warn("[移动位置订阅]失败，信令发送失败： {}-{} ", device.getDeviceId(), eventResult.msg);
            });
        } catch (InvalidArgumentException | SipException | ParseException e) {
            log.error("[命令发送失败] 移动位置订阅: {}", e.getMessage());
            return false;
        }
        return true;
    }

    @Override
    public boolean removeMobilePositionSubscribe(Device device, CommonCallback<Boolean> callback) {
        if (device == null || device.getSubscribeCycleForMobilePosition() < 0) {
            if (callback != null) {
                callback.run(false);
            }
            return false;
        }
        if (!isGB28181Protocol(device)) {
            log.info("[移除移动位置订阅] 非国标设备，跳过: {}", device.getDeviceId());
            if (callback != null) {
                callback.run(false);
            }
            return false;
        }
        String key = SubscribeTaskForMobilPosition.getKey(device);
        if (subscribeTaskRunner.containsKey(key)) {
            log.info("[移除移动位置订阅]: {}", device.getDeviceId());
            SipTransactionInfo transactionInfo = subscribeTaskRunner.getTransactionInfo(key);
            if (transactionInfo == null) {
                log.warn("[移除移动位置订阅] 未找到事务信息，{}", device.getDeviceId());
            }
            try {
                device.setSubscribeCycleForMobilePosition(0);
                sipCommander.mobilePositionSubscribe(device, transactionInfo, eventResult -> {
                    log.info("[取消移动位置订阅]成功： {}", device.getDeviceId());
                    subscribeTaskRunner.removeSubscribe(key);
                    if (callback != null) {
                        callback.run(true);
                    }
                }, eventResult -> {
                    log.warn("[取消移动位置订阅]失败，信令发送失败： {}-{} ", device.getDeviceId(), eventResult.msg);
                });
            } catch (Exception e) {
                log.warn("[取消移动位置订阅]失败： {}-{} ", device.getDeviceId(), e.getMessage());
            }
        } else {
            log.info("[移除移动位置订阅]失败，未找到订阅任务 : {}", device.getDeviceId());
            if (callback != null) {
                callback.run(false);
            }
        }
        return true;
    }

    @Override
    public SyncStatus getChannelSyncStatus(String deviceId) {
        return catalogResponseMessageHandler.getChannelSyncProgress(deviceId);
    }

    @Override
    public Boolean isSyncRunning(String deviceId) {
        return catalogResponseMessageHandler.isSyncRunning(deviceId);
    }

    @Override
    public void sync(Device device) {
        if (!isGB28181Protocol(device)) {
            log.info("[同步通道] 非国标设备，跳过: {}", device.getDeviceId());
            return;
        }
        if (catalogResponseMessageHandler.isSyncRunning(device.getDeviceId())) {
            SyncStatus syncStatus = catalogResponseMessageHandler.getChannelSyncProgress(device.getDeviceId());
            log.info("[同步通道] 同步已存在, 设备: {}, 同步信息: {}", device.getDeviceId(), JSON.toJSON(syncStatus));
            return;
        }
        int sn = (int) ((Math.random() * 9 + 1) * 100000);
        catalogResponseMessageHandler.setChannelSyncReady(device, sn);
        try {
            sipCommander.catalogQuery(device, sn, event -> {
                String errorMsg = String.format("同步通道失败，错误码： %s, %s", event.statusCode, event.msg);
                log.info("[同步通道]失败,编号: {}, 错误码： {}, {}", device.getDeviceId(), event.statusCode, event.msg);
                catalogResponseMessageHandler.setChannelSyncEnd(device.getDeviceId(), sn, errorMsg);
            });
        } catch (SipException | InvalidArgumentException | ParseException e) {
            log.error("[同步通道], 信令发送失败：{}", e.getMessage());
            String errorMsg = String.format("同步通道失败，信令发送失败： %s", e.getMessage());
            catalogResponseMessageHandler.setChannelSyncEnd(device.getDeviceId(), sn, errorMsg);
        }
    }

    /**
     * 开启/关闭报警订阅
     *
     * @param id    设备ID
     * @param cycle 订阅周期，0为取消订阅
     */
    @Override
    public void subscribeAlarm(int id, int cycle) {
        Device device = deviceMapper.query(id);
        Assert.notNull(device, "未找到设备");
        if (!isGB28181Protocol(device)) {
            throw new ControllerException(ErrorCode.ERROR400.getCode(), "非国标设备不支持报警订阅");
        }
        if (device.getSubscribeCycleForAlarm() == cycle) {
            return;
        }

        if (device.getSubscribeCycleForAlarm() > 0) {
            // 订阅周期不同，则先取消
            removeAlarmSubscribe(device, result -> {
                device.setSubscribeCycleForAlarm(cycle);
                if (cycle > 0) {
                    addAlarmSubscribe(device);
                }
                deviceMapper.updateSubscribeAlarm(device);
                redisCatchStorage.updateDevice(device);
            });
        } else {
            // 开启订阅
            device.setSubscribeCycleForAlarm(cycle);
            addAlarmSubscribe(device);
            deviceMapper.updateSubscribeAlarm(device);
            redisCatchStorage.updateDevice(device);
        }
    }

    @Override
    public boolean addAlarmSubscribe(Device device) {
        return addAlarmSubscribe(device, null);
    }

    @Override
    public boolean addAlarmSubscribe(Device device, SipTransactionInfo transactionInfo) {
        if (device == null || device.getSubscribeCycleForAlarm() < 0) {
            return false;
        }
        if (!isGB28181Protocol(device)) {
            log.info("[添加报警订阅] 非国标设备，跳过: {}", device.getDeviceId());
            return false;
        }
        if (transactionInfo == null) {
            log.info("[添加报警订阅] 设备 {}", device.getDeviceId());
        } else {
            log.info("[报警订阅续期] 设备 {}", device.getDeviceId());
        }
        try {
            sipCommander.alarmSubscribe(device, transactionInfo, eventResult -> {
                ResponseEvent event = (ResponseEvent) eventResult.event;
                log.info("[报警订阅]成功： {}", device.getDeviceId());
                if (!subscribeTaskRunner.containsKey(SubscribeTaskForAlarm.getKey(device))) {
                    SIPResponse response = (SIPResponse) event.getResponse();
                    SipTransactionInfo transactionInfoForResponse = new SipTransactionInfo(response);
                    SubscribeTask subscribeTask = SubscribeTaskForAlarm.getInstance(device, this::alarmSubscribeExpire, transactionInfoForResponse);
                    if (subscribeTask != null) {
                        subscribeTaskRunner.addSubscribe(subscribeTask);
                    }
                } else {
                    subscribeTaskRunner.updateDelay(SubscribeTaskForAlarm.getKey(device), (device.getSubscribeCycleForAlarm() * 1000L - 500L) + System.currentTimeMillis());
                }
            }, eventResult -> {
                log.warn("[报警订阅]失败，信令发送失败： {}-{} ", device.getDeviceId(), eventResult.msg);
            });
        } catch (InvalidArgumentException | SipException | ParseException e) {
            log.error("[命令发送失败] 报警订阅: {}", e.getMessage());
            return false;
        }
        return true;
    }

    @Override
    public boolean removeAlarmSubscribe(Device device, CommonCallback<Boolean> callback) {
        if (device == null || device.getSubscribeCycleForAlarm() < 0) {
            if (callback != null) {
                callback.run(false);
            }
            return false;
        }
        if (!isGB28181Protocol(device)) {
            log.info("[移除报警订阅] 非国标设备，跳过: {}", device.getDeviceId());
            if (callback != null) {
                callback.run(false);
            }
            return false;
        }
        String key = SubscribeTaskForAlarm.getKey(device);
        if (subscribeTaskRunner.containsKey(key)) {
            log.info("[移除报警订阅]: {}", device.getDeviceId());
            SipTransactionInfo transactionInfo = subscribeTaskRunner.getTransactionInfo(key);
            if (transactionInfo == null) {
                log.warn("[移除报警订阅] 未找到事务信息，{}", device.getDeviceId());
            }
            try {
                device.setSubscribeCycleForAlarm(0);
                sipCommander.alarmSubscribe(device, transactionInfo, eventResult -> {
                    log.info("[取消报警订阅]成功： {}", device.getDeviceId());
                    subscribeTaskRunner.removeSubscribe(key);
                    if (callback != null) {
                        callback.run(true);
                    }
                }, eventResult -> {
                    log.warn("[取消报警订阅]失败，信令发送失败： {}-{} ", device.getDeviceId(), eventResult.msg);
                });
            } catch (Exception e) {
                log.warn("[取消报警订阅]失败： {}-{} ", device.getDeviceId(), e.getMessage());
            }
        } else {
            log.info("[移除报警订阅]失败，未找到订阅任务 : {}", device.getDeviceId());
            if (callback != null) {
                callback.run(false);
            }
        }
        return true;
    }

    @Override
    public Device getDeviceByDeviceId(String deviceId) {
        Device device = redisCatchStorage.getDevice(deviceId);
        if (device == null) {
            device = getDeviceByDeviceIdFromDb(deviceId);
            if (device != null) {
                redisCatchStorage.updateDevice(device);
            }
        }
        return device;
    }

    @Override
    public List<Device> getAllOnlineDevice() {
        return deviceMapper.getOnlineDevices();
    }

    @Override
    public List<Device> getAllByStatus(Boolean status) {
        return deviceMapper.getDevices(ChannelDataType.GB28181.value, status);
    }

    @Override
    public boolean expire(Device device) {
        if (!isGB28181Protocol(device)) {
            return false;
        }
        if (device.getRegisterTime() == null) {
            return true;
        }
        Instant registerTimeDate = Instant.from(DateUtil.formatter.parse(device.getRegisterTime()));
        Instant expireInstant = registerTimeDate.plusMillis(TimeUnit.SECONDS.toMillis(device.getExpires()));
        return expireInstant.isBefore(Instant.now());
    }

    @Override
    public void checkDeviceStatus(Device device) {
        if (device == null || !device.isOnLine()) {
            return;
        }
        if (!isGB28181Protocol(device)) {
            return;
        }
        try {
            sipCommander.deviceStatusQuery(device, null);
        } catch (InvalidArgumentException | SipException | ParseException e) {
            log.error("[命令发送失败] 设备状态查询: {}", e.getMessage());
        }
    }

    @Override
    public Device getDeviceByHostAndPort(String host, int port) {
        return deviceMapper.getDeviceByHostAndPort(host, port);
    }

    @Override
    public void updateDevice(Device device) {

        String now = DateUtil.getNow();
        device.setUpdateTime(now);
        device.setCharset(device.getCharset() == null ? "" : device.getCharset().toUpperCase());
        device.setUpdateTime(DateUtil.getNow());
        if (deviceMapper.update(device) > 0) {
            redisCatchStorage.updateDevice(device);
        }
    }

    @Override
    public boolean isExist(String deviceId) {
        return getDeviceByDeviceIdFromDb(deviceId) != null;
    }

    @Override
    public void addDevice(Device device) {
        device.setOnLine(false);
        device.setCreateTime(DateUtil.getNow());
        device.setUpdateTime(DateUtil.getNow());
        if (device.getStreamMode() == null) {
            device.setStreamMode("TCP-PASSIVE");
        }
        deviceMapper.addCustomDevice(device);
    }

    @Override
    public void updateCustomDevice(Device device) {
        // 订阅状态的修改使用一个单独方法控制，此处不再进行状态修改
        Device deviceInStore = deviceMapper.query(device.getId());
        if (deviceInStore == null) {
            log.warn("更新设备时未找到设备信息");
            return;
        }
        if (deviceInStore.getGeoCoordSys() != null) {
            // 坐标系变化，需要重新计算GCJ02坐标和WGS84坐标
            if (!deviceInStore.getGeoCoordSys().equals(device.getGeoCoordSys())) {
                deviceInStore.setGeoCoordSys(device.getGeoCoordSys());
            }
        } else {
            deviceInStore.setGeoCoordSys("WGS84");
        }
        if (device.getCharset() == null) {
            deviceInStore.setCharset("GB2312");
        }

        deviceMapper.updateCustom(device);
        redisCatchStorage.updateDevice(device);
    }

    /**
     * 删除设备
     *
     * @param deviceId
     * @return
     */
    @Override
    @Transactional
    public boolean delete(String deviceId) {
        Device device = getDeviceByDeviceIdFromDb(deviceId);
        if (device == null) {
            throw new ControllerException(ErrorCode.ERROR100.getCode(), "未找到设备:" + deviceId);
        }
        platformChannelMapper.delChannelForDeviceId(deviceId);
        if (subscribeTaskRunner.containsKey(SubscribeTaskForCatalog.getKey(device))) {
            removeCatalogSubscribe(device, null);
        }
        if (subscribeTaskRunner.containsKey(SubscribeTaskForMobilPosition.getKey(device))) {
            removeMobilePositionSubscribe(device, null);
        }
        if (subscribeTaskRunner.containsKey(SubscribeTaskForAlarm.getKey(device))) {
            removeAlarmSubscribe(device, null);
        }
        deviceStatusManager.remove(deviceId);
        deviceChannelMapper.cleanChannelsByDeviceId(device.getId());
        deviceMapper.del(deviceId);
        redisCatchStorage.removeDevice(deviceId);
        return true;
    }

    @Override
    public ResourceBaseInfo getOverview() {
        List<Device> onlineDevices = deviceMapper.getOnlineDevices();
        List<Device> all = deviceMapper.getAll();
        return new ResourceBaseInfo(all.size(), onlineDevices.size());
    }

    @Override
    public List<Device> getAll() {
        return deviceMapper.getAll();
    }

    /**
     * 分页查询国标设备
     *
     * @param device 设备
     * @return
     */
    @Override
    @DataScope(deptAlias = "d")
    public List<Device> getAll(Device device) {
        device.getParams().put("dbType", DatabaseDialectHolder.getDbType());
        return deviceMapper.getDeviceList(ChannelDataType.GB28181.value, device);
    }

    @Override
    @DataScope(deptAlias = "d")
    public List<Device> getAllDeviceTypes(Device device) {
        device.getParams().put("dbType", DatabaseDialectHolder.getDbType());
        return deviceMapper.getAllDeviceList(device);
    }

    @Override
    public Device getDevice(Integer id) {
        return deviceMapper.query(id);
    }

    @Override
    public Device getDeviceByChannelId(Integer channelId) {
        return deviceMapper.queryByChannelId(ChannelDataType.GB28181.value, channelId);
    }

    @Override
    public Device getDeviceBySourceChannelDeviceId(String channelId) {
        return deviceMapper.getDeviceBySourceChannelDeviceId(ChannelDataType.GB28181.value, channelId);
    }

    /**
     * 开启/关闭目录订阅
     *
     * @param id    通道的Id
     * @param cycle 订阅周期
     */
    @Override
    public void subscribeCatalog(int id, int cycle) {
        Device device = deviceMapper.query(id);
        Assert.notNull(device, "未找到设备");
        if (!isGB28181Protocol(device)) {
            throw new ControllerException(ErrorCode.ERROR400.getCode(), "非国标设备不支持目录订阅");
        }
        if (device.getSubscribeCycleForCatalog() == cycle) {
            return;
        }

        //  目录订阅相关的信息
        if (device.getSubscribeCycleForCatalog() > 0) {
            // 订阅周期不同，则先取消
            removeCatalogSubscribe(device, result -> {
                device.setSubscribeCycleForCatalog(cycle);
                if (cycle > 0) {
                    // 开启订阅
                    addCatalogSubscribe(device);
                }
                // 因为是异步执行，需要在这里更新下数据
                deviceMapper.updateSubscribeCatalog(device);
                redisCatchStorage.updateDevice(device);
            });
        } else {
            // 开启订阅
            device.setSubscribeCycleForCatalog(cycle);
            addCatalogSubscribe(device);
            deviceMapper.updateSubscribeCatalog(device);
            redisCatchStorage.updateDevice(device);
        }
    }

    /**
     * 开启/关闭移动位置订阅
     *
     * @param id       通道的Id
     * @param cycle    订阅周期
     * @param interval 报送间隔
     */
    @Override
    public void subscribeMobilePosition(int id, int cycle, int interval) {
        Device device = deviceMapper.query(id);
        Assert.notNull(device, "未找到设备");
        if (!isGB28181Protocol(device)) {
            throw new ControllerException(ErrorCode.ERROR400.getCode(), "非国标设备不支持移动位置订阅");
        }
        if (device.getSubscribeCycleForMobilePosition() == cycle) {
            return;
        }

        //  目录订阅相关的信息
        if (device.getSubscribeCycleForMobilePosition() > 0) {
            // 订阅周期已经开启，则先取消
            removeMobilePositionSubscribe(device, result -> {
                // 开启订阅
                device.setSubscribeCycleForMobilePosition(cycle);
                device.setMobilePositionSubmissionInterval(interval);
                if (cycle > 0) {
                    addMobilePositionSubscribe(device);
                }
                // 因为是异步执行，需要在这里更新下数据
                deviceMapper.updateSubscribeMobilePosition(device);
                redisCatchStorage.updateDevice(device);
            });
        } else {
            // 订阅未开启
            device.setSubscribeCycleForMobilePosition(cycle);
            device.setMobilePositionSubmissionInterval(interval);
            // 开启订阅
            addMobilePositionSubscribe(device);
            // 因为是异步执行，需要在这里更新下数据
            deviceMapper.updateSubscribeMobilePosition(device);
            redisCatchStorage.updateDevice(device);
        }
    }

    @Override
    public void updateDeviceHeartInfo(Device device) {
        Device deviceInDb = deviceMapper.query(device.getId());
        if (deviceInDb == null) {
            return;
        }
        if (!isGB28181Protocol(deviceInDb)) {
            return;
        }
        if (!Objects.equals(deviceInDb.getHeartBeatCount(), device.getHeartBeatCount()) || !Objects.equals(deviceInDb.getHeartBeatInterval(), device.getHeartBeatInterval())) {
            if (device.getHeartBeatCount() == null || device.getHeartBeatCount() <= 0) {
                device.setHeartBeatCount(3);
            }
            if (device.getHeartBeatInterval() == null || device.getHeartBeatInterval() <= 0) {
                device.setHeartBeatInterval(60);
            }
            deviceInDb.setHeartBeatCount(device.getHeartBeatCount());
            deviceInDb.setHeartBeatInterval(device.getHeartBeatInterval());
            deviceInDb.setPositionCapability(device.getPositionCapability());
            updateDevice(deviceInDb);
            // 刷新在线状态过期时间
            deviceStatusManager.add(device.getDeviceId(), getDeviceExpireTime(device));
        }
    }
}
