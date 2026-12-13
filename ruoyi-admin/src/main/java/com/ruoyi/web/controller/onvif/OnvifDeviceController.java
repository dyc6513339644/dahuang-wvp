package com.ruoyi.web.controller.onvif;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.onvif.utils.OnvifUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ONVIF 设备发现后的探测接口。
 *
 * <p>「发现设备」弹窗的第一步（设备认证）需要拿用户输入的凭据去探一次设备，
 * 取回厂商/型号/固件版本 + 各通道的 RTSP 地址，供第二步「添加设备」的下拉选择。
 * 本接口只做探测，不写库；真正的入库走 {@code POST /api/unified/device/add}。</p>
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/onvif/device")
public class OnvifDeviceController extends BaseController {

    private static final int DEFAULT_PORT = 80;

    /**
     * ONVIF 设备认证 + 探测：返回设备基本信息与各通道 RTSP 地址。
     *
     * <p>入参：{@code ip}、{@code username}、{@code password} 必填，{@code port} 可选（默认 80，也可直接传带端口的 xaddr 给 {@code ip}）。
     * 出参：{@code firm/dbModel/firmwareVersion/serialNumber/deviceServiceUrl/streamUris/channel/url/port}。</p>
     */
    @PreAuthorize("@ss.hasPermi('wvp:device:add')")
    @Log(title = "ONVIF 设备", businessType = BusinessType.OTHER)
    @PostMapping("/addOnvif")
    public AjaxResult addOnvif(@RequestBody Map<String, Object> params) {
        // 允许 ip 直接传 WS-Discovery 的访问地址（如 http://192.168.1.10:8080/onvif/device_service）
        String host = str(params.get("ip")).replaceFirst("^[a-zA-Z]+://", "").split("/")[0];
        Integer portInHost = null;
        if (host.contains(":")) {
            String[] parts = host.split(":");
            host = parts[0];
            try {
                portInHost = Integer.valueOf(parts[1]);
            } catch (NumberFormatException ignored) {
                // 端口格式不对就按默认值走
            }
        }
        String ip = host;
        int port = intOrDefault(params.get("port"), portInHost == null ? DEFAULT_PORT : portInHost);

        if (ip.isEmpty()) {
            return error("设备 IP 不能为空");
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ip", ip);
        data.put("port", port);
        data.put("deviceServiceUrl", "http://" + ip + ":" + port + "/onvif/device_service");

        String username = str(params.get("username"));
        String password = str(params.get("password"));

        try {
            OnvifUtils.DeviceInformation info = OnvifUtils.getDeviceInformation(ip, port, username, password);
            data.put("firm", info.getManufacturer());
            data.put("dbModel", info.getDbModel());
            data.put("firmwareVersion", info.getFirmwareVersion());
            data.put("serialNumber", info.getSerialNumber());
        } catch (Exception e) {
            return error("设备认证失败：" + e.getMessage());
        }

        // 通道与取流地址：单个通道失败不影响整体，能取到几个算几个
        Map<String, String> streamUris = new LinkedHashMap<>();
        String firstToken = null;
        try {
            List<OnvifUtils.ProfileInfo> profiles = OnvifUtils.getProfiles(ip, port, username, password);
            for (OnvifUtils.ProfileInfo profile : profiles) {
                if (firstToken == null) {
                    firstToken = profile.getToken();
                }
                try {
                    String uri = OnvifUtils.getStreamUri(ip, port, username, password, profile.getToken());
                    if (uri != null && !uri.isEmpty()) {
                        streamUris.put(profile.getToken(), uri);
                    }
                } catch (Exception ignored) {
                    logger.warn("[ONVIF] 取流地址失败 ip={} token={}", ip, profile.getToken());
                }
            }
        } catch (Exception e) {
            logger.warn("[ONVIF] 获取通道失败 ip={} - {}", ip, e.getMessage());
        }

        if (streamUris.isEmpty()) {
            return error("已连上设备但未取到任何媒体通道，请检查账号权限或设备媒体服务");
        }

        data.put("streamUris", streamUris);
        data.put("channel", firstToken);
        // 前端「默认播放地址」下拉默认选中第一条取流地址
        data.put("url", streamUris.values().iterator().next());
        return success(data);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static int intOrDefault(Object o, int def) {
        if (o == null) {
            return def;
        }
        try {
            int v = Integer.parseInt(String.valueOf(o).trim());
            return v > 0 ? v : def;
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
