package com.ruoyi.web.controller.system;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.alarms.domain.AlarmPushAddr;
import com.ruoyi.alarms.domain.vo.AlarmPushAddrDto;
import com.ruoyi.alarms.domain.vo.AlarmPushConfigDto;
import com.ruoyi.alarms.domain.vo.AlarmPushTestDto;
import com.ruoyi.alarms.service.IAlarmPushService;
import com.ruoyi.alarms.support.AlarmPushHttpSender;
import com.ruoyi.common.annotation.Anonymous;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.enums.ErrorCode;
import com.ruoyi.common.exception.ControllerException;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.media.domain.MediaServer;
import com.ruoyi.media.event.mediaServer.MediaServerChangeEvent;
import com.ruoyi.system.config.SslConfig;
import com.ruoyi.system.domain.LogoConfigDTO;
import com.ruoyi.system.domain.MapConfigDTO;
import com.ruoyi.system.domain.SysBaseConfig;
import com.ruoyi.system.domain.SysConfig;
import com.ruoyi.system.service.ISysBaseConfigService;
import com.ruoyi.system.service.ISysConfigService;
import com.ruoyi.wvp.conf.DynamicTask;
import com.ruoyi.wvp.conf.SipConfig;
import com.ruoyi.wvp.gb28181.SipLayer;
import com.ruoyi.wvp.gb28181.bean.SipBlackEntity;
import com.ruoyi.wvp.gb28181.bean.SipConfigEntity;
import com.ruoyi.wvp.media.service.IMediaServerService;
import com.ruoyi.wvp.service.ISipBlackService;
import com.ruoyi.wvp.service.ISipConfigService;
import com.ruoyi.wvp.utils.LocalIpUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URL;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 基础配置控制器：统一承载基础配置页全部 Tab 的接口，权限按 Tab 业务细分 */
@Slf4j
@RestController
@RequestMapping("/system/baseconfig")
@RequiredArgsConstructor
public class BaseConfigController extends BaseController {

    /** 平台保留请求头，不允许在自定义请求头里填写 */
    private static final Set<String> RESERVED_HEADERS = new HashSet<>(Arrays.asList(
            "x-alarm-event-id", "x-alarm-timestamp"));

    private final ISysBaseConfigService baseConfigService;
    private final SslConfig sslConfig;
    private final ISysConfigService configService;
    private final ISipConfigService sipConfigService;
    private final SipConfig sipConfig;
    private final SipLayer sipLayer;
    private final ThreadPoolTaskExecutor taskExecutor;
    private final ISipBlackService sipBlackService;
    private final IMediaServerService mediaServerService;
    private final DynamicTask dynamicTask;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final IAlarmPushService alarmPushService;

    // ========== 基础配置（SSL/HTTPS） ==========

    /** 获取基础配置（数据库无记录时回显默认值） */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:ssl:query')")
    @GetMapping("/ssl")
    public AjaxResult getSslConfig() {
        SysBaseConfig dbConfig = baseConfigService.getBaseConfig();
        if (dbConfig != null) {
            return success(dbConfig);
        }
        SysBaseConfig defaultConfig = new SysBaseConfig();
        defaultConfig.setSslEnabled(sslConfig.isEnabled() ? "1" : "0");
        defaultConfig.setSslKeyStore(sslConfig.getKeyStore());
        defaultConfig.setSslKeyStorePassword(sslConfig.getKeyStorePassword());
        defaultConfig.setSslPort(sslConfig.getPort());
        defaultConfig.setHttpPort(sslConfig.getHttpPort());
        defaultConfig.setAccessDomain(sslConfig.getAccessDomain());
        return success(defaultConfig);
    }

