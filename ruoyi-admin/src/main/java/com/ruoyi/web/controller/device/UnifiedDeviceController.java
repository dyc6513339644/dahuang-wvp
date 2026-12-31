package com.ruoyi.web.controller.device;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.onvif.domain.DeviceOnvif;
import com.ruoyi.onvif.domain.DeviceOnvifChannel;
import com.ruoyi.onvif.domain.vo.DeviceChannelReqVo;
import com.ruoyi.onvif.domain.vo.DeviceReqVo;
import com.ruoyi.onvif.service.IDeviceOnvifChannelService;
import com.ruoyi.onvif.service.IDeviceOnvifService;
import com.ruoyi.onvif.utils.OnvifUtils;
import com.ruoyi.wvp.gb28181.bean.Device;
import com.ruoyi.wvp.gb28181.service.IDeviceService;
import com.ruoyi.wvp.gb28181.service.IInviteStreamService;
import com.ruoyi.wvp.service.IUserChannelService;
import com.ruoyi.media.domain.MediaServer;
import com.ruoyi.wvp.media.service.IMediaServerService;
import com.ruoyi.media.domain.StreamInfo;
import com.ruoyi.wvp.storager.IRedisCatchStorage;
import com.ruoyi.wvp.streamProxy.bean.StreamProxyParam;
import com.ruoyi.wvp.streamProxy.service.IStreamProxyService;
import com.ruoyi.wvp.streamPush.bean.StreamPush;
import com.ruoyi.wvp.streamPush.service.IStreamPushService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 统一设备管理
 */
@Slf4j
@RestController
@RequestMapping("/api/unified/device")
public class UnifiedDeviceController extends BaseController {

    @Autowired
    IDeviceOnvifService deviceOnvifService;

    @Autowired
    IDeviceOnvifChannelService deviceOnvifChannelService;

    @Autowired
    private IStreamPushService streamPushService;

    @Autowired
    private IRedisCatchStorage redisCatchStorage;

    @Autowired
    private IDeviceService deviceService;

    @Autowired
    private IStreamProxyService streamProxyService;

    @Autowired
    private IInviteStreamService inviteStreamService;

    @Autowired
    private IMediaServerService mediaServerService;

    @Autowired
    private IUserChannelService userChannelService;





