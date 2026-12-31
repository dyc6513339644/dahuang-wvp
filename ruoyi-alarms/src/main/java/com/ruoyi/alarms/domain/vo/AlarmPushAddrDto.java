package com.ruoyi.alarms.domain.vo;

import lombok.Data;

/** 报警推送地址配置对象 */
@Data
public class AlarmPushAddrDto {

    private Long id;

    private String name;

    private Boolean enabled;

    private String pushUrl;

    private String requestMethod;

    private String headers;

    private String createTime;

    private String updateTime;
}
