package com.geeke.queue.vo;

import lombok.Data;

import java.util.List;

/**
 * 医生工作台叫号数据。
 *
 * @author openhis
 * @version 2026-12-03
 */
@Data
public class QueueMineVO {

    /** 当前选中的医生（管理员/前台进入工作台时会自动选一个有队列的医生） */
    private String doctorId;
    private String doctorName;
    /** 当前登录人是否医生（医生只能叫自己的队列；管理员可选任意医生） */
    private boolean currentUserIsDoctor;
    /** 本机构医生及其队列概况（用于工作台切换医生） */
    private List<QueueDoctorVO> doctors;

    /** 当前叫号（可空） */
    private QueueTicketVO current;

    /** 今日排队票（医生本人） */
    private List<QueueTicketVO> tickets;

    /** 候诊号码（最多 5 个） */
    private List<String> waitingNos;

    /** 候诊人数 */
    private Integer waiting;

    /** 叫号结果：true 表示本次叫号已无候诊患者，大屏应清空 */
    private Boolean empty;
}
