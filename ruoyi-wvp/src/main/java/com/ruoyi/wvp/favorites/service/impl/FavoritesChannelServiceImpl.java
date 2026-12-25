package com.ruoyi.wvp.favorites.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.wvp.gb28181.bean.CommonGBChannel;
import com.ruoyi.wvp.mapper.CommonGBChannelMapper;
import com.ruoyi.wvp.favorites.domain.FavoritesChannel;
import com.ruoyi.wvp.favorites.domain.FavoritesGroup;
import com.ruoyi.wvp.favorites.mapper.FavoritesChannelMapper;
import com.ruoyi.wvp.favorites.service.IFavoritesChannelService;
import com.ruoyi.wvp.favorites.service.IFavoritesGroupService;
import com.ruoyi.wvp.service.IUserChannelService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 用户通道收藏服务实现
 * <p>
 * 全部通过 MyBatis-Plus 通用方法与条件构造器完成，不出现任何手写 SQL，
 * 从而不依赖各数据库的方言差异（MySQL / PostgreSQL / 达梦 / SQLite 通用）。
 *
 * @author ruoyi
 */
@Service
public class FavoritesChannelServiceImpl implements IFavoritesChannelService {

    @Autowired
    private FavoritesChannelMapper favoritesChannelMapper;

    @Autowired
    private CommonGBChannelMapper commonGBChannelMapper;

    @Autowired
    private IUserChannelService userChannelService;

    @Autowired
    private IFavoritesGroupService favoritesGroupService;

    @Override
    public List<FavoritesChannel> listMyFavorites(Long favoritesId, String key) {
        Long userId = SecurityUtils.getUserId();
        // 不传收藏夹视为根目录（favorites_id = 0），根目录不占用收藏夹表
        long targetId = normalizeFavoritesId(favoritesId, userId);
        LambdaQueryWrapper<FavoritesChannel> query = new LambdaQueryWrapper<>();
        query.eq(FavoritesChannel::getUserId, userId)
                .eq(FavoritesChannel::getFavoritesId, targetId);
        if (StringUtils.isNotEmpty(key)) {
            query.like(FavoritesChannel::getChannelName, key.trim());
        }
        // 后收藏的排在前面
        query.orderByDesc(FavoritesChannel::getId);
        List<FavoritesChannel> list = favoritesChannelMapper.selectList(query);
        if (list.isEmpty()) {
            return list;
        }
        fillChannelInfo(list);
        return filterByUserChannel(list, userId);
    }

    @Override
    public List<Long> listMyChannelIds() {
        Long userId = SecurityUtils.getUserId();
        LambdaQueryWrapper<FavoritesChannel> query = new LambdaQueryWrapper<>();
        query.select(FavoritesChannel::getChannelId)
                .eq(FavoritesChannel::getUserId, userId);
        return favoritesChannelMapper.selectList(query).stream()
                .map(FavoritesChannel::getChannelId)
                .filter(Objects::nonNull)
                // 同一通道可能同时存在于多个收藏夹，这里只关心"是否收藏过"
                .distinct()
                .collect(Collectors.toList());
    }

    @Override
    public void addFavorite(FavoritesChannel request) {
        if (request == null || request.getChannelId() == null) {
            throw new ServiceException("通道id不能为空");
        }
        Long userId = SecurityUtils.getUserId();
        CommonGBChannel channel = commonGBChannelMapper.queryById(request.getChannelId().intValue());
        if (channel == null) {
            throw new ServiceException("通道不存在或已被删除");
        }
        Integer channelDbId = channel.getGbId();
        String deviceId = StringUtils.isNotEmpty(channel.getParentId()) ? channel.getParentId() : request.getDeviceId();
        checkDevicePermission(userId, deviceId);
        // 未指定收藏夹（或指定为 0）时直接收藏在根目录下
        long favoritesId = normalizeFavoritesId(request.getFavoritesId(), userId);
        String channelDeviceId = StringUtils.isNotEmpty(channel.getDeviceId()) ? channel.getDeviceId() : request.getChannelDeviceId();
        String channelName = StringUtils.isNotEmpty(channel.getGbName()) ? channel.getGbName() : channel.getName();
        if (StringUtils.isEmpty(channelName)) {
            channelName = request.getChannelName();
        }

        // 同一用户同一通道只保留一条收藏：已收藏时不新增记录，直接更新归属收藏夹
        LambdaQueryWrapper<FavoritesChannel> exist = new LambdaQueryWrapper<>();
        exist.eq(FavoritesChannel::getUserId, userId)
                .eq(FavoritesChannel::getChannelId, channelDbId.longValue())
                .orderByAsc(FavoritesChannel::getId);
        List<FavoritesChannel> existList = favoritesChannelMapper.selectList(exist);
        if (!existList.isEmpty()) {
            // 目标夹里已有记录就复用，否则把最早的那条移过去
            FavoritesChannel target = existList.stream()
                    .filter(item -> Objects.equals(item.getFavoritesId(), favoritesId))
                    .findFirst()
                    .orElse(existList.get(0));
            target.setFavoritesId(favoritesId);
            target.setDeviceId(deviceId);
            target.setChannelDeviceId(channelDeviceId);
            target.setChannelName(channelName);
            target.setUpdateBy(SecurityUtils.getUsername());
            favoritesChannelMapper.updateById(target);
            // 历史数据里同一通道可能散落在多个夹，一并清掉，保证单归属
            existList.stream()
                    .filter(item -> !Objects.equals(item.getId(), target.getId()))
                    .forEach(item -> favoritesChannelMapper.deleteById(item.getId()));
            return;
        }

        FavoritesChannel entity = new FavoritesChannel();
        entity.setUserId(userId);
        entity.setFavoritesId(favoritesId);
        entity.setChannelId(channelDbId.longValue());
        entity.setDeviceId(deviceId);
        entity.setChannelDeviceId(channelDeviceId);
        entity.setChannelName(channelName);
        entity.setCreateBy(SecurityUtils.getUsername());
        favoritesChannelMapper.insert(entity);
    }

