package com.ruoyi.wvp.gb28181.task.deviceSubscribe;

import com.ruoyi.wvp.gb28181.bean.SipTransactionInfo;
import lombok.Data;

/** 设备订阅任务快照（持久化到 Redis） */
@Data
public class SubscribeTaskInfo {

    private String deviceId;

    private SipTransactionInfo transactionInfo;

    private String name;

    private String key;

    /** 过期时间，单位：秒 */
    private long expireTime;
}
