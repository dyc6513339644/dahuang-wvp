package com.ruoyi.wvp.mapper;

import com.ruoyi.wvp.gb28181.bean.Device;
import com.ruoyi.wvp.gb28181.bean.DeviceChannel;
import com.ruoyi.wvp.gb28181.controller.bean.ChannelReduce;
import com.ruoyi.wvp.gb28181.dao.provider.DeviceChannelProvider;
import com.ruoyi.wvp.gb28181.dto.DeviceChannelExtend;
import com.ruoyi.wvp.service.bean.GPSMsgInfo;
import org.apache.ibatis.annotations.*;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 用于存储设备通道信息
 */
@Mapper
@Repository
public interface DeviceChannelMapper {


    @Insert("<script> " +
            "insert into wvp_device_channel " +
            "(device_id, data_type, data_device_id, name, manufacturer, db_model, owner, civil_code, block, " +
            "address, parental, parent_id, safety_way, register_way, cert_num, certifiable, err_code, end_time, secrecy, " +
            "ip_address, port, password, status, on_line, longitude, latitude, ptz_type, position_type, room_type, use_type, " +
            "supply_light_type, direction_type, resolution, business_group_id, download_speed, svc_space_support_mod, " +
            "svc_time_support_mode, create_time, update_time, sub_count, stream_id, has_audio, gps_time, stream_identification, channel_type) " +
            "values " +
            "(#{deviceId}, #{dataType}, #{dataDeviceId}, #{name}, #{manufacturer}, #{dbModel}, #{owner}, #{civilCode}, #{block}, " +
            "#{address}, #{parental}, #{parentId}, #{safetyWay}, #{registerWay}, #{certNum}, #{certifiable}, #{errCode}, #{endTime}, #{secrecy}, " +
            "#{ipAddress}, #{port}, #{password}, #{status}, #{onLine}, #{longitude}, #{latitude}, #{ptzType}, #{positionType}, #{roomType}, #{useType}, " +
            "#{supplyLightType}, #{directionType}, #{resolution}, #{businessGroupId}, #{downloadSpeed}, #{svcSpaceSupportMod}," +
            " #{svcTimeSupportMode}, #{createTime}, #{updateTime}, #{subCount}, #{streamId}, #{hasAudio}, #{gpsTime}, #{streamIdentification}, #{channelType}) " +
            "</script>")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int add(DeviceChannel channel);

    @Update(value = {" <script>" +
            "UPDATE wvp_device_channel " +
            "SET update_time=#{updateTime}" +
            ", device_id=#{deviceId}" +
            ", data_type=#{dataType}" +
            ", data_device_id=#{dataDeviceId}" +
            ", name=#{name}" +
            ", manufacturer=#{manufacturer}" +
            ", db_model=#{dbModel}" +
            ", owner=#{owner}" +
            ", civil_code=#{civilCode}" +
            ", block=#{block}" +
            ", address=#{address}" +
            ", parental=#{parental}" +
            ", parent_id=#{parentId}" +
            ", safety_way=#{safetyWay}" +
            ", register_way=#{registerWay}" +
            ", cert_num=#{certNum}" +
            ", certifiable=#{certifiable}" +
            ", err_code=#{errCode}" +
            ", end_time=#{endTime}" +
            ", secrecy=#{secrecy}" +
            ", ip_address=#{ipAddress}" +
            ", port=#{port}" +
            ", password=#{password}" +
            ", status=#{status}" +
            ", on_line=#{onLine}" +
            ", longitude=#{longitude}" +
            ", latitude=#{latitude}" +
            ", ptz_type=#{ptzType}" +
            ", position_type=#{positionType}" +
            ", room_type=#{roomType}" +
            ", use_type=#{useType}" +
            ", supply_light_type=#{supplyLightType}" +
            ", direction_type=#{directionType}" +
            ", resolution=#{resolution}" +
            ", business_group_id=#{businessGroupId}" +
            ", download_speed=#{downloadSpeed}" +
            ", svc_space_support_mod=#{svcSpaceSupportMod}" +
            ", svc_time_support_mode=#{svcTimeSupportMode}" +
            ", sub_count=#{subCount}" +
            ", stream_id=#{streamId}" +
            ", has_audio=#{hasAudio}" +
            ", gps_time=#{gpsTime}" +
            ", stream_identification=#{streamIdentification}" +
            ", channel_type=#{channelType}" +
            " WHERE id=#{id}" +
            " </script>"})
    int update(DeviceChannel channel);