    @Override
    public FavoritesChannel getMyFavoriteByChannel(Long channelId) {
        if (channelId == null) {
            return null;
        }
        Long userId = SecurityUtils.getUserId();
        LambdaQueryWrapper<FavoritesChannel> query = new LambdaQueryWrapper<>();
        query.eq(FavoritesChannel::getUserId, userId)
                .eq(FavoritesChannel::getChannelId, channelId)
                .orderByAsc(FavoritesChannel::getId);
        List<FavoritesChannel> list = favoritesChannelMapper.selectList(query);
        return list.isEmpty() ? null : list.get(0);
    }

    @Override
    public int removeFavorite(Long channelId, Long favoritesId) {
        if (channelId == null) {
            throw new ServiceException("通道id不能为空");
        }
        Long userId = SecurityUtils.getUserId();
        LambdaQueryWrapper<FavoritesChannel> query = new LambdaQueryWrapper<>();
        query.eq(FavoritesChannel::getUserId, userId)
                .eq(FavoritesChannel::getChannelId, channelId);
        if (favoritesId != null) {
            // 只取消指定收藏夹下的收藏（favoritesId = 0 表示根目录）
            long targetId = normalizeFavoritesId(favoritesId, userId);
            query.eq(FavoritesChannel::getFavoritesId, targetId);
        }
        return favoritesChannelMapper.delete(query);
    }

    /**
     * 收藏夹id归一化：空或 0 表示根目录（「我的收藏」本身，不占收藏夹表记录），
     * 其它值校验归属，避免越权读写他人收藏夹
     */
    private long normalizeFavoritesId(Long favoritesId, Long userId) {
        if (favoritesId == null || favoritesId == FavoritesGroup.ROOT_GROUP_ID) {
            return FavoritesGroup.ROOT_GROUP_ID;
        }
        favoritesGroupService.getMyGroup(favoritesId);
        return favoritesId;
    }

    /**
     * 批量回填通道实时信息：在线状态、最新名称，以及缺失的设备/通道编号
     */
    private void fillChannelInfo(List<FavoritesChannel> list) {
        List<Long> channelIds = list.stream()
                .map(FavoritesChannel::getChannelId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (channelIds.isEmpty()) {
            return;
        }
        List<CommonGBChannel> channels = commonGBChannelMapper.queryByIds(
                channelIds.stream().map(Long::intValue).collect(Collectors.toList()));
        Map<Integer, CommonGBChannel> channelMap = channels.stream()
                .collect(Collectors.toMap(CommonGBChannel::getGbId, channel -> channel, (a, b) -> a));
        for (FavoritesChannel favorite : list) {
            CommonGBChannel channel = favorite.getChannelId() == null
                    ? null : channelMap.get(favorite.getChannelId().intValue());
            if (channel == null) {
                // 通道已被删除，保留快照名称并置为离线
                favorite.setOnLine(false);
                continue;
            }
            favorite.setOnLine(Boolean.TRUE.equals(channel.getOnLine()));
            // 名称以通道表为准，通道改名后收藏列表同步
            String channelName = StringUtils.isNotEmpty(channel.getGbName()) ? channel.getGbName() : channel.getName();
            if (StringUtils.isNotEmpty(channelName)) {
                favorite.setChannelName(channelName);
            }
            if (StringUtils.isEmpty(favorite.getDeviceId())) {
                favorite.setDeviceId(channel.getParentId());
            }
            if (StringUtils.isEmpty(favorite.getChannelDeviceId())) {
                favorite.setChannelDeviceId(channel.getDeviceId());
            }
        }
    }

    /**
     * 用户分配了通道权限时，收藏同样只允许有权限的设备，避免越权写入
     */
    private void checkDevicePermission(Long userId, String deviceId) {
        if (!userChannelService.hasUserChannels(userId)) {
            return;
        }
        List<String> deviceIds = userChannelService.getDistinctDeviceIdsByUserId(userId);
        if (deviceIds == null || deviceIds.isEmpty() || !deviceIds.contains(deviceId)) {
            throw new ServiceException("没有该设备的访问权限，无法收藏");
        }
    }

    /**
     * 用户分配了通道权限时，收藏列表同样只返回有权限的设备，避免越权展示
     */
    private List<FavoritesChannel> filterByUserChannel(List<FavoritesChannel> list, Long userId) {
        if (!userChannelService.hasUserChannels(userId)) {
            return list;
        }
        List<String> deviceIds = userChannelService.getDistinctDeviceIdsByUserId(userId);
        if (deviceIds == null || deviceIds.isEmpty()) {
            return new ArrayList<>();
        }
        return list.stream()
                .filter(favorite -> favorite.getDeviceId() != null && deviceIds.contains(favorite.getDeviceId()))
                .collect(Collectors.toList());
    }
}
