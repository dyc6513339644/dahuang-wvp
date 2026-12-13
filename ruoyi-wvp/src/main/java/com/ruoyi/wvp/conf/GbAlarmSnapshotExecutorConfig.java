package com.ruoyi.wvp.conf;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 国标报警联动抓图专用线程池。
 * <p>
 * 不复用 {@code taskExecutor}：抓图要等设备 INVITE、等首个关键帧、等 ZLM 出图，
 * 单次可能占用几秒到十几秒；混进通用线程池会在报警风暴时把心跳、目录订阅等任务一起堵住。
 *
 * @author ruoyi
 */
@Configuration
public class GbAlarmSnapshotExecutorConfig {

    @Bean("gbAlarmSnapshotExecutor")
    public ThreadPoolTaskExecutor gbAlarmSnapshotExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(16);
        // 队列按“一轮报警风暴里同通道只留一条”估算，满了直接丢弃，不补偿
        executor.setQueueCapacity(500);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("gb-alarm-snapshot-");
        executor.setRejectedExecutionHandler(new java.util.concurrent.ThreadPoolExecutor.DiscardPolicy());
        executor.initialize();
        return executor;
    }
}