    /** 保存基础配置并刷新内存 SSL 配置 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:ssl:edit')")
    @Log(title = "基础配置", businessType = BusinessType.UPDATE, excludeParamNames = {"sslKeyStorePassword"})
    @PutMapping("/ssl")
    public AjaxResult saveSslConfig(@RequestBody SysBaseConfig config) {
        config.setUpdateBy(getUsername());
        boolean result;
        if (baseConfigService.exists()) {
            SysBaseConfig existing = baseConfigService.getBaseConfig();
            config.setConfigId(existing.getConfigId());
            result = baseConfigService.update(config);
        } else {
            config.setCreateBy(getUsername());
            result = baseConfigService.save(config);
        }
        if (result) {
            sslConfig.reload();
            return success();
        }
        return error("保存基础配置失败");
    }

    /** 检测端口是否可用 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:ssl:edit')")
    @GetMapping("/ssl/checkPort")
    public AjaxResult checkPort(@RequestParam int port) {
        try (ServerSocket serverSocket = new ServerSocket(port, 1, InetAddress.getByName("0.0.0.0"))) {
            return success("端口可用");
        } catch (Exception e) {
            return error("端口已被占用");
        }
    }

    // ========== 信令配置（SIP） ==========

    /** 获取 SIP 配置（数据库无记录时回显 yml 配置） */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:sip:query')")
    @GetMapping("/sip")
    public AjaxResult getSipConfig() {
        SipConfigEntity config = sipConfigService.getSipConfig();
        if (config == null) {
            config = new SipConfigEntity();
            config.setIp(sipConfig.getIp());
            config.setShowIp(sipConfig.getShowIp());
            config.setPort(sipConfig.getPort());
            config.setGbDomain(sipConfig.getDomain());
            config.setServerId(sipConfig.getId());
            config.setGbPwd(sipConfig.getPassword());
            config.setPtzSpeed(sipConfig.getPtzSpeed());
            config.setRegisterTimeInterval(sipConfig.getRegisterTimeInterval());
            config.setAlarm(sipConfig.isAlarm());
            config.setTimeout(sipConfig.getTimeout());
        }
        if (LocalIpUtils.isPlaceholderIp(config.getIp())) {
            String localIp = LocalIpUtils.getIntranetIp();
            if (localIp != null) {
                config.setIp(localIp);
            }
        }
        return success(config);
    }

    /** 保存 SIP 配置（重启 SIP 服务后生效） */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:sip:edit')")
    @Log(title = "信令配置", businessType = BusinessType.UPDATE, excludeParamNames = {"gbPwd"})
    @PutMapping("/sip")
    public AjaxResult saveSipConfig(@RequestBody SipConfigEntity config) {
        if (config.getPort() == null) {
            return error("SIP端口不能为空");
        }
        if (config.getGbDomain() == null || config.getGbDomain().isEmpty()) {
            return error("国标域不能为空");
        }
        if (config.getServerId() == null || config.getServerId().isEmpty()) {
            return error("国标ID不能为空");
        }
        boolean result;
        SipConfigEntity existingConfig = sipConfigService.getSipConfig();
        if (existingConfig != null) {
            config.setId(existingConfig.getId());
            result = sipConfigService.update(config);
            if (result) {
                return success("SIP配置更新成功，重启SIP服务后生效");
            }
        } else {
            result = sipConfigService.save(config);
            if (result) {
                return success("SIP配置保存成功，重启SIP服务后生效");
            }
        }
        return error("SIP配置保存失败");
    }

    /** 重启 SIP 服务（延迟 3 秒执行，确保响应先返回） */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:sip:restart')")
    @Log(title = "信令配置", businessType = BusinessType.OTHER)
    @PostMapping("/sip/restart")
    public AjaxResult restartSip() {
        taskExecutor.execute(() -> {
            try {
                Thread.sleep(3000);
                sipLayer.restart();
                log.info("[SIP服务] 重启完成");
            } catch (Exception e) {
                log.error("[SIP服务] 重启失败", e);
            }
        });
        return success("SIP服务重启指令已发送，请稍后刷新查看状态");
    }

