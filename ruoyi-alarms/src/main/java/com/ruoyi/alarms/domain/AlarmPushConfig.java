package com.ruoyi.alarms.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;

/** 报警推送全局配置（表 wvp_alarm_push_config，系统只保留一行配置） */
@Data
@TableName("wvp_alarm_push_config")
public class AlarmPushConfig implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键ID */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 是否启用报警推送 */
    private Boolean enabled;

    /** 单次请求超时（毫秒） */
    private Integer timeoutMs;

    /** 创建时间 */
    private String createTime;

    /** 更新时间 */
    private String updateTime;
}
