package com.geeke.appointment.dto;

import lombok.Data;

import java.util.List;

/**
 * H5 预约页初始化配置。
 *
 * @author openhis
 * @version 2026-12-03
 */
@Data
public class AppointmentConfigVO {

    private String clinicName;
    private String clinicAddress;
    private List<DepartmentVO> departments;
    private String minDate;
    private String maxDate;
    private String notice;

    @Data
    public static class DepartmentVO {
        private String id;
        private String name;
    }
}
