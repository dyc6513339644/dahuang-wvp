package com.ruoyi.wvp.gb28181.transmit.event.request.impl;

import com.ruoyi.alarms.config.AlarmProperties;
import com.ruoyi.wvp.conf.SipConfig;
import com.ruoyi.wvp.gb28181.bean.*;
import com.ruoyi.wvp.gb28181.event.EventPublisher;
import com.ruoyi.wvp.gb28181.event.alarm.GbAlarmIngestBridge;
import com.ruoyi.wvp.gb28181.service.IDeviceChannelService;
import com.ruoyi.wvp.gb28181.transmit.SIPProcessorObserver;
import com.ruoyi.wvp.gb28181.transmit.event.request.ISIPRequestProcessor;
import com.ruoyi.wvp.gb28181.transmit.event.request.SIPRequestProcessorParent;
import com.ruoyi.wvp.gb28181.utils.NumericUtil;
import com.ruoyi.wvp.gb28181.utils.SipUtils;
import com.ruoyi.wvp.gb28181.utils.XmlUtil;
import com.ruoyi.wvp.storager.IRedisCatchStorage;
import com.ruoyi.wvp.utils.AlarmRawLogUtils;
import com.ruoyi.wvp.utils.DateUtil;
import gov.nist.javax.sip.message.SIPRequest;
import lombok.extern.slf4j.Slf4j;
import org.dom4j.DocumentException;
import org.dom4j.Element;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.sip.InvalidArgumentException;
import javax.sip.RequestEvent;
import javax.sip.SipException;
import javax.sip.header.FromHeader;
import javax.sip.message.Response;
import java.text.ParseException;

/**
 * SIP命令类型： NOTIFY请求,这是作为上级发送订阅请求后，设备才会响应的
 */
@Slf4j
@Component
public class NotifyRequestProcessor extends SIPRequestProcessorParent implements InitializingBean, ISIPRequestProcessor {

	@Autowired
	private SipConfig sipConfig;

	@Autowired
	private IRedisCatchStorage redisCatchStorage;

	@Autowired
	private EventPublisher publisher;

	@Autowired
	private GbAlarmIngestBridge gbAlarmIngestBridge;

	private final String method = "NOTIFY";

	@Autowired
	private SIPProcessorObserver sipProcessorObserver;

	@Autowired
	private IDeviceChannelService deviceChannelService;

	/** 报警模块配置：控制是否打印原始报文与解析结果 */
	@Autowired
	private AlarmProperties alarmProperties;

	@Autowired
	private NotifyRequestForCatalogProcessor notifyRequestForCatalogProcessor;

	@Autowired
	private NotifyRequestForMobilePositionProcessor notifyRequestForMobilePositionProcessor;

	@Override
	public void afterPropertiesSet() throws Exception {
		// 添加消息处理的订阅
		sipProcessorObserver.addRequestProcessor(method, this);
	}

