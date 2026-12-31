package com.ruoyi.wvp.gb28181.event.device;

import lombok.Getter;
import lombok.Setter;
import org.springframework.context.ApplicationEvent;

import java.util.Set;

/** 设备在线状态到期事件 */
@Getter
@Setter
public class DeviceOfflineEvent extends ApplicationEvent {

    private Set<String> deviceIds;

    public DeviceOfflineEvent(Object source) {
        super(source);
    }
}
