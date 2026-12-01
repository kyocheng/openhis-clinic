package com.geeke.flow;

import com.geeke.common.data.Parameter;
import com.geeke.outpatient.entity.Patient;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 功能：患者档案（新增 / 修改 / 软删除 / 租户隔离）。
 */
public class PatientFlowTest extends FlowTestSupport {

    private static final String OTHER_COMPANY_ID = "2097952229740306433"; // DJ的诊所

    @Test
    public void patientCanBeCreatedUpdatedAndSoftDeleted() {
        Patient patient = newPatient("患者档案测试");
        assertNotNull(patient.getId());
        assertEquals("患者档案测试", patientService.get(patient.getId()).getName());

        patient.setName("患者档案测试-改");
        patientService.save(patient);
        assertEquals("患者档案测试-改", patientService.get(patient.getId()).getName());

        patientService.delete(patientService.get(patient.getId()));
        String delFlag = jdbcTemplate.queryForObject(
                "select del_flag from patient where id = ?", String.class, patient.getId());
        assertEquals("删除应为软删除", "1", delFlag);
    }

    @Test
    public void patientListIsIsolatedByTenant() {
        Patient patient = newPatient("租户隔离测试");

        List<Parameter> own = new ArrayList<>();
        own.add(new Parameter("company_id", "=", COMPANY_ID));
        assertTrue("本租户应能查到",
                patientService.listAll(own, "").stream().anyMatch(p -> patient.getId().equals(p.getId())));

        List<Parameter> other = new ArrayList<>();
        other.add(new Parameter("company_id", "=", OTHER_COMPANY_ID));
        assertTrue("其他租户不应查到",
                patientService.listAll(other, "").stream().noneMatch(p -> patient.getId().equals(p.getId())));
    }
}
