package com.geeke.appointment.dto;

import lombok.Data;

/**
 * 扫码登记/预约提交参数（匿名接口）。
 *
 * @author openhis
 * @version 2026-12-03
 */
@Data
public class AppointmentSubmitDTO {

    /** 机构 id */
    private String c;
    /** 预约二维码令牌 */
    private String t;
    private String departmentId;
    private String doctorId;
    /** yyyy-MM-dd */
    private String date;
    /** HH:mm，当天登记可为空 */
    private String time;
    private String name;
    /** gender_0 男 / gender_1 女 */
    private String gender;
    /** yyyy-MM-dd */
    private String birthday;
    private String phone;
    /** 身份证号（选填） */
    private String card;
    private String remark;
}