    /**
     * 查询所有设备（含分配通道过滤：无分配通道则返回全部，有则只返回分配的设备）
     * @param deviceReqVo
     * @return
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:list,wvp:device:gb:list,wvp:device:onvif:list,wvp:device:push:list,wvp:device:proxy:list,wvp:live:query')")
    @GetMapping("/listAllDevice")
    public AjaxResult listAllDevice(DeviceReqVo deviceReqVo) {
        if (!applyDeviceProtocolScope(deviceReqVo, false)) {
            return success(Collections.emptyList());
        }
        if (shouldFilterByUserChannel()) {
            List<String> deviceIds = getUserAssignedDeviceIds();
            if (deviceIds.isEmpty()) {
                return success(Collections.emptyList());
            }
            return success(deviceOnvifService.selectAllDeviceListFiltered(deviceReqVo, deviceIds));
        }
        return success(deviceOnvifService.selectAllDeviceList(deviceReqVo));
    }


    /**
     * 查下设备带分页
     * @param deviceReqVo
     * @return
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:list,wvp:device:gb:list,wvp:device:onvif:list,wvp:device:push:list,wvp:device:proxy:list,wvp:localRecord:channel')")
    @GetMapping("/listDevicePage")
    public TableDataInfo listDevicePage(DeviceReqVo deviceReqVo){
        if (!applyDeviceProtocolScope(deviceReqVo, true)) {
            return getDataTable(Collections.emptyList());
        }
        List<DeviceOnvif> list;
        if (shouldFilterByUserChannel()) {
            List<String> deviceIds = getUserAssignedDeviceIds();
            if (deviceIds.isEmpty()) {
                list = Collections.emptyList();
            } else {
                startPage();
                list = deviceOnvifService.selectAllDeviceListFiltered(deviceReqVo, deviceIds);
            }
        } else {
            startPage();
            list = deviceOnvifService.selectAllDeviceList(deviceReqVo);
        }
        return getDataTable(list);
    }


    /**
     * 查下通道不带分页
     * @param deviceChannelReqVo
     * @return
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:list,wvp:channel:gb:list,wvp:channel:onvif:list,wvp:channel:push:list,wvp:channel:proxy:list,wvp:map:query,wvp:live:query')")
    @GetMapping("/listDeviceChannel")
    public AjaxResult listDeviceChannel(DeviceChannelReqVo deviceChannelReqVo){
        if (!applyChannelProtocolScope(deviceChannelReqVo, false)) {
            return success(Collections.emptyList());
        }
        if (shouldFilterByUserChannel()) {
            List<String> deviceIds = getUserAssignedDeviceIds();
            if (deviceIds.isEmpty()) {
                return success(Collections.emptyList());
            }
            return success(deviceOnvifChannelService.selectDeviceChannelListFiltered(deviceChannelReqVo, deviceIds));
        }
        return success(deviceOnvifChannelService.selectDeviceChannelList(deviceChannelReqVo));
    }


    /**
     * 查询通道带分页
     * @param deviceChannelReqVo
     * @return
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:list,wvp:channel:gb:list,wvp:channel:onvif:list,wvp:channel:push:list,wvp:channel:proxy:list,wvp:localRecord:channel')")
    @GetMapping("/listDeviceChannelPage")
    public TableDataInfo listDeviceChannelPage(DeviceChannelReqVo deviceChannelReqVo){
        if (!applyChannelProtocolScope(deviceChannelReqVo, true)) {
            return getDataTable(Collections.emptyList());
        }
        List<DeviceOnvifChannel> list;
        if (shouldFilterByUserChannel()) {
            List<String> deviceIds = getUserAssignedDeviceIds();
            if (deviceIds.isEmpty()) {
                list = Collections.emptyList();
            } else {
                startPage();
                list = deviceOnvifChannelService.selectDeviceChannelListFiltered(deviceChannelReqVo, deviceIds);
            }
        } else {
            startPage();
            list = deviceOnvifChannelService.selectDeviceChannelList(deviceChannelReqVo);
        }
        return getDataTable(list);
    }



    /**
     *设备详情
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:query,wvp:device:gb:list,wvp:device:onvif:list,wvp:device:push:list,wvp:device:proxy:list,wvp:live:query,wvp:live:device:edit')")
    @GetMapping("/{deviceId}")
    public AjaxResult getDeviceByDeviceId(@PathVariable String deviceId) {
        DeviceOnvif device = deviceOnvifService.selectDeviceOnvifByDeviceId(deviceId);
        if (device == null) {
            return error("设备不存在：" + deviceId);
        }
        if (!isProtocolAllowed(device.getProtocolType(), false)) {
            return error("无权限查询该协议设备");
        }
        return success(device);
    }

    /**
     * 设备添加
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:add,wvp:device:onvif:add,wvp:device:push:add,wvp:device:proxy:add')")
    @PostMapping("/add")
    public AjaxResult addDevice(@RequestBody Map<String, Object> params) {
        String protocolType = (String) params.get("protocolType");
        if (protocolType == null || protocolType.isEmpty()) {
            return error("协议类型不能为空");
        }
        if (!canOperateProtocol(protocolType.toUpperCase(), false, "add")) {
            return error("无权限新增该协议设备");
        }
        switch (protocolType.toUpperCase()) {
            case "ONVIF": {
                DeviceOnvif deviceOnvif = new DeviceOnvif();
                deviceOnvif.setName((String) params.get("name"));
                deviceOnvif.setIp((String) params.get("ip"));
                deviceOnvif.setPort(Long.parseLong(String.valueOf(params.getOrDefault("port", "80"))));
                deviceOnvif.setUserName((String) params.get("userName"));
                deviceOnvif.setPassword((String) params.get("password"));
                deviceOnvif.setOnvifAuthType((String) params.getOrDefault("onvifAuthType", "1"));
                int result = deviceOnvifService.quickAdd(deviceOnvif);
                return result > 0 ? success("添加成功") : error("添加ONVIF设备失败");
            }
            case "STREAM_PUSH": {
                StreamPush streamPush = new StreamPush();
                streamPush.setName((String) params.get("name"));
                String app = (String) params.get("app");
                if (app == null || app.isEmpty()) {
                    app = "push_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
                }
                streamPush.setApp(app);
                streamPush.setStream(app + "_01");
                streamPush.setPushing(false);
                boolean result = streamPushService.add(streamPush);
                return result ? success("添加成功") : error("添加推流设备失败");
            }
            case "STREAM_PROXY": {
                StreamProxyParam param = new StreamProxyParam();
                param.setType((String) params.getOrDefault("type", "default"));
                param.setName((String) params.get("name"));
                param.setUrl((String) params.get("url"));
                param.setTimeoutMs(Integer.parseInt(String.valueOf(params.getOrDefault("timeoutMs", "15"))));
                param.setRtpType((String) params.getOrDefault("rtpType", "0"));
                param.setEnable(Boolean.TRUE.equals(params.get("enable")) || params.get("enable") == null);
                param.setEnableAudio(Boolean.TRUE.equals(params.get("enableAudio")));
                param.setEnableMp4(Boolean.TRUE.equals(params.get("enableMp4")));
                param.setEnableRemoveNoneReader(Boolean.TRUE.equals(params.get("enableRemoveNoneReader")));
                param.setEnableDisableNoneReader(Boolean.TRUE.equals(params.get("enableDisableNoneReader")));
                if (params.get("mediaServerId") != null) {
                    param.setMediaServerId((String) params.get("mediaServerId"));
                }
                streamProxyService.save(param);
                return success("添加成功");
            }
            default:
                return error("不支持的协议类型：" + protocolType);
        }
    }

    /**
     * 设备编辑
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:edit,wvp:device:gb:edit,wvp:device:onvif:edit,wvp:device:push:edit,wvp:device:proxy:edit,wvp:live:device:edit')")
    @PostMapping("/update")
    public AjaxResult updateDevice(@RequestBody DeviceOnvif device) {
        if (device.getId() == null) {
            return error("设备ID不能为空");
        }

        // 保存更新前的国标设备状态，用于比对订阅变更
        Device oldGbDevice = null;
        Long deviceId = device.getId();
        Device dbDevice = deviceService.getDevice(deviceId.intValue());
        if (dbDevice != null && "GB28181".equals(dbDevice.getProtocolType())) {
            oldGbDevice = deviceService.getDevice(deviceId.intValue());
        }
        String updateProtocol = dbDevice != null ? dbDevice.getProtocolType() : null;
        if (updateProtocol == null) {
            DeviceOnvif targetDevice = deviceOnvifService.selectDeviceOnvifById(deviceId);
            updateProtocol = targetDevice != null ? targetDevice.getProtocolType() : null;
        }
        if (!canOperateProtocol(updateProtocol, false, "edit")) {
            return error("无权限修改该协议设备");
        }

        deviceOnvifService.updateDeviceOnvif(device);

        // 根据 DB 中实际协议类型分发特殊处理
        if (dbDevice != null) {
            if ("GB28181".equals(dbDevice.getProtocolType())) {
                // 重新读取更新后的设备信息同步到 Redis
                Device updatedDevice = deviceService.getDevice(deviceId.intValue());
                redisCatchStorage.updateDevice(updatedDevice);

                // 同步订阅状态变更：对比更新前后的 subscribeCycle 值
                if (oldGbDevice != null) {
                    syncSubscriptionChanges(device, oldGbDevice, deviceId);
                }
            }
            if ("STREAM_PUSH".equals(dbDevice.getProtocolType()) && device.getName() != null) {
                StreamPush sp = new StreamPush();
                sp.setId(dbDevice.getId());
                sp.setName(device.getName());
                streamPushService.update(sp);
            }
        }
        return success();
    }



    /**
     * 通道刷新
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:sync,wvp:device:gb:sync,wvp:device:onvif:sync,wvp:device:push:edit,wvp:device:proxy:edit')")
    @PostMapping("/refreshChannels/{deviceId}")
    public AjaxResult refreshChannels( @PathVariable String deviceId) {
        DeviceOnvif device = deviceOnvifService.selectDeviceOnvifByDeviceId(deviceId);
        if (device == null) {
            return AjaxResult.success();
        }
        String protocolType = device.getProtocolType();
        if (!canOperateProtocol(protocolType, false, "sync")) {
            return error("无权限刷新该协议设备通道");
        }
        if ("GB28181".equals(protocolType)) {
            Device gbGevice = deviceService.getDeviceByDeviceId(deviceId);
            deviceService.sync(gbGevice);
            return new AjaxResult(0, "开始同步");
        } else if ("ONVIF".equals(protocolType)) {
            deviceOnvifService.refreshChannels(device.getId());
            return success("刷新成功");
        } else {
            return success("");
        }
    }


    /**
     * 获取通道信息
     * @param id 通道的数据库自增Id
     * @return
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:channel:query,wvp:channel:gb:list,wvp:channel:onvif:list,wvp:channel:push:list,wvp:channel:proxy:list,wvp:live:query,wvp:live:channel:edit,wvp:live:map')")
    @GetMapping(value = "/channel/{id}")
    public AjaxResult getChannelById(@PathVariable Long id) {
        DeviceOnvifChannel channel = deviceOnvifChannelService.selectDeviceOnvifChannelById(id);
        if (channel != null && !isProtocolAllowed(resolveChannelProtocol(channel), true)) {
            return error("无权限查询该协议通道");
        }
        return success(channel);
    }


    /**
     * 编辑通道信息
     * @param channel
     * @return
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:channel:edit,wvp:channel:gb:edit,wvp:channel:onvif:edit,wvp:channel:push:edit,wvp:channel:proxy:edit,wvp:live:channel:edit')")
    @PostMapping(value = "/channel/edit")
    public AjaxResult editChannel(@RequestBody DeviceOnvifChannel channel) {
        DeviceOnvifChannel dbChannel = channel.getId() == null ? null : deviceOnvifChannelService.selectDeviceOnvifChannelById(channel.getId());
        String protocolType = dbChannel == null ? null : resolveChannelProtocol(dbChannel);
        if (!canOperateProtocol(protocolType, true, "edit")) {
            return error("无权限编辑该协议通道");
        }
        return success(deviceOnvifChannelService.updateDeviceOnvifChannel(channel));
    }


    /**
     * 设备删除
     * @param deviceId 设备标识
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:remove,wvp:device:gb:remove,wvp:device:onvif:remove,wvp:device:push:remove,wvp:device:proxy:remove')")
    @DeleteMapping("/delete/{deviceId}")
    public AjaxResult deleteDevice(@PathVariable String deviceId) {
        DeviceOnvif device = deviceOnvifService.selectDeviceOnvifByDeviceId(deviceId);
        if (device == null) {
            return error("设备不存在：" + deviceId);
        }

        String protocolType = device.getProtocolType();
        if (!canOperateProtocol(protocolType, false, "remove")) {
            return error("无权限删除该协议设备");
        }

        if ("GB28181".equals(protocolType)) {
            // 国标设备：删除设备（内部同时清理订阅任务与在线状态）
            boolean isSuccess = deviceService.delete(deviceId);
            if (!isSuccess) {
                return error("删除国标设备失败");
            }
            inviteStreamService.clearInviteInfo(deviceId);
            return success();
        } else if ("ONVIF".equals(protocolType)) {
            // ONVIF 设备：先停止正在拉流的媒体流 → 删通道 → 删设备
            String mediaServerId = device.getMediaServerId();
            if (mediaServerId != null) {
                MediaServer mediaServer = mediaServerService.getOne(mediaServerId);
                if (mediaServer != null) {
                    List<StreamInfo> streams = mediaServerService.getMediaList(mediaServer, device.getDeviceId(), null, null);
                    if (streams != null) {
                        for (StreamInfo s : streams) {
                            mediaServerService.closeStreams(mediaServer, s.getApp(), s.getStream());
                        }
                    }
                }
            }
            deviceOnvifChannelService.deleteDeviceOnvifChannelByDataDeviceId(device.getId());
            deviceOnvifService.deleteDeviceOnvifById(device.getId());
            return success();
        } else if ("STREAM_PUSH".equals(protocolType)) {
            // 推流设备：关闭流 → 删通道 → 删设备
            streamPushService.delete(device.getId().intValue());
            return success();
        } else if ("STREAM_PROXY".equals(protocolType)) {
            // 拉流代理：停止拉流 → 删通道 → 删设备
            streamProxyService.delete(device.getId().intValue());
            return success();
        } else {
            return error("不支持的协议类型：" + protocolType);
        }
    }


    @PreAuthorize("@ss.hasAnyPermi('wvp:device:query,wvp:device:onvif:list,wvp:device:onvif:add')")
    @GetMapping("/wsDiscovery")
    List<OnvifUtils.DiscoveryInfo> wsDiscovery(){
      return deviceOnvifService.wsDiscovery();
    }




    /** 判断当前用户是否具备指定权限（含超管通配） */
    private boolean hasPermi(String permission) {
        LoginUser loginUser = getLoginUser();
        Set<String> permissions = loginUser == null ? null : loginUser.getPermissions();
        return permissions != null && (permissions.contains("*:*:*") || permissions.contains(permission));
    }

