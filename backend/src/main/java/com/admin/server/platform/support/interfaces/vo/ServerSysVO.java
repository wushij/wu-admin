package com.admin.server.platform.support.interfaces.vo;

import lombok.Data;

@Data
public class ServerSysVO {

    private String hostName;
    private String hostAddress;
    private String osName;
    private String osVersion;
    private String userDir;
    private String javaVersion;
}