    @SelectProvider(type = DeviceChannelProvider.class, method = "queryChannels")
    List<DeviceChannel> queryChannels(@Param("dataDeviceId") int dataDeviceId, @Param("civilCode") String civilCode,
                                      @Param("businessGroupId") String businessGroupId, @Param("parentChannelId") String parentChannelId,
                                      @Param("query") String query, @Param("hasSubChannel") Boolean hasSubChannel,
                                      @Param("online") Boolean online, @Param("channelIds") List<String> channelIds);

    @SelectProvider(type = DeviceChannelProvider.class, method = "queryChannelsByDeviceDbId")
    List<DeviceChannel> queryChannelsByDeviceDbId(@Param("dataDeviceId") int dataDeviceId);




    @SelectProvider(type = DeviceChannelProvider.class, method = "queryAllNewChannels")
    List<DeviceChannel> queryAllNewChannels(@Param("query") String query);



    @SelectProvider(type = DeviceChannelProvider.class, method = "queryAllChannelsForPage")
    List<DeviceChannel> queryAllChannelsForPage(@Param("query") String query);


    @Select("<script> " +
            "select id from wvp_device_channel where data_type =1 and data_device_id in  " +
            " <foreach item='item' index='index' collection='deviceDbIds' open='(' separator=',' close=')'> #{item} </foreach>" +
            " </script>")
    List<Integer> queryChaneIdListByDeviceDbIds(@Param("deviceDbIds") List<Integer> deviceDbIds);

    @Delete("DELETE FROM wvp_device_channel WHERE data_type =1 and data_device_id=#{dataDeviceId}")
    int cleanChannelsByDeviceId(@Param("dataDeviceId") int dataDeviceId);

    default int offlineByDeviceId(int dataDeviceId) {
        return updateOfflineByDeviceId(dataDeviceId, false);
    }

    @Update("UPDATE wvp_device_channel SET status='OFF', on_line=#{onLine} WHERE data_type=1 AND data_device_id=#{dataDeviceId}")
    int updateOfflineByDeviceId(@Param("dataDeviceId") int dataDeviceId, @Param("onLine") Boolean onLine);

    @Delete("DELETE FROM wvp_device_channel WHERE id=#{id}")
    int del(@Param("id") int id);

    @Select(value = {" <script>" +
            " SELECT " +
            " dc.id,\n" +
            " dc.create_time,\n" +
            " dc.update_time,\n" +
            " dc.sub_count,\n" +
            " coalesce(dc.gb_device_id, dc.device_id) as channel_id,\n" +
            " de.device_id as device_id,\n" +
            " coalesce(dc.gb_name, dc.name) as name,\n" +
            " de.name as device_name,\n" +
            " de.on_line as device_online,\n" +
            " coalesce(dc.gb_manufacturer, dc.manufacturer) as manufacture,\n" +
            " coalesce(dc.gb_model, dc.db_model) as db_model,\n" +
            " coalesce(dc.gb_owner, dc.owner) as owner,\n" +
            " coalesce(dc.gb_civil_code, dc.civil_code) as civil_code,\n" +
            " coalesce(dc.gb_block, dc.block) as block,\n" +
            " coalesce(dc.gb_address, dc.address) as address,\n" +
            " coalesce(dc.gb_parental, dc.parental) as parental,\n" +
            " coalesce(dc.gb_parent_id, dc.parent_id) as parent_id,\n" +
            " coalesce(dc.gb_safety_way, dc.safety_way) as safety_way,\n" +
            " coalesce(dc.gb_register_way, dc.register_way) as register_way,\n" +
            " coalesce(dc.gb_cert_num, dc.cert_num) as cert_num,\n" +
            " coalesce(dc.gb_certifiable, dc.certifiable) as certifiable,\n" +
            " coalesce(dc.gb_err_code, dc.err_code) as err_code,\n" +
            " coalesce(dc.gb_end_time, dc.end_time) as end_time,\n" +
            " coalesce(dc.gb_secrecy, dc.secrecy) as secrecy,\n" +
            " coalesce(dc.gb_ip_address, dc.ip_address) as ip_address,\n" +
            " coalesce(dc.gb_port, dc.port) as port,\n" +
            " coalesce(dc.gb_password, dc.password) as password,\n" +
            " coalesce(dc.gb_ptz_type, dc.ptz_type) as ptz_type,\n" +
            " coalesce(dc.gb_status, dc.status) as status,\n" +
            " coalesce(dc.gb_longitude, dc.longitude) as longitude,\n" +
            " coalesce(dc.gb_latitude, dc.latitude) as latitude,\n" +
            " coalesce(dc.gb_business_group_id, dc.business_group_id) as business_group_id " +
            " from " +
            " wvp_device_channel dc " +
            " LEFT JOIN wvp_device de ON  dc.data_device_id = de.id " +
            " WHERE dc.data_type = 1 " +
            " <if test='deviceId != null'> AND de.device_id = #{deviceId} </if> " +
            " <if test='query != null'> AND (dc.device_id LIKE '%${query}%' OR dc.name LIKE '%${query}%' OR dc.name LIKE '%${query}%')</if> " +
            " <if test='parentChannelId != null'> AND dc.parent_id=#{parentChannelId} </if> " +
            " <if test='online == true' > AND dc.status='ON'</if>" +
            " <if test='online == false' > AND dc.status='OFF'</if>" +
            " <if test='hasSubChannel == true' >  AND dc.sub_count > 0 </if>" +
            " <if test='hasSubChannel == false' >  AND dc.sub_count = 0 </if>" +
            "<if test='channelIds != null'> AND dc.device_id in <foreach item='item' index='index' collection='channelIds' open='(' separator=',' close=')'>" +
            "#{item} " +
            "</foreach> </if>" +
            "ORDER BY dc.device_id ASC" +
            " </script>"})
    List<DeviceChannelExtend> queryChannelsWithDeviceInfo(@Param("deviceId") String deviceId, @Param("parentChannelId") String parentChannelId, @Param("query") String query, @Param("hasSubChannel") Boolean hasSubChannel, @Param("online") Boolean online, @Param("channelIds") List<String> channelIds);

