package com.ruoyi.wvp.gb28181.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.ruoyi.wvp.common.InviteInfo;
import com.ruoyi.wvp.common.InviteSessionType;
import com.ruoyi.wvp.common.enums.ChannelDataType;
import com.ruoyi.wvp.common.enums.DeviceControlType;
import com.ruoyi.wvp.conf.UserSetting;
import com.ruoyi.common.exception.ControllerException;
import com.ruoyi.wvp.gb28181.bean.*;
import com.ruoyi.wvp.gb28181.controller.bean.ChannelReduce;
import com.ruoyi.wvp.gb28181.dto.DeviceChannelExtend;
import com.ruoyi.wvp.gb28181.event.EventPublisher;
import com.ruoyi.wvp.gb28181.event.subscribe.catalog.CatalogEvent;
import com.ruoyi.wvp.gb28181.service.IDeviceChannelService;
import com.ruoyi.wvp.gb28181.service.IInviteStreamService;
import com.ruoyi.wvp.gb28181.service.IPlatformChannelService;
import com.ruoyi.wvp.gb28181.transmit.cmd.ISIPCommander;
import com.ruoyi.wvp.gb28181.utils.SipUtils;
import com.ruoyi.wvp.mapper.DeviceChannelMapper;
import com.ruoyi.wvp.mapper.DeviceMapper;
import com.ruoyi.wvp.mapper.DeviceMobilePositionMapper;
import com.ruoyi.wvp.mapper.PlatformChannelMapper;
import com.ruoyi.wvp.service.bean.ErrorCallback;
import com.ruoyi.wvp.storager.IRedisCatchStorage;
import com.ruoyi.wvp.utils.DateUtil;
import com.ruoyi.common.enums.ErrorCode;
import com.ruoyi.wvp.vmanager.bean.ResourceBaseInfo;
import lombok.extern.slf4j.Slf4j;
import org.dom4j.Element;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.Assert;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;

import javax.sip.InvalidArgumentException;
import javax.sip.SipException;
import javax.sip.message.Response;
import javax.validation.constraints.NotNull;
import java.text.ParseException;
import java.util.*;
import java.util.function.Supplier;

import static com.ruoyi.common.utils.PageUtils.startPage;
import static com.ruoyi.wvp.gb28181.utils.XmlUtil.getText;

/**
 * @author lin
 */
@Slf4j
@Service
@DS("master")
public class DeviceChannelServiceImpl implements IDeviceChannelService {

    /** 目录同步更新/删除每批提交的通道数，拆小事务避免上万条通道长时间锁库 */
    private static final int SYNC_BATCH_CHUNK_SIZE = 1000;

    /** 目录同步新增每批行数，多值 INSERT 受数据库绑定参数个数上限约束，保持 500 */
    private static final int SYNC_ADD_CHUNK_SIZE = 500;

    @Autowired
    private EventPublisher eventPublisher;

    @Autowired
    private IInviteStreamService inviteStreamService;

    @Autowired
    private DeviceChannelMapper channelMapper;

    @Autowired
    private PlatformChannelMapper platformChannelMapper;

    @Autowired
    private DeviceMapper deviceMapper;

    @Autowired
    private DeviceMobilePositionMapper deviceMobilePositionMapper;

    @Autowired
    private UserSetting userSetting;

    @Autowired
    private IRedisCatchStorage redisCatchStorage;

    @Autowired
    private IPlatformChannelService platformChannelService;


    @Autowired
    private ISIPCommander cmder;

    @Autowired
    private PlatformTransactionManager transactionManager;

    /** 在独立事务中执行一批写入，目录同步分批提交（牺牲整体原子性换短事务不锁库） */
    private <T> T executeInNewTransaction(Supplier<T> action) {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return transactionTemplate.execute(status -> action.get());
    }


