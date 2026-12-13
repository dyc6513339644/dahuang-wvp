package com.ruoyi.alarms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ruoyi.alarms.domain.AlarmRecord;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 统一报警 Mapper，SQL 在 AlarmRecordMapper.xml，接口只声明方法 */
public interface AlarmRecordMapper extends BaseMapper<AlarmRecord> {

    /** 批量插入，一批报警合并成一次多值 VALUES，是应对报警风暴的关键 */
    int insertBatch(@Param("list") List<AlarmRecord> list);

    /**
     * 查找最近一条尚无图片的报警记录 id，用于报警联动抓图完成后回填 image_url。
     * <p>
     * 用 MAX(id) 而不是 ORDER BY ... LIMIT 1，是为了同时兼容 MySQL、PostgreSQL、达梦和 SQLite；
     * alarmTime 为空时退化为只按设备与通道匹配，取最新一条无图记录。
     *
     * @param protocolType 协议类型，如 GB28181
     * @param deviceId     设备编号
     * @param channelId    通道编号，为空则不参与过滤
     * @param alarmTime    报警时间，格式 yyyy-MM-dd HH:mm:ss，为空则不参与过滤
     * @return 记录 id，没有可回填的记录时返回 null
     */
    Long selectLatestUnimagedId(@Param("protocolType") String protocolType,
                                @Param("deviceId") String deviceId,
                                @Param("channelId") String channelId,
                                @Param("alarmTime") String alarmTime);

    /** 按 id 回填报警图片地址 */
    int updateImageUrl(@Param("id") Long id, @Param("imageUrl") String imageUrl);

    /**
     * 按「入库时预生成的图片地址」改写或清空 image_url。
     * <p>
     * 预生成地址在报警入库前就已写入，是全表唯一的，据此定位不依赖入库时序，
     * 也不会像「设备+通道+报警时间」那样在抓图快于入库时找不到记录。
     *
     * @param expectedUrl 入库时写入的图片地址
     * @param imageUrl    实际可用的图片地址；传 null 表示清空（抓图失败，避免前端拿到死链）
     * @return 受影响行数，0 表示记录尚未入库，调用方可稍后重试
     */
    int updateImageUrlByUrl(@Param("expectedUrl") String expectedUrl,
                            @Param("imageUrl") String imageUrl);
}