    @Update(value = {"UPDATE wvp_device_channel SET stream_id=#{streamId} WHERE id=#{channelId}"})
    void startPlay(@Param("channelId") Integer channelId, @Param("streamId") String streamId);


    @Select(value = {" <script>" +
            "SELECT " +
            " dc.id,\n" +
            " COALESCE(dc.gb_device_id, dc.device_id) AS name,\n" +
            " COALESCE(dc.gb_name, dc.name) AS name,\n" +
            " COALESCE(dc.gb_manufacturer, dc.manufacturer) AS manufacturer,\n" +
            " COALESCE(dc.gb_ip_address, dc.ip_address) AS ip_address,\n" +
            " dc.sub_count,\n" +
            " pgc.platform_id as platform_id,\n" +
            " pgc.catalog_id as catalog_id " +
            " FROM wvp_device_channel dc " +
            " LEFT JOIN wvp_device de ON dc.data_device_id = de.id " +
            " LEFT JOIN wvp_platform_channel pgc on pgc.device_channel_id = dc.id " +
            " WHERE dc.data_type = 1 " +
            " <if test='query != null'> " +
            "AND " +
            "(COALESCE(dc.gb_device_id, dc.device_id) LIKE concat('%',#{query},'%') " +
            " OR COALESCE(dc.gb_name, dc.name) LIKE concat('%',#{query},'%'))</if> " +
            " <if test='online == true' > AND dc.status='ON'</if> " +
            " <if test='online == false' > AND dc.status='OFF'</if> " +
            " <if test='hasSubChannel!= null and hasSubChannel == true' >  AND dc.sub_count > 0</if> " +
            " <if test='hasSubChannel!= null and hasSubChannel == false' >  AND dc.sub_count = 0</if> " +
            " <if test='catalogId == null ' >  AND dc.id not in (select device_channel_id from wvp_platform_channel where platform_id=#{platformId} ) </if> " +
            " <if test='catalogId != null ' >  AND pgc.platform_id = #{platformId} and pgc.catalog_id=#{catalogId} </if> " +
            " ORDER BY COALESCE(dc.gb_device_id, dc.device_id) ASC" +
            " </script>"})
    List<ChannelReduce> queryChannelListInAll(@Param("query") String query, @Param("online") Boolean online, @Param("hasSubChannel") Boolean hasSubChannel, @Param("platformId") String platformId, @Param("catalogId") String catalogId);


    default void offline(int id) {
        updateOffline(id, false);
    }

    @Update(value = {"UPDATE wvp_device_channel SET status='OFF', on_line=#{onLine} WHERE id=#{id}"})
    void updateOffline(@Param("id") int id, @Param("onLine") Boolean onLine);