	@Override
	public void process(RequestEvent evt) {
		try {
			responseAck((SIPRequest) evt.getRequest(), Response.OK, null, null);
			Element rootElement = getRootElement(evt);
			if (rootElement == null) {
				log.error("处理NOTIFY消息时未获取到消息体,{}", evt.getRequest());
				responseAck((SIPRequest) evt.getRequest(), Response.OK, null, null);
				return;
			}
			String cmd = XmlUtil.getText(rootElement, "CmdType");

			if (CmdType.CATALOG.equals(cmd)) {
				notifyRequestForCatalogProcessor.process(evt);
			} else if (CmdType.ALARM.equals(cmd)) {
				processNotifyAlarm(evt);
			} else if (CmdType.MOBILE_POSITION.equals(cmd)) {
				notifyRequestForMobilePositionProcessor.process(evt);
			} else {
				log.info("接收到消息：" + cmd);
			}
		} catch (SipException | InvalidArgumentException | ParseException e) {
			log.error("未处理的异常 ", e);
		} catch (DocumentException e) {
			throw new RuntimeException(e);
		}

	}
	/***
	 * 处理alarm设备报警Notify
	 */
	private void processNotifyAlarm(RequestEvent evt) {
		if (!sipConfig.isAlarm()) {
			return;
		}
		try {
			FromHeader fromHeader = (FromHeader) evt.getRequest().getHeader(FromHeader.NAME);
			String deviceId = SipUtils.getUserIdFromFromHeader(fromHeader);

			Element rootElement = getRootElement(evt);
			if (rootElement == null) {
				log.error("处理alarm设备报警Notify时未获取到消息体{}", evt.getRequest());
				return;
			}
			Element deviceIdElement = rootElement.element("DeviceID");
			if (deviceIdElement == null) {
				log.warn("[ NotifyAlarm ] 报文缺少 DeviceID，本条丢弃 deviceId={}", deviceId);
				return;
			}
			String channelId = deviceIdElement.getText() == null ? null : deviceIdElement.getText().trim();

			Device device = redisCatchStorage.getDevice(deviceId);
			if (device == null) {
				log.warn("[ NotifyAlarm ] 未找到设备：{}", deviceId);
				return;
			}
			// 排查报警问题用：先把设备实际发来的报文落日志，再看下面的解析结果
			logRawPayload(device, evt);
			rootElement = getRootElement(evt, device.getCharset());
			if (rootElement == null) {
				log.warn("[ NotifyAlarm ] content cannot be null, {}", evt.getRequest());
				return;
			}
			// 按设备字符集重新解析后取一次通道号：第一次解析用的是默认字符集，非 ASCII 内容可能是乱码
			Element reDeviceIdElement = rootElement.element("DeviceID");
			if (reDeviceIdElement != null && reDeviceIdElement.getText() != null) {
				channelId = reDeviceIdElement.getText().trim();
			}
			DeviceAlarm deviceAlarm = new DeviceAlarm();
			deviceAlarm.setDeviceId(deviceId);
			// 原实现漏了这一行，channelId 一直是 null，会导致报警入库后通道为空、拿不到通道名也抓不了图
			deviceAlarm.setChannelId(channelId);
			deviceAlarm.setAlarmPriority(XmlUtil.getText(rootElement, "AlarmPriority"));
			deviceAlarm.setAlarmMethod(XmlUtil.getText(rootElement, "AlarmMethod"));
			String alarmTime = XmlUtil.getText(rootElement, "AlarmTime");
			if (alarmTime == null) {
				log.warn("[ NotifyAlarm ] AlarmTime cannot be null");
				return;
			}
			deviceAlarm.setAlarmTime(DateUtil.ISO8601Toyyyy_MM_dd_HH_mm_ss(alarmTime));
			if (XmlUtil.getText(rootElement, "AlarmDescription") == null) {
				deviceAlarm.setAlarmDescription("");
			} else {
				deviceAlarm.setAlarmDescription(XmlUtil.getText(rootElement, "AlarmDescription"));
			}
			if (NumericUtil.isDouble(XmlUtil.getText(rootElement, "Longitude"))) {
				deviceAlarm.setLongitude(Double.parseDouble(XmlUtil.getText(rootElement, "Longitude")));
			} else {
				deviceAlarm.setLongitude(0.00);
			}
			if (NumericUtil.isDouble(XmlUtil.getText(rootElement, "Latitude"))) {
				deviceAlarm.setLatitude(Double.parseDouble(XmlUtil.getText(rootElement, "Latitude")));
			} else {
				deviceAlarm.setLatitude(0.00);
			}
			log.info("[收到Notify-Alarm]：{}/{}", device.getDeviceId(), deviceAlarm.getChannelId());
			logParsedAlarm(device, deviceAlarm);
			if ("4".equals(deviceAlarm.getAlarmMethod())) {
				DeviceChannel deviceChannel = deviceChannelService.getOne(device.getDeviceId(), channelId);
				if (deviceChannel == null) {
					log.warn("[解析报警通知] 未找到通道：{}/{}", device.getDeviceId(), channelId);
				}else {
					MobilePosition mobilePosition = new MobilePosition();
					mobilePosition.setChannelId(deviceChannel.getId());
					mobilePosition.setCreateTime(DateUtil.getNow());
					mobilePosition.setDeviceId(deviceAlarm.getDeviceId());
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

			// 国标报警统一写入 wvp_alarms（旧表 wvp_device_alarm 不再写入），入库不依赖设备在线状态
			gbAlarmIngestBridge.ingest(deviceAlarm);

			// 回复200 OK
			if (redisCatchStorage.deviceIsOnline(deviceId)) {
				publisher.deviceAlarmEventPublish(deviceAlarm);
			}
		} catch (DocumentException e) {
			log.error("未处理的异常 ", e);
		}
	}

	/**
	 * 打印设备上报的原始报警报文（Notify 方式），受 {@code alarm.log-raw-enabled} 控制。
	 */
	private void logRawPayload(Device device, RequestEvent evt) {
		if (!alarmProperties.isLogRawEnabled()) {
			return;
		}
		String raw = AlarmRawLogUtils.sipBody(evt, device.getCharset(), alarmProperties.getLogRawMaxLength());
		if (raw.isEmpty()) {
			log.info("[国标报警][原始报文-Notify] 未取到消息体 deviceId={}", device.getDeviceId());
			return;
		}
		log.info("[国标报警][原始报文-Notify] deviceId={}, charset={}, 长度={}\n{}",
				device.getDeviceId(), device.getCharset(), raw.length(), raw);
	}

	/** 打印解析出的报警字段，与原始报文对照即可定位是哪个字段解析歪了 */
	private void logParsedAlarm(Device device, DeviceAlarm alarm) {
		if (!alarmProperties.isLogRawEnabled()) {
			return;
		}
		log.info("[国标报警][解析结果-Notify] deviceId={}, channelId={}, priority={}, method={}, "
						+ "alarmTime={}, lon={}, lat={}, desc={}",
				device == null ? null : device.getDeviceId(), alarm.getChannelId(),
				alarm.getAlarmPriority(), alarm.getAlarmMethod(), alarm.getAlarmTime(),
				alarm.getLongitude(), alarm.getLatitude(), alarm.getAlarmDescription());
	}

}