    /** 获取 SIP 配置状态 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:sip:query')")
    @GetMapping("/sip/status")
    public AjaxResult getSipStatus() {
        Map<String, Object> status = new HashMap<>();
        SipConfigEntity dbConfig = sipConfigService.getSipConfig();
        status.put("hasDbConfig", dbConfig != null);
        status.put("currentIp", sipConfig.getIp());
        status.put("currentPort", sipConfig.getPort());
        status.put("currentDomain", sipConfig.getDomain());
        status.put("currentServerId", sipConfig.getId());
        return success(status);
    }

    // ========== SIP 黑名单 ==========

    /** 获取黑名单列表 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:blacklist:query')")
    @GetMapping("/sip/black/list")
    public AjaxResult listBlack() {
        return success(sipBlackService.list());
    }

    /** 根据ID查询黑名单 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:blacklist:query')")
    @GetMapping("/sip/black/{id}")
    public AjaxResult getBlackById(@PathVariable Long id) {
        SipBlackEntity entity = sipBlackService.getById(id);
        if (entity == null) {
            return error("黑名单记录不存在");
        }
        return success(entity);
    }

    /** 新增黑名单 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:blacklist:add')")
    @Log(title = "SIP黑名单", businessType = BusinessType.INSERT)
    @PostMapping("/sip/black")
    public AjaxResult addBlack(@RequestBody SipBlackEntity entity) {
        if (entity.getDeviceId() == null || entity.getDeviceId().trim().isEmpty()) {
            return error("设备ID不能为空");
        }
        entity.setDeviceId(entity.getDeviceId().trim());
        if (sipBlackService.getByDeviceId(entity.getDeviceId()) != null) {
            return error("设备ID [" + entity.getDeviceId() + "] 已在黑名单中");
        }
        boolean result = sipBlackService.add(entity);
        return result ? success("添加成功") : error("添加失败");
    }

    /** 更新黑名单 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:blacklist:add')")
    @Log(title = "SIP黑名单", businessType = BusinessType.UPDATE)
    @PutMapping("/sip/black")
    public AjaxResult updateBlack(@RequestBody SipBlackEntity entity) {
        if (entity.getId() == null) {
            return error("ID不能为空");
        }
        if (entity.getDeviceId() == null || entity.getDeviceId().trim().isEmpty()) {
            return error("设备ID不能为空");
        }
        boolean result = sipBlackService.update(entity);
        return result ? success("更新成功") : error("更新失败");
    }

    /** 删除黑名单 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:blacklist:delete')")
    @Log(title = "SIP黑名单", businessType = BusinessType.DELETE)
    @DeleteMapping("/sip/black/{id}")
    public AjaxResult deleteBlack(@PathVariable Long id) {
        boolean result = sipBlackService.delete(id);
        return result ? success("删除成功") : error("删除失败");
    }

    // ========== 流媒体节点配置 ==========

    /** 获取流媒体服务列表 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:mediaserver:query')")
    @GetMapping("/mediaServer/list")
    public AjaxResult getMediaServerList() {
        return success(mediaServerService.getAll());
    }

    /** 获取单个流媒体服务 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:mediaserver:query')")
    @GetMapping("/mediaServer/one/{id}")
    public AjaxResult getMediaServer(@PathVariable String id) {
        MediaServer mediaServer = mediaServerService.getOne(id);
        if (mediaServer == null) {
            mediaServer = mediaServerService.getOneFromDatabase(id);
        }
        return success(mediaServer);
    }

    /** 检查流媒体服务是否可用 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:mediaserver:edit')")
    @GetMapping("/mediaServer/check")
    public AjaxResult checkMediaServer(@RequestParam String ip, @RequestParam int httpPort,
                                       @RequestParam String secret, @RequestParam String type) throws ControllerException {
        return success(mediaServerService.checkMediaServer(ip, httpPort, secret, type));
    }

    /** 检查录像管理服务是否可用 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:mediaserver:edit')")
    @GetMapping("/mediaServer/recordCheck")
    public AjaxResult checkMediaRecordServer(@RequestParam String ip, @RequestParam int port) {
        if (!mediaServerService.checkMediaRecordServer(ip, port)) {
            throw new ControllerException(ErrorCode.ERROR100.getCode(), "连接失败");
        }
        return success("连接成功");
    }

    /** 保存流媒体服务（新增或更新） */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:mediaserver:edit')")
    @Log(title = "流媒体节点", businessType = BusinessType.UPDATE, excludeParamNames = {"secret"})
    @PostMapping("/mediaServer/save")
    public AjaxResult saveMediaServer(@RequestBody MediaServer mediaServer) {
        MediaServer mediaServerItemInDatabase = mediaServerService.getOneFromDatabase(mediaServer.getId());
        if (mediaServerItemInDatabase != null) {
            mediaServer.setStatus(false);
            mediaServerService.update(mediaServer);
            dynamicTask.stop("zlm-keepalive-" + mediaServer.getId());
            MediaServerChangeEvent event = new MediaServerChangeEvent(this);
            event.setMediaServerItemList(mediaServer);
            applicationEventPublisher.publishEvent(event);
        } else {
            if (mediaServerService.getAllFromDatabase().isEmpty()) {
                mediaServer.setDefaultServer(true);
            }
            mediaServerService.add(mediaServer);
            MediaServerChangeEvent event = new MediaServerChangeEvent(this);
            event.setMediaServerItemList(mediaServer);
            applicationEventPublisher.publishEvent(event);
        }
        return success();
    }

