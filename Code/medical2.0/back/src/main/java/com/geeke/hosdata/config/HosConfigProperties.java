package com.geeke.hosdata.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "spring.hosconfig")
public class HosConfigProperties {
    /** 院版 HIS 同步开关；默认关闭，关闭后不会发起任何外部请求 */
    private boolean enabled = false;
    private String hosDataServerUrl;
    private String hosTokenUrl;
    private String AppId;
    private String OrganizeId;

}
