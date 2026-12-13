package com.ruoyi.wvp.utils;

import javax.sip.RequestEvent;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * 报警原始报文日志工具。
 * <p>
 * 排查「报警事件解析不对 / 报警没入库」时，光看归一化后的字段定位不到问题，
 * 必须能看到设备实际发过来的报文。本工具负责把报文转成能直接打日志的字符串：
 * 按设备字符集解码、乱码自动回退、超长截断，避免一条脏报文刷爆日志文件。
 *
 * @author ruoyi
 */
public final class AlarmRawLogUtils {

    /** 国标设备未声明 charset 时的默认解码字符集 */
    private static final Charset UTF8 = StandardCharsets.UTF_8;

    /** 国产设备（大华、老海康、部分 NVR）常用 GBK 上报 XML */
    private static final Charset GBK = Charset.forName("GBK");

    private static final char REPLACEMENT = '\uFFFD';

    private AlarmRawLogUtils() {
    }

    /**
     * 取 SIP 请求的原始消息体（NOTIFY / MESSAGE 的 XML 正文）。
     *
     * @param evt       SIP 请求事件
     * @param charsetName 设备字符集（{@code Device#getCharset()}），为空按 UTF-8 解
     * @param maxLength 日志最大长度，超出截断；小于等于 0 表示不截断
     * @return 可直接打日志的字符串，取不到返回空串
     */
    public static String sipBody(RequestEvent evt, String charsetName, int maxLength) {
        if (evt == null || evt.getRequest() == null) {
            return "";
        }
        byte[] raw;
        try {
            raw = evt.getRequest().getRawContent();
        } catch (Exception e) {
            return "";
        }
        return decode(raw, charsetName, maxLength);
    }

    /**
     * 字节报文 → 日志字符串。
     * <p>
     * 优先按设备声明的字符集解；解出替换符（乱码）时在对端字符集间再试一次，
     * 因为不少设备 Content-Type 写着 UTF-8 实际发的是 GBK。
     */
    public static String decode(byte[] raw, String charsetName, int maxLength) {
        if (raw == null || raw.length == 0) {
            return "";
        }
        boolean declared = charsetName != null && !charsetName.trim().isEmpty();
        Charset first = UTF8;
        Charset second = GBK;
        if (declared) {
            try {
                first = Charset.forName(charsetName.trim());
                second = first.equals(GBK) ? UTF8 : GBK;
            } catch (Exception ignored) {
                // 设备声明的字符集本地不支持，按 UTF-8 / GBK 兜底
            }
        }
        String text = new String(raw, first);
        if (text.indexOf(REPLACEMENT) >= 0) {
            // 解出替换符说明字符集猜错了：不少设备 Content-Type 写 UTF-8、实际发 GBK
            String retry = new String(raw, second);
            if (retry.indexOf(REPLACEMENT) < 0) {
                text = retry;
            }
        }
        return truncate(text.trim(), maxLength);
    }

    /**
     * 截断超长文本，并在末尾标注原始长度，方便判断是否还有被截掉的内容。
     */
    public static String truncate(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        if (maxLength <= 0 || text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength) + "...(已截断，原文长度 " + text.length() + ")";
    }
}
