package com.ruoyi.wvp.controller;


import com.github.pagehelper.PageInfo;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.media.domain.StreamInfo;
import com.ruoyi.wvp.common.StreamUrlHelper;
import com.ruoyi.wvp.conf.UserSetting;
import com.ruoyi.wvp.gb28181.bean.CommonGBChannel;
import com.ruoyi.wvp.gb28181.controller.bean.ChannelToGroupByGbDeviceParam;
import com.ruoyi.wvp.gb28181.controller.bean.ChannelToGroupParam;
import com.ruoyi.wvp.gb28181.controller.bean.ChannelToRegionByGbDeviceParam;
import com.ruoyi.wvp.gb28181.controller.bean.ChannelToRegionParam;
import com.ruoyi.wvp.gb28181.service.IGbChannelPlayService;
import com.ruoyi.wvp.gb28181.service.IGbChannelService;
import com.ruoyi.wvp.media.service.IMediaServerService;
import com.ruoyi.wvp.service.bean.ErrorCallback;
import com.ruoyi.wvp.service.bean.InviteErrorCode;
import com.ruoyi.wvp.storager.IRedisCatchStorage;
import com.ruoyi.media.domain.StreamContent;
import com.ruoyi.media.domain.WVPResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.Assert;
import org.springframework.util.ObjectUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.DeferredResult;

import javax.servlet.http.HttpServletRequest;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.ruoyi.media.domain.MediaServer;


/**
 * 全局通道管理
 */
@RestController
@Slf4j
@RequestMapping(value = "/api/common/channel")
public class CommonChannelController extends BaseController {

    @Autowired
    private IRedisCatchStorage redisCatchStorage;

    @Autowired
    private IGbChannelService channelService;

    @Autowired
    private IMediaServerService mediaServerService;

    @Autowired
    private IGbChannelPlayService channelPlayService;

    @Autowired
    private UserSetting userSetting;

    @Autowired
    private StreamUrlHelper streamUrlHelper;

    /**
     * 获取通道信息
     *
     * @param id 通道的数据库自增Id
     * @return
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:channel:query,wvp:device:list')")
    @GetMapping(value = "/one/{id}")
    public AjaxResult getOne(@PathVariable int id) {
        return success(channelService.getOne(id));
    }

    /**
     * 获取通道信息
     *
     * @return
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:channel:query,wvp:device:list')")
    @GetMapping("/industry/list")
    public AjaxResult getIndustryCodeList() {
        return success(channelService.getIndustryCodeList());
    }

    /**
     * 获取通道类型列表
     *
     * @return
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:channel:query,wvp:device:list')")
    @GetMapping("/type/list")
    public AjaxResult getDeviceTypeList() {
        return success(channelService.getDeviceTypeList());
    }

    /**
     * 获取网络标识列表
     *
     * @return
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:channel:query,wvp:device:list')")
    @GetMapping("/network/identification/list")
    public AjaxResult getNetworkIdentificationTypeList() {
        return success(channelService.getNetworkIdentificationTypeList());
    }

    /**
     * 修改通道信息
     *
     * @param channel
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:channel:edit,wvp:channel:gb:edit,wvp:channel:onvif:edit,wvp:channel:push:edit,wvp:channel:proxy:edit')")
    @PostMapping("/update")
    public AjaxResult update(@RequestBody CommonGBChannel channel) {
        CommonGBChannel dbChannel = channel == null ? null : channelService.getOne(channel.getGbId());
        Integer dataType = dbChannel == null ? null : dbChannel.getDataType();
        if (!canOperateChannelDataType(dataType, "edit", "wvp:channel:edit")) {
            return error("无权限修改该协议通道");
        }
        channelService.update(channel);
        return success();
    }

    /**
     * 修改非国标通道的自定义国标信息
     *
     * @param channel
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:channel:edit,wvp:channel:gb:edit,wvp:channel:onvif:edit,wvp:channel:push:edit,wvp:channel:proxy:edit')")
    @PostMapping("/customGb/update")
    public AjaxResult updateCustomGb(@RequestBody CommonGBChannel channel) {
        CommonGBChannel dbChannel = channelService.getOne(channel.getGbId());
        if (!canOperateChannelDataType(dbChannel == null ? null : dbChannel.getDataType(), "edit", "wvp:channel:edit")) {
            return error("无权限编辑该协议通道");
        }
        channelService.updateCustomGbInfo(channel);
        return success();
    }

    /** 判断当前用户是否具备指定数据类型通道的操作权限（旧权限优先放行） */
    private boolean canOperateChannelDataType(Integer dataType, String action, String... legacyPerms) {
        LoginUser loginUser = getLoginUser();
        Set<String> permissions = loginUser == null ? null : loginUser.getPermissions();
        if (permissions == null) {
            return false;
        }
        if (permissions.contains("*:*:*")) {
            return true;
        }
        for (String legacy : legacyPerms) {
            if (permissions.contains(legacy)) {
                return true;
            }
        }
        String shortName = channelShortName(dataType);
        return shortName != null && permissions.contains("wvp:channel:" + shortName + ":" + action);
    }