    @Insert("<script> " +
            "insert into wvp_device_channel " +
            "(device_id, data_type, data_device_id, name, manufacturer, db_model, owner, civil_code, block, " +
            "address, parental, parent_id, safety_way, register_way, cert_num, certifiable, err_code, end_time, secrecy, " +
            "ip_address, port, password, status, on_line, longitude, latitude, ptz_type, position_type, room_type, use_type, " +
            "supply_light_type, direction_type, resolution, business_group_id, download_speed, svc_space_support_mod, " +
            "svc_time_support_mode, create_time, update_time, sub_count, stream_id, has_audio, gps_time, stream_identification, channel_type) " +
            "values " +
            "<foreach collection='addChannels' index='index' item='item' separator=','> " +
            "(#{item.deviceId}, #{item.dataType}, #{item.dataDeviceId}, #{item.name}, #{item.manufacturer}, #{item.dbModel}, #{item.owner}, #{item.civilCode}, #{item.block}, " +
            "#{item.address}, #{item.parental}, #{item.parentId}, #{item.safetyWay}, #{item.registerWay}, #{item.certNum}, #{item.certifiable}, #{item.errCode}, #{item.endTime}, #{item.secrecy}, " +
            "#{item.ipAddress}, #{item.port}, #{item.password}, #{item.status}, #{item.onLine}, #{item.longitude}, #{item.latitude}, #{item.ptzType}, #{item.positionType}, #{item.roomType}, #{item.useType}, " +
            "#{item.supplyLightType}, #{item.directionType}, #{item.resolution}, #{item.businessGroupId}, #{item.downloadSpeed}, #{item.svcSpaceSupportMod}," +
            " #{item.svcTimeSupportMode}, #{item.createTime}, #{item.updateTime}, #{item.subCount}, #{item.streamId}, #{item.hasAudio}, #{item.gpsTime}, #{item.streamIdentification}, #{item.channelType}) " +
            "</foreach> " +
            "</script>")
    int batchAdd(@Param("addChannels") List<DeviceChannel> addChannels);


    default void online(int id) {
        updateOnline(id, true);
    }

    @Update(value = {"UPDATE wvp_device_channel SET status='ON', on_line=#{onLine} WHERE id=#{id}"})
    void updateOnline(@Param("id") int id, @Param("onLine") Boolean onLine);

    /** 按 id 全量更新单条通道（SQLite 只能准备单条语句，批量由逐条执行实现） */
    @Update({"<script>" +
            " UPDATE" +
            " wvp_device_channel" +
            " SET update_time=#{updateTime}" +
            ", device_id=#{deviceId}" +
            ", data_type=#{dataType}" +
            ", data_device_id=#{dataDeviceId}" +
            ", name=#{name}" +
            ", manufacturer=#{manufacturer}" +
            ", db_model=#{dbModel}" +
            ", owner=#{owner}" +
            ", civil_code=#{civilCode}" +
            ", block=#{block}" +
            ", address=#{address}" +
            ", parental=#{parental}" +
            ", parent_id=#{parentId}" +
            ", safety_way=#{safetyWay}" +
            ", register_way=#{registerWay}" +
            ", cert_num=#{certNum}" +
            ", certifiable=#{certifiable}" +
            ", err_code=#{errCode}" +
            ", end_time=#{endTime}" +
            ", secrecy=#{secrecy}" +
            ", ip_address=#{ipAddress}" +
            ", port=#{port}" +
            ", password=#{password}" +
            ", status=#{status}" +
            ", on_line=#{onLine}" +
            ", longitude=#{longitude}" +
            ", latitude=#{latitude}" +
            ", ptz_type=#{ptzType}" +
            ", position_type=#{positionType}" +
            ", room_type=#{roomType}" +
            ", use_type=#{useType}" +
            ", supply_light_type=#{supplyLightType}" +
            ", direction_type=#{directionType}" +
            ", resolution=#{resolution}" +
            ", business_group_id=#{businessGroupId}" +
            ", download_speed=#{downloadSpeed}" +
            ", svc_space_support_mod=#{svcSpaceSupportMod}" +
            ", svc_time_support_mode=#{svcTimeSupportMode}" +
            ", sub_count=#{subCount}" +
            ", stream_id=#{streamId}" +
            ", has_audio=#{hasAudio}" +
            ", gps_time=#{gpsTime}" +
            ", stream_identification=#{streamIdentification}" +
            ", channel_type=#{channelType}" +
            " WHERE id=#{id}" +
            "</script>"})
    int updateChannelAll(DeviceChannel channel);

