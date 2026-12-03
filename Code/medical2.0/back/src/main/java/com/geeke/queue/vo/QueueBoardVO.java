package com.geeke.queue.vo;

import lombok.Data;

import java.util.List;

/**
 * 大屏看板数据。
 *
 * @author openhis
 * @version 2026-12-03
 */
@Data
public class QueueBoardVO {

    private String clinicName;
    private String now;
    private boolean maskName;
    private boolean voice;
    /** 候诊区登记二维码相对地址（含机构与令牌），供大屏展示“微信扫码登记” */
    private String registerPath;
    private List<QueueRoomVO> rooms;
}