    /** 删除流媒体服务 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:mediaserver:edit')")
    @Log(title = "流媒体节点", businessType = BusinessType.DELETE)
    @DeleteMapping("/mediaServer/delete/{id}")
    public AjaxResult deleteMediaServer(@PathVariable String id) {
        MediaServer mediaServer = mediaServerService.getOne(id);
        if (mediaServer == null) {
            mediaServer = mediaServerService.getOneFromDatabase(id);
        }
        if (mediaServer == null) {
            throw new ControllerException(ErrorCode.ERROR100.getCode(), "流媒体不存在");
        }
        mediaServerService.delete(mediaServer);
        return success();
    }

    // ========== Logo 配置 ==========

    /** 获取 Logo 配置（登录即可访问，布局组件每页调用） */
    @GetMapping("/logo")
    public AjaxResult getLogoConfig() {
        return buildLogoConfig();
    }

    /** 获取 Logo 配置（公开接口，无需登录） */
    @Anonymous
    @GetMapping("/logo/public")
    public AjaxResult getPublicLogoConfig() {
        return buildLogoConfig();
    }

    /** 保存 Logo 配置 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:logo:edit')")
    @Log(title = "Logo配置", businessType = BusinessType.UPDATE)
    @PutMapping("/logo")
    public AjaxResult saveLogoConfig(@RequestBody LogoConfigDTO dto) {
        saveOrUpdateConfig(LogoConfigDTO.KEY_SITE_LOGO_LOGIN,   "后台登录页Logo", dto.getSiteLogoLogin());
        saveOrUpdateConfig(LogoConfigDTO.KEY_SITE_LOGO_SQUARE,  "后台小Logo",     dto.getSiteLogoSquare());
        saveOrUpdateConfig(LogoConfigDTO.KEY_SITE_LOGO_LEFTTOP, "后台大Logo",     dto.getSiteLogoLefttop());
        saveOrUpdateConfig(LogoConfigDTO.KEY_MOBILE_LOGIN_LOGO, "移动端登录Logo", dto.getMobileLoginLogo());
        saveOrUpdateConfig(LogoConfigDTO.KEY_SITE_FAVICON,      "系统ICO图标",    dto.getSiteFavicon());
        configService.resetConfigCache();
        return success();
    }

    private AjaxResult buildLogoConfig() {
        LogoConfigDTO dto = new LogoConfigDTO();
        dto.setSiteLogoLogin(emptyToNull(configService.selectConfigByKey(LogoConfigDTO.KEY_SITE_LOGO_LOGIN)));
        dto.setSiteLogoSquare(emptyToNull(configService.selectConfigByKey(LogoConfigDTO.KEY_SITE_LOGO_SQUARE)));
        dto.setSiteLogoLefttop(emptyToNull(configService.selectConfigByKey(LogoConfigDTO.KEY_SITE_LOGO_LEFTTOP)));
        dto.setMobileLoginLogo(emptyToNull(configService.selectConfigByKey(LogoConfigDTO.KEY_MOBILE_LOGIN_LOGO)));
        dto.setSiteFavicon(emptyToNull(configService.selectConfigByKey(LogoConfigDTO.KEY_SITE_FAVICON)));
        return success(dto);
    }

    private String emptyToNull(String val) {
        return StringUtils.isEmpty(val) ? null : val;
    }

    // ========== 地图配置 ==========

    /** 获取地图配置 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:map:query')")
    @GetMapping("/map")
    public AjaxResult getMapConfig() {
        MapConfigDTO dto = new MapConfigDTO();
        dto.setMapType(configService.selectConfigByKey("map_type"));
        dto.setGaodeMapKey(configService.selectConfigByKey("gaode_map_key"));
        dto.setGaodeMapSecurityCode(configService.selectConfigByKey("gaode_map_security_code"));
        dto.setGaodeMapCenter(configService.selectConfigByKey("gaode_map_center"));
        dto.setTiandituMapKey(configService.selectConfigByKey("tianditu_map_key"));
        dto.setTiandituMapSecurityCode(configService.selectConfigByKey("tianditu_map_security_code"));
        dto.setTiandituMapCenter(configService.selectConfigByKey("tianditu_map_center"));
        return success(dto);
    }

    /** 保存地图配置 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:map:edit')")
    @Log(title = "地图配置", businessType = BusinessType.UPDATE)
    @PutMapping("/map")
    public AjaxResult saveMapConfig(@RequestBody MapConfigDTO dto) {
        saveOrUpdateConfig("map_type", "地图类型", dto.getMapType() != null ? dto.getMapType() : "amap");
        saveOrUpdateConfig("gaode_map_key", "高德地图KEY", dto.getGaodeMapKey());
        saveOrUpdateConfig("gaode_map_security_code", "高德地图安全秘钥", dto.getGaodeMapSecurityCode());
        saveOrUpdateConfig("gaode_map_center", "高德地图中心点坐标", dto.getGaodeMapCenter());
        saveOrUpdateConfig("tianditu_map_key", "天地图KEY", dto.getTiandituMapKey());
        saveOrUpdateConfig("tianditu_map_security_code", "天地图安全秘钥", dto.getTiandituMapSecurityCode());
        saveOrUpdateConfig("tianditu_map_center", "天地图中心点坐标", dto.getTiandituMapCenter());
        configService.resetConfigCache();
        return success();
    }

    /** 保存或更新单个配置项 */
    private void saveOrUpdateConfig(String key, String name, String value) {
        SysConfig config = configService.selectConfigObjByKey(key);
        if (config != null) {
            config.setConfigValue(value);
            config.setUpdateBy(getUsername());
            configService.updateConfig(config);
        } else {
            config = new SysConfig();
            config.setConfigKey(key);
            config.setConfigValue(value);
            config.setConfigName(name);
            config.setConfigType("Y");
            config.setCreateBy(getUsername());
            configService.insertConfig(config);
        }
    }

