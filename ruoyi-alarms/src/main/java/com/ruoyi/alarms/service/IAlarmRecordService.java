package com.ruoyi.alarms.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.ruoyi.alarms.domain.AlarmAuditLog;
import com.ruoyi.alarms.domain.AlarmRecord;
import com.ruoyi.alarms.domain.bo.AlarmAuditBo;
import com.ruoyi.alarms.domain.bo.AlarmCleanBo;
import com.ruoyi.alarms.domain.bo.AlarmHandleBo;
import com.ruoyi.alarms.domain.vo.AlarmQueryVo;

import java.util.List;
import java.util.Map;

/** 报警信息管理服务 */
public interface IAlarmRecordService {

    /** 分页查询已发布报警 */
    IPage<AlarmRecord> selectPage(AlarmQueryVo queryVo);

    /** 分页查询报警审核列表（可按审核状态筛选，不限制已发布） */
    IPage<AlarmRecord> selectAuditPage(AlarmQueryVo queryVo);

    /** 查询报警详情 */
    AlarmRecord selectRecordById(Long id);

    /** 手工新增报警（调试/补录） */
    int insertRecord(AlarmRecord record);

    /** 修改报警（仅允许改描述/类型/级别等非来源字段） */
    int updateRecord(AlarmRecord record);

    /** 标记处理/忽略 */
    int handle(AlarmHandleBo bo, String username);

    /** 审核通过并发布 / 驳回（支持批量） */
    int audit(AlarmAuditBo bo, String username);

    /** 查询单条报警的审核事件记录 */
    List<AlarmAuditLog> listAuditLogs(Long alarmId);

    /** 删除报警 */
    int deleteByIds(Long[] ids);

    /** 按条件清理报警 */
    int clean(AlarmCleanBo bo);

    /** 归一化报警类型字典（来源 sys_dict_data 的 alarm_type，未配置时回退枚举） */
    List<Map<String, Object>> listTypes();
}
