package com.ruoyi.wvp.gb28181.service.impl;

import com.ruoyi.media.domain.MediaServer;
import com.ruoyi.media.domain.SSRCInfo;
import com.ruoyi.wvp.common.InviteInfo;
import com.ruoyi.wvp.common.InviteSessionType;
import com.ruoyi.wvp.gb28181.bean.CommonGBChannel;
import com.ruoyi.wvp.gb28181.bean.Device;
import com.ruoyi.wvp.gb28181.bean.DeviceChannel;
import com.ruoyi.wvp.gb28181.bean.Platform;
import com.ruoyi.wvp.gb28181.bean.SsrcTransaction;
import com.ruoyi.wvp.gb28181.service.IDialogTerminationService;
import com.ruoyi.wvp.gb28181.service.IInviteStreamService;
import com.ruoyi.wvp.gb28181.session.AudioBroadcastManager;
import com.ruoyi.wvp.gb28181.session.SipInviteSessionManager;
import com.ruoyi.wvp.gb28181.transmit.cmd.ISIPCommander;
import com.ruoyi.wvp.gb28181.transmit.cmd.ISIPCommanderForPlatform;
import com.ruoyi.wvp.media.service.IMediaServerService;
import com.ruoyi.wvp.service.IReceiveRtpServerService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Slf4j
@Service
public class DialogTerminationServiceImpl implements IDialogTerminationService {

    @Autowired
    private SipInviteSessionManager sessionManager;

    @Autowired
    private ISIPCommander commander;

    @Autowired
    private ISIPCommanderForPlatform commanderForPlatform;

    @Autowired
    private AudioBroadcastManager audioBroadcastManager;

    @Autowired
    private IMediaServerService mediaServerService;

    @Autowired
    private IReceiveRtpServerService receiveRtpServerService;

    @Autowired
    private IInviteStreamService inviteStreamService;

    @Override
    public int stopDevice(Device device, DeviceChannel channel, InviteSessionType type, String stream) {
        if (device == null || channel == null) {
            return 0;
        }
        Map<String, SsrcTransaction> result = new LinkedHashMap<>();
        for (SsrcTransaction transaction : sessionManager.getSsrcTransactionsByDeviceChannel(
                device.getDeviceId(), channel.getId(), type)) {
            if (matchesDevice(transaction, device, channel, type, stream)) {
                add(result, transaction);
            }
        }

        for (SsrcTransaction transaction : sessionManager.getAllStreamIndex()) {
            if (!matchesDevice(transaction, device, channel, type, stream)) {
                continue;
            }
            add(result, transaction);
        }

        int failed = 0;
        boolean audioSession = false;
        Set<String> sentDialogCallIds = new HashSet<>();
        for (SsrcTransaction transaction : result.values()) {
            if (transaction == null || transaction.getSipTransactionInfo() == null) {
                log.warn("[Dialog终止] 事务缺少 SipTransactionInfo, callId={}",
                        transaction == null ? null : transaction.getCallId());
                failed++;
                continue;
            }
            String dialogCallId = resolveDialogCallId(transaction);
            if (dialogCallId == null) {
                failed++;
                continue;
            }
            if (InviteSessionType.BROADCAST.equals(transaction.getType())
                    || InviteSessionType.TALK.equals(transaction.getType())) {
                audioSession = true;
            }
            if (!sentDialogCallIds.add(dialogCallId)) {
                removeTransaction(transaction, dialogCallId);
                continue;
            }
            try {
                if (InviteSessionType.BROADCAST.equals(transaction.getType())) {
                    commander.streamByeCmdForDeviceInvite(device, channel.getDeviceId(),
                            transaction.getSipTransactionInfo(), null);
                } else {
                    commander.streamByeCmd(device, channel.getDeviceId(),
                            transaction.getSipTransactionInfo(), null);
                }
            } catch (Exception e) {
                log.warn("[Dialog终止] 设备 BYE 发送失败, deviceId={}, channelId={}, callId={}",
                        device.getDeviceId(), channel.getDeviceId(), transaction.getCallId(), e);
                failed++;
                continue;
            }
            removeTransaction(transaction, dialogCallId);
        }

        if (audioSession) {
            audioBroadcastManager.del(channel.getId());
        }
        closeRtpStreams(result.values());
        return failed;
    }

