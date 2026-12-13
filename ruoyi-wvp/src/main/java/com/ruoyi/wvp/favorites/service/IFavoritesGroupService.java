package com.ruoyi.wvp.favorites.service;

import com.ruoyi.wvp.favorites.domain.FavoritesGroup;

import java.util.List;

/**
 * 用户收藏夹服务
 * <p>
 * 收藏夹是一棵多级目录树，根目录（「我的收藏」）不占表记录，
 * 用 favorites_id = 0 表示直接挂在根目录下。
 *
 * @author ruoyi
 */
public interface IFavoritesGroupService {

    /**
     * 当前用户的收藏夹列表（平铺返回，含 parentId、通道数量与子夹数量），
     * 由前端按 parentId 组装多级树
     */
    List<FavoritesGroup> listMyGroups();

    /**
     * 按 id 获取当前用户自己的收藏夹，不存在或不属于本人时抛业务异常
     */
    FavoritesGroup getMyGroup(Long id);

    /**
     * 新建收藏夹
     *
     * @param parentId      父收藏夹id，0 或空表示创建在顶级
     * @param favoritesName 收藏夹名称
     */
    FavoritesGroup addGroup(Long parentId, String favoritesName);

    /**
     * 重命名收藏夹
     */
    void renameGroup(Long id, String favoritesName);

    /**
     * 删除收藏夹（连带删除其下所有子收藏夹与通道收藏）
     */
    void removeGroup(Long id);

    /**
     * 收集某个收藏夹及其所有子孙收藏夹的id（含自身）
     */
    List<Long> listGroupAndDescendantIds(Long id);
}