    /** 获取当前用户可查询的协议集合，channel 区分通道/设备权限，null 表示不限协议（拥有旧权限 wvp:device:list） */
    private List<String> getAllowedProtocols(boolean channel) {
        if (hasPermi("wvp:device:list") || hasPermi("wvp:live:query") || hasPermi("wvp:map:query")
                || hasPermi("wvp:live:channel:edit") || hasPermi("wvp:live:device:edit") || hasPermi("wvp:live:map")) {
            return null;
        }
        if (!channel && hasPermi("wvp:device:query")) {
            return null;
        }
        if (channel && hasPermi("wvp:channel:query")) {
            return null;
        }
        List<String> protocols = new ArrayList<>();
        if (channel) {
            if (hasPermi("wvp:channel:gb:list")) {
                protocols.add("GB28181");
            }
            if (hasPermi("wvp:channel:onvif:list")) {
                protocols.add("ONVIF");
            }
            if (hasPermi("wvp:channel:push:list")) {
                protocols.add("STREAM_PUSH");
            }
            if (hasPermi("wvp:channel:proxy:list")) {
                protocols.add("STREAM_PROXY");
            }
        } else {
            if (hasPermi("wvp:device:gb:list")) {
                protocols.add("GB28181");
            }
            if (hasPermi("wvp:device:onvif:list")) {
                protocols.add("ONVIF");
            }
            if (hasPermi("wvp:device:push:list")) {
                protocols.add("STREAM_PUSH");
            }
            if (hasPermi("wvp:device:proxy:list")) {
                protocols.add("STREAM_PROXY");
            }
        }
        return protocols;
    }

