package com.geeke.queue.vo;

import lombok.Data;

import java.util.List;

/**
 * 大屏上的一个诊室。
 *
 * @author openhis
 * @version 2026-12-03
 */
@Data
public class QueueRoomVO {

    private String doctorId;
    private String doctorName;
    private String officeName;

    /**
     * 诊室状态：
     * calling - 正在叫号（current 非空）；
     * waiting - 暂无叫号但有人候诊；
     * idle    - 当前无人、候诊也为空（叫号无人后同步大屏）。
     */
    private String state;

    /** 当前叫号（可空） */
    private QueueCallVO current;

    /** 候诊人数 */
    private Integer waiting;

    /** 候诊号码（最多 5 个），用于大屏展示“排号信息” */
    private List<String> waitingNos;

    /** 最近叫号（不含当前号） */
    private List<QueueCallVO> recent;
}
