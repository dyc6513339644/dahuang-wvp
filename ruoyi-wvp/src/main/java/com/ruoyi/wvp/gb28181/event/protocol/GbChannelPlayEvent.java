package com.ruoyi.wvp.gb28181.event.protocol;

import com.ruoyi.media.domain.StreamInfo;
import com.ruoyi.wvp.gb28181.bean.CommonGBChannel;
import com.ruoyi.wvp.service.bean.ErrorCallback;
import org.springframework.context.ApplicationEvent;

import java.util.concurrent.atomic.AtomicBoolean;

/** 非国标通道实时点播事件，由各协议插件监听处理；无人处理时按不支持返回 */
public class GbChannelPlayEvent extends ApplicationEvent {

    private final CommonGBChannel channel;
    private final ErrorCallback<StreamInfo> callback;
    private final AtomicBoolean handled = new AtomicBoolean(false);

    public GbChannelPlayEvent(Object source, CommonGBChannel channel, ErrorCallback<StreamInfo> callback) {
        super(source);
        this.channel = channel;
        this.callback = callback;
    }

    public CommonGBChannel getChannel() {
        return channel;
    }

    public ErrorCallback<StreamInfo> getCallback() {
        return callback;
    }

    public void markHandled() {
        handled.set(true);
    }

    public boolean isHandled() {
        return handled.get();
    }
}