    @Override
    public int updateChannels(Device device, List<DeviceChannel> channels) {
        List<DeviceChannel> addChannels = new ArrayList<>();
        List<DeviceChannel> updateChannels = new ArrayList<>();
        HashMap<String, DeviceChannel> channelsInStore = new HashMap<>();
        int result = 0;
        if (channels != null && !channels.isEmpty()) {
            List<DeviceChannel> channelList = channelMapper.queryChannelsByDeviceDbId(device.getId());
            if (channelList.isEmpty()) {
                for (DeviceChannel channel : channels) {
                    channel.setDataDeviceId(device.getId());
                    InviteInfo inviteInfo = inviteStreamService.getInviteInfoByDeviceAndChannel(InviteSessionType.PLAY, channel.getId());
                    if (inviteInfo != null && inviteInfo.getStreamInfo() != null) {
                        channel.setStreamId(inviteInfo.getStreamInfo().getStream());
                    }
                    String now = DateUtil.getNow();
                    channel.setUpdateTime(now);
                    channel.setCreateTime(now);
                    addChannels.add(channel);
                }
            } else {
                // 先放正常归属，再处理 data_device_id=0 的历史脏行；同 key 已有正常行时跳过，
                // 避免回填时撞上业务唯一键 uk_dc_type_dev_channel。
                List<DeviceChannel> zeroOwnedChannels = new ArrayList<>();
                for (DeviceChannel deviceChannel : channelList) {
                    if (deviceChannel.getDataDeviceId() == null || deviceChannel.getDataDeviceId() == 0) {
                        zeroOwnedChannels.add(deviceChannel);
                    } else {
                        channelsInStore.put(deviceChannel.getDataDeviceId() + deviceChannel.getDeviceId(), deviceChannel);
                    }
                }
                for (DeviceChannel deviceChannel : zeroOwnedChannels) {
                    String key = device.getId() + deviceChannel.getDeviceId();
                    if (channelsInStore.containsKey(key)) {
                        continue;
                    }
                    channelMapper.updateDataDeviceIdById(deviceChannel.getId(), device.getId());
                    deviceChannel.setDataDeviceId(device.getId());
                    channelsInStore.put(key, deviceChannel);
                }
                for (DeviceChannel channel : channels) {
                    // 以当前设备为准强制归属，避免上报数据未带 dataDeviceId 时 key 拼出 "0+通道编号"，
                    // 与库里的 "设备id+通道编号" 匹配不上而把同一通道当新通道插入（重复通道的成因之一）
                    channel.setDataDeviceId(device.getId());
                    InviteInfo inviteInfo = inviteStreamService.getInviteInfoByDeviceAndChannel(InviteSessionType.PLAY, channel.getId());
                    if (inviteInfo != null && inviteInfo.getStreamInfo() != null) {
                        channel.setStreamId(inviteInfo.getStreamInfo().getStream());
                    }
                    String now = DateUtil.getNow();
                    channel.setUpdateTime(now);
                    DeviceChannel deviceChannelInDb = channelsInStore.get(channel.getDataDeviceId() + channel.getDeviceId());
                    if (deviceChannelInDb != null) {
                        channel.setId(deviceChannelInDb.getId());
                        channel.setUpdateTime(now);
                        updateChannels.add(channel);
                    } else {
                        channel.setCreateTime(now);
                        channel.setUpdateTime(now);
                        addChannels.add(channel);
                    }
                }
            }
            Set<String> channelSet = new HashSet<>();
            // 滤重
            List<DeviceChannel> addChannelList = new ArrayList<>();
            List<DeviceChannel> updateChannelList = new ArrayList<>();
            addChannels.forEach(channel -> {
                if (channelSet.add(channel.getDeviceId())) {
                    addChannelList.add(channel);
                }
            });
            channelSet.clear();
            updateChannels.forEach(channel -> {
                if (channelSet.add(channel.getDeviceId())) {
                    updateChannelList.add(channel);
                }
            });

            // 按批独立提交：单设备上万条通道时分批落库，避免一个大事务长时间占用写锁
            if (!addChannelList.isEmpty()) {
                for (int i = 0; i < addChannelList.size(); i += SYNC_ADD_CHUNK_SIZE) {
                    final int fromIndex = i;
                    final int toIndex = Math.min(i + SYNC_ADD_CHUNK_SIZE, addChannelList.size());
                    result += executeInNewTransaction(() -> channelMapper.batchAdd(addChannelList.subList(fromIndex, toIndex)));
                }
            }
            if (!updateChannelList.isEmpty()) {
                for (int i = 0; i < updateChannelList.size(); i += SYNC_BATCH_CHUNK_SIZE) {
                    final int fromIndex = i;
                    final int toIndex = Math.min(i + SYNC_BATCH_CHUNK_SIZE, updateChannelList.size());
                    result += executeInNewTransaction(() -> channelMapper.batchUpdate(updateChannelList.subList(fromIndex, toIndex)));
                }
            }
        }
        return result;
    }

