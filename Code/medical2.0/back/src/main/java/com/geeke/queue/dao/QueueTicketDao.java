package com.geeke.queue.dao;

import com.geeke.outpatient.entity.Registration;
import com.geeke.queue.entity.QueueTicket;
import com.geeke.queue.vo.QueueTicketVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

/**
 * 叫号队列 DAO。
 *
 * @author openhis
 * @version 2026-12-03
 */
@Mapper
public interface QueueTicketDao {

    QueueTicket getEntity(@Param("id") String id);

    QueueTicket getEntityByRegistrationId(@Param("registrationId") String registrationId);

    QueueTicketVO getVOById(@Param("id") String id);

    /** 当天全部有效票（挂号状态 0/1），按医生、号码排序 */
    List<QueueTicketVO> listByDate(@Param("companyId") String companyId,
                                   @Param("date") String date);

    /** 当前叫号（status=1），加行锁 */
    QueueTicketVO currentForUpdate(@Param("companyId") String companyId,
                                   @Param("doctorId") String doctorId,
                                   @Param("date") String date);

    /** 最小候诊号（status=0 且挂号待就诊），加行锁 */
    QueueTicketVO firstWaitingForUpdate(@Param("companyId") String companyId,
                                        @Param("doctorId") String doctorId,
                                        @Param("date") String date);

    Integer maxNo(@Param("companyId") String companyId,
                  @Param("doctorId") String doctorId,
                  @Param("date") String date);

    int insert(QueueTicket ticket);

    int callTicket(@Param("id") String id,
                   @Param("callTime") Date callTime,
                   @Param("operator") String operator);

    int recallTicket(@Param("id") String id,
                     @Param("callTime") Date callTime,
                     @Param("operator") String operator);

    int finishTicket(@Param("id") String id,
                     @Param("operator") String operator,
                     @Param("now") Date now);

    int finishCurrent(@Param("companyId") String companyId,
                      @Param("doctorId") String doctorId,
                      @Param("date") String date,
                      @Param("operator") String operator,
                      @Param("now") Date now);

    int passTicket(@Param("id") String id,
                   @Param("operator") String operator,
                   @Param("now") Date now);

    /** 当天进入待就诊但还没有票的挂号 */
    List<Registration> listQueueCandidates(@Param("companyId") String companyId,
                                           @Param("date") String date);

    int countAhead(@Param("companyId") String companyId,
                   @Param("doctorId") String doctorId,
                   @Param("date") String date,
                   @Param("ticketNo") Integer ticketNo);

    int countWaiting(@Param("companyId") String companyId,
                     @Param("doctorId") String doctorId,
                     @Param("date") String date);
}
