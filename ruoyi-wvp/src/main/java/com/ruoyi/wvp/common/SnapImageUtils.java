package com.ruoyi.wvp.common;

import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * 抓图结果校验（国标 / ISUP 共用）。
 * <p>
 * ZLM 的 getSnap 在<strong>拿不到真实画面</strong>时不会报错：它返回 HTTP 200，响应体是内置的
 * ZLMediaKit logo 默认图（PNG，1024x528，47255 字节）。调用方如果只看「文件存在且长度大于 0」，
 * 就会把这张 logo 图当成抓图成功写进 wvp_alarms.image_url，现场看到的就是「报警有图，但是个 logo」。
 * <p>
 * 本工具用文件头 + 已知指纹识别这种情况：
 * <ul>
 *   <li>ZLM 正常截图固定输出 JPEG（文件头 FF D8 FF）；</li>
 *   <li>默认图是 PNG（文件头 89 50 4E 47），所以在该链路上「PNG 即默认图」；</li>
 *   <li>再叠加已知默认图的 size / md5 白名单，兼容个别版本把默认图改成 JPEG 的情况。</li>
 * </ul>
 *
 * @author ruoyi
 */
@Slf4j
public final class SnapImageUtils {

    private SnapImageUtils() {
    }

    private static final byte[] MAGIC_JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] MAGIC_PNG = {(byte) 0x89, 'P', 'N', 'G'};

    /** ZLM 内置默认图指纹。现场遇到别的 ZLM 版本时，按日志里的 md5/size 往这里补一条即可 */
    private static final Set<String> KNOWN_DEFAULT_MD5 = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "32ddfa5715059731ae893ec92fca0311"
    )));
    private static final Set<Long> KNOWN_DEFAULT_SIZE = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            47255L
    )));

    /** 字节内容是否为图片（JPEG / PNG）。ZLM 参数异常时返回的是 JSON，不是图片 */
    public static boolean isImageBytes(byte[] bytes) {
        return isJpeg(bytes) || isPng(bytes);
    }

    public static boolean isJpeg(byte[] bytes) {
        return startsWith(bytes, MAGIC_JPEG);
    }

    public static boolean isPng(byte[] bytes) {
        return startsWith(bytes, MAGIC_PNG);
    }

    /**
     * 是否是 ZLM 抓图失败时回吐的默认图（或根本不是图片）。
     *
     * @return true 表示这张图不能当抓图结果用，调用方应删除文件并按失败处理
     */
    public static boolean isDefaultSnap(File file) {
        if (file == null || !file.isFile()) {
            return true;
        }
        long length = file.length();
        if (length <= 0) {
            return true;
        }
        byte[] head = readHead(file, 4);
        if (head == null) {
            return true;
        }
        if (isPng(head)) {
            // 正常截图固定是 JPEG，出现 PNG 只可能是内置默认图
            log.warn("[报警抓图] 截图是 ZLM 默认图（PNG），file={}, size={}", file.getName(), length);
            return true;
        }
        if (!isJpeg(head)) {
            // 既不是 JPEG 也不是 PNG —— 大概率是 ZLM 返回的 JSON 被当成图片落盘了
            log.warn("[报警抓图] 截图不是图片，file={}, size={}", file.getName(), length);
            return true;
        }
        if (KNOWN_DEFAULT_SIZE.contains(length)) {
            log.warn("[报警抓图] 截图命中 ZLM 默认图尺寸，file={}, size={}", file.getName(), length);
            return true;
        }
        String md5 = md5(file);
        if (md5 != null && KNOWN_DEFAULT_MD5.contains(md5)) {
            log.warn("[报警抓图] 截图命中 ZLM 默认图指纹，file={}, md5={}", file.getName(), md5);
            return true;
        }
        return false;
    }

    /** 删除无效截图，避免前端命中缓存、也避免磁盘上堆积 logo 图 */
    public static void deleteQuietly(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        try {
            if (!file.delete()) {
                log.debug("[报警抓图] 无效截图删除失败 {}", file.getAbsolutePath());
            }
        } catch (Exception e) {
            log.debug("[报警抓图] 无效截图删除异常 {}", file.getAbsolutePath(), e);
        }
    }

    private static boolean startsWith(byte[] bytes, byte[] magic) {
        if (bytes == null || bytes.length < magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if (bytes[i] != magic[i]) {
                return false;
            }
        }
        return true;
    }

    private static byte[] readHead(File file, int size) {
        try (InputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[size];
            int read = in.read(buf);
            if (read <= 0) {
                return null;
            }
            return read == size ? buf : Arrays.copyOf(buf, read);
        } catch (Exception e) {
            return null;
        }
    }

    private static String md5(File file) {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) {
                digest.update(buf, 0, len);
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : digest.digest()) {
                // 必须 & 0xFF：byte 为负时按 long 格式化会输出 8 位以上的十六进制
                sb.append(String.format("%02x", b & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }
}
