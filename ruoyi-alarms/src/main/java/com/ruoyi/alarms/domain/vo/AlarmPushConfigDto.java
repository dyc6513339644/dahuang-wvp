package com.ruoyi.alarms.domain.vo;

import lombok.Data;

import java.util.List;

/** 报警推送配置入参/出参对象（全局配置 + 地址列表） */
@Data
public class AlarmPushConfigDto {

    private Boolean enabled;

    private Integer timeoutMs;

    private List<AlarmPushAddrDto> addrs;
}
