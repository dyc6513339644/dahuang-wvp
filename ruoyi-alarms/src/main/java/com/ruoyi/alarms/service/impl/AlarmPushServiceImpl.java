package com.ruoyi.alarms.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ruoyi.alarms.domain.AlarmPushAddr;
import com.ruoyi.alarms.domain.AlarmPushConfig;
import com.ruoyi.alarms.domain.AlarmPushTask;
import com.ruoyi.alarms.domain.AlarmRecord;
import com.ruoyi.alarms.domain.vo.AlarmPushAddrDto;
import com.ruoyi.alarms.domain.vo.AlarmPushConfigDto;
import com.ruoyi.alarms.domain.vo.AlarmPushTaskVo;
import com.ruoyi.alarms.domain.vo.AlarmPushTestDto;
import com.ruoyi.alarms.mapper.AlarmPushAddrMapper;
import com.ruoyi.alarms.mapper.AlarmPushConfigMapper;
import com.ruoyi.alarms.mapper.AlarmPushTaskMapper;
import com.ruoyi.alarms.service.IAlarmPushService;
import com.ruoyi.alarms.support.AlarmPushHttpSender;
import com.ruoyi.alarms.task.AlarmPushDispatcher;
import com.ruoyi.common.utils.StringUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 报警推送服务实现：全局配置与地址列表读写、单地址测试、报警入库后按启用地址生成推送任务 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlarmPushServiceImpl implements IAlarmPushService {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final int DEFAULT_TIMEOUT_MS = 5000;

    private final AlarmPushConfigMapper configMapper;
    private final AlarmPushAddrMapper addrMapper;
    private final AlarmPushTaskMapper taskMapper;
    private final AlarmPushHttpSender httpSender;
    private final AlarmPushDispatcher dispatcher;

    @Override
    public AlarmPushConfigDto getConfigForEdit() {
        try {
            AlarmPushConfig config = getConfig();
            List<AlarmPushAddr> addrs = addrMapper.selectList(
                    new LambdaQueryWrapper<AlarmPushAddr>().orderByAsc(AlarmPushAddr::getId));
            if (config != null || (addrs != null && !addrs.isEmpty())) {
                return toDto(config, addrs);
            }
        } catch (Exception e) {
            log.warn("[报警推送] 读取推送配置失败，回退默认配置（请确认已执行报警推送配置表 SQL）：{}", e.getMessage());
        }
        return defaultDto();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean saveConfig(AlarmPushConfigDto dto) {
        if (dto == null) {
            return false;
        }
        try {
            String now = now();
            AlarmPushConfig existing = getConfig();
            AlarmPushConfig config = new AlarmPushConfig();
            config.setEnabled(Boolean.TRUE.equals(dto.getEnabled()));
            config.setTimeoutMs(dto.getTimeoutMs() == null ? DEFAULT_TIMEOUT_MS : dto.getTimeoutMs());
            if (existing != null) {
                config.setId(existing.getId());
                config.setUpdateTime(now);
                configMapper.updateById(config);
            } else {
                config.setCreateTime(now);
                config.setUpdateTime(now);
                configMapper.insert(config);
            }
        } catch (Exception e) {
            log.error("[报警推送] 保存全局配置失败（请确认已执行报警推送配置表 SQL）", e);
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return false;
        }
        // 保存后立即触发一次调度：配置启用时积压的待推送/重试任务会马上处理
        dispatcher.wakeup();
        return true;
    }

    @Override
    public List<AlarmPushAddrDto> listAddrs() {
        try {
            List<AlarmPushAddr> addrs = addrMapper.selectList(
                    new LambdaQueryWrapper<AlarmPushAddr>().orderByAsc(AlarmPushAddr::getId));
            return toAddrDtoList(addrs);
        } catch (Exception e) {
            log.warn("[报警推送] 查询推送地址失败（请确认已执行报警推送配置表 SQL）：{}", e.getMessage());
            return new ArrayList<>();
        }
    }

    @Override
    public boolean hasEnabledAddr() {
        try {
            Long count = addrMapper.selectCount(new LambdaQueryWrapper<AlarmPushAddr>()
                    .eq(AlarmPushAddr::getEnabled, true));
            return count != null && count > 0;
        } catch (Exception e) {
            log.warn("[报警推送] 查询启用地址失败：{}", e.getMessage());
            return false;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AlarmPushAddrDto saveAddr(AlarmPushAddrDto dto) {
        if (dto == null) {
            return null;
        }
        try {
            String now = now();
            AlarmPushAddr target;
            boolean insert = dto.getId() == null;
            if (insert) {
                target = new AlarmPushAddr();
                target.setCreateTime(now);
            } else {
                target = addrMapper.selectById(dto.getId());
                if (target == null) {
                    return null;
                }
            }
            target.setName(dto.getName() == null ? "" : dto.getName().trim());
            target.setEnabled(dto.getEnabled() == null || Boolean.TRUE.equals(dto.getEnabled()));
            target.setPushUrl(dto.getPushUrl() == null ? "" : dto.getPushUrl().trim());
            String method = AlarmPushHttpSender.normalizeMethod(dto.getRequestMethod());
            target.setRequestMethod(method == null ? AlarmPushAddr.DEFAULT_METHOD : method);
            target.setHeaders(dto.getHeaders() == null ? "" : dto.getHeaders().trim());
            target.setUpdateTime(now);
            if (insert) {
                addrMapper.insert(target);
            } else {
                addrMapper.updateById(target);
            }
            dispatcher.wakeup();
            return toAddrDto(target);
        } catch (Exception e) {
            log.error("[报警推送] 保存推送地址失败（请确认已执行报警推送配置表 SQL）", e);
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return null;
        }
    }

    @Override
    public boolean deleteAddr(Long id) {
        if (id == null) {
            return false;
        }
        try {
            return addrMapper.deleteById(id) > 0;
        } catch (Exception e) {
            log.error("[报警推送] 删除推送地址失败 id={}", id, e);
            return false;
        }
    }

    @Override
    public Map<String, Object> testPush(AlarmPushTestDto dto) {
        String url = dto == null || dto.getPushUrl() == null ? "" : dto.getPushUrl().trim();
        String method = AlarmPushHttpSender.normalizeMethod(dto == null ? null : dto.getRequestMethod());
        String headers = dto == null || dto.getHeaders() == null ? "" : dto.getHeaders().trim();
        Integer timeoutMs = dto == null ? null : dto.getTimeoutMs();
        String eventId = "test-" + UUID.randomUUID().toString().replace("-", "");
        String now = now();
        String payload = buildTestPayload(eventId, now);
        AlarmPushHttpSender.SendResult result = httpSender.send(url, method, headers, timeoutMs, eventId, payload);
        Map<String, Object> map = new LinkedHashMap<>(8);
        map.put("success", result.isSuccess());
        map.put("url", url);
        map.put("requestMethod", method);
        map.put("httpStatus", result.getHttpStatus());
        map.put("response", result.getResponse());
        map.put("error", result.getError());
        map.put("eventId", eventId);
        return map;
    }

    @Override
    public void enqueue(AlarmRecord record) {
        if (record == null) {
            return;
        }
        enqueueBatch(Collections.singletonList(record));
    }

    @Override
    public void enqueueBatch(List<AlarmRecord> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        try {
            AlarmPushConfig config = getConfig();
            if (config == null || !Boolean.TRUE.equals(config.getEnabled())) {
                return;
            }
            List<AlarmPushAddr> addrs = addrMapper.selectList(
                    new LambdaQueryWrapper<AlarmPushAddr>()
                            .eq(AlarmPushAddr::getEnabled, true)
                            .orderByAsc(AlarmPushAddr::getId));
            if (addrs == null || addrs.isEmpty()) {
                return;
            }
            long now = System.currentTimeMillis();
            String nowStr = formatNow(now);
            List<AlarmPushTask> tasks = new ArrayList<>(records.size() * addrs.size());
            for (AlarmRecord record : records) {
                if (record == null) {
                    continue;
                }
                // 同一条报警的各地址共用 eventId 与报文，不同地址各自独立重试
                String eventId = UUID.randomUUID().toString().replace("-", "");
                String payload = buildAlarmPayload(record, eventId, now);
                for (AlarmPushAddr addr : addrs) {
                    tasks.add(buildTask(record, addr, eventId, payload, now, nowStr));
                }
            }
            if (tasks.isEmpty()) {
                return;
            }
            taskMapper.insertBatch(tasks);
            dispatcher.wakeup();
        } catch (Exception e) {
            // 推送是报警入库的旁路能力，任何异常都不能影响报警入库主流程
            log.error("[报警推送] 创建推送任务失败，本次不推送（请确认已执行报警推送配置表 SQL）", e);
        }
    }

    @Override
    public List<AlarmPushTaskVo> listRecentTasks(int limit) {
        int size = Math.max(1, Math.min(limit, 50));
        try {
            LambdaQueryWrapper<AlarmPushTask> wrapper = new LambdaQueryWrapper<>();
            wrapper.orderByDesc(AlarmPushTask::getId);
            Page<AlarmPushTask> page = new Page<>(1, size, false);
            Page<AlarmPushTask> result = taskMapper.selectPage(page, wrapper);
            if (result == null || result.getRecords() == null || result.getRecords().isEmpty()) {
                return Collections.emptyList();
            }
            List<AlarmPushTaskVo> list = new ArrayList<>(result.getRecords().size());
            for (AlarmPushTask task : result.getRecords()) {
                list.add(toVo(task));
            }
            return list;
        } catch (Exception e) {
            log.debug("[报警推送] 查询推送记录失败（请确认已执行报警推送配置表 SQL）：{}", e.getMessage());
            return Collections.emptyList();
        }
    }

    private AlarmPushConfig getConfig() {
        List<AlarmPushConfig> list = configMapper.selectList(null);
        return list == null || list.isEmpty() ? null : list.get(0);
    }

    private AlarmPushConfigDto defaultDto() {
        AlarmPushConfigDto dto = new AlarmPushConfigDto();
        dto.setEnabled(false);
        dto.setTimeoutMs(DEFAULT_TIMEOUT_MS);
        dto.setAddrs(new ArrayList<>());
        return dto;
    }

    private AlarmPushConfigDto toDto(AlarmPushConfig config, List<AlarmPushAddr> addrs) {
        AlarmPushConfigDto dto = new AlarmPushConfigDto();
        dto.setEnabled(config != null && Boolean.TRUE.equals(config.getEnabled()));
        dto.setTimeoutMs(config == null || config.getTimeoutMs() == null ? DEFAULT_TIMEOUT_MS : config.getTimeoutMs());
        dto.setAddrs(toAddrDtoList(addrs));
        return dto;
    }

    private List<AlarmPushAddrDto> toAddrDtoList(List<AlarmPushAddr> addrs) {
        List<AlarmPushAddrDto> list = new ArrayList<>();
        if (addrs == null) {
            return list;
        }
        for (AlarmPushAddr addr : addrs) {
            list.add(toAddrDto(addr));
        }
        return list;
    }

    private AlarmPushAddrDto toAddrDto(AlarmPushAddr addr) {
        AlarmPushAddrDto item = new AlarmPushAddrDto();
        item.setId(addr.getId());
        item.setName(addr.getName() == null ? "" : addr.getName());
        item.setEnabled(addr.getEnabled() == null || Boolean.TRUE.equals(addr.getEnabled()));
        item.setPushUrl(addr.getPushUrl() == null ? "" : addr.getPushUrl());
        item.setRequestMethod(StringUtils.isBlank(addr.getRequestMethod())
                ? AlarmPushAddr.DEFAULT_METHOD : addr.getRequestMethod());
        item.setHeaders(addr.getHeaders() == null ? "" : addr.getHeaders());
        item.setCreateTime(addr.getCreateTime() == null ? "" : addr.getCreateTime());
        item.setUpdateTime(addr.getUpdateTime() == null ? "" : addr.getUpdateTime());
        return item;
    }

    private AlarmPushTask buildTask(AlarmRecord record, AlarmPushAddr addr, String eventId, String payload,
                                    long now, String nowStr) {
        AlarmPushTask task = new AlarmPushTask();
        task.setEventId(eventId);
        task.setAlarmId(record.getId());
        task.setPayload(payload);
        task.setPushUrl(addr.getPushUrl());
        task.setAddrId(addr.getId());
        task.setStatus(AlarmPushTask.STATUS_PENDING);
        task.setRetryCount(0);
        task.setNextPushTime(now);
        task.setCreateTime(nowStr);
        task.setUpdateTime(nowStr);
        return task;
    }

    private String buildAlarmPayload(AlarmRecord record, String eventId, long now) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId);
        if (record.getId() != null) {
            payload.put("alarmId", record.getId());
        }
        payload.put("protocolType", record.getProtocolType());
        payload.put("deviceId", record.getDeviceId());
        payload.put("deviceName", record.getDeviceName());
        payload.put("channelId", record.getChannelId());
        payload.put("channelName", record.getChannelName());
        payload.put("alarmCode", record.getAlarmCode());
        payload.put("alarmType", record.getAlarmType());
        payload.put("alarmTypeName", record.getAlarmTypeName());
        payload.put("alarmLevel", record.getAlarmLevel());
        payload.put("alarmMethod", record.getAlarmMethod());
        payload.put("alarmTime", record.getAlarmTime());
        payload.put("alarmDesc", record.getAlarmDesc());
        payload.put("longitude", record.getLongitude());
        payload.put("latitude", record.getLatitude());
        payload.put("imageUrl", record.getImageUrl());
        payload.put("createTime", formatDate(record.getCreateTime(), now));
        return JSON.toJSONString(payload);
    }

    private String buildTestPayload(String eventId, String now) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId);
        payload.put("protocolType", "TEST");
        payload.put("deviceId", "TEST_DEVICE_001");
        payload.put("deviceName", "测试设备");
        payload.put("channelId", "TEST_CHANNEL_001");
        payload.put("channelName", "测试通道");
        payload.put("alarmCode", "test");
        payload.put("alarmType", "test");
        payload.put("alarmTypeName", "测试报警");
        payload.put("alarmLevel", 4);
        payload.put("alarmMethod", "7");
        payload.put("alarmTime", now);
        payload.put("alarmDesc", "这是一条报警推送测试消息");
        payload.put("createTime", now);
        return JSON.toJSONString(payload);
    }

    private AlarmPushTaskVo toVo(AlarmPushTask task) {
        AlarmPushTaskVo vo = new AlarmPushTaskVo();
        vo.setId(task.getId());
        vo.setEventId(task.getEventId());
        vo.setAlarmId(task.getAlarmId());
        vo.setPushUrl(task.getPushUrl());
        vo.setStatus(task.getStatus());
        vo.setRetryCount(task.getRetryCount());
        vo.setNextPushTime(task.getNextPushTime());
        vo.setLastPushTime(task.getLastPushTime());
        vo.setLastHttpStatus(task.getLastHttpStatus());
        vo.setLastResponse(task.getLastResponse());
        vo.setCreateTime(task.getCreateTime());
        if (StringUtils.isNotBlank(task.getPayload())) {
            try {
                JSONObject json = JSON.parseObject(task.getPayload());
                if (json != null) {
                    vo.setDeviceName(json.getString("deviceName"));
                    vo.setChannelName(json.getString("channelName"));
                    vo.setAlarmTypeName(json.getString("alarmTypeName"));
                    vo.setAlarmTime(json.getString("alarmTime"));
                    vo.setAlarmDesc(json.getString("alarmDesc"));
                }
            } catch (Exception e) {
                log.debug("[报警推送] 解析推送报文失败 id={}", task.getId());
            }
        }
        return vo;
    }

    private String formatDate(Date date, long fallbackMillis) {
        long millis = date == null ? fallbackMillis : date.getTime();
        return formatNow(millis);
    }

    private String formatNow(long millis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()).format(FORMATTER);
    }

    private String now() {
        return LocalDateTime.now().format(FORMATTER);
    }
}