    // ========== 报警推送配置 ==========

    /** 获取报警推送配置（全局配置 + 接口列表） */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:alarmpush:query')")
    @GetMapping("/alarmPush/config")
    public AjaxResult getAlarmPushConfig() {
        return success(alarmPushService.getConfigForEdit());
    }

    /** 保存报警推送全局配置（总开关、请求超时） */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:alarmpush:config')")
    @Log(title = "报警推送配置", businessType = BusinessType.UPDATE)
    @PutMapping("/alarmPush/config")
    public AjaxResult saveAlarmPushConfig(@RequestBody AlarmPushConfigDto config) {
        if (config == null) {
            return error("配置不能为空");
        }
        if (config.getTimeoutMs() != null && (config.getTimeoutMs() < 1000 || config.getTimeoutMs() > 30000)) {
            return error("请求超时必须在 1000~30000 毫秒之间");
        }
        if (Boolean.TRUE.equals(config.getEnabled()) && !alarmPushService.hasEnabledAddr()) {
            return error("启用报警推送时至少启用一个推送接口");
        }
        if (!alarmPushService.saveConfig(config)) {
            return error("报警推送配置保存失败，请确认已执行报警推送配置表 SQL");
        }
        return success("报警推送配置保存成功");
    }

    /** 新增推送接口 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:alarmpush:add')")
    @Log(title = "报警推送配置", businessType = BusinessType.INSERT)
    @PostMapping("/alarmPush/addr")
    public AjaxResult addAlarmPushAddr(@RequestBody AlarmPushAddrDto dto) {
        String invalid = validatePushAddr(dto);
        if (invalid != null) {
            return error(invalid);
        }
        List<AlarmPushAddrDto> existing = alarmPushService.listAddrs();
        if (existing.size() >= AlarmPushAddr.MAX_COUNT) {
            return error("最多只能配置 " + AlarmPushAddr.MAX_COUNT + " 个推送接口");
        }
        for (AlarmPushAddrDto item : existing) {
            if (dto.getPushUrl().equals(item.getPushUrl())) {
                return error("接口地址不能重复：" + dto.getPushUrl());
            }
        }
        if (alarmPushService.saveAddr(dto) == null) {
            return error("推送接口保存失败，请确认已执行报警推送配置表 SQL");
        }
        return success("新增成功");
    }

    /** 编辑推送接口（含启用开关切换） */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:alarmpush:edit')")
    @Log(title = "报警推送配置", businessType = BusinessType.UPDATE)
    @PutMapping("/alarmPush/addr")
    public AjaxResult updateAlarmPushAddr(@RequestBody AlarmPushAddrDto dto) {
        if (dto == null || dto.getId() == null) {
            return error("推送接口ID不能为空");
        }
        String invalid = validatePushAddr(dto);
        if (invalid != null) {
            return error(invalid);
        }
        for (AlarmPushAddrDto item : alarmPushService.listAddrs()) {
            if (!dto.getId().equals(item.getId()) && dto.getPushUrl().equals(item.getPushUrl())) {
                return error("接口地址不能重复：" + dto.getPushUrl());
            }
        }
        if (alarmPushService.saveAddr(dto) == null) {
            return error("推送接口不存在或保存失败");
        }
        return success("修改成功");
    }

