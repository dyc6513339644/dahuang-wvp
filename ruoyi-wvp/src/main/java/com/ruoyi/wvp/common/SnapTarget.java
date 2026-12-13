package com.ruoyi.wvp.common;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.io.Serializable;

/**
 * 报警联动抓图的落盘目标（国标 / ISUP 共用）。
 * <p>
 * 路径在报警入库之前就确定，URL 随报警一起入库，抓图只负责把文件写到这个位置。
 * 这样就不再依赖「抓图完成后再按设备+通道+时间回填」，抓图比入库快也不会丢图。
 * <p>
 * 抓图最终失败时，调用方按 {@link #getUrl()} 把库里那条记录的 image_url 清空，
 * 避免前端拿到一个指向空文件的死链。
 *
 * @author ruoyi
 */
@Getter
@AllArgsConstructor
public class SnapTarget implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 物理目录，如 D:/ruoyi/uploadPath/gb28181/alarm_snapshot/34020000001110000001 */
    private final String absoluteDir;

    /** 文件名，含扩展名 */
    private final String fileName;

    /** 对外访问地址，落库到 wvp_alarms.image_url，如 /profile/gb28181/alarm_snapshot/xxx/xxx.jpg */
    private final String url;
}
