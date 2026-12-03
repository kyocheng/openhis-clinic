package com.geeke.appointment.dto;

import lombok.Data;

/**
 * 预约时段。
 *
 * @author openhis
 * @version 2026-12-03
 */
@Data
public class AppointmentSlotVO {

    /** 时段名称，如“上午”或“08:00-08:30” */
    private String name;
    /** 开始时间 HH:mm */
    private String time;
    /** 结束时间 HH:mm */
    private String endTime;
}
