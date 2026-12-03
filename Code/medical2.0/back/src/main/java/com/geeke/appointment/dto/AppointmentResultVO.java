package com.geeke.appointment.dto;

import lombok.Data;

/**
 * 扫码登记/预约结果。
 *
 * @author openhis
 * @version 2026-12-03
 */
@Data
public class AppointmentResultVO {

    /** 当天登记时的排队号（3 位）；未来预约为 null */
    private String ticketNo;
    /** 前面还有多少人（当天） */
    private Integer ahead;
    /** 该医生当前候诊人数（当天） */
    private Integer waiting;
    /** 是否当天登记并已排号 */
    private boolean today;
    private String date;
    private String time;
    private String departmentName;
    private String doctorName;
    private String patientName;
    /** 是否重复提交（返回已有预约/号码） */
    private boolean duplicated;
    private String notice;
}
