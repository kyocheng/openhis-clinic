package com.geeke.flow;

import com.geeke.common.data.Page;
import com.geeke.config.exception.CommonJsonException;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.Registration;
import com.geeke.toll.entity.OutpatientLog;
import com.geeke.toll.entity.OutpatientLogRc;
import com.geeke.toll.service.OutpatientLogService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/**
 * 门诊日志租户与分页回归：
 * - 不能按客户端传入的 companyId 读/改他店日志；
 * - total 必须是总数，不能等于当前页条数。
 */
public class OutpatientLogTenantRegressionTest extends FlowTestSupport {

    @Autowired
    private OutpatientLogService outpatientLogService;

    @Test
    public void listIgnoresClientCompanyId() throws Exception {
        Patient patient = newPatient("日志租户患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        prescribe(registration, patient, 10);
        String otherCompanyId = jdbcTemplate.queryForObject(
                "select id from org_company where del_flag='0' and id <> ? limit 1",
                String.class, COMPANY_ID);

        OutpatientLogRc rc = new OutpatientLogRc();
        rc.setCompanyId(otherCompanyId);
        rc.setPatientName(patient.getName());
        rc.setLimit(10);
        rc.setOffset(0);

        Page<OutpatientLog> page = outpatientLogService.listLog(rc);
        assertEquals(1L, page.getTotal());
        assertEquals(1, page.getRows().size());
    }

    @Test
    public void totalIsNotPageSize() throws Exception {
        Patient patient = newPatient("日志分页患者");
        stockIn(DRUG_ID, 100, daysFromNow(365));
        Registration first = newRegistration(patient);
        prescribe(first, patient, 10);
        Registration second = newRegistration(patient);
        prescribe(second, patient, 10);

        OutpatientLogRc rc = new OutpatientLogRc();
        rc.setPatientName(patient.getName());
        rc.setLimit(1);
        rc.setOffset(0);

        Page<OutpatientLog> page = outpatientLogService.listLog(rc);
        assertEquals("总数应为 2，而不是当前页 1 条", 2L, page.getTotal());
        assertEquals(1, page.getRows().size());
    }

    @Test
    public void getLogsRejectsOtherTenant() throws Exception {
        Patient patient = newPatient("日志越权读取患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        prescribe(registration, patient, 10);
        String otherCompanyId = jdbcTemplate.queryForObject(
                "select id from org_company where del_flag='0' and id <> ? limit 1",
                String.class, COMPANY_ID);

        bindSession(DOCTOR_ID, otherCompanyId);
        try {
            outpatientLogService.getLogs(registration.getId());
            fail("不应读取其他诊所的门诊日志");
        } catch (CommonJsonException expected) {
            // expected
        }
    }

    @Test
    public void updateRejectsOtherTenant() throws Exception {
        Patient patient = newPatient("日志越权修改患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        prescribe(registration, patient, 10);
        String otherCompanyId = jdbcTemplate.queryForObject(
                "select id from org_company where del_flag='0' and id <> ? limit 1",
                String.class, COMPANY_ID);

        OutpatientLog log = new OutpatientLog();
        log.setId(registration.getId());
        log.setPatientName("被篡改姓名");
        log.setVisitDate(new java.util.Date());

        bindSession(DOCTOR_ID, otherCompanyId);
        try {
            outpatientLogService.updateLog(log);
            fail("不应修改其他诊所的门诊日志");
        } catch (CommonJsonException expected) {
            // expected
        }

        String name = jdbcTemplate.queryForObject(
                "select name from patient where id = ?", String.class, patient.getId());
        org.junit.Assert.assertNotEquals("被篡改姓名", name);
    }
}
