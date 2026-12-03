package com.geeke.queue.vo;

import lombok.Data;

/**
 * 大屏“当前叫号”展示对象（姓名按配置脱敏）。
 *
 * @author openhis
 * @version 2026-12-03
 */
@Data
public class QueueCallVO {

    private String ticketNo;
    private String patientName;
    private String calledAt;
    private Integer callCount;
}