    /** 删除推送接口 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:alarmpush:delete')")
    @Log(title = "报警推送配置", businessType = BusinessType.DELETE)
    @DeleteMapping("/alarmPush/addr/{id}")
    public AjaxResult deleteAlarmPushAddr(@PathVariable("id") Long id) {
        if (!alarmPushService.deleteAddr(id)) {
            return error("推送接口不存在或删除失败");
        }
        return success("删除成功");
    }

    /** 测试推送：按表单当前接口配置同步发送一条测试报警 */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:alarmpush:test')")
    @Log(title = "报警推送配置", businessType = BusinessType.OTHER)
    @PostMapping("/alarmPush/test")
    public AjaxResult testAlarmPush(@RequestBody AlarmPushTestDto config) {
        if (config == null) {
            return error("配置不能为空");
        }
        String invalid = validatePushUrl(config.getPushUrl());
        if (invalid != null) {
            return error(invalid);
        }
        if (AlarmPushHttpSender.normalizeMethod(config.getRequestMethod()) == null) {
            return error("请求方式仅支持 GET/POST/PUT/PATCH");
        }
        invalid = validatePushHeaders(config.getHeaders());
        if (invalid != null) {
            return error(invalid);
        }
        if (config.getTimeoutMs() != null && (config.getTimeoutMs() < 1000 || config.getTimeoutMs() > 30000)) {
            return error("请求超时必须在 1000~30000 毫秒之间");
        }
        return success(alarmPushService.testPush(config));
    }

    /** 最近推送记录（按 id 倒序，最多 50 条） */
    @PreAuthorize("@ss.hasPermi('system:baseconfig:alarmpush:query')")
    @GetMapping("/alarmPush/tasks")
    public AjaxResult listAlarmPushTasks(@RequestParam(value = "limit", defaultValue = "10") Integer limit) {
        return success(alarmPushService.listRecentTasks(limit == null ? 10 : limit));
    }