    @Override
    public ResourceBaseInfo getOverview() {

        int online = channelMapper.getOnlineCount();
        int total = channelMapper.getAllChannelCount();

        return new ResourceBaseInfo(total, online);
    }


    @Override
    public List<ChannelReduce> queryAllChannelList(String platformId) {
        return channelMapper.queryChannelListInAll(null, null, null, platformId, null);
    }

    @Override
    public PageInfo<ChannelReduce> queryAllChannelList(int page, int count, String query, Boolean online, Boolean channelType, String platformId, String catalogId) {
        PageHelper.startPage(page, count);
        List<ChannelReduce> all = channelMapper.queryChannelListInAll(query, online, channelType, platformId, catalogId);
        return new PageInfo<>(all);
    }

    @Override
    public List<Device> getDeviceByChannelId(String channelId) {

        return channelMapper.getDeviceByChannelDeviceId(channelId);
    }

    @Override
    @Transactional
    public int deleteChannelsForNotify(List<DeviceChannel> channels) {
        int limitCount = 1000;
        int result = 0;
        if (!channels.isEmpty()) {
            if (channels.size() > limitCount) {
                for (int i = 0; i < channels.size(); i += limitCount) {
                    int toIndex = i + limitCount;
                    if (i + limitCount > channels.size()) {
                        toIndex = channels.size();
                    }
                    result += channelMapper.batchDel(channels.subList(i, toIndex));
                }
            } else {
                result += channelMapper.batchDel(channels);
            }
        }
        return result;
    }

    @Transactional
    @Override
    public int updateChannelsStatus(List<DeviceChannel> channels) {
        int limitCount = 1000;
        int result = 0;
        if (!channels.isEmpty()) {
            if (channels.size() > limitCount) {
                for (int i = 0; i < channels.size(); i += limitCount) {
                    int toIndex = i + limitCount;
                    if (i + limitCount > channels.size()) {
                        toIndex = channels.size();
                    }
                    result += channelMapper.batchUpdateStatus(channels.subList(i, toIndex));
                }
            } else {
                result += channelMapper.batchUpdateStatus(channels);
            }
        }
        return result;
    }

    @Override
    public void online(DeviceChannel channel) {
        channelMapper.online(channel.getId());
    }

    @Override
    public void offline(DeviceChannel channel) {
        channelMapper.offline(channel.getId());
    }

    @Override
    public void delete(DeviceChannel channel) {
        channelMapper.del(channel.getId());
    }

    @Override
    public DeviceChannel getOne(String deviceId, String channelId) {
        Device device = deviceMapper.getDeviceByDeviceId(deviceId);
        if (device == null) {
            throw new ControllerException(ErrorCode.ERROR100.getCode(), "未找到设备：" + deviceId);
        }
        return channelMapper.getOneByDeviceId(device.getId(), channelId);
    }

    @Override
    public DeviceChannel getOneForSource(String deviceId, String channelId) {
        Device device = deviceMapper.getDeviceByDeviceId(deviceId);
        if (device == null) {
            throw new ControllerException(ErrorCode.ERROR100.getCode(), "未找到设备：" + deviceId);
        }
        return channelMapper.getOneByDeviceIdForSource(device.getId(), channelId);
    }

    @Override
    public DeviceChannel getOneForSource(int deviceDbId, String channelId) {
        return channelMapper.getOneByDeviceIdForSource(deviceDbId, channelId);
    }

    @Override
    public DeviceChannel getOneBySourceId(int deviceDbId, String channelId) {
        return channelMapper.getOneBySourceChannelId(deviceDbId, channelId);
    }

    @Override
    @Transactional
    public synchronized void batchUpdateChannelForNotify(List<DeviceChannel> channels) {
        String now = DateUtil.getNow();
        for (DeviceChannel channel : channels) {
            channel.setUpdateTime(now);
        }
        int limitCount = 1000;
        if (!channels.isEmpty()) {
            if (channels.size() > limitCount) {
                for (int i = 0; i < channels.size(); i += limitCount) {
                    int toIndex = i + limitCount;
                    if (i + limitCount > channels.size()) {
                        toIndex = channels.size();
                    }
                    channelMapper.batchUpdateForNotify(channels.subList(i, toIndex));
                }
            } else {
                channelMapper.batchUpdateForNotify(channels);
            }
        }
    }

