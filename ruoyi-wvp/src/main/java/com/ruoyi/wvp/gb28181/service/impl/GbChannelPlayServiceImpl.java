package com.ruoyi.wvp.gb28181.service.impl;

import com.ruoyi.media.domain.StreamInfo;
import com.ruoyi.wvp.common.enums.ChannelDataType;
import com.ruoyi.wvp.conf.UserSetting;
import com.ruoyi.wvp.gb28181.bean.CommonGBChannel;
import com.ruoyi.wvp.gb28181.bean.InviteInfo;
import com.ruoyi.wvp.gb28181.bean.Platform;
import com.ruoyi.wvp.gb28181.bean.PlayException;
import com.ruoyi.wvp.gb28181.event.protocol.GbChannelPlayEvent;
import com.ruoyi.wvp.gb28181.event.protocol.GbChannelPlaybackEvent;
import com.ruoyi.wvp.gb28181.service.IGbChannelPlayService;
import com.ruoyi.wvp.gb28181.service.IPlayService;
import com.ruoyi.wvp.service.bean.ErrorCallback;
import com.ruoyi.wvp.streamProxy.service.IStreamProxyPlayService;
import com.ruoyi.wvp.streamPush.service.IStreamPushPlayService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import javax.sip.message.Response;

@Slf4j
@Service
public class GbChannelPlayServiceImpl implements IGbChannelPlayService {

    @Autowired
    private IPlayService deviceChannelPlayService;

    @Autowired
    private IStreamProxyPlayService streamProxyPlayService;

    @Autowired
    private IStreamPushPlayService streamPushPlayService;

    @Autowired
    private UserSetting userSetting;

    @Autowired
    private ApplicationEventPublisher applicationEventPublisher;


    @Override
    public void start(CommonGBChannel channel, InviteInfo inviteInfo, Platform platform, ErrorCallback<StreamInfo> callback) {
        if (channel == null || inviteInfo == null || callback == null || channel.getDataType() == null) {
            log.warn("[通用通道点播] 参数异常, channel: {}, inviteInfo: {}, callback: {}", channel != null, inviteInfo != null, callback != null);
            throw new PlayException(Response.SERVER_INTERNAL_ERROR, "server internal error");
        }
        log.info("[点播通用通道] 类型：{}， 通道： {}({})", inviteInfo.getSessionName(), channel.getGbName(), channel.getGbDeviceId());
        if ("Play".equalsIgnoreCase(inviteInfo.getSessionName())) {
            play(channel, platform, userSetting.getRecordSip(), callback);
        }else if ("Playback".equalsIgnoreCase(inviteInfo.getSessionName())) {
            if (channel.getDataType() == ChannelDataType.GB28181.value) {
                // 国标通道
                playbackGbDeviceChannel(channel, inviteInfo.getStartTime(), inviteInfo.getStopTime(), callback);
            } else {
                // 其他协议走事件解耦，由对应协议模块监听处理
                GbChannelPlaybackEvent event = new GbChannelPlaybackEvent(this, channel,
                        inviteInfo.getStartTime(), inviteInfo.getStopTime(), callback);
                applicationEventPublisher.publishEvent(event);
                if (!event.isHandled()) {
                    log.info("[回放通用通道] 通道不支持录像回放： {}({})， 类型：{}", channel.getGbName(), channel.getGbDeviceId(), channel.getDataType());
                    throw new PlayException(Response.NOT_IMPLEMENTED, "channel does not support playback");
                }
            }
        }else if ("Download".equalsIgnoreCase(inviteInfo.getSessionName())) {
            if (channel.getDataType() == ChannelDataType.GB28181.value) {
                int downloadSpeed = 4;
                try {
                    if (inviteInfo.getDownloadSpeed() != null){
                        downloadSpeed = Integer.parseInt(inviteInfo.getDownloadSpeed());
                    }
                }catch (Exception ignored) {}

                // 国标通道
                downloadGbDeviceChannel(channel, inviteInfo.getStartTime(), inviteInfo.getStopTime(), downloadSpeed, callback);
            } else {
                log.info("[下载通用通道录像] 通道不支持录像下载： {}({})， 类型：{}", channel.getGbName(), channel.getGbDeviceId(), channel.getDataType());
                throw new PlayException(Response.NOT_IMPLEMENTED, "channel does not support download");
            }
        }else {
            // 不支持的点播方式
            log.info("[点播通用通道] 不支持的点播方式：{}， {}({})", inviteInfo.getSessionName(), channel.getGbName(), channel.getGbDeviceId());
            throw new PlayException(Response.NOT_IMPLEMENTED, "play type not supported");
        }
    }

