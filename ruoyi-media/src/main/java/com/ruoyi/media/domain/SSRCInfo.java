package com.ruoyi.media.domain;

import lombok.Data;

@Data
public class SSRCInfo {

    private int port;
    private String ssrc;
    private String app;
    private String Stream;
    private String timeOutTaskKey;
    /** ssrc 由调用方自管理（ISUP 自生成、下级平台自定义），关闭时不得归还本平台 ssrc 池 */
    private boolean presetSsrc;

    public SSRCInfo(int port, String ssrc, String app, String stream, String timeOutTaskKey) {
        this.port = port;
        this.ssrc = ssrc;
        this.app = app;
        this.Stream = stream;
        this.timeOutTaskKey = timeOutTaskKey;
    }
}