    @Override
    public int stopDeviceByStream(Device device, DeviceChannel channel, String app, String stream) {
        if (device == null || channel == null || stream == null) {
            return 0;
        }
        Map<String, SsrcTransaction> result = new LinkedHashMap<>();
        for (SsrcTransaction transaction : sessionManager.getSsrcTransactionsByStream(app, stream)) {
            if (matchesDevice(transaction, device, channel, null, stream)) {
                add(result, transaction);
            }
        }
        for (SsrcTransaction transaction : sessionManager.getAllStreamIndex()) {
            if (matchesDevice(transaction, device, channel, null, stream)
                    && Objects.equals(app, transaction.getApp())) {
                add(result, transaction);
            }
        }

        int failed = 0;
        Set<String> sentDialogCallIds = new HashSet<>();
        for (SsrcTransaction transaction : result.values()) {
            if (transaction == null || transaction.getSipTransactionInfo() == null) {
                failed++;
                continue;
            }
            String dialogCallId = resolveDialogCallId(transaction);
            if (dialogCallId == null) {
                failed++;
                continue;
            }
            if (sentDialogCallIds.add(dialogCallId)) {
                try {
                    if (InviteSessionType.BROADCAST.equals(transaction.getType())) {
                        commander.streamByeCmdForDeviceInvite(device, channel.getDeviceId(),
                                transaction.getSipTransactionInfo(), null);
                    } else {
                        commander.streamByeCmd(device, channel.getDeviceId(),
                                transaction.getSipTransactionInfo(), null);
                    }
                } catch (Exception e) {
                    log.warn("[Dialog终止] 流离开 BYE 发送失败, stream={}, callId={}",
                            stream, transaction.getCallId(), e);
                    failed++;
                    continue;
                }
            }
            removeTransaction(transaction, dialogCallId);
        }
        closeRtpStreams(result.values());
        return failed;
    }

    @Override
    public int stopPlatform(Platform platform, CommonGBChannel channel,
                            InviteSessionType type, String stream) {
        if (platform == null || channel == null) {
            return 0;
        }
        Map<String, SsrcTransaction> result = new LinkedHashMap<>();
        for (SsrcTransaction transaction : sessionManager.getSsrcTransactionsByPlatformChannel(
                platform.getServerGBId(), channel.getGbId(), type)) {
            if (transaction == null || transaction.getPlatformId() == null) {
                continue;
            }
            if (stream != null && !Objects.equals(stream, transaction.getStream())) {
                continue;
            }
            add(result, transaction);
        }

        for (SsrcTransaction transaction : sessionManager.getAllStreamIndex()) {
            if (transaction == null || transaction.getPlatformId() == null) {
                continue;
            }
            if (!Objects.equals(platform.getServerGBId(), transaction.getPlatformId())) {
                continue;
            }
            if (!Objects.equals(channel.getGbId(), transaction.getChannelId())) {
                continue;
            }
            if (type != null && !Objects.equals(type, transaction.getType())) {
                continue;
            }
            if (stream != null && !Objects.equals(stream, transaction.getStream())) {
                continue;
            }
            add(result, transaction);
        }

        int failed = 0;
        Set<String> sentDialogCallIds = new HashSet<>();
        for (SsrcTransaction transaction : result.values()) {
            if (transaction == null || transaction.getSipTransactionInfo() == null) {
                failed++;
                continue;
            }
            String dialogCallId = resolveDialogCallId(transaction);
            if (dialogCallId == null) {
                failed++;
                continue;
            }
            if (sentDialogCallIds.add(dialogCallId)) {
                try {
                    String removeCallId = transaction.getCallId() != null
                            ? transaction.getCallId() : dialogCallId;
                    commanderForPlatform.streamByeCmd(platform, channel,
                            transaction.getApp(), transaction.getStream(), removeCallId, null);
                } catch (Exception e) {
                    log.warn("[Dialog终止] 平台 BYE 发送失败, platformId={}, channelId={}, callId={}",
                            platform.getServerGBId(), channel.getGbId(), transaction.getCallId(), e);
                    failed++;
                    continue;
                }
            }
            removeTransaction(transaction, dialogCallId);
        }
        closeRtpStreams(result.values());
        return failed;
    }