    @Override
    @Transactional
    public void batchAddChannel(List<DeviceChannel> channels) {
        String now = DateUtil.getNow();
        for (DeviceChannel channel : channels) {
            channel.setUpdateTime(now);
            channel.setCreateTime(now);
        }
        int limitCount = 1000;
        if (!channels.isEmpty()) {
            if (channels.size() > limitCount) {
                for (int i = 0; i < channels.size(); i += limitCount) {
                    int toIndex = i + limitCount;
                    if (i + limitCount > channels.size()) {
                        toIndex = channels.size();
                    }
                    channelMapper.batchAdd(channels.subList(i, toIndex));
                }
            } else {
                channelMapper.batchAdd(channels);
            }
        }
        for (DeviceChannel channel : channels) {
            if (channel.getParentId() != null) {
                channelMapper.updateChannelSubCount(channel.getDataDeviceId(), channel.getParentId());
            }
        }
    }

    @Override
    public void updateChannelStreamIdentification(DeviceChannel channel) {
        Assert.hasLength(channel.getStreamIdentification(), "码流标识必须存在");
        if (ObjectUtils.isEmpty(channel.getStreamIdentification())) {
            log.info("[重置通道码流类型] 设备: {}, 码流： {}", channel.getDeviceId(), channel.getStreamIdentification());
        } else {
            log.info("[更新通道码流类型] 设备: {}, 通道：{}， 码流： {}", channel.getDeviceId(), channel.getDeviceId(), channel.getStreamIdentification());
        }
        if (channel.getId() > 0) {
            channelMapper.updateChannelStreamIdentification(channel);
        } else {
            channelMapper.updateAllChannelStreamIdentification(channel.getStreamIdentification());
        }
    }

    @Override
    public List<DeviceChannel> queryChaneListByDeviceId(String deviceId) {
        Device device = deviceMapper.getDeviceByDeviceId(deviceId);
        if (device == null) {
            throw new ControllerException(ErrorCode.ERROR100.getCode(), "未找到通道：" + deviceId);
        }
        return channelMapper.queryChannelsByDeviceDbId(device.getId());
    }

    @Override
    public List<DeviceChannel> queryChaneListByDeviceDbId(Integer deviceDbId) {
        return channelMapper.queryChannelsByDeviceDbId(deviceDbId);
    }

    @Override
    public List<Integer> queryChaneIdListByDeviceDbIds(List<Integer> deviceDbIds) {
        return channelMapper.queryChaneIdListByDeviceDbIds(deviceDbIds);
    }

    @Override
    public void handlePtzCmd(@NotNull Integer dataDeviceId, @NotNull Integer gbId, Element rootElement, DeviceControlType type, ErrorCallback<String> callback) {

        // 根据通道ID，获取所属设备
        Device device = deviceMapper.query(dataDeviceId);
        if (device == null) {
            // 不存在则回复404
            log.warn("[INFO 消息] 通道所属设备不存在， 设备ID： {}", dataDeviceId);
            callback.run(Response.NOT_FOUND, "device  not found", null);
            return;
        }

        DeviceChannel deviceChannel = channelMapper.getOneForSource(gbId);
        if (deviceChannel == null) {
            log.warn("[deviceControl] 未找到设备原始通道， 设备： {}（{}），通道编号：{}", device.getName(), device.getDeviceId(), gbId);
            callback.run(Response.NOT_FOUND, "channel  not found", null);
            return;
        }
        log.info("[deviceControl] 命令: {}, 设备： {}（{}）， 通道{}（{}", type, device.getName(), device.getDeviceId(), deviceChannel.getName(), deviceChannel.getDeviceId());
        String cmdString = getText(rootElement, type.getVal());
        try {
            cmder.fronEndCmd(device, deviceChannel.getDeviceId(), cmdString, errorResult -> {
                callback.run(errorResult.statusCode, errorResult.msg, null);
            }, errorResult -> {
                callback.run(errorResult.statusCode, errorResult.msg, null);
            });
        } catch (InvalidArgumentException | SipException | ParseException e) {
            log.error("[命令发送失败] 云台/前端: {}", e.getMessage());
        }
    }

