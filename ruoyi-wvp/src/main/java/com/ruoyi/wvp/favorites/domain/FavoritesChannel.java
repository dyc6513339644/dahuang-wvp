package com.ruoyi.wvp.favorites.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 收藏夹通道 wvp_favorites_channel
 * <p>
 * 一个通道可被多个用户分别收藏；同一用户对同一通道只保留一条记录，
 * 归属收藏夹由 favorites_id 标识（0 表示根目录「我的收藏」），
 * 再次收藏即更新这条记录的收藏夹，不新增重复数据。
 * 唯一性约束为 (user_id, favorites_id, channel_id)。
 *
 * @author ruoyi
 */
@TableName("wvp_favorites_channel")
public class FavoritesChannel extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 收藏用户id */
    private Long userId;

    /** 收藏夹id */
    private Long favoritesId;

    /** 通道主键，对应 wvp_device_channel.id */
    private Long channelId;

    /** 设备编号，对应 wvp_device_channel.parent_id */
    private String deviceId;

    /** 通道编号，对应 wvp_device_channel.device_id，分屏拉流时作为 channelId 入参 */
    private String channelDeviceId;

    /** 通道名称，收藏时的快照，通道被删除后仍可展示 */
    private String channelName;

    /** 在线状态（非表字段，列表查询时按通道实时状态回填） */
    @TableField(exist = false)
    private Boolean onLine;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getFavoritesId() {
        return favoritesId;
    }

    public void setFavoritesId(Long favoritesId) {
        this.favoritesId = favoritesId;
    }

    public Long getChannelId() {
        return channelId;
    }

    public void setChannelId(Long channelId) {
        this.channelId = channelId;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public String getChannelDeviceId() {
        return channelDeviceId;
    }

    public void setChannelDeviceId(String channelDeviceId) {
        this.channelDeviceId = channelDeviceId;
    }

    public String getChannelName() {
        return channelName;
    }

    public void setChannelName(String channelName) {
        this.channelName = channelName;
    }

    public Boolean getOnLine() {
        return onLine;
    }

    public void setOnLine(Boolean onLine) {
        this.onLine = onLine;
    }
}
