package com.geeke.flow;

import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.Registration;
import org.junit.Test;

import java.sql.Timestamp;

import static org.junit.Assert.assertEquals;

/**
 * 挂号超时失效回归：
 * 未来预约不应因为“创建时间超过 24 小时”而被批量置为失效。
 */
public class RegistrationExpiryRegressionTest extends FlowTestSupport {

    private static final long HOUR = 60L * 60 * 1000;

    @Test
    public void futureAppointmentOlderThan24hIsNotInvalidated() {
        Registration registration = newRegistration(newPatient("未来预约患者"));
        // 两天前创建，预约在三天后
        jdbcTemplate.update("update registration set status='registrationStatus_3', "
                        + "subscribe_date=?, create_date=?, signed_date=null where id=?",
                new Timestamp(System.currentTimeMillis() + 3 * 24 * HOUR),
                new Timestamp(System.currentTimeMillis() - 2 * 24 * HOUR),
                registration.getId());

        registrationService.updateStatusByCompanyId(COMPANY_ID);

        assertEquals("registrationStatus_3", status(registration.getId()));
    }

    @Test
    public void missedAppointmentIsInvalidated() {
        Registration registration = newRegistration(newPatient("过期预约患者"));
        // 预约日期已过
        jdbcTemplate.update("update registration set status='registrationStatus_3', "
                        + "subscribe_date=?, create_date=?, signed_date=null where id=?",
                new Timestamp(System.currentTimeMillis() - 2 * 24 * HOUR),
                new Timestamp(System.currentTimeMillis() - 3 * 24 * HOUR),
                registration.getId());

        registrationService.updateStatusByCompanyId(COMPANY_ID);

        assertEquals("registrationStatus_4", status(registration.getId()));
    }

    @Test
    public void staleWaitingRegistrationIsInvalidated() {
        Registration registration = newRegistration(newPatient("超时待就诊患者"));
        jdbcTemplate.update("update registration set status='registrationStatus_0', "
                        + "create_date=?, signed_date=null where id=?",
                new Timestamp(System.currentTimeMillis() - 2 * 24 * HOUR),
                registration.getId());

        registrationService.updateStatusByCompanyId(COMPANY_ID);

        assertEquals("registrationStatus_4", status(registration.getId()));
    }

    @Test
    public void recentWaitingRegistrationIsNotInvalidated() {
        Registration registration = newRegistration(newPatient("当日待就诊患者"));
        jdbcTemplate.update("update registration set status='registrationStatus_0', "
                        + "create_date=?, signed_date=? where id=?",
                new Timestamp(System.currentTimeMillis()),
                new Timestamp(System.currentTimeMillis()),
                registration.getId());

        registrationService.updateStatusByCompanyId(COMPANY_ID);

        assertEquals("registrationStatus_0", status(registration.getId()));
    }

    private String status(String id) {
        return jdbcTemplate.queryForObject(
                "select status from registration where id = ?", String.class, id);
    }
}
