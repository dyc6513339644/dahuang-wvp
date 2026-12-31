package com.ruoyi.alarms.support;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.utils.StringUtils;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 报警推送 HTTP 发送器：按配置的请求方式与自定义请求头发送，要求第三方返回 HTTP 200 且响应体为 success。
 * <p>
 * 请求头带 X-Alarm-Event-Id / X-Alarm-Timestamp（eventId 供第三方幂等）。
 */
@Slf4j
@Component
public class AlarmPushHttpSender {

    public static final String SUCCESS_BODY = "success";

    private static final int DEFAULT_TIMEOUT_MS = 5000;

    private static final int MAX_TIMEOUT_MS = 30000;

    private static final int MAX_RESPONSE_BYTES = 4096;

    private static final String DEFAULT_METHOD = "POST";

    /** 平台保留请求头，自定义请求头不允许覆盖 */
    private static final Set<String> RESERVED_HEADERS = new HashSet<>(Arrays.asList(
            "x-alarm-event-id", "x-alarm-timestamp"));

    /** 合法请求头名称（RFC 7230 token） */
    private static final Pattern HEADER_NAME_PATTERN = Pattern.compile("^[A-Za-z0-9!#$%&'*+.^_`|~-]+$");

    /** 发送一次报警推送，所有异常收敛为 SendResult，不向调用方抛出 */
    public SendResult send(String url, String method, String headersJson, Integer timeoutMs,
                           String eventId, String payload) {
        SendResult result = new SendResult();
        if (StringUtils.isBlank(url)) {
            result.setError("推送地址为空");
            return result;
        }
        String requestMethod = normalizeMethod(method);
        if (requestMethod == null) {
            result.setError("请求方式仅支持 GET/POST/PUT/PATCH");
            return result;
        }
        HttpURLConnection conn = null;
        try {
            URL target = new URL(url.trim());
            String protocol = target.getProtocol();
            if (!"http".equalsIgnoreCase(protocol) && !"https".equalsIgnoreCase(protocol)) {
                result.setError("仅支持 http/https 地址");
                return result;
            }
            int timeout = timeoutMs == null ? DEFAULT_TIMEOUT_MS : timeoutMs;
            if (timeout < 1000) {
                timeout = 1000;
            } else if (timeout > MAX_TIMEOUT_MS) {
                timeout = MAX_TIMEOUT_MS;
            }
            boolean hasBody = !"GET".equals(requestMethod);
            conn = (HttpURLConnection) target.openConnection();
            conn.setRequestMethod(requestMethod);
            conn.setConnectTimeout(timeout);
            conn.setReadTimeout(timeout);
            conn.setDoOutput(hasBody);
            conn.setInstanceFollowRedirects(false);
            boolean customContentType = false;
            boolean customUserAgent = false;
            if (StringUtils.isNotBlank(headersJson)) {
                JSONObject headers = JSON.parseObject(headersJson);
                if (headers != null) {
                    for (Map.Entry<String, Object> entry : headers.entrySet()) {
                        String name = entry.getKey() == null ? "" : entry.getKey().trim();
                        if (name.isEmpty() || entry.getValue() == null) {
                            continue;
                        }
                        String lower = name.toLowerCase(Locale.ROOT);
                        if (RESERVED_HEADERS.contains(lower) || !HEADER_NAME_PATTERN.matcher(name).matches()) {
                            continue;
                        }
                        String value = String.valueOf(entry.getValue());
                        if (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) {
                            continue;
                        }
                        conn.setRequestProperty(name, value);
                        if ("content-type".equals(lower)) {
                            customContentType = true;
                        } else if ("user-agent".equals(lower)) {
                            customUserAgent = true;
                        }
                    }
                }
            }
            if (!customContentType) {
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            }
            conn.setRequestProperty("Accept", "*/*");
            if (!customUserAgent) {
                conn.setRequestProperty("User-Agent", "WVP-AlarmPush/1.0");
            }
            conn.setRequestProperty("X-Alarm-Event-Id", eventId == null ? "" : eventId);
            conn.setRequestProperty("X-Alarm-Timestamp", String.valueOf(System.currentTimeMillis()));
            if (hasBody) {
                byte[] body = payload == null ? new byte[0] : payload.getBytes(StandardCharsets.UTF_8);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(body);
                    out.flush();
                }
            }
            int code = conn.getResponseCode();
            result.setHttpStatus(code);
            InputStream stream = code >= 200 && code < 400 ? conn.getInputStream() : conn.getErrorStream();
            String response = readResponse(stream);
            result.setResponse(truncate(response, 500));
            boolean ok = code == HttpURLConnection.HTTP_OK
                    && SUCCESS_BODY.equalsIgnoreCase(response == null ? "" : response.trim());
            result.setSuccess(ok);
            if (!ok) {
                result.setError("HTTP " + code + "，响应体不是 success");
            }
        } catch (Exception e) {
            result.setError(e.getClass().getSimpleName() + ": " + (e.getMessage() == null ? "" : e.getMessage()));
            log.debug("[报警推送] 请求失败 url={}, method={}, eventId={}, error={}", url, requestMethod, eventId,
                    result.getError());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        return result;
    }

    /** 归一化请求方式，不合法返回 null */
    public static String normalizeMethod(String method) {
        String value = StringUtils.isBlank(method) ? DEFAULT_METHOD : method.trim().toUpperCase(Locale.ROOT);
        if ("GET".equals(value) || "POST".equals(value) || "PUT".equals(value) || "PATCH".equals(value)) {
            return value;
        }
        return null;
    }

    private String readResponse(InputStream stream) {
        if (stream == null) {
            return "";
        }
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            int total = 0;
            int len;
            while (total < MAX_RESPONSE_BYTES && (len = in.read(buffer)) != -1) {
                int allow = Math.min(len, MAX_RESPONSE_BYTES - total);
                out.write(buffer, 0, allow);
                total += allow;
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() > maxLength ? value.substring(0, maxLength) : value;
    }

    /** 单次推送结果 */
    @Data
    public static class SendResult {

        /** 是否成功：HTTP 200 且响应体为 success */
        private boolean success;

        /** HTTP 状态码，连接失败时为 null */
        private Integer httpStatus;

        /** 响应体（截断 500 字符） */
        private String response;

        /** 失败原因 */
        private String error;
    }
}
