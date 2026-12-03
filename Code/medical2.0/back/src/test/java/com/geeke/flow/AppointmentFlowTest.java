package com.geeke.flow;

import com.geeke.appointment.dto.AppointmentResultVO;
import com.geeke.appointment.dto.AppointmentSubmitDTO;
import com.geeke.appointment.service.AppointmentService;
import com.geeke.common.dao.ParamConfigDao;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.Registration;
import com.geeke.queue.dao.QueueTicketDao;
import com.geeke.queue.entity.QueueTicket;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 流程：扫码登记（当天自动排号 / 未来预约 / 重复提交）。
 */
public class AppointmentFlowTest extends FlowTestSupport {

    private static final String DEPARTMENT_ID = "2099436828135891042"; // 内科
    private static final String TOKEN = "test-appointment-token-0000000001";

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private ParamConfigDao paramConfigDao;

    @Autowired
    private QueueTicketDao queueTicketDao;

    @Before
    public void prepareToken() {
        int rows = paramConfigDao.update(COMPANY_ID, "appointmentQrToken", TOKEN, "test");
        if (rows == 0) {
            paramConfigDao.insert("9000000000000000001", COMPANY_ID,
                    "appointmentQrToken", TOKEN, "test");
        }
    }

    @Test
    public void todayRegistrationAllocatesTicketImmediately() {
        AppointmentResultVO result = appointmentService.submit(
                dto(today(), "13800000001", "张三"), "127.0.0.1");

        assertTrue(result.isToday());
        assertEquals("001", result.getTicketNo());
        assertEquals(Integer.valueOf(0), result.getAhead());
        assertFalse(result.isDuplicated());

        Registration registration = findRegistration("13800000001");
        assertNotNull(registration);
        assertEquals("registrationStatus_0", registration.getStatus().getValue());
        assertNotNull(registration.getSignedDate());

        QueueTicket ticket = queueTicketDao.getEntityByRegistrationId(registration.getId());
        assertNotNull(ticket);
        assertEquals(Integer.valueOf(1), ticket.getTicketNo());
        assertEquals("0", ticket.getStatus());
    }

    @Test
    public void secondSameDayPatientGetsNextNumber() {
        appointmentService.submit(dto(today(), "13800000002", "张三"), "127.0.0.1");
        AppointmentResultVO second = appointmentService.submit(
                dto(today(), "13800000003", "李四"), "127.0.0.1");

        assertEquals("002", second.getTicketNo());
        assertEquals(Integer.valueOf(1), second.getAhead());
        assertEquals(Integer.valueOf(2), second.getWaiting());
    }

    @Test
    public void duplicateSubmitReturnsSameTicket() {
        AppointmentResultVO first = appointmentService.submit(
                dto(today(), "13800000004", "王五"), "127.0.0.1");
        AppointmentResultVO second = appointmentService.submit(
                dto(today(), "13800000004", "王五"), "127.0.0.1");

        assertTrue(second.isDuplicated());
        assertEquals(first.getTicketNo(), second.getTicketNo());

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM registration r INNER JOIN patient p ON p.id = r.patient_id"
                        + " WHERE r.company_id = ? AND p.phone = ? AND r.doctor_id = ?"
                        + " AND r.del_flag = '0' AND DATE(r.create_date) = CURDATE()",
                Integer.class, COMPANY_ID, "13800000004", DOCTOR_ID);
        assertEquals(Integer.valueOf(1), count);
    }

    @Test
    public void futureBookingDoesNotAllocateTicket() {
        String date = LocalDate.now().plusDays(3).toString();
        AppointmentResultVO result = appointmentService.submit(
                dto(date, "13800000005", "赵六"), "127.0.0.1");

        assertFalse(result.isToday());
        assertNull(result.getTicketNo());
        assertEquals(date, result.getDate());
        assertEquals("09:00", result.getTime());

        Registration registration = findRegistration("13800000005");
        assertNotNull(registration);
        assertEquals("registrationStatus_3", registration.getStatus().getValue());
        assertNull(queueTicketDao.getEntityByRegistrationId(registration.getId()));
    }

    @Test(expected = com.geeke.config.exception.CommonJsonException.class)
    public void wrongTokenIsRejected() {
        AppointmentSubmitDTO dto = dto(today(), "13800000006", "钱七");
        dto.setT("bad-token");
        appointmentService.submit(dto, "127.0.0.1");
    }

    @Test(expected = com.geeke.config.exception.CommonJsonException.class)
    public void invalidPhoneIsRejected() {
        appointmentService.submit(dto(today(), "12345", "孙八"), "127.0.0.1");
    }

    @Test(expected = com.geeke.config.exception.CommonJsonException.class)
    public void outOfRangeDateIsRejected() {
        appointmentService.submit(dto(LocalDate.now().plusDays(90).toString(),
                "13800000007", "周九"), "127.0.0.1");
    }

    // ------------------------------------------------------------------

    private String today() {
        return LocalDate.now().toString();
    }

    private AppointmentSubmitDTO dto(String date, String phone, String name) {
        AppointmentSubmitDTO dto = new AppointmentSubmitDTO();
        dto.setC(COMPANY_ID);
        dto.setT(TOKEN);
        dto.setDepartmentId(DEPARTMENT_ID);
        dto.setDoctorId(DOCTOR_ID);
        dto.setDate(date);
        dto.setTime("09:00");
        dto.setName(name);
        dto.setGender("gender_0");
        dto.setBirthday("1990-01-01");
        dto.setPhone(phone);
        dto.setCard("");
        dto.setRemark("");
        return dto;
    }

    private Registration findRegistration(String phone) {
        List<String> ids = jdbcTemplate.queryForList(
                "SELECT r.id FROM registration r INNER JOIN patient p ON p.id = r.patient_id"
                        + " WHERE r.company_id = ? AND p.phone = ? AND r.del_flag = '0'"
                        + " ORDER BY r.id DESC LIMIT 1",
                String.class, COMPANY_ID, phone);
        return ids.isEmpty() ? null : registrationService.get(ids.get(0));
    }
}
