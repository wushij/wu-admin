package com.admin.server.platform.support.application.monitor;

import com.admin.server.platform.support.interfaces.vo.ServerInfoVO;

/**
 * 本机服务监控（JMX）
 */
public interface ServerMonitorService {

    ServerInfoVO getInfo();
}