    /** 通道数据类型（1 国标 / 2 推流 / 3 拉流 / 4 ONVIF）转协议简称，其他返回 null */
    private String channelShortName(Integer dataType) {
        if (dataType == null) {
            return null;
        }
        switch (dataType) {
            case 1:
                return "gb";
            case 2:
                return "push";
            case 3:
                return "proxy";
            case 4:
                return "onvif";
            default:
                return null;
        }
    }

    /**
     * 重置通道
     *
     * @param id
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:channel:edit,wvp:channel:gb:edit,wvp:channel:onvif:edit,wvp:channel:push:edit,wvp:channel:proxy:edit')")
    @PostMapping("/reset/{id}")
    public AjaxResult reset(@PathVariable Integer id) {
        CommonGBChannel channel = channelService.getOne(id);
        if (!canOperateChannelDataType(channel == null ? null : channel.getDataType(), "edit", "wvp:channel:edit")) {
            return error("无权限重置该协议通道");
        }
        channelService.reset(id);
        return success();
    }

    /**
     * 删除通道
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:channel:edit,wvp:channel:delete,wvp:channel:gb:delete,wvp:channel:onvif:delete,wvp:channel:push:delete,wvp:channel:proxy:delete')")
    @PostMapping("/delete/{id}")
    public AjaxResult delete(@PathVariable Integer id) {
        CommonGBChannel channel = channelService.getOne(id);
        if (!canOperateChannelDataType(channel == null ? null : channel.getDataType(), "delete", "wvp:channel:delete", "wvp:channel:edit")) {
            return error("无权限删除该协议通道");
        }
        channelService.delete(id);
        return success();
    }

    /**
     * 更新通道地图位置
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:channel:edit,wvp:channel:map,wvp:channel:gb:map,wvp:channel:onvif:map,wvp:channel:push:map,wvp:channel:proxy:map,wvp:live:map')")
    @PostMapping("/map/update")
    public AjaxResult updateMapLocation(@RequestBody Map<String, Object> params) {
        int id = Integer.parseInt(params.get("id").toString());
        CommonGBChannel channel = channelService.getOne(id);
        if (!canOperateChannelDataType(channel == null ? null : channel.getDataType(), "map", "wvp:channel:map", "wvp:channel:edit", "wvp:live:map")) {
            return error("无权限修改该协议通道位置");
        }
        String longitude = (String) params.get("longitude");
        String latitude = (String) params.get("latitude");
        String address = (String) params.get("address");
        channelService.updateMapLocation(id, longitude, latitude, address);
        return success();
    }

    /**
     * 新增通道
     *
     * @param channel 通道
     * @return
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:channel:edit,wvp:channel:gb:edit,wvp:channel:onvif:edit,wvp:channel:push:edit,wvp:channel:proxy:edit')")
    @PostMapping("/add")
    public AjaxResult add(@RequestBody CommonGBChannel channel) {
        if (!canOperateChannelDataType(channel == null ? null : channel.getDataType(), "edit", "wvp:channel:edit")) {
            return error("无权限新增该协议通道");
        }
        channelService.add(channel);
        return success(channel);
    }

    /**
     * 查询通道列表
     *
     * @param page 当前页
     * @param count 每页查询数量
     * @param query 查询内容
     * @param online 是否在线
     * @param hasRecordPlan 是否已设置录制计划
     * @param channelType 通道类型， 0：国标设备，1：推流设备，2：拉流代理
     * @return
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:channel:query,wvp:device:list')")
    @GetMapping("/list")
    public PageInfo<CommonGBChannel> queryList(int page, int count,
                                               @RequestParam(required = false) String query,
                                               @RequestParam(required = false) Boolean online,
                                               @RequestParam(required = false) Boolean hasRecordPlan,
                                               @RequestParam(required = false) Integer channelType) {
        if (ObjectUtils.isEmpty(query)) {
            query = null;
        }
        return channelService.queryList(page, count, query, online, hasRecordPlan, channelType);
    }

    /**
     * 获取通道列表
     *
     * @param pageNum     当前页
     * @param pageSize    每页查询数量
     * @param query       查询内容
     * @param online      是否在线
     * @param channelType 通道类型， 0：国标设备，1：推流设备，2：拉流代理
     * @param civilCode   行政区划
     * @return
     */
    @PreAuthorize("@ss.hasPermi('wvp:channel:civilcodeList')")
    @GetMapping("/civilcode/list")
    public TableDataInfo queryListByCivilCode(int pageNum, int pageSize,
                                              @RequestParam(required = false) String query,
                                              @RequestParam(required = false) Boolean online,
                                              @RequestParam(required = false) Integer channelType,
                                              @RequestParam(required = false) String civilCode) {
        startPage();
        if (ObjectUtils.isEmpty(query)) {
            query = null;
        }
        List<CommonGBChannel> list = channelService.queryListByCivilCode(pageNum, pageSize, query, online, channelType, civilCode);
        return getDataTable(list);
    }