    /** 批量更新通道：逐条执行单行 UPDATE，兼容 SQLite/MySQL/PG/DM（原 foreach separator=';' 在 SQLite 报 ArrayIndexOutOfBoundsException） */
    default int batchUpdate(List<DeviceChannel> updateChannels) {
        if (updateChannels == null || updateChannels.isEmpty()) {
            return 0;
        }
        int rows = 0;
        for (DeviceChannel channel : updateChannels) {
            rows += updateChannelAll(channel);
        }
        return rows;
    }


    /** 按 data_type + data_device_id + device_id 全量更新单条通道（通知场景） */
    @Update({"<script>" +
            " UPDATE" +
            " wvp_device_channel" +
            " SET update_time=#{updateTime}" +
            ", device_id=#{deviceId}" +
            ", data_type=#{dataType}" +
            ", data_device_id=#{dataDeviceId}" +
            ", name=#{name}" +
            ", manufacturer=#{manufacturer}" +
            ", db_model=#{dbModel}" +
            ", owner=#{owner}" +
            ", civil_code=#{civilCode}" +
            ", block=#{block}" +
            ", address=#{address}" +
            ", parental=#{parental}" +
            ", parent_id=#{parentId}" +
            ", safety_way=#{safetyWay}" +
            ", register_way=#{registerWay}" +
            ", cert_num=#{certNum}" +
            ", certifiable=#{certifiable}" +
            ", err_code=#{errCode}" +
            ", end_time=#{endTime}" +
            ", secrecy=#{secrecy}" +
            ", ip_address=#{ipAddress}" +
            ", port=#{port}" +
            ", password=#{password}" +
            ", status=#{status}" +
            ", on_line=#{onLine}" +
            ", longitude=#{longitude}" +
            ", latitude=#{latitude}" +
            ", ptz_type=#{ptzType}" +
            ", position_type=#{positionType}" +
            ", room_type=#{roomType}" +
            ", use_type=#{useType}" +
            ", supply_light_type=#{supplyLightType}" +
            ", direction_type=#{directionType}" +
            ", resolution=#{resolution}" +
            ", business_group_id=#{businessGroupId}" +
            ", download_speed=#{downloadSpeed}" +
            ", svc_space_support_mod=#{svcSpaceSupportMod}" +
            ", svc_time_support_mode=#{svcTimeSupportMode}" +
            ", sub_count=#{subCount}" +
            ", stream_id=#{streamId}" +
            ", has_audio=#{hasAudio}" +
            ", gps_time=#{gpsTime}" +
            ", stream_identification=#{streamIdentification}" +
            ", channel_type=#{channelType}" +
            " WHERE data_type = #{dataType} and data_device_id = #{dataDeviceId} and device_id=#{deviceId}" +
            "</script>"})
    int updateChannelAllForNotify(DeviceChannel channel);

    /** 批量通知更新通道：逐条执行单行 UPDATE */
    default int batchUpdateForNotify(List<DeviceChannel> updateChannels) {
        if (updateChannels == null || updateChannels.isEmpty()) {
            return 0;
        }
        int rows = 0;
        for (DeviceChannel channel : updateChannels) {
            rows += updateChannelAllForNotify(channel);
        }
        return rows;
    }

    @Update(" update wvp_device_channel" +
            " set sub_count = (select *" +
            "             from (select count(0)" +
            "                   from wvp_device_channel" +
            "                   where data_type = 1 and data_device_id = #{dataDeviceId} and parent_id = #{channelId}) as temp)" +
            " where data_type = 1 and data_device_id = #{dataDeviceId} and device_id = #{channelId}")
    int updateChannelSubCount(@Param("dataDeviceId") int dataDeviceId, @Param("channelId") String channelId);

    @Update(value = {" <script>" +
            " UPDATE wvp_device_channel " +
            " SET " +
            " latitude=#{latitude}, " +
            " longitude=#{longitude}, " +
            " gps_time=#{gpsTime} " +
            " WHERE id=#{id} " +
            " </script>"})
    int updatePosition(DeviceChannel deviceChannel);

