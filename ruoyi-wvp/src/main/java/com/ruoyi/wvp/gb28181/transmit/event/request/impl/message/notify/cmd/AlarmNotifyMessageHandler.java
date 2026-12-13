package com.ruoyi.wvp.gb28181.transmit.event.request.impl.message.notify.cmd;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.alarms.config.AlarmProperties;
import com.ruoyi.wvp.conf.SipConfig;
import com.ruoyi.wvp.conf.UserSetting;
import com.ruoyi.wvp.gb28181.bean.*;
import com.ruoyi.wvp.gb28181.event.EventPublisher;
import com.ruoyi.wvp.gb28181.event.alarm.GbAlarmIngestBridge;
import com.ruoyi.wvp.gb28181.service.IDeviceChannelService;
import com.ruoyi.wvp.gb28181.transmit.event.request.SIPRequestProcessorParent;
import com.ruoyi.wvp.gb28181.transmit.event.request.impl.message.IMessageHandler;
import com.ruoyi.wvp.gb28181.transmit.event.request.impl.message.notify.NotifyMessageHandler;
import com.ruoyi.wvp.gb28181.utils.NumericUtil;
import com.ruoyi.wvp.gb28181.utils.XmlUtil;
import com.ruoyi.wvp.storager.IRedisCatchStorage;
import com.ruoyi.wvp.utils.AlarmRawLogUtils;
import com.ruoyi.wvp.utils.DateUtil;
import gov.nist.javax.sip.message.SIPRequest;
import lombok.extern.slf4j.Slf4j;
import org.dom4j.Element;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.ObjectUtils;

import javax.sip.InvalidArgumentException;
import javax.sip.RequestEvent;
import javax.sip.SipException;
import javax.sip.message.Response;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import static com.ruoyi.wvp.gb28181.utils.XmlUtil.getText;

/**
 * 报警事件的处理，参考：9.4
 */
@Slf4j
@Component
public class AlarmNotifyMessageHandler extends SIPRequestProcessorParent implements InitializingBean, IMessageHandler {

    private final String cmdType = "Alarm";

    @Autowired
    private NotifyMessageHandler notifyMessageHandler;

    @Autowired
    private EventPublisher publisher;

    @Autowired
    private UserSetting userSetting;

    @Autowired
    private SipConfig sipConfig;

    @Autowired
    private IRedisCatchStorage redisCatchStorage;

    @Autowired
    private GbAlarmIngestBridge gbAlarmIngestBridge;

    @Autowired
    private IDeviceChannelService deviceChannelService;

    /** 报警模块配置：控制是否打印原始报文与解析结果 */
    @Autowired
    private AlarmProperties alarmProperties;

    private final ConcurrentLinkedQueue<SipMsgInfo> taskQueue = new ConcurrentLinkedQueue<>();

    @Override
    public void afterPropertiesSet() throws Exception {
        notifyMessageHandler.addHandler(cmdType, this);
    }

    @Override
    public void handForDevice(RequestEvent evt, Device device, Element rootElement) {
        if (taskQueue.size() >= userSetting.getMaxNotifyCountQueue()) {
            log.error("[Alarm] 待处理消息队列已满 {}，返回486 BUSY_HERE，消息不做处理", userSetting.getMaxNotifyCountQueue());
            return;
        }
        taskQueue.offer(new SipMsgInfo(evt, device, rootElement));
    }

