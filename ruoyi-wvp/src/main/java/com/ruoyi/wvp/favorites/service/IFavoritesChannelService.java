package com.ruoyi.wvp.favorites.service;

import com.ruoyi.wvp.favorites.domain.FavoritesChannel;

import java.util.List;

/**
 * 收藏夹通道服务
 *
 * @author ruoyi
 */
public interface IFavoritesChannelService {

    /**
     * 查询当前用户在指定收藏夹下的通道列表
     * （名称、在线状态按通道表实时回填，并做用户通道权限过滤）
     *
     * @param favoritesId 收藏夹id，为空或 0 时取根目录（「我的收藏」本身）
     * @param key         通道名称关键字，可为空
     */
    List<FavoritesChannel> listMyFavorites(Long favoritesId, String key);

    /**
     * 查询当前用户已收藏的通道主键集合（不区分收藏夹），供设备树标记星标使用
     */
    List<Long> listMyChannelIds();

    /**
     * 查询当前用户对某个通道的收藏记录（不区分收藏夹），未收藏返回 null。
     * 一个通道对同一用户只保留一条收藏，用于「再次收藏即更新归属收藏夹」时回显当前收藏夹
     *
     * @param channelId 通道主键 wvp_device_channel.id
     */
    FavoritesChannel getMyFavoriteByChannel(Long channelId);

    /**
     * 收藏通道：同一用户同一通道只保留一条记录，已收藏时更新其归属收藏夹（不新增重复记录）。
     * favoritesId 为空或 0 时收藏到根目录（「我的收藏」本身）
     */
    void addFavorite(FavoritesChannel request);

    /**
     * 取消收藏
     *
     * @param channelId   通道主键 wvp_device_channel.id
     * @param favoritesId 收藏夹id，为空时移除该通道在所有收藏夹中的收藏，0 表示只移除根目录下的
     * @return 实际删除条数
     */
    int removeFavorite(Long channelId, Long favoritesId);
}
