package com.ruoyi.wvp.gb28181.event.protocol;

import com.ruoyi.wvp.gb28181.bean.CommonGBChannel;
import com.ruoyi.wvp.gb28181.bean.RecordInfo;
import com.ruoyi.wvp.service.bean.ErrorCallback;
import org.springframework.context.ApplicationEvent;

import java.util.concurrent.atomic.AtomicBoolean;

/** 非国标通道录像查询事件，由各协议插件监听处理；无人处理时按空录像列表兼容返回 */
public class GbChannelRecordQueryEvent extends ApplicationEvent {

    private final CommonGBChannel channel;
    private final String channelId;
    private final String sn;
    private final String startTime;
    private final String endTime;
    private final String type;
    private final ErrorCallback<RecordInfo> callback;
    private final AtomicBoolean handled = new AtomicBoolean(false);

    public GbChannelRecordQueryEvent(Object source, CommonGBChannel channel, String channelId, String sn,
                                     String startTime, String endTime, String type,
                                     ErrorCallback<RecordInfo> callback) {
        super(source);
        this.channel = channel;
        this.channelId = channelId;
        this.sn = sn;
        this.startTime = startTime;
        this.endTime = endTime;
        this.type = type;
        this.callback = callback;
    }

    public CommonGBChannel getChannel() {
        return channel;
    }

    public String getChannelId() {
        return channelId;
    }

    public String getSn() {
        return sn;
    }

    public String getStartTime() {
        return startTime;
    }

    public String getEndTime() {
        return endTime;
    }

    public String getType() {
        return type;
    }

    public ErrorCallback<RecordInfo> getCallback() {
        return callback;
    }

    public void markHandled() {
        handled.set(true);
    }

    public boolean isHandled() {
        return handled.get();
    }
}