    @Scheduled(fixedDelay = 200)
    public void executeTaskQueue() {
        if (taskQueue.isEmpty()) {
            return;
        }
        List<SipMsgInfo> handlerCatchDataList = new ArrayList<>();
        int size = taskQueue.size();
        for (int i = 0; i < size; i++) {
            SipMsgInfo poll = taskQueue.poll();
            if (poll != null) {
                handlerCatchDataList.add(poll);
            }
        }
        if (handlerCatchDataList.isEmpty()) {
            return;
        }
        for (SipMsgInfo sipMsgInfo : handlerCatchDataList) {
            if (sipMsgInfo == null) {
                continue;
            }
            RequestEvent evt = sipMsgInfo.getEvt();
            // 回复200 OK
            try {
                responseAck((SIPRequest) evt.getRequest(), Response.OK);
            } catch (SipException | InvalidArgumentException | ParseException e) {
                log.error("[命令发送失败] 报警通知回复: {}", e.getMessage());
            }
            try {
                Device device = sipMsgInfo.getDevice();
                Element deviceIdElement = sipMsgInfo.getRootElement().element("DeviceID");
                if (deviceIdElement == null) {
                    log.warn("[国标报警] 报文缺少 DeviceID，本条丢弃 deviceId={}", device.getDeviceId());
                    continue;
                }
                String channelId = deviceIdElement.getText();
                // 排查报警问题时先落原始报文：设备到底发了什么，一眼能看到
                logRawPayload(device, sipMsgInfo.getEvt(), "Message");

                DeviceAlarm deviceAlarm = new DeviceAlarm();
                deviceAlarm.setCreateTime(DateUtil.getNow());
                deviceAlarm.setDeviceId(sipMsgInfo.getDevice().getDeviceId());
                deviceAlarm.setChannelId(channelId);
                deviceAlarm.setAlarmPriority(getText(sipMsgInfo.getRootElement(), "AlarmPriority"));
                deviceAlarm.setAlarmMethod(getText(sipMsgInfo.getRootElement(), "AlarmMethod"));
                String alarmTime = getText(sipMsgInfo.getRootElement(), "AlarmTime");
                if (alarmTime == null) {
                    log.warn("[国标报警] 报文缺少 AlarmTime，本条丢弃 deviceId={}, channelId={}", device.getDeviceId(), channelId);
                    continue;
                }
                deviceAlarm.setAlarmTime(DateUtil.ISO8601Toyyyy_MM_dd_HH_mm_ss(alarmTime));
                String alarmDescription = getText(sipMsgInfo.getRootElement(), "AlarmDescription");
                if (alarmDescription == null) {
                    deviceAlarm.setAlarmDescription("");
                } else {
                    deviceAlarm.setAlarmDescription(alarmDescription);
                }
                String longitude = getText(sipMsgInfo.getRootElement(), "Longitude");
                if (longitude != null && NumericUtil.isDouble(longitude)) {
                    deviceAlarm.setLongitude(Double.parseDouble(longitude));
                } else {
                    deviceAlarm.setLongitude(0.00);
                }
                String latitude = getText(sipMsgInfo.getRootElement(), "Latitude");
                if (latitude != null && NumericUtil.isDouble(latitude)) {
                    deviceAlarm.setLatitude(Double.parseDouble(latitude));
                } else {
                    deviceAlarm.setLatitude(0.00);
                }

                if (!ObjectUtils.isEmpty(deviceAlarm.getAlarmMethod()) && deviceAlarm.getAlarmMethod().contains(DeviceAlarmMethod.GPS.getVal() + "")) {
                    DeviceChannel deviceChannel = deviceChannelService.getOne(device.getDeviceId(), channelId);
                    if (deviceChannel == null) {
                        log.warn("[解析报警消息] 未找到通道：{}/{}", device.getDeviceId(), channelId);
                    } else {
                        MobilePosition mobilePosition = new MobilePosition();
                        mobilePosition.setCreateTime(DateUtil.getNow());
                        mobilePosition.setDeviceId(deviceAlarm.getDeviceId());
                        mobilePosition.setChannelId(deviceChannel.getId());
                        mobilePosition.setTime(deviceAlarm.getAlarmTime());
                        mobilePosition.setLongitude(deviceAlarm.getLongitude());
                        mobilePosition.setLatitude(deviceAlarm.getLatitude());
                        mobilePosition.setReportSource("GPS Alarm");

                        // 更新device channel 的经纬度
                        deviceChannel.setLongitude(mobilePosition.getLongitude());
                        deviceChannel.setLatitude(mobilePosition.getLatitude());
                        deviceChannel.setGpsTime(mobilePosition.getTime());

                        deviceChannelService.updateChannelGPS(device, deviceChannel, mobilePosition);
                    }
                }
                // AlarmType 在 Info 节点里。原实现只在 AlarmMethod 含 "5"（视频报警）时解析，
                // 导致 AlarmMethod=7/2 的设备即使上报了 AlarmType 也会丢成 null，前端「报警类型」一片空白
                Element infoElement = sipMsgInfo.getRootElement().element("Info");
                if (infoElement != null) {
                    String alarmTypeText = getText(infoElement, "AlarmType");
                    if (!ObjectUtils.isEmpty(alarmTypeText)) {
                        deviceAlarm.setAlarmType(alarmTypeText);
                    }
                }
                if (log.isDebugEnabled()) {
                    log.debug("[收到报警通知]设备：{}， 内容：{}", device.getDeviceId(), JSON.toJSONString(deviceAlarm));
                }
                // 解析结果单独打一条 info：和设备原始报文放在一起，能直接看出是哪个字段解析歪了
                logParsedAlarm(device, deviceAlarm, "Message");
                // 作者自用判断，其他小伙伴需要此消息可以自行修改，但是不要提在pr里
                // AlarmMethod 缺失或非数字时不能让它抛出异常把整条报警吞掉，取不到就按普通报警继续入库
                int alarmMethodCode = parseAlarmMethod(deviceAlarm.getAlarmMethod(), device);
                if (DeviceAlarmMethod.Other.getVal() == alarmMethodCode) {
                    // 其他报警(7)：仍然推一份 Redis 通知给平台通道，但不再 continue 跳过入库。
                    // 原实现在这里 continue，导致 AlarmMethod=7 的报警只发通知、永远进不了 wvp_alarms；
                    // 而现场大量设备（含国标模拟器）正是用 7 上报真实报警
                    log.info("[发送给平台的报警信息]内容：{}", JSONObject.toJSONString(deviceAlarm));
                    AlarmChannelMessage alarmChannelMessage = new AlarmChannelMessage();
                    alarmChannelMessage.setAlarmSn(alarmMethodCode);
                    alarmChannelMessage.setAlarmDescription(deviceAlarm.getAlarmDescription());
                    Integer alarmTypeCode = parseIntegerQuietly(deviceAlarm.getAlarmType());
                    if (alarmTypeCode != null) {
                        alarmChannelMessage.setAlarmType(alarmTypeCode);
                    }
                    alarmChannelMessage.setGbId(channelId);
                    redisCatchStorage.sendAlarmMsg(alarmChannelMessage);
                }

                log.debug("存储报警信息、报警分类");
                // 国标报警统一写入 wvp_alarms，旧表 wvp_device_alarm 不再写入；
                // 入库不依赖设备在线状态，在线判断仅用于 SSE 实时推送
                if (sipConfig.isAlarm()) {
                    gbAlarmIngestBridge.ingest(deviceAlarm);
                } else {
                    // 开关关闭时不再静默丢弃，否则现场只能看到「报警报文正常、库里有没记录」，无从下手
                    log.warn("[国标报警] 未入库：sip.alarm 开关关闭（前端「国标配置」里的『是否接收报警信息』），"
                            + "deviceId={}, channelId={}", device.getDeviceId(), deviceAlarm.getChannelId());
                }

                if (redisCatchStorage.deviceIsOnline(sipMsgInfo.getDevice().getDeviceId())) {
                    publisher.deviceAlarmEventPublish(deviceAlarm);
                }
            } catch (Exception e) {
                log.error("未处理的异常 ", e);
                log.warn("[收到报警通知] 发现未处理的异常, {}\r\n{}", e.getMessage(), evt.getRequest());
            }
        }
    }

