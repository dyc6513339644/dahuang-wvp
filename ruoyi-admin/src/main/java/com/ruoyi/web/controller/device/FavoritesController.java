package com.ruoyi.web.controller.device;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.wvp.favorites.domain.FavoritesChannel;
import com.ruoyi.wvp.favorites.domain.FavoritesGroup;
import com.ruoyi.wvp.favorites.service.IFavoritesChannelService;
import com.ruoyi.wvp.favorites.service.IFavoritesGroupService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 我的收藏（多级收藏夹）
 * <p>
 * 收藏数据按登录用户隔离，收藏操作已补独立权限 wvp:favorites:*（查询/收藏/取消/收藏夹维护），
 * 旧设备查看权限 wvp:device:list 及各协议设备查询权限仍保留兼容。
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/api/unified/favorites")
public class FavoritesController extends BaseController {

    @Autowired
    private IFavoritesChannelService favoritesChannelService;

    @Autowired
    private IFavoritesGroupService favoritesGroupService;

    // ==================== 收藏夹 ====================

    /**
     * 我的收藏夹列表（平铺返回，含 parentId / 通道数量 / 子夹数量），
     * 前端按 parentId 组装多级树；根目录「我的收藏」不占表记录
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:list,wvp:device:gb:list,wvp:device:onvif:list,wvp:device:push:list,wvp:device:proxy:list,wvp:favorites:list')")
    @GetMapping("/group/list")
    public AjaxResult groupList() {
        return success(favoritesGroupService.listMyGroups());
    }

    /**
     * 新建收藏夹，parentId 为空或 0 表示创建在顶级
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:list,wvp:device:gb:list,wvp:device:onvif:list,wvp:device:push:list,wvp:device:proxy:list,wvp:favorites:group:add')")
    @PostMapping("/group/add")
    public AjaxResult groupAdd(@RequestBody FavoritesGroup group) {
        return success(favoritesGroupService.addGroup(group.getParentId(), group.getFavoritesName()));
    }

    /**
     * 重命名收藏夹
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:list,wvp:device:gb:list,wvp:device:onvif:list,wvp:device:push:list,wvp:device:proxy:list,wvp:favorites:group:rename')")
    @PostMapping("/group/rename")
    public AjaxResult groupRename(@RequestBody FavoritesGroup group) {
        favoritesGroupService.renameGroup(group.getId(), group.getFavoritesName());
        return success();
    }

    /**
     * 删除收藏夹（连带删除其下所有子收藏夹与收藏）
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:list,wvp:device:gb:list,wvp:device:onvif:list,wvp:device:push:list,wvp:device:proxy:list,wvp:favorites:group:remove')")
    @DeleteMapping("/group/{id}")
    public AjaxResult groupRemove(@PathVariable Long id) {
        favoritesGroupService.removeGroup(id);
        return success("收藏夹已删除");
    }

    // ==================== 收藏通道 ====================

    /**
     * 指定收藏夹下的通道列表
     *
     * @param favoritesId 收藏夹id，为空或 0 时取根目录（「我的收藏」本身）
     * @param key         通道名称关键字，可为空
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:list,wvp:device:gb:list,wvp:device:onvif:list,wvp:device:push:list,wvp:device:proxy:list,wvp:favorites:list')")
    @GetMapping("/list")
    public AjaxResult list(@RequestParam(value = "favoritesId", required = false) Long favoritesId,
                           @RequestParam(value = "key", required = false) String key) {
        return success(favoritesChannelService.listMyFavorites(favoritesId, key));
    }

    /**
     * 已收藏的通道主键集合（不区分收藏夹），用于「我的收藏」数量角标与是否已收藏的判断
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:list,wvp:device:gb:list,wvp:device:onvif:list,wvp:device:push:list,wvp:device:proxy:list,wvp:favorites:list')")
    @GetMapping("/ids")
    public AjaxResult ids() {
        return success(favoritesChannelService.listMyChannelIds());
    }

    /**
     * 查询当前用户对某个通道的收藏记录（含所属收藏夹），未收藏返回 null。
     * 一个通道对同一用户只保留一条收藏，前端「添加到收藏」时用它回显当前收藏夹
     *
     * @param channelId 通道主键 wvp_device_channel.id
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:list,wvp:device:gb:list,wvp:device:onvif:list,wvp:device:push:list,wvp:device:proxy:list,wvp:favorites:list')")
    @GetMapping("/channel/{channelId}")
    public AjaxResult getByChannel(@PathVariable Long channelId) {
        return success(favoritesChannelService.getMyFavoriteByChannel(channelId));
    }

    /**
     * 添加到收藏：同一通道再次收藏不会新增记录，而是更新其归属收藏夹；
     * 未指定 favoritesId（或为 0）时收藏到根目录
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:list,wvp:device:gb:list,wvp:device:onvif:list,wvp:device:push:list,wvp:device:proxy:list,wvp:favorites:add')")
    @PostMapping("/add")
    public AjaxResult add(@RequestBody FavoritesChannel request) {
        favoritesChannelService.addFavorite(request);
        return success("已加入收藏夹");
    }

    /**
     * 取消收藏
     *
     * @param channelId   通道主键 wvp_device_channel.id
     * @param favoritesId 收藏夹id，为空时移除该通道在所有收藏夹中的收藏，0 表示只移除根目录下的
     */
    @PreAuthorize("@ss.hasAnyPermi('wvp:device:list,wvp:device:gb:list,wvp:device:onvif:list,wvp:device:push:list,wvp:device:proxy:list,wvp:favorites:remove')")
    @DeleteMapping("/{channelId}")
    public AjaxResult remove(@PathVariable Long channelId,
                             @RequestParam(value = "favoritesId", required = false) Long favoritesId) {
        int rows = favoritesChannelService.removeFavorite(channelId, favoritesId);
        return rows > 0 ? success("已取消收藏") : error("该通道不在收藏列表中");
    }
}