    @Select("select " +
            " id,\n" +
            " data_device_id,\n" +
            " create_time,\n" +
            " update_time,\n" +
            " sub_count,\n" +
            " stream_id,\n" +
            " has_audio,\n" +
            " gps_time,\n" +
            " stream_identification,\n" +
            " channel_type,\n" +
            " device_id,\n" +
            " name,\n" +
            " manufacturer,\n" +
            " db_model,\n" +
            " owner,\n" +
            " civil_code,\n" +
            " block,\n" +
            " address,\n" +
            " parental,\n" +
            " parent_id,\n" +
            " safety_way,\n" +
            " register_way,\n" +
            " cert_num,\n" +
            " certifiable,\n" +
            " err_code,\n" +
            " end_time,\n" +
            " secrecy,\n" +
            " ip_address,\n" +
            " port,\n" +
            " password,\n" +
            " status,\n" +
            " longitude,\n" +
            " latitude,\n" +
            " ptz_type,\n" +
            " position_type,\n" +
            " room_type,\n" +
            " use_type,\n" +
            " supply_light_type,\n" +
            " direction_type,\n" +
            " resolution,\n" +
            " business_group_id,\n" +
            " download_speed,\n" +
            " svc_space_support_mod,\n" +
            " svc_time_support_mode\n" +
            " from wvp_device_channel where data_type = 1\n" +
            " and (data_device_id = #{dataDeviceId}\n" +
            " or (data_device_id = 0 and parent_id = (select device_id from wvp_device where id = #{dataDeviceId})))")
    List<DeviceChannel> queryAllChannelsForRefresh(@Param("dataDeviceId") int dataDeviceId);

    /**
     * 回填历史通道缺失的 data_device_id（早期数据该列为 0，会导致目录刷新时认不出已存在通道而重复插入）
     */
    @Update("update wvp_device_channel set data_device_id = #{dataDeviceId} where id = #{id} and (data_device_id is null or data_device_id = 0)")
    int updateDataDeviceIdById(@Param("id") int id, @Param("dataDeviceId") int dataDeviceId);

    @Select("select de.* from wvp_device de left join wvp_device_channel dc on de.device_id = dc.device_id where dc.data_type = 1 and dc.device_id=#{channelId}")
    List<Device> getDeviceByChannelDeviceId(@Param("channelId") String channelId);


    @Delete({"<script>" +
            "DELETE FROM wvp_device_channel WHERE id IN " +
            "<foreach collection='deleteChannelList' item='item' open='(' separator=',' close=')'>#{item.id}</foreach>" +
            "</script>"})
    int batchDel(List<DeviceChannel> deleteChannelList);

    @Update("UPDATE wvp_device_channel SET status=#{status}, on_line=#{onLine} WHERE data_type=#{dataType} and device_id=#{deviceId}")
    void updateStatusByDeviceId(DeviceChannel channel);

    /** 批量更新通道状态：逐条执行单行 UPDATE（SQLite 不支持多语句拼接） */
    default int batchUpdateStatus(List<DeviceChannel> channels) {
        if (channels == null || channels.isEmpty()) {
            return 0;
        }
        int rows = 0;
        for (DeviceChannel channel : channels) {
            updateStatusByDeviceId(channel);
            rows++;
        }
        return rows;
    }

    @Select("select count(1) from wvp_device_channel where status = 'ON'")
    int getOnlineCount();

    @Select("select count(1) from wvp_device_channel")
    int getAllChannelCount();

    @Update("<script>" +
            "UPDATE wvp_device_channel SET stream_identification=#{streamIdentification} WHERE id=#{id}" +
            "</script>")
    void updateChannelStreamIdentification(DeviceChannel channel);

    @Update("<script>" +
            "UPDATE wvp_device_channel SET stream_identification=#{streamIdentification}" +
            "</script>")
    void updateAllChannelStreamIdentification(@Param("streamIdentification") String streamIdentification);

    @Update({"<script>" +
            " UPDATE wvp_device_channel" +
            " SET update_time=#{updateTime}" +
            "<if test='longitude != null'>, longitude=#{longitude}</if>" +
            "<if test='latitude != null'>, latitude=#{latitude}</if>" +
            "<if test='gpsTime != null'>, gps_time=#{gpsTime}</if>" +
            "<choose>" +
            "<when test='id > 0'>WHERE id=#{id}</when>" +
            "<otherwise>WHERE data_type = #{dataType} and data_device_id=#{dataDeviceId} AND device_id=#{deviceId}</otherwise>" +
            "</choose>" +
            "</script>"})
    int updatePositionByCondition(DeviceChannel channel);