    // ------------------------------------------------------------------ 报警报文日志

    /**
     * 打印设备上报的原始报警报文。
     * <p>
     * 受 {@code alarm.log-raw-enabled} 控制，超长报文按 {@code alarm.log-raw-max-length} 截断；
     * 解码时按设备 charset，乱码自动回退 GBK UTF-8 之间的另一种。
     */
    private void logRawPayload(Device device, RequestEvent evt, String source) {
        if (!alarmProperties.isLogRawEnabled()) {
            return;
        }
        String deviceId = device == null ? null : device.getDeviceId();
        String charset = device == null ? null : device.getCharset();
        String raw = AlarmRawLogUtils.sipBody(evt, charset, alarmProperties.getLogRawMaxLength());
        if (raw.isEmpty()) {
            log.info("[国标报警][原始报文-{}] 未取到消息体 deviceId={}", source, deviceId);
            return;
        }
        log.info("[国标报警][原始报文-{}] deviceId={}, charset={}, 长度={}\n{}",
                source, deviceId, charset, raw.length(), raw);
    }

    /** 打印解析出的报警字段，与上一条原始报文逐项对照即可定位是哪个字段解析歪了 */
    private void logParsedAlarm(Device device, DeviceAlarm alarm, String source) {
        if (!alarmProperties.isLogRawEnabled()) {
            return;
        }
        log.info("[国标报警][解析结果-{}] deviceId={}, channelId={}, priority={}, method={}, alarmType={}, "
                        + "alarmTime={}, lon={}, lat={}, desc={}",
                source, device == null ? null : device.getDeviceId(), alarm.getChannelId(),
                alarm.getAlarmPriority(), alarm.getAlarmMethod(), alarm.getAlarmType(),
                alarm.getAlarmTime(), alarm.getLongitude(), alarm.getLatitude(), alarm.getAlarmDescription());
    }

