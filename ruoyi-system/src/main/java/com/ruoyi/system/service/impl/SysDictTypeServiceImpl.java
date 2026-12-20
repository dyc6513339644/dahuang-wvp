package com.ruoyi.system.service.impl;

import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.annotation.PostConstruct;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.common.constant.UserConstants;
import com.ruoyi.common.core.domain.entity.SysDictData;
import com.ruoyi.common.core.domain.entity.SysDictType;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.DatabaseDialectHolder;
import com.ruoyi.common.utils.DictUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.system.mapper.SysDictDataMapper;
import com.ruoyi.system.mapper.SysDictTypeMapper;
import com.ruoyi.system.service.ISysDictTypeService;

/**
 * 字典 业务层处理
 * 
 * @author ruoyi
 */
@Service
public class SysDictTypeServiceImpl implements ISysDictTypeService
{
    @Autowired
    private SysDictTypeMapper dictTypeMapper;

    @Autowired
    private SysDictDataMapper dictDataMapper;

    /**
     * 项目启动时，初始化字典到缓存
     */
    @PostConstruct
    public void init()
    {
        loadingDictCache();
    }

    /**
     * 根据条件分页查询字典类型
     * 
     * @param dictType 字典类型信息
     * @return 字典类型集合信息
     */
    @Override
    public List<SysDictType> selectDictTypeList(SysDictType dictType)
    {
        QueryWrapper<SysDictType> wrapper = new QueryWrapper<>();
        if (StringUtils.isNotEmpty(dictType.getDictName()))
        {
            wrapper.like("dict_name", dictType.getDictName());
        }
        if (StringUtils.isNotEmpty(dictType.getDictType()))
        {
            wrapper.like("dict_type", dictType.getDictType());
        }
        if (StringUtils.isNotEmpty(dictType.getStatus()))
        {
            wrapper.eq("status", dictType.getStatus());
        }
        if (dictType.getParams() != null)
        {
            if (StringUtils.isNotEmpty((String) dictType.getParams().get("beginTime")))
            {
                wrapper.apply(DatabaseDialectHolder.dateYmd("create_time") + " >= " + DatabaseDialectHolder.dateParamYmd("{0}"), dictType.getParams().get("beginTime"));
            }
            if (StringUtils.isNotEmpty((String) dictType.getParams().get("endTime")))
            {
                wrapper.apply(DatabaseDialectHolder.dateYmd("create_time") + " <= " + DatabaseDialectHolder.dateParamYmd("{0}"), dictType.getParams().get("endTime"));
            }
        }
        return dictTypeMapper.selectList(wrapper);
    }

    /**
     * 根据所有字典类型
     * 
     * @return 字典类型集合信息
     */
    @Override
    public List<SysDictType> selectDictTypeAll()
    {
        return dictTypeMapper.selectList(null);
    }

    /**
     * 根据字典类型查询字典数据
     * 
     * @param dictType 字典类型
     * @return 字典数据集合信息
     */
    @Override
    public List<SysDictData> selectDictDataByType(String dictType)
    {
        List<SysDictData> dictDatas = DictUtils.getDictCache(dictType);
        if (StringUtils.isNotEmpty(dictDatas))
        {
            return dictDatas;
        }
        QueryWrapper<SysDictData> wrapper = new QueryWrapper<>();
        wrapper.eq("status", "0");
        wrapper.eq("dict_type", dictType);
        wrapper.orderByAsc("dict_sort");
        dictDatas = dictDataMapper.selectList(wrapper);
        if (StringUtils.isNotEmpty(dictDatas))
        {
            DictUtils.setDictCache(dictType, dictDatas);
            return dictDatas;
        }
        return null;
    }

    /**
     * 根据字典类型ID查询信息
     * 
     * @param dictId 字典类型ID
     * @return 字典类型
     */
    @Override
    public SysDictType selectDictTypeById(Long dictId)
    {
        return dictTypeMapper.selectById(dictId);
    }

    /**
     * 根据字典类型查询信息
     * 
     * @param dictType 字典类型
     * @return 字典类型
     */
    @Override
    public SysDictType selectDictTypeByType(String dictType)
    {
        QueryWrapper<SysDictType> wrapper = new QueryWrapper<>();
        wrapper.eq("dict_type", dictType);
        return dictTypeMapper.selectOne(wrapper);
    }

