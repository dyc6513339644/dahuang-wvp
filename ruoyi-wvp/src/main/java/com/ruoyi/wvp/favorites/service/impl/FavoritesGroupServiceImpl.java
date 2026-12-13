package com.ruoyi.wvp.favorites.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.wvp.favorites.domain.FavoritesChannel;
import com.ruoyi.wvp.favorites.domain.FavoritesGroup;
import com.ruoyi.wvp.favorites.mapper.FavoritesChannelMapper;
import com.ruoyi.wvp.favorites.mapper.FavoritesGroupMapper;
import com.ruoyi.wvp.favorites.service.IFavoritesGroupService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.stream.Collectors;

/**
 * 用户收藏夹服务实现（支持多级收藏夹）
 * <p>
 * 全部通过 MyBatis-Plus 通用方法与条件构造器完成，不出现任何手写 SQL，
 * 从而不依赖数据库方言（MySQL / PostgreSQL / 达梦 / SQLite 通用）。
 *
 * @author ruoyi
 */
@Service
public class FavoritesGroupServiceImpl implements IFavoritesGroupService {

    /** 收藏夹名称最大长度，与 favorites_name 字段一致 */
    private static final int NAME_MAX_LENGTH = 30;

    /** 收藏夹最大层级（顶级为第 1 级），避免无限嵌套 */
    private static final int MAX_DEPTH = 5;

    @Autowired
    private FavoritesGroupMapper favoritesGroupMapper;

    @Autowired
    private FavoritesChannelMapper favoritesChannelMapper;

    @Override
    public List<FavoritesGroup> listMyGroups() {
        Long userId = SecurityUtils.getUserId();
        LambdaQueryWrapper<FavoritesGroup> query = new LambdaQueryWrapper<>();
        query.eq(FavoritesGroup::getUserId, userId)
                .orderByAsc(FavoritesGroup::getParentId)
                .orderByAsc(FavoritesGroup::getId);
        List<FavoritesGroup> groups = favoritesGroupMapper.selectList(query);
        // 历史数据兜底：parent_id 为空视为顶级
        for (FavoritesGroup group : groups) {
            if (group.getParentId() == null) {
                group.setParentId(FavoritesGroup.ROOT_PARENT_ID);
            }
        }
        fillChannelCount(groups, userId);
        fillChildCount(groups);
        return groups;
    }

    @Override
    public FavoritesGroup getMyGroup(Long id) {
        return getOwnedGroup(id, SecurityUtils.getUserId());
    }

    @Override
    public FavoritesGroup addGroup(Long parentId, String favoritesName) {
        Long userId = SecurityUtils.getUserId();
        String name = normalizeName(favoritesName);
        long parent = parentId == null ? FavoritesGroup.ROOT_PARENT_ID : parentId;
        if (parent != FavoritesGroup.ROOT_PARENT_ID) {
            // 父收藏夹必须属于当前用户
            FavoritesGroup parentGroup = getOwnedGroup(parent, userId);
            int parentDepth = depthOf(parentGroup, userId);
            if (parentDepth >= MAX_DEPTH) {
                throw new ServiceException("收藏夹最多支持" + MAX_DEPTH + "级");
            }
        }
        checkNameUnique(userId, parent, name, null);
        FavoritesGroup group = new FavoritesGroup();
        group.setUserId(userId);
        group.setParentId(parent);
        group.setFavoritesName(name);
        group.setCreateBy(SecurityUtils.getUsername());
        try {
            favoritesGroupMapper.insert(group);
        } catch (DuplicateKeyException e) {
            throw new ServiceException("同级目录下已存在同名收藏夹");
        }
        group.setChannelCount(0L);
        group.setChildCount(0L);
        return group;
    }

