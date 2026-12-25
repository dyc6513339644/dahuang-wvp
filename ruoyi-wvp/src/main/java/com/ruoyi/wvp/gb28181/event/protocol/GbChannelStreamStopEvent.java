package com.ruoyi.wvp.gb28181.event.protocol;

import com.ruoyi.wvp.gb28181.bean.CommonGBChannel;
import org.springframework.context.ApplicationEvent;

/** 上级停止观看且已无观看者事件，通知协议插件释放设备侧会话 */
public class GbChannelStreamStopEvent extends ApplicationEvent {

    private final CommonGBChannel channel;
    private final String app;
    private final String stream;

    public GbChannelStreamStopEvent(Object source, CommonGBChannel channel, String app, String stream) {
        super(source);
        this.channel = channel;
        this.app = app;
        this.stream = stream;
    }

    public CommonGBChannel getChannel() {
        return channel;
    }

    public String getApp() {
        return app;
    }

    public String getStream() {
        return stream;
    }
}