    /**
     * AlarmMethod 转数字。
     * <p>
     * 缺失或非数字时返回 -1：原实现直接 Integer.parseInt，会让整条报警在入库前抛异常被吞掉，
     * 报警「事件有问题」时经常就是这里丢的。
     */
    private int parseAlarmMethod(String alarmMethod, Device device) {
        Integer code = parseIntegerQuietly(alarmMethod);
        if (code == null) {
            log.warn("[国标报警] AlarmMethod 缺失或非法（{}），按普通报警继续入库 deviceId={}",
                    alarmMethod, device == null ? null : device.getDeviceId());
            return -1;
        }
        return code;
    }

    /** 宽松转数字，转不了返回 null */
    private Integer parseIntegerQuietly(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public void handForPlatform(RequestEvent evt, Platform parentPlatform, Element rootElement) {
        log.info("收到来自平台[{}]的报警通知", parentPlatform.getServerGBId());
        // 回复200 OK
        try {
            responseAck((SIPRequest) evt.getRequest(), Response.OK);
        } catch (SipException | InvalidArgumentException | ParseException e) {
            log.error("[命令发送失败] 国标级联 报警通知回复: {}", e.getMessage());
        }
        Element deviceIdElement = rootElement.element("DeviceID");
        String channelId = deviceIdElement.getText();


        DeviceAlarm deviceAlarm = new DeviceAlarm();
        deviceAlarm.setCreateTime(DateUtil.getNow());
        deviceAlarm.setDeviceId(parentPlatform.getServerGBId());
        deviceAlarm.setChannelId(channelId);
        deviceAlarm.setAlarmPriority(getText(rootElement, "AlarmPriority"));
        deviceAlarm.setAlarmMethod(getText(rootElement, "AlarmMethod"));
        String alarmTime = getText(rootElement, "AlarmTime");
        if (alarmTime == null) {
            return;
        }
        deviceAlarm.setAlarmTime(DateUtil.ISO8601Toyyyy_MM_dd_HH_mm_ss(alarmTime));
        String alarmDescription = getText(rootElement, "AlarmDescription");
        if (alarmDescription == null) {
            deviceAlarm.setAlarmDescription("");
        } else {
            deviceAlarm.setAlarmDescription(alarmDescription);
        }
        String longitude = getText(rootElement, "Longitude");
        if (longitude != null && NumericUtil.isDouble(longitude)) {
            deviceAlarm.setLongitude(Double.parseDouble(longitude));
        } else {
            deviceAlarm.setLongitude(0.00);
        }
        String latitude = getText(rootElement, "Latitude");
        if (latitude != null && NumericUtil.isDouble(latitude)) {
            deviceAlarm.setLatitude(Double.parseDouble(latitude));
        } else {
            deviceAlarm.setLatitude(0.00);
        }

        if (!ObjectUtils.isEmpty(deviceAlarm.getAlarmMethod())) {

            if (deviceAlarm.getAlarmMethod().contains(DeviceAlarmMethod.Video.getVal() + "")) {
                deviceAlarm.setAlarmType(getText(rootElement.element("Info"), "AlarmType"));
            }
        }

        if (channelId.equals(parentPlatform.getDeviceGBId())) {
            // 发送给平台的报警信息。 发送redis通知
            AlarmChannelMessage alarmChannelMessage = new AlarmChannelMessage();
            if (deviceAlarm.getAlarmMethod() != null) {
                alarmChannelMessage.setAlarmSn(Integer.parseInt(deviceAlarm.getAlarmMethod()));
            }
            alarmChannelMessage.setAlarmDescription(deviceAlarm.getAlarmDescription());
            alarmChannelMessage.setGbId(channelId);
            if (deviceAlarm.getAlarmType() != null) {
                alarmChannelMessage.setAlarmType(Integer.parseInt(deviceAlarm.getAlarmType()));
            }
            redisCatchStorage.sendAlarmMsg(alarmChannelMessage);
        }
    }
}
