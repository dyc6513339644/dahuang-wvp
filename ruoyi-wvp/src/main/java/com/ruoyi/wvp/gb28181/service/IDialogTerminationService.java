package com.ruoyi.wvp.gb28181.service;

import com.ruoyi.wvp.common.InviteSessionType;
import com.ruoyi.wvp.gb28181.bean.CommonGBChannel;
import com.ruoyi.wvp.gb28181.bean.Device;
import com.ruoyi.wvp.gb28181.bean.DeviceChannel;
import com.ruoyi.wvp.gb28181.bean.Platform;

/** SIP Dialog 终止服务：收集事务、发送 BYE、清理事务与收流资源 */
public interface IDialogTerminationService {

    /** 停止设备侧事务，type 为 null 时停止该通道全部设备侧类型，返回 BYE 失败数量 */
    int stopDevice(Device device, DeviceChannel channel, InviteSessionType type, String stream);

    /** 按流停止设备侧事务，用于媒体流离开事件 */
    int stopDeviceByStream(Device device, DeviceChannel channel, String app, String stream);

    /** 停止平台侧事务，type 为 null 时停止该通道全部平台侧类型，返回 BYE 失败数量 */
    int stopPlatform(Platform platform, CommonGBChannel channel, InviteSessionType type, String stream);
}