    private String resolveDialogCallId(SsrcTransaction transaction) {
        String dialogCallId = transaction.getSipTransactionInfo() != null
                ? transaction.getSipTransactionInfo().getCallId() : null;
        if (dialogCallId == null) {
            dialogCallId = transaction.getCallId();
        }
        return dialogCallId;
    }

    private void removeTransaction(SsrcTransaction transaction, String dialogCallId) {
        String removeCallId = transaction.getCallId() != null ? transaction.getCallId() : dialogCallId;
        sessionManager.removeByCallId(removeCallId);
    }

    /** 关闭事务对应的 RTP 收流，优先使用 InviteInfo.ssrcInfo 以停止超时任务并按池规则释放 SSRC */
    private void closeRtpStreams(Collection<SsrcTransaction> transactions) {
        Set<String> closed = new HashSet<>();
        for (SsrcTransaction transaction : transactions) {
            if (transaction == null || transaction.getApp() == null
                    || transaction.getStream() == null || transaction.getMediaServerId() == null) {
                continue;
            }
            String key = transaction.getMediaServerId() + "|"
                    + transaction.getApp() + "|" + transaction.getStream();
            if (!closed.add(key)) {
                continue;
            }
            MediaServer mediaServer = mediaServerService.getOne(transaction.getMediaServerId());
            if (mediaServer == null) {
                continue;
            }
            SSRCInfo ssrcInfo = resolveSsrcInfo(transaction);
            receiveRtpServerService.closeRTPServer(mediaServer, ssrcInfo);
        }
    }

    private SSRCInfo resolveSsrcInfo(SsrcTransaction transaction) {
        InviteInfo inviteInfo = null;
        try {
            inviteInfo = inviteStreamService.getInviteInfo(transaction.getType(),
                    transaction.getChannelId(), transaction.getStream());
        } catch (Exception e) {
            log.warn("[Dialog终止] 查询 InviteInfo 异常, stream={}", transaction.getStream(), e);
        }
        if (inviteInfo != null && inviteInfo.getSsrcInfo() != null
                && Objects.equals(transaction.getStream(), inviteInfo.getSsrcInfo().getStream())) {
            return inviteInfo.getSsrcInfo();
        }
        return new SSRCInfo(0, transaction.getSsrc(), transaction.getApp(),
                transaction.getStream(), null);
    }

    private boolean matchesDevice(SsrcTransaction transaction, Device device,
                                  DeviceChannel channel, InviteSessionType type, String stream) {
        if (transaction == null || transaction.getPlatformId() != null) {
            return false;
        }
        if (!Objects.equals(device.getDeviceId(), transaction.getDeviceId())) {
            return false;
        }
        if (!Objects.equals(channel.getId(), transaction.getChannelId())) {
            return false;
        }
        if (type != null && !Objects.equals(type, transaction.getType())) {
            return false;
        }
        return stream == null || Objects.equals(stream, transaction.getStream());
    }

    private void addAll(Map<String, SsrcTransaction> result, List<SsrcTransaction> transactions) {
        if (transactions == null) {
            return;
        }
        for (SsrcTransaction transaction : transactions) {
            add(result, transaction);
        }
    }

    private void add(Map<String, SsrcTransaction> result, SsrcTransaction transaction) {
        if (transaction == null) {
            return;
        }
        String key = transaction.getCallId();
        if (key == null && transaction.getSipTransactionInfo() != null) {
            key = transaction.getSipTransactionInfo().getCallId();
        }
        if (key == null) {
            key = System.identityHashCode(transaction) + "";
        }
        result.putIfAbsent(key, transaction);
    }
}
