package com.geeke.appointment.dao;

import com.geeke.admin.entity.User;
import com.geeke.appointment.dto.AppointmentSlotVO;
import com.geeke.org.entity.ClinicOffice;
import com.geeke.org.entity.Company;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.Registration;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 扫码登记/预约查询 DAO（匿名接口只读为主）。
 *
 * @author openhis
 * @version 2026-12-03
 */
@Mapper
public interface AppointmentDao {

    @Select("SELECT id, name, full_name AS fullName, address, status,"
            + " expire_date AS expireDate, del_flag AS delFlag"
            + " FROM org_company WHERE id = #{companyId} LIMIT 1")
    Company getCompany(@Param("companyId") String companyId);

    @Select("SELECT id, name, code FROM clinic_office"
            + " WHERE company_id = #{companyId} AND del_flag = '0' AND is_locked = '0'"
            + " ORDER BY sort, id")
    List<ClinicOffice> listDepartments(@Param("companyId") String companyId);

    @Select("SELECT u.id AS id, u.name AS name, o.name AS office"
            + " FROM sys_user u"
            + " INNER JOIN sys_user_ext e ON e.user_id = u.id AND e.del_flag = '0' AND e.company_id = u.company_id"
            + " LEFT JOIN clinic_office o ON o.name = e.office AND o.company_id = e.company_id AND o.del_flag = '0'"
            + " WHERE u.company_id = #{companyId} AND u.del_flag = '0' AND u.is_locked = 0 AND u.is_wxuser = '0'"
            + "   AND e.job_type = '医生'"
            + "   AND (#{departmentId} IS NULL OR o.id = #{departmentId})"
            + " ORDER BY u.name")
    List<User> listDoctors(@Param("companyId") String companyId,
                           @Param("departmentId") String departmentId);

    @Select("SELECT name AS name, begintime AS time, endtime AS endTime"
            + " FROM scheduling_time"
            + " WHERE company_id = #{companyId} AND del_flag = '0' AND is_locked = '0'"
            + " ORDER BY begintime")
    List<AppointmentSlotVO> listSchedulingTimes(@Param("companyId") String companyId);

    @Select("SELECT COUNT(*) FROM scheduling_data"
            + " WHERE company_id = #{companyId} AND userid = #{doctorId}"
            + "   AND schedulingtime = #{date} AND del_flag = '0' AND is_locked = '0'")
    int countScheduled(@Param("companyId") String companyId,
                       @Param("doctorId") String doctorId,
                       @Param("date") String date);

    @Select("SELECT id, name, phone FROM patient"
            + " WHERE company_id = #{companyId} AND phone = #{phone} AND del_flag = '0'"
            + " ORDER BY update_date DESC LIMIT 1")
    Patient findPatientByPhone(@Param("companyId") String companyId,
                               @Param("phone") String phone);

    @Select("SELECT COUNT(*) FROM registration r"
            + " INNER JOIN patient p ON p.id = r.patient_id"
            + " WHERE r.company_id = #{companyId} AND p.phone = #{phone}"
            + "   AND r.del_flag = '0' AND DATE(r.create_date) = CURDATE()"
            + "   AND r.status != 'registrationStatus_2'")
    int countTodayByPhone(@Param("companyId") String companyId,
                          @Param("phone") String phone);

    @Select("SELECT r.id AS id, r.subscribe_date AS subscribeDate"
            + " FROM registration r"
            + " WHERE r.company_id = #{companyId} AND r.patient_id = #{patientId}"
            + "   AND r.doctor_id = #{doctorId} AND r.del_flag = '0'"
            + "   AND r.status IN ('registrationStatus_0', 'registrationStatus_1')"
            + "   AND DATE(r.create_date) = CURDATE()"
            + " ORDER BY r.id DESC LIMIT 1")
    Registration findDuplicateToday(@Param("companyId") String companyId,
                                    @Param("patientId") String patientId,
                                    @Param("doctorId") String doctorId);

    @Select("SELECT r.id AS id, r.subscribe_date AS subscribeDate"
            + " FROM registration r"
            + " WHERE r.company_id = #{companyId} AND r.patient_id = #{patientId}"
            + "   AND r.doctor_id = #{doctorId} AND r.del_flag = '0'"
            + "   AND r.status = 'registrationStatus_3'"
            + "   AND DATE(r.subscribe_date) = #{date}"
            + " ORDER BY r.id DESC LIMIT 1")
    Registration findDuplicateFuture(@Param("companyId") String companyId,
                                     @Param("patientId") String patientId,
                                     @Param("doctorId") String doctorId,
                                     @Param("date") String date);
}
