package com.geeke.flow;

import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.Registration;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

/**
 * 流程 1：患者登记。
 *
 * <p>覆盖：新建患者 + 挂号（待就诊）→ 接诊完成（已就诊）。</p>
 */
public class RegistrationFlowTest extends FlowTestSupport {

    @Test
    public void registrationIsCreatedInPendingStatus() {
        Patient patient = newPatient("登记测试患者");
        Registration registration = newRegistration(patient);

        assertNotNull(registration.getId());
        Registration saved = registrationService.get(registration.getId());
        assertEquals("registrationStatus_0", saved.getStatus().getValue());
        assertEquals(COMPANY_ID, saved.getCompany().getId());
        assertEquals(patient.getId(), saved.getPatientId().getId());
    }

    @Test
    public void finishVisitMovesRegistrationToVisited() {
        Patient patient = newPatient("接诊测试患者");
        Registration registration = newRegistration(patient);

        int rows = registrationService.updateStatus(
                registration.getId(), "registrationStatus_1", null, DOCTOR_ID);
        assertEquals(1, rows);

        Registration saved = registrationService.get(registration.getId());
        assertEquals("registrationStatus_1", saved.getStatus().getValue());
    }
}