    /** 批量更新通道位置：逐条执行单行 UPDATE */
    default void batchUpdatePosition(List<DeviceChannel> channelList) {
        if (channelList == null || channelList.isEmpty()) {
            return;
        }
        for (DeviceChannel channel : channelList) {
            updatePositionByCondition(channel);
        }
    }

    @SelectProvider(type = DeviceChannelProvider.class, method = "getOne")
    DeviceChannel getOne(@Param("id") int id);

    @Select(value = {" <script>" +
            " SELECT " +
            " id,\n" +
            " data_device_id,\n" +
            " create_time,\n" +
            " update_time,\n" +
            " sub_count,\n" +
            " stream_id,\n" +
            " has_audio,\n" +
            " gps_time,\n" +
            " stream_identification,\n" +
            " channel_type,\n" +
            " device_id,\n" +
            " name,\n" +
            " manufacturer,\n" +
            " db_model,\n" +
            " owner,\n" +
            " civil_code,\n" +
            " block,\n" +
            " address,\n" +
            " parental,\n" +
            " parent_id,\n" +
            " safety_way,\n" +
            " register_way,\n" +
            " cert_num,\n" +
            " certifiable,\n" +
            " err_code,\n" +
            " end_time,\n" +
            " secrecy,\n" +
            " ip_address,\n" +
            " port,\n" +
            " password,\n" +
            " status,\n" +
            " longitude,\n" +
            " latitude,\n" +
            " ptz_type,\n" +
            " position_type,\n" +
            " room_type,\n" +
            " use_type,\n" +
            " supply_light_type,\n" +
            " direction_type,\n" +
            " resolution,\n" +
            " business_group_id,\n" +
            " download_speed,\n" +
            " svc_space_support_mod,\n" +
            " svc_time_support_mode\n" +
            " from wvp_device_channel " +
            " where id=#{id}" +
            " </script>"})
    DeviceChannel getOneForSource(@Param("id") int id);

    @SelectProvider(type = DeviceChannelProvider.class, method = "getOneByDeviceId")
    DeviceChannel getOneByDeviceId(@Param("dataDeviceId") int dataDeviceId, @Param("channelId") String channelId);


    @Select(value = {" <script>" +
            " SELECT " +
            " id,\n" +
            " data_device_id,\n" +
            " create_time,\n" +
            " update_time,\n" +
            " sub_count,\n" +
            " stream_id,\n" +
            " has_audio,\n" +
            " gps_time,\n" +
            " stream_identification,\n" +
            " channel_type,\n" +
            " device_id,\n" +
            " name,\n" +
            " manufacturer,\n" +
            " db_model,\n" +
            " owner,\n" +
            " civil_code,\n" +
            " block,\n" +
            " address,\n" +
            " parental,\n" +
            " parent_id,\n" +
            " safety_way,\n" +
            " register_way,\n" +
            " cert_num,\n" +
            " certifiable,\n" +
            " err_code,\n" +
            " end_time,\n" +
            " secrecy,\n" +
            " ip_address,\n" +
            " port,\n" +
            " password,\n" +
            " status,\n" +
            " longitude,\n" +
            " latitude,\n" +
            " ptz_type,\n" +
            " position_type,\n" +
            " room_type,\n" +
            " use_type,\n" +
            " supply_light_type,\n" +
            " direction_type,\n" +
            " resolution,\n" +
            " business_group_id,\n" +
            " download_speed,\n" +
            " svc_space_support_mod,\n" +
            " svc_time_support_mode\n" +
            " from wvp_device_channel " +
            " where data_type = 1 and data_device_id=#{dataDeviceId} and coalesce(gb_device_id, device_id) = #{channelId}" +
            " </script>"})
    DeviceChannel getOneByDeviceIdForSource(@Param("dataDeviceId") int dataDeviceId, @Param("channelId") String channelId);


    @Update(value = {"UPDATE wvp_device_channel SET stream_id=null WHERE id=#{channelId}"})
    void stopPlayById(@Param("channelId") Integer channelId);

    @Update(value = {" <script>" +
            "UPDATE wvp_device_channel " +
            "SET has_audio=#{audio}" +
            " WHERE id=#{channelId}" +
            " </script>"})
    void changeAudio(@Param("channelId") int channelId, @Param("audio") boolean audio);

    @Update("UPDATE wvp_device_channel SET gb_longitude = #{lng}, gb_latitude = #{lat} WHERE id = #{channelId}")
    int updateChannelGps(GPSMsgInfo gpsMsgInfo);