    /**
     * 根据ParentId获取通道列表
     *
     * @param pageNum       当前页
     * @param pageSize      每页查询数量
     * @param query         查询内容
     * @param online        是否在线
     * @param channelType   通道类型， 0：国标设备，1：推流设备，2：拉流代理
     * @param groupDeviceId 业务分组下的父节点ID
     * @return
     */
    @PreAuthorize("@ss.hasPermi('wvp:channel:civilcodeList')")
    @GetMapping("/parent/list")
    public TableDataInfo queryListByParentId(int pageNum, int pageSize,
                                             @RequestParam(required = false) String query,
                                             @RequestParam(required = false) Boolean online,
                                             @RequestParam(required = false) Integer channelType,
                                             @RequestParam(required = false) String groupDeviceId) {
        startPage();
        if (ObjectUtils.isEmpty(query)) {
            query = null;
        }
        List<CommonGBChannel> list = channelService.queryListByParentId(pageNum, pageSize, query, online, channelType, groupDeviceId);
        return getDataTable(list);
    }

    /**
     * 添加通道
     *
     * @param param
     */
    @PreAuthorize("@ss.hasPermi('wvp:channel:addRegionChannel')")
    @PostMapping("/region/add")
    public AjaxResult addChannelToRegion(@RequestBody ChannelToRegionParam param) {
        Assert.notEmpty(param.getChannelIds(), "通道ID不可为空");
        Assert.hasLength(param.getCivilCode(), "未添加行政区划");
        channelService.addChannelToRegion(param.getCivilCode(), param.getChannelIds());
        return success();
    }

    /**
     * 删除通道
     *
     * @param param
     */
    @PreAuthorize("@ss.hasPermi('wvp:channel:deleteRegionChannel')")
    @PostMapping("/region/delete")
    public AjaxResult deleteChannelToRegion(@RequestBody ChannelToRegionParam param) {
        Assert.isTrue(!param.getChannelIds().isEmpty() || !ObjectUtils.isEmpty(param.getCivilCode()), "参数异常");
        channelService.deleteChannelToRegion(param.getCivilCode(), param.getChannelIds());
        return success();
    }

    @PreAuthorize("@ss.hasPermi('wvp:channel:addRegionChannel')")
    @PostMapping("/region/device/add")
    public void addChannelToRegionByGbDevice(@RequestBody ChannelToRegionByGbDeviceParam param) {
        Assert.notEmpty(param.getDeviceIds(), "参数异常");
        Assert.hasLength(param.getCivilCode(), "未添加行政区划");
        channelService.addChannelToRegionByGbDevice(param.getCivilCode(), param.getDeviceIds());
    }

    @PreAuthorize("@ss.hasPermi('wvp:channel:deleteRegionChannel')")
    @PostMapping("/region/device/delete")
    public void deleteChannelToRegionByGbDevice(@RequestBody ChannelToRegionByGbDeviceParam param) {
        Assert.notEmpty(param.getDeviceIds(), "参数异常");
        channelService.deleteChannelToRegionByGbDevice(param.getDeviceIds());
    }

