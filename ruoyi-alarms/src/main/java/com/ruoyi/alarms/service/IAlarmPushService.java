package com.ruoyi.alarms.service;

import com.ruoyi.alarms.domain.AlarmRecord;
import com.ruoyi.alarms.domain.vo.AlarmPushAddrDto;
import com.ruoyi.alarms.domain.vo.AlarmPushConfigDto;
import com.ruoyi.alarms.domain.vo.AlarmPushTaskVo;
import com.ruoyi.alarms.domain.vo.AlarmPushTestDto;

import java.util.List;
import java.util.Map;

/** 报警推送配置与任务服务 */
public interface IAlarmPushService {

    /** 获取配置（全局配置 + 地址列表，无数据返回默认值，表未初始化也返回默认值） */
    AlarmPushConfigDto getConfigForEdit();

    /** 保存全局配置（开关、请求超时），保存成功后唤醒一次调度 */
    boolean saveConfig(AlarmPushConfigDto config);

    /** 查询全部推送地址（按 id 升序） */
    List<AlarmPushAddrDto> listAddrs();

    /** 是否存在启用中的推送地址 */
    boolean hasEnabledAddr();

    /** 新增或更新推送地址，失败返回 null */
    AlarmPushAddrDto saveAddr(AlarmPushAddrDto dto);

    /** 删除推送地址 */
    boolean deleteAddr(Long id);

    /** 测试单个推送地址，返回 success/httpStatus/response/error */
    Map<String, Object> testPush(AlarmPushTestDto config);

    /** 报警入库后写入推送任务（未启用或异常时静默跳过） */
    void enqueue(AlarmRecord record);

    /** 批量写入推送任务（未启用或异常时静默跳过） */
    void enqueueBatch(List<AlarmRecord> records);

    /** 最近推送记录 */
    List<AlarmPushTaskVo> listRecentTasks(int limit);
}
