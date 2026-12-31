package com.ruoyi.wvp.utils;

import lombok.extern.slf4j.Slf4j;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

/** 本机网卡 IP 探测工具 */
@Slf4j
public class LocalIpUtils {

    /** 获取首选内网 IPv4：RFC1918 私网 > 运营商 CGNAT(100.64/10) > 其他非回环 IPv4，忽略回环、链路本地和虚拟网卡 */
    public static String getIntranetIp() {
        List<String> privateIps = new ArrayList<>();
        List<String> cgnatIps = new ArrayList<>();
        List<String> otherIps = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            while (nics != null && nics.hasMoreElements()) {
                NetworkInterface nic = nics.nextElement();
                if (!nic.isUp() || nic.isLoopback() || isVirtualNic(nic)) {
                    continue;
                }
                Enumeration<InetAddress> addrs = nic.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (!(addr instanceof Inet4Address) || addr.isLoopbackAddress()
                            || addr.isLinkLocalAddress() || addr.isAnyLocalAddress() || addr.isMulticastAddress()) {
                        continue;
                    }
                    String ip = addr.getHostAddress();
                    if (isPrivateIpv4(ip)) {
                        privateIps.add(ip);
                    } else if (isCgnatIpv4(ip)) {
                        cgnatIps.add(ip);
                    } else {
                        otherIps.add(ip);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("[本地IP] 网卡枚举失败: {}", e.getMessage());
        }
        if (!privateIps.isEmpty()) {
            return privateIps.get(0);
        }
        if (!cgnatIps.isEmpty()) {
            return cgnatIps.get(0);
        }
        return otherIps.isEmpty() ? null : otherIps.get(0);
    }

    /** 判断是否为回环、通配或 localhost 占位值 */
    public static boolean isPlaceholderIp(String ip) {
        if (ip == null) {
            return true;
        }
        String v = ip.trim();
        return v.isEmpty() || "0.0.0.0".equals(v) || "127.0.0.1".equals(v) || "localhost".equalsIgnoreCase(v);
    }

    /** 跳过 docker/veth/桥接/虚拟化等非物理业务网卡 */
    private static boolean isVirtualNic(NetworkInterface nic) {
        if (nic.isVirtual()) {
            return true;
        }
        try {
            if (nic.isPointToPoint()) {
                return true;
            }
        } catch (SocketException ignored) {
        }
        String name = nic.getName() == null ? "" : nic.getName().toLowerCase();
        return name.startsWith("docker") || name.startsWith("veth") || name.startsWith("br-")
                || name.startsWith("virbr") || name.startsWith("vmnet") || name.startsWith("vboxnet")
                || name.startsWith("tun") || name.startsWith("tap") || name.startsWith("lo");
    }

    /** RFC1918：10/8、172.16-31、192.168/16 */
    private static boolean isPrivateIpv4(String ip) {
        int[] o = octets(ip);
        if (o == null) {
            return false;
        }
        return o[0] == 10 || (o[0] == 172 && o[1] >= 16 && o[1] <= 31) || (o[0] == 192 && o[1] == 168);
    }

    /** CGNAT：100.64.0.0/10，运营商专线/政务专网常见 */
    private static boolean isCgnatIpv4(String ip) {
        int[] o = octets(ip);
        return o != null && o[0] == 100 && o[1] >= 64 && o[1] <= 127;
    }

    private static int[] octets(String ip) {
        String[] parts = ip.split("\\.");
        if (parts.length != 4) {
            return null;
        }
        int[] o = new int[4];
        try {
            for (int i = 0; i < 4; i++) {
                o[i] = Integer.parseInt(parts[i]);
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return o;
    }
}
