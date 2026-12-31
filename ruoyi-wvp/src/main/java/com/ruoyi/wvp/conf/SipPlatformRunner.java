package com.ruoyi.wvp.conf;

import com.ruoyi.wvp.gb28181.bean.Platform;
import com.ruoyi.wvp.gb28181.bean.PlatformCatch;
import com.ruoyi.wvp.gb28181.service.IPlatformService;
import com.ruoyi.wvp.gb28181.transmit.cmd.ISIPCommanderForPlatform;
import com.ruoyi.wvp.storager.IRedisCatchStorage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 系统启动时注销上级平台残留注册，启动后由定时丢失检测自动重新注册
 * @author lin
 */
@Slf4j
@Component
@Order(value=13)
public class SipPlatformRunner implements CommandLineRunner {

    @Autowired
    private IRedisCatchStorage redisCatchStorage;

    @Autowired
    private IPlatformService platformService;

    @Autowired
    private ISIPCommanderForPlatform sipCommanderForPlatform;

    @Override
    public void run(String... args) throws Exception {
        // 获取所有启用的平台
        List<Platform> parentPlatforms = platformService.queryEnablePlatformList();

        for (Platform platform : parentPlatforms) {

            PlatformCatch platformCatchOld = redisCatchStorage.queryPlatformCatchInfo(platform.getServerGBId());

            // 更新缓存
            PlatformCatch platformCatch = new PlatformCatch();
            platformCatch.setPlatform(platform);
            platformCatch.setId(platform.getServerGBId());
            redisCatchStorage.updatePlatformCatchInfo(platformCatch);

            // 启动时默认离线，同时清理上次运行残留的注册/心跳任务
            platformService.offline(platform, true);

            if (platformCatchOld != null && platformCatchOld.getSipTransactionInfo() != null) {
                // 注销旧的注册会话，注销后由 statusLostCheck 定时检测并重新注册
                try {
                    log.info("[平台主动注销] {}({})", platform.getName(), platform.getServerGBId());
                    sipCommanderForPlatform.unregister(platform, platformCatchOld.getSipTransactionInfo(), null, (eventResult) -> {
                        log.info("[国标级联] 启动注销成功， 平台：{}", platform.getServerGBId());
                    });
                } catch (Exception e) {
                    log.error("[命令发送失败] 国标级联 注销: {}", e.getMessage());
                }
            }
        }
        // 启动后立即检测一次，启用但未注册的平台立即发起注册
        platformService.statusLostCheck();
    }
}