    @Override
    public void play(CommonGBChannel channel, Platform platform, Boolean record, ErrorCallback<StreamInfo> callback) {
        if (channel.getDataType() == ChannelDataType.GB28181.value) {
            // 国标通道
            playGbDeviceChannel(channel, record, callback);
        } else if (channel.getDataType() == ChannelDataType.STREAM_PROXY.value) {
            // 拉流代理
            playProxy(channel, record, callback);
        } else if (channel.getDataType() == ChannelDataType.STREAM_PUSH.value) {
            if (platform != null) {
                // 推流
                playPush(channel, platform.getServerGBId(), platform.getName(), callback);
            }else {
                // 推流
                playPush(channel, null, null, callback);
            }
        } else {
            // 其他协议走事件解耦，由对应协议模块监听处理
            GbChannelPlayEvent event = new GbChannelPlayEvent(this, channel, callback);
            applicationEventPublisher.publishEvent(event);
            if (!event.isHandled()) {
                log.info("[点播通用通道] 通道协议不支持实时点播： {}({})， 类型：{}", channel.getGbName(), channel.getGbDeviceId(), channel.getDataType());
                throw new PlayException(Response.NOT_IMPLEMENTED, "channel does not support play");
            }
        }
    }

    @Override
    public void playGbDeviceChannel(CommonGBChannel channel, Boolean record, ErrorCallback<StreamInfo> callback){
        // 国标通道
        try {
            deviceChannelPlayService.play(channel, record, callback);
        } catch (PlayException e) {
            callback.run(e.getCode(), e.getMsg(), null);
        } catch (Exception e) {
            log.error("[点播失败] {}({})", channel.getGbName(), channel.getGbDeviceId(), e);
            callback.run(Response.BUSY_HERE, "busy here", null);
        }
    }

    @Override
    public void playProxy(CommonGBChannel channel, Boolean record, ErrorCallback<StreamInfo> callback){
        // 拉流代理通道
        try {
            streamProxyPlayService.start(channel.getDataDeviceId(), record, callback);
        }catch (Exception e) {
            callback.run(Response.BUSY_HERE, "busy here", null);
        }
    }

    @Override
    public void playPush(CommonGBChannel channel, String platformDeviceId, String platformName, ErrorCallback<StreamInfo> callback){
        // 推流
        try {
            streamPushPlayService.start(channel.getDataDeviceId(), callback, platformDeviceId, platformName);
        }catch (PlayException e) {
            callback.run(e.getCode(), e.getMsg(), null);
        }catch (Exception e) {
            log.error("[点播推流通道失败] 通道： {}({})", channel.getGbName(), channel.getGbDeviceId(), e);
            callback.run(Response.BUSY_HERE, "busy here", null);
        }
    }

    private void playbackGbDeviceChannel(CommonGBChannel channel, Long startTime, Long stopTime, ErrorCallback<StreamInfo> callback){
        try {
            deviceChannelPlayService.playBack(channel, startTime, stopTime, callback);
        } catch (PlayException e) {
            callback.run(e.getCode(), e.getMsg(), null);
        } catch (Exception e) {
            callback.run(Response.BUSY_HERE, "busy here", null);
        }
    }

    private void downloadGbDeviceChannel(CommonGBChannel channel, Long startTime, Long stopTime, Integer downloadSpeed,
                                         ErrorCallback<StreamInfo> callback){
        try {
            deviceChannelPlayService.download(channel, startTime, stopTime, downloadSpeed, callback);
        } catch (PlayException e) {
            callback.run(e.getCode(), e.getMsg(), null);
        } catch (Exception e) {
            callback.run(Response.BUSY_HERE, "busy here", null);
        }
    }
}
