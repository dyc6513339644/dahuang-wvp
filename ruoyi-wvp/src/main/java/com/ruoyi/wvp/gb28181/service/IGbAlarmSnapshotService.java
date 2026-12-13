package com.ruoyi.wvp.gb28181.service;

import com.ruoyi.wvp.common.SnapTarget;
import com.ruoyi.wvp.gb28181.bean.DeviceAlarm;

/**
 * 国标报警联动抓图。
 * <p>
 * 与旧实现不同，图片地址在报警入库前就生成（{@link #prepareTarget}），随报警一起落库，
 * 抓图只负责把文件写到这个地址对应的位置：
 * <ul>
 *   <li>抓到图 → 文件已在正确位置，数据库不用改；</li>
 *   <li>抓不到 → 清空该地址，避免前端拿到死链。</li>
 * </ul>
 * 这样就不再需要「抓完图按设备+通道+报警时间回填」，也不会出现抓图快于入库时找不到记录。
 *
 * @author ruoyi
 */
public interface IGbAlarmSnapshotService {

    /**
     * 生成一条报警的图片落盘目标，必须在入库之前调用，URL 要随报警一起入库。
     *
     * @param alarm 待入库的国标报警
     * @return 落盘目标；返回 null 表示本条不抓图（开关关闭、缺设备编号或通道编号），
     *         调用方按无图入库即可
     */
    SnapTarget prepareTarget(DeviceAlarm alarm);

    /**
     * 提交一次报警抓图任务，立即返回。
     * <p>
     * 内部按「实时流 → 设备录像开回放流 → 实时点播开流」三级降级取图，
     * 任何一级成功即停止；全程异常吞掉，绝不影响报警主流程。
     *
     * @param alarm  已入库的国标报警
     * @param target 入库前生成的目标，抓图写到它指定的路径
     */
    void captureAsync(DeviceAlarm alarm, SnapTarget target);
}