    /** 按协议权限收敛设备查询条件，返回 false 表示本次请求无可查询协议 */
    private boolean applyDeviceProtocolScope(DeviceReqVo reqVo, boolean allowLocalRecord) {
        reqVo.setProtocolTypes(null);
        if (allowLocalRecord && hasPermi("wvp:localRecord:channel")) {
            return true;
        }
        List<String> allowed = getAllowedProtocols(false);
        if (allowed == null) {
            return true;
        }
        if (allowed.isEmpty()) {
            return false;
        }
        String requested = reqVo.getProtocolType();
        if (requested != null && !requested.isEmpty()) {
            return allowed.contains(requested);
        }
        if (allowed.size() == 1) {
            reqVo.setProtocolType(allowed.get(0));
        } else {
            reqVo.setProtocolTypes(allowed);
        }
        return true;
    }

    /** 按协议权限收敛通道查询条件，返回 false 表示本次请求无可查询协议 */
    private boolean applyChannelProtocolScope(DeviceChannelReqVo reqVo, boolean allowLocalRecord) {
        reqVo.setProtocolTypes(null);
        if (allowLocalRecord && hasPermi("wvp:localRecord:channel")) {
            return true;
        }
        List<String> allowed = getAllowedProtocols(true);
        if (allowed == null) {
            return true;
        }
        if (allowed.isEmpty()) {
            return false;
        }
        reqVo.setProtocolTypes(allowed);
        return true;
    }

