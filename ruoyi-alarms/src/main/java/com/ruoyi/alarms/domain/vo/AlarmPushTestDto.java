package com.ruoyi.alarms.domain.vo;

import lombok.Data;

/** 单个地址测试推送入参 */
@Data
public class AlarmPushTestDto {

    private String pushUrl;

    private String requestMethod;

    private String headers;

    private Integer timeoutMs;
}