    @Override
    public void updateChannelGPS(Device device, DeviceChannel deviceChannel, MobilePosition mobilePosition) {
        if (userSetting.getSavePositionHistory()) {
            deviceMobilePositionMapper.insertNewPosition(mobilePosition);
        }

        if (deviceChannel.getDeviceId().equals(deviceChannel.getDeviceId())) {
            deviceChannel.setDeviceId(null);
        }
        if (deviceChannel.getGpsTime() == null) {
            deviceChannel.setGpsTime(DateUtil.getNow());
        }

        int updated = channelMapper.updatePosition(deviceChannel);
        if (updated == 0) {
            return;
        }

        List<DeviceChannel> deviceChannels = new ArrayList<>();
        if (deviceChannel.getDeviceId() == null) {
            // 有的设备这里上报的deviceId与通道Id是一样，这种情况更新设备下的全部通道
            List<DeviceChannel> deviceChannelsInDb = queryChaneListByDeviceId(device.getDeviceId());
            deviceChannels.addAll(deviceChannelsInDb);
        } else {
            deviceChannels.add(deviceChannel);
        }
        if (deviceChannels.isEmpty()) {
            return;
        }
        if (deviceChannels.size() > 100) {
            log.warn("[更新通道位置信息后发送通知] 设备可能是平台，上报的位置信息未标明通道编号，" + "导致所有通道被更新位置， deviceId:{}", device.getDeviceId());
        }
        for (DeviceChannel channel : deviceChannels) {
            // 向关联了该通道并且开启移动位置订阅的上级平台发送移动位置订阅消息
            mobilePosition.setChannelId(channel.getId());
            try {
                eventPublisher.mobilePositionEventPublish(mobilePosition);
            } catch (Exception e) {
                log.error("[向上级转发移动位置失败] ", e);
            }
            // 发送redis消息。 通知位置信息的变化
            JSONObject jsonObject = new JSONObject();
            jsonObject.put("time", DateUtil.yyyy_MM_dd_HH_mm_ssToISO8601(mobilePosition.getTime()));
            jsonObject.put("serial", mobilePosition.getDeviceId());
            jsonObject.put("code", channel.getDeviceId());
            jsonObject.put("longitude", mobilePosition.getLongitude());
            jsonObject.put("latitude", mobilePosition.getLatitude());
            jsonObject.put("altitude", mobilePosition.getAltitude());
            jsonObject.put("direction", mobilePosition.getDirection());
            jsonObject.put("speed", mobilePosition.getSpeed());
            redisCatchStorage.sendMobilePositionMsg(jsonObject);
        }
    }

    @Override
    public void startPlay(Integer channelId, String stream) {
        channelMapper.startPlay(channelId, stream);
    }

    @Override
    public void stopPlay(Integer channelId) {
        channelMapper.stopPlayById(channelId);
    }

    @Override
    @Transactional
    public void batchUpdateChannelGPS(List<DeviceChannel> channelList) {
        for (DeviceChannel deviceChannel : channelList) {
            deviceChannel.setUpdateTime(DateUtil.getNow());
            if (deviceChannel.getGpsTime() == null) {
                deviceChannel.setGpsTime(DateUtil.getNow());
            }
        }
        int count = 1000;
        if (channelList.size() > count) {
            for (int i = 0; i < channelList.size(); i += count) {
                int toIndex = i + count;
                if (i + count > channelList.size()) {
                    toIndex = channelList.size();
                }
                List<DeviceChannel> channels = channelList.subList(i, toIndex);
                channelMapper.batchUpdatePosition(channels);
            }
        } else {
            channelMapper.batchUpdatePosition(channelList);
        }
    }

    @Override
    @Transactional
    public void batchAddMobilePosition(List<MobilePosition> mobilePositions) {
//        int count = 500;
//        if (mobilePositions.size() > count) {
//            for (int i = 0; i < mobilePositions.size(); i+=count) {
//                int toIndex = i+count;
//                if ( i + count > mobilePositions.size()) {
//                    toIndex = mobilePositions.size();
//                }
//                List<MobilePosition> mobilePositionsSub = mobilePositions.subList(i, toIndex);
//                deviceMobilePositionMapper.batchadd(mobilePositionsSub);
//            }
//        }else {
//            deviceMobilePositionMapper.batchadd(mobilePositions);
//        }
        deviceMobilePositionMapper.batchadd(mobilePositions);
    }

