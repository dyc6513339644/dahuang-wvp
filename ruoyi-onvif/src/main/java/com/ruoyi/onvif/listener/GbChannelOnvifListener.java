package com.ruoyi.onvif.listener;

import com.ruoyi.media.domain.MediaInfo;
import com.ruoyi.media.domain.MediaServer;
import com.ruoyi.media.domain.StreamInfo;
import com.ruoyi.media.event.hook.Hook;
import com.ruoyi.media.event.hook.HookSubscribe;
import com.ruoyi.media.event.hook.HookType;
import com.ruoyi.onvif.service.IDeviceOnvifService;
import com.ruoyi.onvif.utils.OnvifUtils;
import com.ruoyi.wvp.common.enums.ChannelDataType;
import com.ruoyi.wvp.conf.DynamicTask;
import com.ruoyi.wvp.conf.UserSetting;
import com.ruoyi.wvp.gb28181.bean.CommonGBChannel;
import com.ruoyi.wvp.gb28181.bean.Device;
import com.ruoyi.wvp.gb28181.bean.FrontEndControlCodeForFI;
import com.ruoyi.wvp.gb28181.bean.FrontEndControlCodeForPTZ;
import com.ruoyi.wvp.gb28181.bean.FrontEndControlCodeForPreset;
import com.ruoyi.wvp.gb28181.bean.IFrontEndControlCode;
import com.ruoyi.wvp.gb28181.bean.PlayException;
import com.ruoyi.wvp.gb28181.event.protocol.GbChannelControlEvent;
import com.ruoyi.wvp.gb28181.event.protocol.GbChannelPlayEvent;
import com.ruoyi.wvp.gb28181.service.IDeviceService;
import com.ruoyi.wvp.gb28181.service.IGbChannelService;
import com.ruoyi.wvp.media.service.IMediaServerService;
import com.ruoyi.wvp.service.bean.ErrorCallback;
import com.ruoyi.wvp.service.bean.InviteErrorCode;
import com.ruoyi.wvp.streamProxy.bean.StreamProxy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.util.ObjectUtils;

import javax.sip.message.Response;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/** ONVIF 协议插件：监听国标级联通用事件，处理实时点播与云台/预置位/聚焦控制 */
@Slf4j
@Component
public class GbChannelOnvifListener {

    @Autowired
    private IDeviceOnvifService deviceOnvifService;

    @Autowired
    private IGbChannelService gbChannelService;

    @Autowired
    private IDeviceService deviceService;

    @Autowired
    private IMediaServerService mediaServerService;

    @Autowired
    private HookSubscribe subscribe;

    @Autowired
    private DynamicTask dynamicTask;

    @Autowired
    private UserSetting userSetting;

