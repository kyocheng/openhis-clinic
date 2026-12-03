package com.geeke.queue.vo;

import lombok.Data;

/**
 * 医生工作台叫号条上的医生选项（含当日队列概况）。
 *
 * @author openhis
 * @version 2026-12-03
 */
@Data
public class QueueDoctorVO {

    private String doctorId;
    private String doctorName;
    /** 候诊人数 */
    private Integer waiting;
    /** 当前叫号（无则为空） */
    private String currentNo;
    /** calling / waiting / idle */
    private String state;
}
