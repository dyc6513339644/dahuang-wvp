package com.ruoyi.alarms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ruoyi.alarms.domain.AlarmPushTask;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 报警推送任务 Mapper，批量插入 SQL 在 AlarmPushTaskMapper.xml */
public interface AlarmPushTaskMapper extends BaseMapper<AlarmPushTask> {

    /** 批量插入推送任务（报警批量入库路径一次写多条） */
    int insertBatch(@Param("list") List<AlarmPushTask> list);
}
