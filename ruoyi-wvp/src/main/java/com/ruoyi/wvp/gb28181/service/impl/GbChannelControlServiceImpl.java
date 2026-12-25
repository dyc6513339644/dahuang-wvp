package com.ruoyi.wvp.gb28181.service.impl;

import com.ruoyi.wvp.gb28181.bean.*;
import com.ruoyi.wvp.gb28181.event.protocol.GbChannelControlEvent;
import com.ruoyi.wvp.gb28181.service.IGbChannelControlService;
import com.ruoyi.wvp.service.bean.ErrorCallback;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import javax.sip.message.Response;

/** 通用通道控制：控制指令统一走事件交给协议插件，无人处理按不支持返回 */
@Service
@Slf4j
public class GbChannelControlServiceImpl implements IGbChannelControlService {

    @Autowired
    private ApplicationEventPublisher applicationEventPublisher;

    @Override
    public void ptz(CommonGBChannel channel, IFrontEndControlCode frontEndControlCode, ErrorCallback<String> callback) {
        log.info("[通用通道] 云台控制， 通道： {}， 类型： {}", channel.getGbId(), channel.getDataType());
        dispatch(channel, frontEndControlCode, callback, "channel does not support ptz");
    }

    @Override
    public void preset(CommonGBChannel channel, IFrontEndControlCode frontEndControlCode, ErrorCallback<String> callback) {
        log.info("[通用通道] 预置位控制， 通道： {}， 类型： {}", channel.getGbId(), channel.getDataType());
        dispatch(channel, frontEndControlCode, callback, "channel does not support preset");
    }

    @Override
    public void fi(CommonGBChannel channel, IFrontEndControlCode frontEndControlCode, ErrorCallback<String> callback) {
        log.info("[通用通道] FI控制， 通道： {}， 类型： {}", channel.getGbId(), channel.getDataType());
        dispatch(channel, frontEndControlCode, callback, "channel does not support fi");
    }

    @Override
    public void tour(CommonGBChannel channel, IFrontEndControlCode frontEndControlCode, ErrorCallback<String> callback) {
        unsupported("channel does not support tour", callback);
    }

    @Override
    public void scan(CommonGBChannel channel, IFrontEndControlCode frontEndControlCode, ErrorCallback<String> callback) {
        unsupported("channel does not support scan", callback);
    }

    @Override
    public void auxiliary(CommonGBChannel channel, IFrontEndControlCode frontEndControlCode, ErrorCallback<String> callback) {
        unsupported("channel does not support auxiliary", callback);
    }

    /** 控制指令通过事件交给协议插件处理，无人处理时返回不支持 */
    private void dispatch(CommonGBChannel channel, IFrontEndControlCode frontEndControlCode,
                          ErrorCallback<String> callback, String unsupportedMsg) {
        GbChannelControlEvent event = new GbChannelControlEvent(this, channel, frontEndControlCode, callback);
        applicationEventPublisher.publishEvent(event);
        if (!event.isHandled()) {
            unsupported(unsupportedMsg, callback);
        }
    }

    private void unsupported(String msg, ErrorCallback<String> callback) {
        callback.run(Response.NOT_IMPLEMENTED, msg, null);
    }
}
