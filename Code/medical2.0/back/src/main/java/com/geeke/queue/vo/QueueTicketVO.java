package com.geeke.queue.vo;

import lombok.Data;

import java.util.Date;

/**
 * 叫号票（平铺视图），用于医生工作台与前台监控。
 *
 * @author openhis
 * @version 2026-12-03
 */
@Data
public class QueueTicketVO {

    private String ticketId;
    private String registrationId;
    private String companyId;
    private String doctorId;
    private String doctorName;
    private String departmentId;
    private String officeName;
    private String patientName;
    /** 展示用排队号，已补零到 3 位，如 007 */
    private String ticketNo;
    /** 0待叫 1已叫 2过号 3已就诊 4作废 */
    private String status;
    /** 挂号状态（registrationStatus_0/1） */
    private String registrationStatus;
    private Date ticketDate;
    private Date callTime;
    private Integer callCount;
    private Date signedAt;
}
