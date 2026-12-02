package com.geeke.hosdata;

import com.geeke.common.controller.SearchParams;
import com.geeke.hosdata.config.HosConfigProperties;
import com.geeke.hosdata.constant.ApiUrl;
import com.geeke.hosdata.util.HttpUtil;
import org.junit.Test;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 院版 token 由 Redis 改为进程内缓存后，同一进程内只应换取一次。
 */
public class HttpUtilTokenCacheTest {

    @Test
    public void tokenIsFetchedOnlyOncePerProcess() {
        HosConfigProperties props = new HosConfigProperties();
        props.setEnabled(true);
        props.setAppId("app");
        props.setOrganizeId("org");
        props.setHosTokenUrl("http://his");
        props.setHosDataServerUrl("http://his");

        RestTemplate restTemplate = mock(RestTemplate.class);
        when(restTemplate.postForObject(eq("http://his" + ApiUrl.HOS_GET_TOKEN), any(), eq(String.class)))
                .thenReturn("{\"BusData\":{\"data\":{\"Token\":\"T1\"}}}");
        when(restTemplate.postForObject(eq("http://his" + ApiUrl.HOS_GET_MEDICINE_PAGE), any(), eq(String.class)))
                .thenReturn("{\"ok\":true}");

        HttpUtil httpUtil = new HttpUtil(props, restTemplate);
        SearchParams params = new SearchParams();
        params.setParams(Collections.emptyList());

        httpUtil.getHosData(params, ApiUrl.HOS_GET_MEDICINE_PAGE);
        httpUtil.getHosData(params, ApiUrl.HOS_GET_MEDICINE_PAGE);

        verify(restTemplate, times(1))
                .postForObject(eq("http://his" + ApiUrl.HOS_GET_TOKEN), any(), eq(String.class));
        verify(restTemplate, times(2))
                .postForObject(eq("http://his" + ApiUrl.HOS_GET_MEDICINE_PAGE), any(), eq(String.class));
    }
}
