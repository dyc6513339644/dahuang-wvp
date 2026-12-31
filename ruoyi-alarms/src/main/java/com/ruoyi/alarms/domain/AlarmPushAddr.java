package com.ruoyi.alarms.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;

/** 报警推送地址（表 wvp_alarm_push_addr，每个地址独立开关、请求方式、请求头，最多 5 个） */
@Data
@TableName("wvp_alarm_push_addr")
public class AlarmPushAddr implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 最多配置的推送地址数量 */
    public static final int MAX_COUNT = 5;

    /** 默认请求方式 */
    public static final String DEFAULT_METHOD = "POST";

    /** 主键ID */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 接口名称 */
    private String name;

    /** 该地址是否启用 */
    private Boolean enabled;

    /** 第三方接收地址（http/https） */
    private String pushUrl;

    /** 请求方式：GET/POST/PUT/PATCH */
    private String requestMethod;

    /** 自定义请求头（JSON 对象，可空） */
    private String headers;

    /** 创建时间 */
    private String createTime;

    /** 更新时间 */
    private String updateTime;
}
