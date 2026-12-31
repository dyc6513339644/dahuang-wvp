package com.ruoyi.alarms.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;

/** 报警推送任务（表 wvp_alarm_push_task）：立即推送 + 失败按 1/5/15 分钟重试，重试耗尽标记失败 */
@Data
@TableName("wvp_alarm_push_task")
public class AlarmPushTask implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 待推送 */
    public static final int STATUS_PENDING = 0;
    /** 推送中（已领取） */
    public static final int STATUS_PUSHING = 1;
    /** 推送成功 */
    public static final int STATUS_SUCCESS = 2;
    /** 失败（重试耗尽） */
    public static final int STATUS_FAILED = 3;
    /** 最大重试次数（首次推送之外再重试 3 次） */
    public static final int MAX_RETRY = 3;

    /** 主键ID */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 推送事件ID，重试复用，作为第三方幂等键 */
    private String eventId;

    /** 报警记录ID（异步批量入库时为空） */
    private Long alarmId;

    /** 推送 JSON 报文 */
    private String payload;

    /** 推送目标地址（创建任务时固化，每个地址一条任务） */
    private String pushUrl;

    /** 推送地址配置ID（关联 wvp_alarm_push_addr，执行时读取该地址的请求方式/请求头/密钥） */
    private Long addrId;

    /** 状态：0待推送 1推送中 2成功 3失败(重试耗尽) */
    private Integer status;

    /** 已重试次数（0~3） */
    private Integer retryCount;

    /** 下次推送时间戳（毫秒） */
    private Long nextPushTime;

    /** 最近推送时间 */
    private String lastPushTime;

    /** 最近一次 HTTP 状态码（0 表示未拿到响应） */
    private Integer lastHttpStatus;

    /** 最近一次响应内容或失败原因 */
    private String lastResponse;

    /** 创建时间 */
    private String createTime;

    /** 更新时间 */
    private String updateTime;
}