    /**
     * 添加通道信息
     *
     * @param param
     */
    @PreAuthorize("@ss.hasPermi('wvp:channel:addGroupChannel')")
    @PostMapping("/group/add")
    public AjaxResult addChannelToGroup(@RequestBody ChannelToGroupParam param) {
        Assert.notEmpty(param.getChannelIds(), "通道ID不可为空");
        Assert.hasLength(param.getParentId(), "未添加上级分组编号");
        Assert.hasLength(param.getBusinessGroup(), "未添加业务分组");
        channelService.addChannelToGroup(param.getParentId(), param.getBusinessGroup(), param.getChannelIds());
        return success();
    }

    /**
     * 删除通道
     *
     * @param param
     */
    @PreAuthorize("@ss.hasPermi('wvp:channel:deleteGroupChannel')")
    @PostMapping("/group/delete")
    public AjaxResult deleteChannelToGroup(@RequestBody ChannelToGroupParam param) {
        Assert.isTrue(!param.getChannelIds().isEmpty()
                        || (!ObjectUtils.isEmpty(param.getParentId()) && !ObjectUtils.isEmpty(param.getBusinessGroup())),
                "参数异常");
        channelService.deleteChannelToGroup(param.getParentId(), param.getBusinessGroup(), param.getChannelIds());
        return success();
    }

    @PreAuthorize("@ss.hasPermi('wvp:channel:addGroupChannel')")
    @PostMapping("/group/device/add")
    public void addChannelToGroupByGbDevice(@RequestBody ChannelToGroupByGbDeviceParam param) {
        Assert.notEmpty(param.getDeviceIds(), "参数异常");
        Assert.hasLength(param.getParentId(), "未添加上级分组编号");
        Assert.hasLength(param.getBusinessGroup(), "未添加业务分组");
        channelService.addChannelToGroupByGbDevice(param.getParentId(), param.getBusinessGroup(), param.getDeviceIds());
    }

    @PreAuthorize("@ss.hasPermi('wvp:channel:deleteGroupChannel')")
    @PostMapping("/group/device/delete")
    public void deleteChannelToGroupByGbDevice(@RequestBody ChannelToGroupByGbDeviceParam param) {
        Assert.notEmpty(param.getDeviceIds(), "参数异常");
        channelService.deleteChannelToGroupByGbDevice(param.getDeviceIds());
    }

    @PreAuthorize("@ss.hasAnyPermi('wvp:play:start,wvp:channel:gb:edit,wvp:device:gb:edit')")
    @GetMapping("/play")
    public DeferredResult<WVPResult<StreamContent>> deleteChannelToGroupByGbDevice(HttpServletRequest request, Integer channelId) {
        Assert.notNull(channelId, "参数异常");
        CommonGBChannel channel = channelService.getOne(channelId);
        Assert.notNull(channel, "通道不存在");

        DeferredResult<WVPResult<StreamContent>> result = new DeferredResult<>(userSetting.getPlayTimeout().longValue());

        ErrorCallback<StreamInfo> callback = (code, msg, streamInfo) -> {
            if (code == InviteErrorCode.SUCCESS.getCode()) {
                WVPResult<StreamContent> wvpResult = WVPResult.success();
                if (streamInfo != null) {
                    streamInfo = streamUrlHelper.applyNginxProxy(streamInfo, streamInfo.getMediaServer());
                    if (userSetting.getUseSourceIpAsStreamIp()) {
                        com.ruoyi.media.domain.MediaServer ms = streamInfo.getMediaServer();
                        if (ms == null || !ms.isNginxProxyEnabled()) {
                            streamInfo = streamInfo.clone();//深拷贝
                            String host;
                            try {
                                URL url = new URL(request.getRequestURL().toString());
                                host = url.getHost();
                            } catch (MalformedURLException e) {
                                host = request.getLocalAddr();
                            }
                            streamInfo.channgeStreamIp(host);
                        }
                    }
                    if (!ObjectUtils.isEmpty(streamInfo.getMediaServer().getTranscodeSuffix())
                            && !"null".equalsIgnoreCase(streamInfo.getMediaServer().getTranscodeSuffix())) {
                        streamInfo.setStream(streamInfo.getStream() + "_" + streamInfo.getMediaServer().getTranscodeSuffix());
                    }
                    wvpResult.setData(new StreamContent(streamInfo));
                } else {
                    wvpResult.setCode(code);
                    wvpResult.setMsg(msg);
                }

                result.setResult(wvpResult);
            } else {
                result.setResult(WVPResult.fail(code, msg));
            }
        };
        channelPlayService.play(channel, null, userSetting.getRecordSip(), callback);
        return result;
    }
}
