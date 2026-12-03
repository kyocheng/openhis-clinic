package com.geeke.queue.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.geeke.admin.entity.User;
import com.geeke.common.persistence.DataEntity;
import com.geeke.org.entity.ClinicOffice;

import java.util.Date;

/**
 * 叫号队列 Entity。
 *
 * <p>一个挂号在“当天进入待就诊”时对应一条排队记录；号码按
 * (company_id, doctor_id, ticket_date) 每日从 1 递增。</p>
 *
 * @author openhis
 * @version 2026-12-03
 */
public class QueueTicket extends DataEntity<QueueTicket> {

    private static final long serialVersionUID = 2026120300000000002L;

    /** 科室（挂号上的登记科室） */
    private ClinicOffice department;
    /** 医生 */
    private User doctor;
    /** 挂号id */
    private String registrationId;
    /** 排队日期 */
    private Date ticketDate;
    /** 当日该医生排队号 */
    private Integer ticketNo;
    /** 状态：0待叫 1已叫 2过号 3已就诊 4作废 */
    private String status;
    /** 最近一次叫号时间 */
    private Date callTime;
    /** 叫号次数（含重呼） */
    private Integer callCount;

    public QueueTicket() {
        super();
    }

    public QueueTicket(String id) {
        super(id);
    }

    public ClinicOffice getDepartment() {
        return department;
    }

    public void setDepartment(ClinicOffice department) {
        this.department = department;
    }

    public User getDoctor() {
        return doctor;
    }

    public void setDoctor(User doctor) {
        this.doctor = doctor;
    }

    public String getRegistrationId() {
        return registrationId;
    }

    public void setRegistrationId(String registrationId) {
        this.registrationId = registrationId;
    }

    @JsonFormat(pattern = "yyyy-MM-dd")
    public Date getTicketDate() {
        return ticketDate;
    }

    public void setTicketDate(Date ticketDate) {
        this.ticketDate = ticketDate;
    }

    public Integer getTicketNo() {
        return ticketNo;
    }

    public void setTicketNo(Integer ticketNo) {
        this.ticketNo = ticketNo;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    public Date getCallTime() {
        return callTime;
    }

    public void setCallTime(Date callTime) {
        this.callTime = callTime;
    }

    public Integer getCallCount() {
        return callCount;
    }

    public void setCallCount(Integer callCount) {
        this.callCount = callCount;
    }

    /**
     * 获取实体对应表名
     */
    @Override
    @JsonIgnore
    public String getBusTableName() {
        return "queue_ticket";
    }

    /**
     * 获取实体对应Id
     */
    @Override
    @JsonIgnore
    public String getBusTableId() {
        return "2026120300000000001";
    }

    /**
     * 获取实体表中是否存在del_flag字段
     */
    @Override
    @JsonIgnore
    public boolean getBusTableHasDelFlag() {
        return true;
    }
}