    @Override
    public void cleanChannelsForDevice(int deviceId) {
        channelMapper.cleanChannelsByDeviceId(deviceId);
    }

    @Override
    public boolean resetChannels(int deviceDbId, List<DeviceChannel> deviceChannelList) {
        if (CollectionUtils.isEmpty(deviceChannelList)) {
            return false;
        }
        List<DeviceChannel> allChannels = channelMapper.queryAllChannelsForRefresh(deviceDbId);
        Map<String, DeviceChannel> allChannelMap = new HashMap<>();
        // 库里 data_device_id 为 0 的历史脏数据（早期插入路径未赋值），按当前设备归属处理：
        //   · 若同 key 的正常归属通道已存在，说明本行是重复数据，先收集，稍后随 deleteChannels 删除；
        //   · 否则回填 data_device_id 并纳入 map，避免被当成"新通道"再插一条。
        // 必须先处理正常归属、再处理 0 归属，否则回填时可能撞上业务唯一键
        // uk_dc_type_dev_channel(data_type, data_device_id, device_id)。
        List<DeviceChannel> zeroOwnedChannels = new ArrayList<>();
        List<DeviceChannel> duplicatedChannels = new ArrayList<>();
        if (!allChannels.isEmpty()) {
            for (DeviceChannel deviceChannel : allChannels) {
                if (deviceChannel.getDataDeviceId() == null || deviceChannel.getDataDeviceId() == 0) {
                    zeroOwnedChannels.add(deviceChannel);
                } else {
                    allChannelMap.put(deviceChannel.getDataDeviceId() + deviceChannel.getDeviceId(), deviceChannel);
                }
            }
            for (DeviceChannel deviceChannel : zeroOwnedChannels) {
                String key = deviceDbId + deviceChannel.getDeviceId();
                if (allChannelMap.containsKey(key)) {
                    duplicatedChannels.add(deviceChannel);
                    continue;
                }
                channelMapper.updateDataDeviceIdById(deviceChannel.getId(), deviceDbId);
                deviceChannel.setDataDeviceId(deviceDbId);
                allChannelMap.put(key, deviceChannel);
            }
        }
        // 数据去重
        List<DeviceChannel> channels = new ArrayList<>();

        List<DeviceChannel> updateChannels = new ArrayList<>();
        List<DeviceChannel> addChannels = new ArrayList<>();
        List<DeviceChannel> deleteChannels = new ArrayList<>();
        StringBuilder stringBuilder = new StringBuilder();
        Map<String, Integer> subContMap = new HashMap<>();

        Set<String> reportedKeys = new HashSet<>();
        for (DeviceChannel deviceChannel : deviceChannelList) {
            // 上报数据可能未带 dataDeviceId，统一按当前设备归属，保证与库内 key 一致；
            // 同时挡住同一批上报里重复的通道，避免批量插入违反业务唯一键。
            deviceChannel.setDataDeviceId(deviceDbId);
            String bizKey = deviceDbId + deviceChannel.getDeviceId();
            if (!reportedKeys.add(bizKey)) {
                stringBuilder.append(bizKey).append("; ");
                continue;
            }
            DeviceChannel channelInDb = allChannelMap.get(bizKey);
            if (channelInDb != null) {
                deviceChannel.setStreamId(channelInDb.getStreamId());
                deviceChannel.setHasAudio(channelInDb.isHasAudio());
                deviceChannel.setId(channelInDb.getId());
                if (channelInDb.getStatus() != null && channelInDb.getStatus().equalsIgnoreCase(deviceChannel.getStatus())) {
                    List<Platform> platformList = platformChannelMapper.queryParentPlatformByChannelId(deviceChannel.getDeviceId());
                    if (!CollectionUtils.isEmpty(platformList)) {
                        platformList.forEach(platform -> {
                            eventPublisher.catalogEventPublish(platform, deviceChannel, deviceChannel.getStatus().equals("ON") ? CatalogEvent.ON : CatalogEvent.OFF);
                        });
                    }
                }
                deviceChannel.setUpdateTime(DateUtil.getNow());
                updateChannels.add(deviceChannel);
            } else {
                deviceChannel.setCreateTime(DateUtil.getNow());
                deviceChannel.setUpdateTime(DateUtil.getNow());
                addChannels.add(deviceChannel);
            }
            allChannelMap.remove(bizKey);
            channels.add(deviceChannel);
            if (!ObjectUtils.isEmpty(deviceChannel.getParentId())) {
                if (subContMap.get(deviceChannel.getParentId()) == null) {
                    subContMap.put(deviceChannel.getParentId(), 1);
                } else {
                    Integer count = subContMap.get(deviceChannel.getParentId());
                    subContMap.put(deviceChannel.getParentId(), count + 1);
                }
            }
        }
        deleteChannels.addAll(allChannelMap.values());
        // data_device_id 为 0 且已有正常归属同通道的重复行，一并清掉（唯一索引后不会再产生，只清历史）
        deleteChannels.addAll(duplicatedChannels);
        if (!channels.isEmpty()) {
            for (DeviceChannel channel : channels) {
                if (subContMap.get(channel.getDeviceId()) != null) {
                    Integer count = subContMap.get(channel.getDeviceId());
                    if (count > 0) {
                        channel.setSubCount(count);
                        channel.setParental(1);
                    }
                }
            }
        }

        if (stringBuilder.length() > 0) {
            log.info("[目录查询]收到的数据存在重复： {}", stringBuilder);
        }
        if (CollectionUtils.isEmpty(channels)) {
            log.info("通道重设，数据为空={}", deviceChannelList);
            return false;
        }
        // 分批独立提交：单设备上万条通道时避免一个大事务长时间占住写锁（SQLite 单写库尤甚），
        // 中途失败时已提交批次不回滚，差量数据等下次目录同步自愈
        int committed = 0;
        try {
            if (!addChannels.isEmpty()) {
                for (int i = 0; i < addChannels.size(); i += SYNC_ADD_CHUNK_SIZE) {
                    final int fromIndex = i;
                    final int toIndex = Math.min(i + SYNC_ADD_CHUNK_SIZE, addChannels.size());
                    committed += executeInNewTransaction(() -> channelMapper.batchAdd(addChannels.subList(fromIndex, toIndex)));
                }
            }
            if (!updateChannels.isEmpty()) {
                for (int i = 0; i < updateChannels.size(); i += SYNC_BATCH_CHUNK_SIZE) {
                    final int fromIndex = i;
                    final int toIndex = Math.min(i + SYNC_BATCH_CHUNK_SIZE, updateChannels.size());
                    committed += executeInNewTransaction(() -> channelMapper.batchUpdate(updateChannels.subList(fromIndex, toIndex)));
                }
                // 不对收到的通道做比较，已确定是否真的发生变化，所以不发送更新通知
            }
            if (!deleteChannels.isEmpty()) {
                try {
                    // 这些通道可能关联了，上级平台需要删除同时发送消息
                    List<Integer> ids = new ArrayList<>();
                    deleteChannels.stream().forEach(deviceChannel -> {
                        ids.add(deviceChannel.getId());
                    });
                    platformChannelService.removeChannels(ids);
                } catch (Exception e) {
                    log.error("[移除通道国标级联共享失败]", e);
                }
                for (int i = 0; i < deleteChannels.size(); i += SYNC_BATCH_CHUNK_SIZE) {
                    final int fromIndex = i;
                    final int toIndex = Math.min(i + SYNC_BATCH_CHUNK_SIZE, deleteChannels.size());
                    committed += executeInNewTransaction(() -> channelMapper.batchDel(deleteChannels.subList(fromIndex, toIndex)));
                }
            }
        } catch (RuntimeException e) {
            log.error("[目录同步] 通道分批写入中断，已提交 {} 条（新增 {}、更新 {}、删除 {}），设备ID: {}",
                    committed, addChannels.size(), updateChannels.size(), deleteChannels.size(), deviceDbId, e);
            throw e;
        }
        return true;

    }