    /** 校验并规范化推送接口配置 */
    private String validatePushAddr(AlarmPushAddrDto dto) {
        if (dto == null) {
            return "配置不能为空";
        }
        String name = dto.getName() == null ? "" : dto.getName().trim();
        if (StringUtils.isBlank(name)) {
            return "请填写接口名称";
        }
        if (name.length() > 50) {
            return "接口名称不能超过 50 个字符";
        }
        String invalid = validatePushUrl(dto.getPushUrl());
        if (invalid != null) {
            return invalid;
        }
        String url = dto.getPushUrl().trim();
        String method = AlarmPushHttpSender.normalizeMethod(dto.getRequestMethod());
        if (method == null) {
            return "请求方式仅支持 GET/POST/PUT/PATCH";
        }
        invalid = validatePushHeaders(dto.getHeaders());
        if (invalid != null) {
            return invalid;
        }
        dto.setName(name);
        dto.setPushUrl(url);
        dto.setRequestMethod(method);
        dto.setHeaders(normalizePushHeaders(dto.getHeaders()));
        dto.setEnabled(dto.getEnabled() == null || Boolean.TRUE.equals(dto.getEnabled()));
        return null;
    }

    /** 校验推送地址：非空、长度、http/https、host 合法 */
    private String validatePushUrl(String rawUrl) {
        String url = rawUrl == null ? "" : rawUrl.trim();
        if (StringUtils.isBlank(url)) {
            return "请填写接口地址";
        }
        if (url.length() > 500) {
            return "单个接口地址长度不能超过 500 个字符";
        }
        if (!url.toLowerCase().startsWith("http://") && !url.toLowerCase().startsWith("https://")) {
            return "接口地址必须以 http:// 或 https:// 开头";
        }
        try {
            URL parsed = new URL(url);
            if (StringUtils.isBlank(parsed.getHost())) {
                return "接口地址格式不正确：" + url;
            }
        } catch (Exception e) {
            return "接口地址格式不正确：" + url;
        }
        return null;
    }

    /** 校验请求头 JSON：必须为 JSON 对象，名称合法且不能是平台保留头，值不能含换行 */
    private String validatePushHeaders(String rawHeaders) {
        if (StringUtils.isBlank(rawHeaders)) {
            return null;
        }
        JSONObject headers;
        try {
            Object parsed = JSON.parse(rawHeaders.trim());
            if (!(parsed instanceof JSONObject)) {
                return "请求头必须是 JSON 对象，例如 {\"Authorization\":\"Bearer xxx\"}";
            }
            headers = (JSONObject) parsed;
        } catch (Exception e) {
            return "请求头不是合法的 JSON 格式";
        }
        for (Map.Entry<String, Object> entry : headers.entrySet()) {
            String name = entry.getKey() == null ? "" : entry.getKey().trim();
            if (name.isEmpty()) {
                return "请求头名称不能为空";
            }
            if (!name.matches("^[A-Za-z0-9!#$%&'*+.^_`|~-]+$")) {
                return "请求头名称不合法：" + name;
            }
            if (RESERVED_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
                return "请求头 " + name + " 为平台保留头，不能自定义";
            }
            Object value = entry.getValue();
            if (value instanceof Map || value instanceof List) {
                return "请求头 " + name + " 的值必须是字符串";
            }
            if (value != null) {
                String text = String.valueOf(value);
                if (text.indexOf('\r') >= 0 || text.indexOf('\n') >= 0) {
                    return "请求头 " + name + " 的值不能包含换行";
                }
            }
        }
        return null;
    }

    /** 请求头压缩为标准 JSON 字符串，空则为空串 */
    private String normalizePushHeaders(String rawHeaders) {
        if (StringUtils.isBlank(rawHeaders)) {
            return "";
        }
        JSONObject parsed = JSON.parseObject(rawHeaders.trim());
        return parsed == null ? "" : JSON.toJSONString(parsed);
    }
}