    @Override
    public void renameGroup(Long id, String favoritesName) {
        Long userId = SecurityUtils.getUserId();
        FavoritesGroup group = getOwnedGroup(id, userId);
        String name = normalizeName(favoritesName);
        if (name.equals(group.getFavoritesName())) {
            return;
        }
        long parent = group.getParentId() == null ? FavoritesGroup.ROOT_PARENT_ID : group.getParentId();
        checkNameUnique(userId, parent, name, id);
        group.setFavoritesName(name);
        group.setUpdateBy(SecurityUtils.getUsername());
        try {
            favoritesGroupMapper.updateById(group);
        } catch (DuplicateKeyException e) {
            throw new ServiceException("同级目录下已存在同名收藏夹");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeGroup(Long id) {
        Long userId = SecurityUtils.getUserId();
        // 校验归属，同时排除删除根目录（根目录不占记录，传 0 直接报不存在）
        getOwnedGroup(id, userId);
        // 连带删除所有子孙收藏夹及其下的通道收藏
        List<Long> groupIds = listGroupAndDescendantIds(id);
        LambdaQueryWrapper<FavoritesChannel> channels = new LambdaQueryWrapper<>();
        channels.eq(FavoritesChannel::getUserId, userId)
                .in(FavoritesChannel::getFavoritesId, groupIds);
        favoritesChannelMapper.delete(channels);

        LambdaQueryWrapper<FavoritesGroup> groups = new LambdaQueryWrapper<>();
        groups.eq(FavoritesGroup::getUserId, userId)
                .in(FavoritesGroup::getId, groupIds);
        favoritesGroupMapper.delete(groups);
    }

    @Override
    public List<Long> listGroupAndDescendantIds(Long id) {
        Long userId = SecurityUtils.getUserId();
        return collectDescendants(id, userId);
    }

    /**
     * 收集指定收藏夹及其所有子孙收藏夹id（广度优先，避免递归 SQL）
     */
    private List<Long> collectDescendants(Long rootId, Long userId) {
        LambdaQueryWrapper<FavoritesGroup> query = new LambdaQueryWrapper<>();
        query.select(FavoritesGroup::getId, FavoritesGroup::getParentId)
                .eq(FavoritesGroup::getUserId, userId);
        List<FavoritesGroup> all = favoritesGroupMapper.selectList(query);
        Map<Long, List<Long>> childrenMap = all.stream()
                .filter(group -> group.getParentId() != null)
                .collect(Collectors.groupingBy(FavoritesGroup::getParentId,
                        Collectors.mapping(FavoritesGroup::getId, Collectors.toList())));
        List<Long> result = new ArrayList<>();
        Queue<Long> queue = new LinkedList<>();
        result.add(rootId);
        queue.offer(rootId);
        while (!queue.isEmpty()) {
            List<Long> children = childrenMap.get(queue.poll());
            if (children == null || children.isEmpty()) {
                continue;
            }
            for (Long childId : children) {
                // 脏数据成环时跳过已收集的节点
                if (!result.contains(childId)) {
                    result.add(childId);
                    queue.offer(childId);
                }
            }
        }
        return result;
    }

    /**
     * 收藏夹层级：顶级为 1，逐级 +1
     */
    private int depthOf(FavoritesGroup group, Long userId) {
        int depth = 1;
        FavoritesGroup current = group;
        while (current != null && current.getParentId() != null
                && current.getParentId() != FavoritesGroup.ROOT_PARENT_ID) {
            current = favoritesGroupMapper.selectById(current.getParentId());
            if (current == null || !userId.equals(current.getUserId())) {
                break;
            }
            depth++;
            if (depth > MAX_DEPTH) {
                break;
            }
        }
        return depth;
    }

    /**
     * 统计每个收藏夹下的通道数量（收藏数据量小，取回内存分组即可，避免手写聚合 SQL）
     */
    private void fillChannelCount(List<FavoritesGroup> groups, Long userId) {
        if (groups.isEmpty()) {
            return;
        }
        LambdaQueryWrapper<FavoritesChannel> query = new LambdaQueryWrapper<>();
        query.select(FavoritesChannel::getFavoritesId)
                .eq(FavoritesChannel::getUserId, userId);
        List<FavoritesChannel> channels = favoritesChannelMapper.selectList(query);
        Map<Long, Long> countMap = channels.stream()
                .filter(channel -> channel.getFavoritesId() != null)
                .collect(Collectors.groupingBy(FavoritesChannel::getFavoritesId, Collectors.counting()));
        for (FavoritesGroup group : groups) {
            group.setChannelCount(countMap.getOrDefault(group.getId(), 0L));
        }
    }

    /**
     * 统计每个收藏夹的直接子夹数量（前端据此判断是否显示为目录）
     */
    private void fillChildCount(List<FavoritesGroup> groups) {
        Map<Long, Long> countMap = groups.stream()
                .filter(group -> group.getParentId() != null)
                .collect(Collectors.groupingBy(FavoritesGroup::getParentId, Collectors.counting()));
        for (FavoritesGroup group : groups) {
            group.setChildCount(countMap.getOrDefault(group.getId(), 0L));
        }
    }

    private FavoritesGroup getOwnedGroup(Long id, Long userId) {
        if (id == null) {
            throw new ServiceException("收藏夹id不能为空");
        }
        FavoritesGroup group = favoritesGroupMapper.selectById(id);
        if (group == null || !userId.equals(group.getUserId())) {
            throw new ServiceException("收藏夹不存在");
        }
        return group;
    }

    private String normalizeName(String favoritesName) {
        if (StringUtils.isEmpty(favoritesName) || StringUtils.isEmpty(favoritesName.trim())) {
            throw new ServiceException("收藏夹名称不能为空");
        }
        String name = favoritesName.trim();
        if (name.length() > NAME_MAX_LENGTH) {
            throw new ServiceException("收藏夹名称不能超过" + NAME_MAX_LENGTH + "个字符");
        }
        return name;
    }

    /**
     * 同一父目录下收藏夹名称不能重复（不同父目录可以同名）
     */
    private void checkNameUnique(Long userId, long parentId, String name, Long excludeId) {
        LambdaQueryWrapper<FavoritesGroup> query = new LambdaQueryWrapper<>();
        query.eq(FavoritesGroup::getUserId, userId)
                .eq(FavoritesGroup::getParentId, parentId)
                .eq(FavoritesGroup::getFavoritesName, name);
        if (excludeId != null) {
            query.ne(FavoritesGroup::getId, excludeId);
        }
        Long count = favoritesGroupMapper.selectCount(query);
        if (count != null && count > 0) {
            throw new ServiceException("同级目录下已存在同名收藏夹");
        }
    }
}