    /** 判断指定协议是否在当前用户可查询范围内 */
    private boolean isProtocolAllowed(String protocolType, boolean channel) {
        List<String> allowed = getAllowedProtocols(channel);
        return allowed == null || (protocolType != null && allowed.contains(protocolType));
    }

    /** 协议简称映射，支持四类协议，其他返回 null */
    private String protocolShortName(String protocolType) {
        if ("GB28181".equals(protocolType)) {
            return "gb";
        }
        if ("ONVIF".equals(protocolType)) {
            return "onvif";
        }
        if ("STREAM_PUSH".equals(protocolType)) {
            return "push";
        }
        if ("STREAM_PROXY".equals(protocolType)) {
            return "proxy";
        }
        return null;
    }

    /** 判断当前用户是否具备指定协议的操作权限（旧权限优先放行） */
    private boolean canOperateProtocol(String protocolType, boolean channel, String action) {
        if (channel && "edit".equals(action) && hasPermi("wvp:live:channel:edit")) {
            return true;
        }
        if (!channel && "edit".equals(action) && hasPermi("wvp:live:device:edit")) {
            return true;
        }
        String legacy = channel ? "wvp:channel:" + action : "wvp:device:" + action;
        if (hasPermi(legacy)) {
            return true;
        }
        String shortName = protocolShortName(protocolType);
        if (shortName == null) {
            return false;
        }
        String target = (channel ? "wvp:channel:" : "wvp:device:") + shortName + ":" + action;
        return hasPermi(target);
    }