    /** 批量更新 GPS：逐条执行单行 UPDATE（SQLite 不支持多语句拼接） */
    default void updateStreamGPS(List<GPSMsgInfo> gpsMsgInfoList) {
        if (gpsMsgInfoList == null || gpsMsgInfoList.isEmpty()) {
            return;
        }
        for (GPSMsgInfo gpsMsgInfo : gpsMsgInfoList) {
            updateChannelGps(gpsMsgInfo);
        }
    }

    @Update("UPDATE wvp_device_channel SET status=#{status}, on_line=#{onLine} WHERE data_type=#{dataType} and data_device_id=#{dataDeviceId} AND device_id=#{deviceId}")
    void updateStatus(DeviceChannel channel);


    @Update({"<script>" +
            " UPDATE" +
            " wvp_device_channel" +
            " SET update_time=#{updateTime}" +
            ", device_id=#{deviceId}" +
            ", data_device_id=#{dataDeviceId}" +
            ", name=#{name}" +
            ", manufacturer=#{manufacturer}" +
            ", db_model=#{dbModel}" +
            ", owner=#{owner}" +
            ", civil_code=#{civilCode}" +
            ", block=#{block}" +
            ", address=#{address}" +
            ", parental=#{parental}" +
            ", parent_id=#{parentId}" +
            ", safety_way=#{safetyWay}" +
            ", register_way=#{registerWay}" +
            ", cert_num=#{certNum}" +
            ", certifiable=#{certifiable}" +
            ", err_code=#{errCode}" +
            ", end_time=#{endTime}" +
            ", secrecy=#{secrecy}" +
            ", ip_address=#{ipAddress}" +
            ", port=#{port}" +
            ", password=#{password}" +
            ", status=#{status}" +
            ", on_line=#{onLine}" +
            ", longitude=#{longitude}" +
            ", latitude=#{latitude}" +
            ", ptz_type=#{ptzType}" +
            ", position_type=#{positionType}" +
            ", room_type=#{roomType}" +
            ", use_type=#{useType}" +
            ", supply_light_type=#{supplyLightType}" +
            ", direction_type=#{directionType}" +
            ", resolution=#{resolution}" +
            ", business_group_id=#{businessGroupId}" +
            ", download_speed=#{downloadSpeed}" +
            ", svc_space_support_mod=#{svcSpaceSupportMod}" +
            ", svc_time_support_mode=#{svcTimeSupportMode}" +
            ", sub_count=#{subCount}" +
            ", stream_id=#{streamId}" +
            ", has_audio=#{hasAudio}" +
            ", gps_time=#{gpsTime}" +
            ", stream_identification=#{streamIdentification}" +
            ", channel_type=#{channelType}" +
            " WHERE id = #{id}" +
            "</script>"})
    void updateChannelForNotify(DeviceChannel channel);


    @Select(value = {" <script>" +
            " SELECT " +
            " id,\n" +
            " data_device_id,\n" +
            " create_time,\n" +
            " update_time,\n" +
            " sub_count,\n" +
            " stream_id,\n" +
            " has_audio,\n" +
            " gps_time,\n" +
            " stream_identification,\n" +
            " channel_type,\n" +
            " device_id,\n" +
            " name,\n" +
            " manufacturer,\n" +
            " db_model,\n" +
            " owner,\n" +
            " civil_code,\n" +
            " block,\n" +
            " address,\n" +
            " parental,\n" +
            " parent_id,\n" +
            " safety_way,\n" +
            " register_way,\n" +
            " cert_num,\n" +
            " certifiable,\n" +
            " err_code,\n" +
            " end_time,\n" +
            " secrecy,\n" +
            " ip_address,\n" +
            " port,\n" +
            " password,\n" +
            " status,\n" +
            " longitude,\n" +
            " latitude,\n" +
            " ptz_type,\n" +
            " position_type,\n" +
            " room_type,\n" +
            " use_type,\n" +
            " supply_light_type,\n" +
            " direction_type,\n" +
            " resolution,\n" +
            " business_group_id,\n" +
            " download_speed,\n" +
            " svc_space_support_mod,\n" +
            " svc_time_support_mode\n" +
            " from wvp_device_channel " +
            " where data_type = 1 and data_device_id=#{dataDeviceId} and device_id = #{channelId}" +
            " </script>"})
    DeviceChannel getOneBySourceChannelId(@Param("dataDeviceId") int dataDeviceId, @Param("channelId") String channelId);
}
