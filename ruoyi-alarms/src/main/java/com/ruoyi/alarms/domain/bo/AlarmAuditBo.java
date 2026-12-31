package com.ruoyi.alarms.domain.bo;

import lombok.Data;

import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;
import java.util.List;

/** 报警审核请求 */
@Data
public class AlarmAuditBo {

    /** 报警记录ID集合 */
    @NotEmpty(message = "请选择要审核的报警")
    private List<Long> ids;

    /** 审核结果：1通过并发布 2驳回 */
    @NotNull(message = "审核结果不能为空")
    private Integer auditStatus;

    /** 审核备注（驳回时必填） */
    private String auditRemark;
}
