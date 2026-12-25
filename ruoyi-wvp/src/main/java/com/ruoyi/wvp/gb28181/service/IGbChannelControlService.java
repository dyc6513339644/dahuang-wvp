package com.ruoyi.wvp.gb28181.service;

import com.ruoyi.wvp.gb28181.bean.CommonGBChannel;
import com.ruoyi.wvp.gb28181.bean.IFrontEndControlCode;
import com.ruoyi.wvp.service.bean.ErrorCallback;

public interface IGbChannelControlService {


    void ptz(CommonGBChannel channel, IFrontEndControlCode frontEndControlCode, ErrorCallback<String> callback);
    void fi(CommonGBChannel channel, IFrontEndControlCode frontEndControlCode, ErrorCallback<String> callback);
    void preset(CommonGBChannel channel, IFrontEndControlCode frontEndControlCode, ErrorCallback<String> callback);
    void tour(CommonGBChannel channel, IFrontEndControlCode frontEndControlCode, ErrorCallback<String> callback);
    void scan(CommonGBChannel channel, IFrontEndControlCode frontEndControlCode, ErrorCallback<String> callback);
    void auxiliary(CommonGBChannel channel, IFrontEndControlCode frontEndControlCode, ErrorCallback<String> callback);
}
