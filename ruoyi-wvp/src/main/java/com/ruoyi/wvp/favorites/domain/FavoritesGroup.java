package com.ruoyi.wvp.favorites.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.ruoyi.common.core.domain.BaseEntity;

/**
 * 用户收藏夹 wvp_favorites
 * <p>
 * 收藏夹之间为树形结构，parent_id=0 表示顶级目录。
 * 不存在「默认收藏夹」：用户没有选择目录时，通道直接收藏在根目录下
 * （即 wvp_favorites_channel.favorites_id = 0），根目录不占用本表记录。
 *
 * @author ruoyi
 */
@TableName("wvp_favorites")
public class FavoritesGroup extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 顶级目录的父id */
    public static final long ROOT_PARENT_ID = 0L;

    /** 根目录id：未指定收藏夹时的落脚位置，与 ROOT_PARENT_ID 同值 */
    public static final long ROOT_GROUP_ID = 0L;

    /** 主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 用户id */
    private Long userId;

    /** 父收藏夹id，0 为顶级目录 */
    private Long parentId;

    /** 收藏夹名称 */
    private String favoritesName;

    /** 收藏夹内的通道数量（非表字段，列表查询时统计） */
    @TableField(exist = false)
    private Long channelCount;

    /** 直接子收藏夹数量（非表字段，列表查询时统计） */
    @TableField(exist = false)
    private Long childCount;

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

    public Long getParentId() {
        return parentId;
    }

    public void setParentId(Long parentId) {
        this.parentId = parentId;
    }

    public String getFavoritesName() {
        return favoritesName;
    }

    public void setFavoritesName(String favoritesName) {
        this.favoritesName = favoritesName;
    }

    public Long getChannelCount() {
        return channelCount;
    }

    public void setChannelCount(Long channelCount) {
        this.channelCount = channelCount;
    }

    public Long getChildCount() {
        return childCount;
    }

    public void setChildCount(Long childCount) {
        this.childCount = childCount;
    }
}
