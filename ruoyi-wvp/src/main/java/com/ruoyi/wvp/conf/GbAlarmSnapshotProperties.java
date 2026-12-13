package com.ruoyi.wvp.conf;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 国标报警联动抓图配置（前缀 gb-alarm-snapshot）。
 * <p>
 * 抓图按三级降级挑选画面来源，任一级成功即返回：
 * <ol>
 *   <li>实时流：通道当前存在点播流且媒体节点已出帧，直接对实时流截图；</li>
 *   <li>设备录像：向设备查询报警时刻前后的录像，命中则发起回放开流后截图；</li>
 *   <li>实时点播：以上都没有才发起实时点播开流截图。</li>
 * </ol>
 * 抓图不阻塞报警入库，报警先落库、图片后回填。
 *
 * @author ruoyi
 */
@Data
@Component
@ConfigurationProperties(prefix = "gb-alarm-snapshot", ignoreInvalidFields = true)
public class GbAlarmSnapshotProperties {

    /** 总开关，关闭后国标报警不再联动抓图 */
    private boolean enabled = true;

    /**
     * 同一设备同一通道两次抓图的最小间隔（秒）。
     * 报警风暴时只抓第一张，避免把设备和磁盘打满；0 表示不限流。
     */
    private int intervalSeconds = 3;

    /** 图片存放子目录（相对 ruoyi.profile），最终 URL 为 /profile + 该值 + 设备编号 + 文件名 */
    private String subDir = "/gb28181/alarm_snapshot/";

    /** 图片访问域名，留空则返回 /profile 开头的相对地址，由前端补接口前缀 */
    private String fileDomain;

    /** 是否查询设备录像。关闭后直接跳到实时点播，省掉一次 SIP 查询（设备录像查询通常 2~8 秒） */
    private boolean recordCheckEnabled = true;

    /** 录像查询超时（毫秒），超时按“无录像”处理继续走实时点播 */
    private int recordQueryTimeoutMs = 6000;

    /** 录像回溯窗口（秒）：从报警时刻往前找这么久内的录像 */
    private int recordLookbackSeconds = 60;

    /**
     * 回放起点相对报警时刻的后置延迟（秒）。
     * 从“报警时刻 + 该延迟”开始回放，等设备侧动作真正发生后再抓帧，避免抓到报警动作前一瞬。
     */
    private int recordDelaySeconds = 1;

    /**
     * 回放截图的取流时长（秒），从回放起点往后取这么久。
     * 只拉够截图用的一小段，不为一张图拉起整段长录像。
     */
    private int recordClipSeconds = 5;

    /** 等媒体节点出帧的超时（毫秒） */
    private int streamReadyTimeoutMs = 10000;

    /** 等媒体节点出帧的轮询间隔（毫秒） */
    private int streamReadyIntervalMs = 300;

    /** 截图请求的超时（秒），传给 ZLM 的 timeout_sec */
    private int snapTimeoutSec = 6;

    /**
     * 临时开流（回放/点播）截完图后是否停流。
     * 通道本来就有实时流时不会动它，只有为抓图新开的流才会被停掉。
     */
    private boolean stopStreamAfterSnap = true;

    /** 图片保留天数，定时清理报警快照目录；0 或负数表示不清理 */
    private int keepDays = 30;
}
