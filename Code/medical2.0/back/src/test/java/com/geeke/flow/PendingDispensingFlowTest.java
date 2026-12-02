package com.geeke.flow;

import com.geeke.common.data.Page;
import com.geeke.outpatient.entity.PageRegistration;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.Registration;
import com.geeke.workbench.entity.VisitProgress;
import com.geeke.workbench.entity.Visitprogresspara;
import com.geeke.workbench.service.SchedulesService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 发药台与工作台：待发药列表、就诊进度。
 */
public class PendingDispensingFlowTest extends FlowTestSupport {

    @Autowired
    private SchedulesService schedulesService;

    @Test
    public void chargedUndispensedPrescriptionIsListedForDispensing() throws Exception {
        Patient patient = newPatient("待发药列表患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info);

        PageRegistration pageRegistration = new PageRegistration();
        pageRegistration.setCompanyId(COMPANY_ID);
        pageRegistration.setRecipeStatus("0");
        pageRegistration.setUpdateDate(startOfDay());
        pageRegistration.setStatus("registrationStatus_1");
        pageRegistration.setChargeStatus(1);
        pageRegistration.setDispensionStatus(0);
        pageRegistration.setColumnName("a.update_date");
        pageRegistration.setLimit(10);
        pageRegistration.setOffset(0);

        Page<Registration> page = registrationService.listPages(pageRegistration);
        assertTrue("待发药列表应有数据", page.getTotal() > 0);
        assertTrue("应包含本次收费的挂号",
                page.getRows().stream().anyMatch(r -> registration.getId().equals(r.getId())));
    }

    @Test
    public void workbenchVisitProgressListsTodayVisit() {
        Patient patient = newPatient("就诊进度患者");
        Registration registration = newRegistration(patient);

        Visitprogresspara para = new Visitprogresspara();
        para.setCompanyId(COMPANY_ID);
        para.setStatus("registrationStatus_0");
        para.setKssj(dateTime(startOfDay()));
        para.setJssj(dateTime(daysFromNow(1)));
        para.setLimit(20);
        para.setOffset(0);

        Page<VisitProgress> page = schedulesService.visitProgressPage(para);
        assertTrue("就诊进度应有数据", page.getTotal() > 0);
        assertTrue("应包含本次挂号患者",
                page.getRows().stream().anyMatch(v -> patient.getName().equals(v.getXm())));
    }
}