    @EventListener
    public void onPlay(GbChannelPlayEvent event) {
        CommonGBChannel channel = event.getChannel();
        if (!isOnvif(channel)) {
            return;
        }
        event.markHandled();
        ErrorCallback<StreamInfo> callback = event.getCallback();
        try {
            CommonGBChannel fullChannel = resolveChannel(channel);
            String rtspUrl = fullChannel.getSrcUrl();
            if (ObjectUtils.isEmpty(rtspUrl)) {
                log.warn("[点播ONVIF通道] 通道未配置取流地址： {}({})", channel.getGbName(), channel.getGbDeviceId());
                respond(callback, Response.NOT_IMPLEMENTED, "onvif channel src url empty", null);
                return;
            }
            MediaServer mediaServer = mediaServerService.getMediaServerForMinimumLoad(null);
            if (mediaServer == null) {
                respond(callback, Response.BUSY_HERE, "no media server", null);
                return;
            }
            Device device = deviceService.getDevice(fullChannel.getDataDeviceId());
            String app = (device != null && !ObjectUtils.isEmpty(device.getDeviceId()))
                    ? device.getDeviceId() : "onvif" + fullChannel.getDataDeviceId();
            String stream = !ObjectUtils.isEmpty(fullChannel.getDeviceId()) ? fullChannel.getDeviceId() : channel.getGbDeviceId();
            StreamProxy streamProxy = new StreamProxy();
            streamProxy.setApp(app);
            streamProxy.setStream(stream);
            streamProxy.setSrcUrl(rtspUrl.trim());
            streamProxy.setType("default");
            streamProxy.setRtspType("0");
            streamProxy.setEnableAudio(fullChannel.isHasAudio());
            streamProxy.setEnableMp4(false);
            streamProxy.setEnableRemoveNoneReader(true);
            streamProxy.setEnableDisableNoneReader(false);
            streamProxy.setEnable(true);
            StreamInfo streamInfo = mediaServerService.startProxy(mediaServer, streamProxy);
            if (streamInfo == null) {
                respond(callback, Response.BUSY_HERE, "start proxy failed", null);
                return;
            }
            streamInfo.setMediaServer(mediaServer);
            streamInfo.setApp(app);
            streamInfo.setStream(stream);
            MediaInfo mediaInfo = mediaServerService.getMediaInfo(mediaServer, app, stream);
            if (mediaInfo != null) {
                respond(callback, InviteErrorCode.SUCCESS.getCode(), InviteErrorCode.SUCCESS.getMsg(), streamInfo);
                return;
            }
            AtomicBoolean finished = new AtomicBoolean(false);
            String timeOutTaskKey = UUID.randomUUID().toString();
            Hook rtpHook = Hook.getInstance(HookType.on_media_arrival, app, stream, mediaServer.getId());
            dynamicTask.startDelay(timeOutTaskKey, () -> {
                subscribe.removeSubscribe(rtpHook);
                if (finished.compareAndSet(false, true)) {
                    respond(callback, InviteErrorCode.ERROR_FOR_STREAM_TIMEOUT.getCode(),
                            InviteErrorCode.ERROR_FOR_STREAM_TIMEOUT.getMsg(), streamInfo);
                }
            }, userSetting.getPlayTimeout());
            subscribe.addSubscribe(rtpHook, (hookData) -> {
                dynamicTask.stop(timeOutTaskKey);
                subscribe.removeSubscribe(rtpHook);
                if (finished.compareAndSet(false, true)) {
                    respond(callback, InviteErrorCode.SUCCESS.getCode(), InviteErrorCode.SUCCESS.getMsg(), streamInfo);
                }
            });
        } catch (PlayException e) {
            respond(callback, e.getCode(), e.getMsg(), null);
        } catch (Exception e) {
            log.error("[点播ONVIF通道失败] 通道： {}({})", channel.getGbName(), channel.getGbDeviceId(), e);
            respond(callback, Response.BUSY_HERE, "busy here", null);
        }
    }

    @EventListener
    public void onControl(GbChannelControlEvent event) {
        CommonGBChannel channel = event.getChannel();
        if (!isOnvif(channel)) {
            return;
        }
        event.markHandled();
        ErrorCallback<String> callback = event.getCallback();
        IFrontEndControlCode controlCode = event.getControlCode();
        CommonGBChannel fullChannel = resolveChannel(channel);
        if (controlCode instanceof FrontEndControlCodeForPTZ) {
            handlePtz(fullChannel, (FrontEndControlCodeForPTZ) controlCode, callback);
        } else if (controlCode instanceof FrontEndControlCodeForPreset) {
            handlePreset(fullChannel, (FrontEndControlCodeForPreset) controlCode, callback);
        } else if (controlCode instanceof FrontEndControlCodeForFI) {
            handleFi(fullChannel, (FrontEndControlCodeForFI) controlCode, callback);
        } else {
            respond(callback, Response.NOT_IMPLEMENTED, "channel does not support control", null);
        }
    }

    private void handlePtz(CommonGBChannel channel, FrontEndControlCodeForPTZ code, ErrorCallback<String> callback) {
        try {
            double x = code.getPan() == null ? 0 : (code.getPan() == 1 ? 1 : -1) * normalizeSpeed(code.getPanSpeed());
            // 国标 tilt：0 上 / 1 下；ONVIF y 轴向上为正
            double y = code.getTilt() == null ? 0 : (code.getTilt() == 1 ? -1 : 1) * normalizeSpeed(code.getTiltSpeed());
            double z = code.getZoom() == null ? 0 : (code.getZoom() == 1 ? 1 : -1) * normalizeSpeed(code.getZoomSpeed());
            deviceOnvifService.continuousMoveByChannelId((long) channel.getGbId(), x, y, z, "");
            respond(callback, Response.OK, "OK", null);
        } catch (Exception e) {
            log.warn("[通用通道] ONVIF云台控制失败， 通道： {}", channel.getGbId(), e);
            respond(callback, Response.BUSY_HERE, "busy here", null);
        }
    }