    /** 解析通道所属设备协议，设备缺失时按通道 dataType 兜底 */
    private String resolveChannelProtocol(DeviceOnvifChannel channel) {
        if (channel.getDataDeviceId() != null) {
            DeviceOnvif device = deviceOnvifService.selectDeviceOnvifById(channel.getDataDeviceId());
            if (device != null && device.getProtocolType() != null) {
                return device.getProtocolType();
            }
        }
        Long dataType = channel.getDataType();
        if (dataType == null) {
            return null;
        }
        switch (dataType.intValue()) {
            case 1:
                return "GB28181";
            case 2:
                return "STREAM_PUSH";
            case 3:
                return "STREAM_PROXY";
            case 4:
                return "ONVIF";
            default:
                return null;
        }
    }

    /**
     * 判断当前用户是否需要按分配通道过滤
     * @return true=需要过滤，false=不过滤（无分配通道则返回全部）
     */
    private boolean shouldFilterByUserChannel() {
        Long userId = getUserId();
        boolean needFilter = userChannelService.hasUserChannels(userId);
        return needFilter;
    }

    /**
     * 获取当前用户分配的设备ID列表
     */
    private List<String> getUserAssignedDeviceIds() {
        return userChannelService.getDistinctDeviceIdsByUserId(getUserId());
    }


    /**
     * 对比更新前后的订阅配置，变化时触发实际的 SIP 订阅开关
     */
    private void syncSubscriptionChanges(DeviceOnvif newDevice, Device oldGbDevice, Long deviceId) {
        Boolean newCatalogCycle = newDevice.getSubscribeCycleForCatalog();
        Boolean newAlarmCycle = newDevice.getSubscribeCycleForAlarm();
        Boolean newMobilePosCycle = newDevice.getSubscribeCycleForMobilePosition();
        Integer newMobilePosInterval = newDevice.getMobilePositionSubmissionInterval();

        // 目录订阅：Boolean(true=开启, false=关闭)
        if (newCatalogCycle != null) {
            int cycle = newCatalogCycle ? 1 : 0;
            if (cycle != oldGbDevice.getSubscribeCycleForCatalog()) {
                deviceService.subscribeCatalog(deviceId.intValue(), cycle);
            }
        }

        // 移动位置订阅
        if (newMobilePosCycle != null) {
            int cycle = newMobilePosCycle ? 1 : 0;
            if (cycle != oldGbDevice.getSubscribeCycleForMobilePosition()) {
                int interval = newMobilePosInterval != null ? newMobilePosInterval : oldGbDevice.getMobilePositionSubmissionInterval();
                deviceService.subscribeMobilePosition(deviceId.intValue(), cycle, interval);
            }
        }

        // 报警订阅
        if (newAlarmCycle != null) {
            int cycle = newAlarmCycle ? 1 : 0;
            if (cycle != oldGbDevice.getSubscribeCycleForAlarm()) {
                deviceService.subscribeAlarm(deviceId.intValue(), cycle);
            }
        }
    }


}
