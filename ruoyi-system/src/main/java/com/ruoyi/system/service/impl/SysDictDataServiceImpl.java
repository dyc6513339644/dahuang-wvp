package com.ruoyi.system.service.impl;

import java.util.Date;
import java.util.List;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ruoyi.common.constant.UserConstants;
import com.ruoyi.common.core.domain.entity.SysDictData;
import com.ruoyi.common.utils.DatabaseDialectHolder;
import com.ruoyi.common.utils.DictUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.system.mapper.SysDictDataMapper;
import com.ruoyi.system.service.ISysDictDataService;

/**
 * 字典 业务层处理
 * 
 * @author ruoyi
 */
@Service
public class SysDictDataServiceImpl implements ISysDictDataService
{
    @Autowired
    private SysDictDataMapper dictDataMapper;

    /**
     * 根据条件分页查询字典数据
     * 
     * @param dictData 字典数据信息
     * @return 字典数据集合信息
     */
    @Override
    public List<SysDictData> selectDictDataList(SysDictData dictData)
    {
        QueryWrapper<SysDictData> wrapper = new QueryWrapper<>();
        if (StringUtils.isNotEmpty(dictData.getDictType()))
        {
            wrapper.eq("dict_type", dictData.getDictType());
        }
        if (StringUtils.isNotEmpty(dictData.getDictLabel()))
        {
            wrapper.like("dict_label", dictData.getDictLabel());
        }
        if (StringUtils.isNotEmpty(dictData.getStatus()))
        {
            wrapper.eq("status", dictData.getStatus());
        }
        wrapper.orderByAsc("dict_sort");
        return dictDataMapper.selectList(wrapper);
    }

    /**
     * 根据字典类型和字典键值查询字典数据信息
     * 
     * @param dictType 字典类型
     * @param dictValue 字典键值
     * @return 字典标签
     */
    @Override
    public String selectDictLabel(String dictType, String dictValue)
    {
        QueryWrapper<SysDictData> wrapper = new QueryWrapper<>();
        wrapper.select("dict_label");
        wrapper.eq("dict_type", dictType);
        wrapper.eq("dict_value", dictValue);
        SysDictData data = dictDataMapper.selectOne(wrapper);
        return data != null ? data.getDictLabel() : "";
    }

    /**
     * 根据字典数据ID查询信息
     * 
     * @param dictCode 字典数据ID
     * @return 字典数据
     */
    @Override
    public SysDictData selectDictDataById(Long dictCode)
    {
        return dictDataMapper.selectById(dictCode);
    }

    /**
     * 校验字典值在该字典类型内是否唯一
     *
     * @param dictData 字典数据信息
     * @return 结果
     */
    @Override
    public boolean checkDictDataUnique(SysDictData dictData)
    {
        Long dictCode = StringUtils.isNull(dictData.getDictCode()) ? -1L : dictData.getDictCode();
        QueryWrapper<SysDictData> wrapper = new QueryWrapper<>();
        wrapper.eq("dict_type", dictData.getDictType());
        wrapper.eq("dict_value", dictData.getDictValue());
        wrapper.last(DatabaseDialectHolder.limitOne());
        SysDictData info = dictDataMapper.selectOne(wrapper);
        if (StringUtils.isNotNull(info) && info.getDictCode().longValue() != dictCode.longValue())
        {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    /**
     * 批量删除字典数据信息
     * 
     * @param dictCodes 需要删除的字典数据ID
     */
    @Override
    public void deleteDictDataByIds(Long[] dictCodes)
    {
        for (Long dictCode : dictCodes)
        {
            SysDictData data = selectDictDataById(dictCode);
            dictDataMapper.deleteById(dictCode);
            QueryWrapper<SysDictData> wrapper = new QueryWrapper<>();
            wrapper.eq("status", "0");
            wrapper.eq("dict_type", data.getDictType());
            wrapper.orderByAsc("dict_sort");
            List<SysDictData> dictDatas = dictDataMapper.selectList(wrapper);
            DictUtils.setDictCache(data.getDictType(), dictDatas);
        }
    }

    /**
     * 新增保存字典数据信息
     * 
     * @param data 字典数据信息
     * @return 结果
     */
    @Override
    public int insertDictData(SysDictData data)
    {
        data.setCreateTime(new Date());
        int row = dictDataMapper.insert(data);
        if (row > 0)
        {
            QueryWrapper<SysDictData> wrapper = new QueryWrapper<>();
            wrapper.eq("status", "0");
            wrapper.eq("dict_type", data.getDictType());
            wrapper.orderByAsc("dict_sort");
            List<SysDictData> dictDatas = dictDataMapper.selectList(wrapper);
            DictUtils.setDictCache(data.getDictType(), dictDatas);
        }
        return row;
    }

    /**
     * 修改保存字典数据信息
     * 
     * @param data 字典数据信息
     * @return 结果
     */
    @Override
    public int updateDictData(SysDictData data)
    {
        data.setUpdateTime(new Date());
        int row = dictDataMapper.updateById(data);
        if (row > 0)
        {
            QueryWrapper<SysDictData> wrapper = new QueryWrapper<>();
            wrapper.eq("status", "0");
            wrapper.eq("dict_type", data.getDictType());
            wrapper.orderByAsc("dict_sort");
            List<SysDictData> dictDatas = dictDataMapper.selectList(wrapper);
            DictUtils.setDictCache(data.getDictType(), dictDatas);
        }
        return row;
    }
}