    private void handlePreset(CommonGBChannel channel, FrontEndControlCodeForPreset code, ErrorCallback<String> callback) {
        Integer presetId = code.getPresetId();
        if (presetId == null || code.getCode() == null) {
            respond(callback, Response.NOT_IMPLEMENTED, "invalid preset command", null);
            return;
        }
        try {
            Long onvifChannelId = (long) channel.getGbId();
            String presetKey = String.valueOf(presetId);
            String token = resolvePresetToken(onvifChannelId, presetKey);
            switch (code.getCode()) {
                case 1:
                    deviceOnvifService.addPresetByChannelId(onvifChannelId, presetKey);
                    break;
                case 2:
                    deviceOnvifService.gotoPresetByChannelId(onvifChannelId, token);
                    break;
                case 3:
                    deviceOnvifService.removePresetByChannelId(onvifChannelId, token);
                    break;
                default:
                    respond(callback, Response.NOT_IMPLEMENTED, "unsupported preset command", null);
                    return;
            }
            respond(callback, Response.OK, "OK", null);
        } catch (Exception e) {
            log.warn("[通用通道] ONVIF预置位控制失败， 通道： {}", channel.getGbId(), e);
            respond(callback, Response.BUSY_HERE, "busy here", null);
        }
    }

    private void handleFi(CommonGBChannel channel, FrontEndControlCodeForFI code, ErrorCallback<String> callback) {
        if (code.getFocus() == null) {
            respond(callback, Response.NOT_IMPLEMENTED, "channel does not support iris", null);
            return;
        }
        try {
            // 国标 focus：0 近 / 1 远；ONVIF focus speed > 0 为远焦
            float speed = (float) ((code.getFocus() == 1 ? 1 : -1) * normalizeSpeed(code.getFocusSpeed()));
            deviceOnvifService.focusMoveByChannelId((long) channel.getGbId(), speed);
            respond(callback, Response.OK, "OK", null);
        } catch (Exception e) {
            log.warn("[通用通道] ONVIF聚焦控制失败， 通道： {}", channel.getGbId(), e);
            respond(callback, Response.BUSY_HERE, "busy here", null);
        }
    }

    private boolean isOnvif(CommonGBChannel channel) {
        return channel != null && channel.getDataType() != null
                && channel.getDataType() == ChannelDataType.ONVIF.value;
    }

    private CommonGBChannel resolveChannel(CommonGBChannel channel) {
        if (channel == null || channel.getGbId() <= 0) {
            return channel;
        }
        try {
            CommonGBChannel full = gbChannelService.getOne(channel.getGbId());
            return full != null ? full : channel;
        } catch (Exception e) {
            return channel;
        }
    }

    /** 国标速度 0~255 归一化到 ONVIF 的 -1~1 */
    private double normalizeSpeed(Integer speed) {
        if (speed == null || speed <= 0) {
            return 0.5;
        }
        return Math.min(1.0, speed / 255.0);
    }

    /** ONVIF 预置位按 token/名称匹配国标编号，匹配不到时直接用编号作为 token */
    private String resolvePresetToken(Long onvifChannelId, String presetKey) {
        try {
            List<OnvifUtils.PresetInfo> presets = deviceOnvifService.getPresetListByChannelId(onvifChannelId);
            if (!ObjectUtils.isEmpty(presets)) {
                for (OnvifUtils.PresetInfo preset : presets) {
                    if (presetKey.equals(preset.getToken()) || presetKey.equals(preset.getName())
                            || ("预置位" + presetKey).equals(preset.getName())) {
                        return preset.getToken();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return presetKey;
    }

    private <T> void respond(ErrorCallback<T> callback, int code, String msg, T data) {
        if (callback == null) {
            return;
        }
        try {
            callback.run(code, msg, data);
        } catch (Exception e) {
            log.warn("[ONVIF级联事件] 回调失败：{}", e.getMessage());
        }
    }
}