    @Override
    public List<DeviceChannel> getSubChannels(int deviceDbId, String channelId, String query, Boolean channelType, Boolean online, int page, int count) {
        String civilCode = null;
        String parentId = null;
        String businessGroupId = null;
        if (channelId.length() <= 8) {
            civilCode = channelId;
        } else {
            GbCode decode = GbCode.decode(channelId);
            if (Integer.parseInt(decode.getTypeCode()) == 215) {
                businessGroupId = channelId;
            } else {
                parentId = channelId;
            }
        }
        if (query != null) {
            query = query.replaceAll("/", "//")
                    .replaceAll("%", "/%")
                    .replaceAll("_", "/_");
        }
        return channelMapper.queryChannels(deviceDbId, civilCode, businessGroupId, parentId, query, channelType, online, null);
    }

    @Override
    public List<DeviceChannelExtend> queryChannelExtendsByDeviceId(String deviceId, List<String> channelIds, Boolean online) {
        return channelMapper.queryChannelsWithDeviceInfo(deviceId, null, null, null, online, channelIds);
    }

    @Override
    public List<DeviceChannel> queryChannelsByDeviceId(String deviceId, String query, Boolean hasSubChannel, Boolean online, int pageNum, int pageSize) {
        Device device = deviceMapper.getDeviceByDeviceId(deviceId);
        if (device == null) {
            throw new ControllerException(ErrorCode.ERROR100.getCode(), "未找到设备：" + deviceId);
        }
        if (query != null) {
            query = query.replaceAll("/", "//")
                    .replaceAll("%", "/%")
                    .replaceAll("_", "/_");
        }
        startPage();
        return channelMapper.queryChannels(device.getId(), null, null, null, query, hasSubChannel, online, null);
    }