    /**
     * 批量删除字典类型信息
     * 
     * @param dictIds 需要删除的字典ID
     */
    @Override
    public void deleteDictTypeByIds(Long[] dictIds)
    {
        for (Long dictId : dictIds)
        {
            SysDictType dictType = selectDictTypeById(dictId);
            QueryWrapper<SysDictData> countWrapper = new QueryWrapper<>();
            countWrapper.eq("dict_type", dictType.getDictType());
            if (dictDataMapper.selectCount(countWrapper) > 0)
            {
                throw new ServiceException(String.format("%1$s已分配,不能删除", dictType.getDictName()));
            }
            dictTypeMapper.deleteById(dictId);
            DictUtils.removeDictCache(dictType.getDictType());
        }
    }

    /**
     * 加载字典缓存数据
     */
    @Override
    public void loadingDictCache()
    {
        QueryWrapper<SysDictData> wrapper = new QueryWrapper<>();
        wrapper.eq("status", "0");
        Map<String, List<SysDictData>> dictDataMap = dictDataMapper.selectList(wrapper).stream()
                .collect(Collectors.groupingBy(SysDictData::getDictType));
        for (Map.Entry<String, List<SysDictData>> entry : dictDataMap.entrySet())
        {
            DictUtils.setDictCache(entry.getKey(),
                    entry.getValue().stream().sorted(Comparator.comparing(SysDictData::getDictSort)).collect(Collectors.toList()));
        }
    }

    /**
     * 清空字典缓存数据
     */
    @Override
    public void clearDictCache()
    {
        DictUtils.clearDictCache();
    }

    /**
     * 重置字典缓存数据
     */
    @Override
    public void resetDictCache()
    {
        clearDictCache();
        loadingDictCache();
    }

    /**
     * 新增保存字典类型信息
     * 
     * @param dict 字典类型信息
     * @return 结果
     */
    @Override
    public int insertDictType(SysDictType dict)
    {
        dict.setCreateTime(new Date());
        int row = dictTypeMapper.insert(dict);
        if (row > 0)
        {
            DictUtils.setDictCache(dict.getDictType(), null);
        }
        return row;
    }

    /**
     * 修改保存字典类型信息
     * 
     * @param dict 字典类型信息
     * @return 结果
     */
    @Override
    @Transactional
    public int updateDictType(SysDictType dict)
    {
        SysDictType oldDict = dictTypeMapper.selectById(dict.getDictId());
        // 同步更新字典数据表中的 dict_type
        UpdateWrapper<SysDictData> updateWrapper = new UpdateWrapper<>();
        updateWrapper.set("dict_type", dict.getDictType());
        updateWrapper.eq("dict_type", oldDict.getDictType());
        dictDataMapper.update(null, updateWrapper);

        dict.setUpdateTime(new Date());
        int row = dictTypeMapper.updateById(dict);
        if (row > 0)
        {
            QueryWrapper<SysDictData> wrapper = new QueryWrapper<>();
            wrapper.eq("status", "0");
            wrapper.eq("dict_type", dict.getDictType());
            wrapper.orderByAsc("dict_sort");
            List<SysDictData> dictDatas = dictDataMapper.selectList(wrapper);
            DictUtils.setDictCache(dict.getDictType(), dictDatas);
        }
        return row;
    }

    /**
     * 校验字典类型称是否唯一
     * 
     * @param dict 字典类型
     * @return 结果
     */
    @Override
    public boolean checkDictTypeUnique(SysDictType dict)
    {
        Long dictId = StringUtils.isNull(dict.getDictId()) ? -1L : dict.getDictId();
        QueryWrapper<SysDictType> wrapper = new QueryWrapper<>();
        wrapper.eq("dict_type", dict.getDictType());
        wrapper.last(DatabaseDialectHolder.limitOne());
        SysDictType dictType = dictTypeMapper.selectOne(wrapper);
        if (StringUtils.isNotNull(dictType) && dictType.getDictId().longValue() != dictId.longValue())
        {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }
}
