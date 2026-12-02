package com.geeke.hosdata.util;

import com.alibaba.fastjson.JSONObject;
import com.geeke.common.controller.SearchParams;
import com.geeke.common.data.Parameter;
import com.geeke.hosdata.config.HosConfigProperties;
import com.geeke.hosdata.constant.ApiUrl;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 请求院版数据封装
 */
@Component
@RequiredArgsConstructor
public class HttpUtil {

    private final HosConfigProperties hosConfigProperties ;

    private  final RestTemplate restTemplate;

    /** 院版 HIS token 的进程内缓存；换取一次后复用，重启后重新换取。 */
    private volatile String hosToken;

    private void requireEnabled() {
        if (!hosConfigProperties.isEnabled()) {
            throw new IllegalStateException("院版 HIS 同步已关闭（spring.hosconfig.enabled=false）");
        }
    }

    public  JSONObject getHosData(SearchParams params, String apiUrl){
        requireEnabled();
        Map<String, Object> data = new HashMap<>();
        Map<String, Object>  searchParams = new HashMap<>();
        Map<String, Object>  data2 = new HashMap<>();
        for (Parameter param : params.getNewParams()){
            searchParams.put(param.getColumnName(),param.getValue());
        }
        data2.put("offset",params.getOffset());
        //暂时查询全部
        data2.put("limit",params.getLimit());
        data2.put("queryParams",searchParams);
        data.put("Data",data2);
        data.put("AppId",hosConfigProperties.getAppId());
        data.put("OrganizeId", hosConfigProperties.getOrganizeId());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        // 添加 token 到请求头（进程内缓存，换取一次后复用）
        headers.set("Authorization", "Bearer " + token());
        // 创建 HttpEntity，并设置请求体和请求头
        HttpEntity<Map<String,Object>> request = new HttpEntity<>(data, headers);
        String response = restTemplate.postForObject(hosConfigProperties.getHosDataServerUrl()+apiUrl, request,String.class);
        JSONObject jsonObject = JSONObject.parseObject(response);
        return jsonObject;
    }


    /**
     * 修改出入库状态
     * @param apiUrl
     * @param crkmxId
     * @return
     */
     public  Boolean UpdateHosData(String apiUrl,String crkmxId){
         requireEnabled();
         // 构造请求JSON数据
         JSONObject requestData = new JSONObject();
         JSONObject data = new JSONObject();
         data.put("crkmxId",crkmxId);
         requestData.put("Data", data);
         requestData.put("AppId", hosConfigProperties.getAppId());
         requestData.put("OrganizeId", hosConfigProperties.getOrganizeId());

         // 构造HttpEntity对象
         // 设置请求头
         HttpHeaders headers = new HttpHeaders();
         headers.set("Authorization", "Bearer " + token());
         headers.setContentType(MediaType.APPLICATION_JSON);
         HttpEntity<String> requestEntity = new HttpEntity<>(requestData.toString(), headers);
         ResponseEntity<String> responseEntity = restTemplate.postForEntity(hosConfigProperties.getHosDataServerUrl()+apiUrl, requestEntity, String.class);
         return responseEntity.getStatusCodeValue() == 200;
     }




    /**
     * 取院版 token：优先进程内缓存，未换取过则调用院版接口换取。
     */
    private String token() {
        String cached = hosToken;
        if (cached == null) {
            synchronized (this) {
                cached = hosToken;
                if (cached == null) {
                    cached = getHosToken();
                }
            }
        }
        return cached;
    }

    public  String getHosToken(){
        requireEnabled();
        Map<String, Object> data = new HashMap<>();
        data.put("AppId",hosConfigProperties.getAppId());
        data.put("Data", "API.Manage");
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        // 创建 HttpEntity，并设置请求体和请求头
        HttpEntity<Map<String,Object>> request = new HttpEntity<>(data, headers);
        String response = restTemplate.postForObject(hosConfigProperties.getHosTokenUrl()+ApiUrl.HOS_GET_TOKEN, request,String.class);
        JSONObject jsonObject = JSONObject.parseObject(response);
        JSONObject busData = jsonObject.getJSONObject("BusData").getJSONObject("data");
        String token = busData.getString("Token");
        this.hosToken = token;
        return token;
    }


}
