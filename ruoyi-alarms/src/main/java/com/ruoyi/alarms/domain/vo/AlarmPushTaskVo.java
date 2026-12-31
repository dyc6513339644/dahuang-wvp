package com.ruoyi.alarms.domain.vo;

import lombok.Data;

/** 报警推送记录展示对象，设备/通道/类型从推送报文里解出 */
@Data
public class AlarmPushTaskVo {

    private Long id;

    private String eventId;

    private Long alarmId;

    private String deviceName;

    private String channelName;

    private String alarmTypeName;

    private String alarmTime;

    private String alarmDesc;

    private String pushUrl;

    private Integer status;

    private Integer retryCount;

    private Long nextPushTime;

    private String lastPushTime;

    private Integer lastHttpStatus;

    private String lastResponse;

    private String createTime;
}