    @Override
    public List<DeviceChannel> queryAllChannels(String query) {
        if (query != null) {
            query = query.replaceAll("/", "//")
                    .replaceAll("%", "/%")
                    .replaceAll("_", "/_");
        }
        return channelMapper.queryAllNewChannels(query);
    }

    @Override
    public List<DeviceChannel> queryAllChannelsForPage(String query,int pageNum, int pageSize) {
        if (query != null) {
            query = query.replaceAll("/", "//")
                    .replaceAll("%", "/%")
                    .replaceAll("_", "/_");
        }
        startPage();
        return channelMapper.queryAllChannelsForPage(query);
    }


    @Override
    public List<Device> queryDeviceWithAsMessageChannel() {
        return deviceMapper.queryDeviceWithAsMessageChannel();
    }

    @Override
    public DeviceChannel getRawChannel(int id) {
        return deviceMapper.getRawChannel(id);
    }

    @Override
    public DeviceChannel getOneById(Integer channelId) {
        return channelMapper.getOne(channelId);
    }

    @Override
    public DeviceChannel getOneForSourceById(Integer channelId) {
        return channelMapper.getOneForSource(channelId);
    }

    @Override
    public DeviceChannel getBroadcastChannel(int deviceDbId) {
        List<DeviceChannel> channels = channelMapper.queryChannelsByDeviceDbId(deviceDbId);
        if (channels.size() == 1) {
            return channels.get(0);
        }
        for (DeviceChannel channel : channels) {
            // 获取137类型的
            if (SipUtils.isFrontEnd(channel.getDeviceId())) {
                return channel;
            }
        }
        return null;
    }

    @Override
    public void changeAudio(Integer channelId, Boolean audio) {
        channelMapper.changeAudio(channelId, audio);
    }

    @Override
    public void updateChannelStatus(DeviceChannel channel) {
        channelMapper.updateStatus(channel);
    }

    @Override
    public void addChannel(DeviceChannel channel) {
        channel.setDataType(ChannelDataType.GB28181.value);
        channel.setDataDeviceId(channel.getDataDeviceId());
        try {
            channelMapper.add(channel);
        } catch (DuplicateKeyException e) {
            // 唯一索引 uk_dc_type_dev_channel 已存在同一条通道（并发目录刷新 / 通知与目录交叉），
            // 以库里已有记录为准，直接忽略本次插入。
            log.warn("[通道新增]通道已存在，忽略重复插入：dataDeviceId={}, deviceId={}",
                    channel.getDataDeviceId(), channel.getDeviceId());
        }
    }

    @Override
    public void updateChannelForNotify(DeviceChannel channel) {
        channelMapper.updateChannelForNotify(channel);
    }
}
