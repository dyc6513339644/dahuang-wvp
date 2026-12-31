package com.ruoyi.alarms.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 报警审核事件记录，每次通过/驳回追加一行 */
@Data
@TableName("wvp_alarm_audit_log")
public class AlarmAuditLog {

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 报警记录ID */
    private Long alarmId;

    /** 审核结果：1通过并发布 2驳回 */
    private Integer auditStatus;

    /** 审核人 */
    private String auditBy;

    /** 审核时间 */
    private String auditTime;

    /** 审核备注 */
    private String auditRemark;

    /** 创建时间 */
    private String createTime;
}
