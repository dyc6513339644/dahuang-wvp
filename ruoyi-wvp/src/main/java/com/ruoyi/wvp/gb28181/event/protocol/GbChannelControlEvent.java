package com.ruoyi.wvp.gb28181.event.protocol;

import com.ruoyi.wvp.gb28181.bean.CommonGBChannel;
import com.ruoyi.wvp.gb28181.bean.IFrontEndControlCode;
import com.ruoyi.wvp.service.bean.ErrorCallback;
import org.springframework.context.ApplicationEvent;

import java.util.concurrent.atomic.AtomicBoolean;

/** 非国标通道控制事件，由各协议插件监听处理；无人处理时按不支持返回 */
public class GbChannelControlEvent extends ApplicationEvent {

    private final CommonGBChannel channel;
    private final IFrontEndControlCode controlCode;
    private final ErrorCallback<String> callback;
    private final AtomicBoolean handled = new AtomicBoolean(false);

    public GbChannelControlEvent(Object source, CommonGBChannel channel, IFrontEndControlCode controlCode,
                                 ErrorCallback<String> callback) {
        super(source);
        this.channel = channel;
        this.controlCode = controlCode;
        this.callback = callback;
    }

    public CommonGBChannel getChannel() {
        return channel;
    }

    public IFrontEndControlCode getControlCode() {
        return controlCode;
    }

    public ErrorCallback<String> getCallback() {
        return callback;
    }

    public void markHandled() {
        handled.set(true);
    }

    public boolean isHandled() {
        return handled.get();
    }
}
