package com.geeke.flow;

import com.geeke.cure.controller.CureManagementController;
import com.geeke.cure.entity.CureManagement;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelDetail;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.Registration;
import com.geeke.treatment.entity.CostItem;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.Date;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 诊疗执行、检验检查申请、输液执行。
 */
public class ClinicalExecutionFlowTest extends FlowTestSupport {

    @Autowired
    private CureManagementController cureManagementController;

    @Test
    public void treatmentExecutionCompletesDetailAndPrescription() throws Exception {
        Patient patient = newPatient("治疗执行患者");
        Registration registration = newRegistration(patient);
        CostItem costItem = newCostItem("理疗项目-" + System.nanoTime(),
                "treatmentItemType_2", new BigDecimal("20.00"));
        RecipelInfo info = prescribeTreatment(registration, patient, costItem, 2, "诊疗项目1");
        charge(registration, patient, info);

        String detailId = jdbcTemplate.queryForObject(
                "select id from recipel_detail where recipel_info_id = ? and del_flag = '0' limit 1",
                String.class, info.getId());

        CureManagement cure = new CureManagement();
        cure.setCompany(companyService.get(COMPANY_ID));
        cure.setExecutions(2);
        cure.setExecuteDate(new Date());
        cure.setRecipelInfoId(info.getId());
        cure.setDelType("0");
        RecipelDetail detailRef = new RecipelDetail();
        detailRef.setId(detailId);
        detailRef.setStuffType("3");
        detailRef.setExecutions(new BigDecimal("2"));
        detailRef.setInfuseType(0);
        RecipelInfo infoRef = new RecipelInfo();
        infoRef.setId(info.getId());
        detailRef.setRecipelInfo(infoRef);
        cure.setRecipelDetail(detailRef);

        cureManagementController.save(cure);

        BigDecimal executions = jdbcTemplate.queryForObject(
                "select executions from recipel_detail where id = ?", BigDecimal.class, detailId);
        assertEquals(0, executions.compareTo(new BigDecimal("2")));
        Integer cureType = jdbcTemplate.queryForObject(
                "select cure_type from recipel_info where id = ?", Integer.class, info.getId());
        assertEquals(Integer.valueOf(1), cureType);
        Date treatmentDate = jdbcTemplate.queryForObject(
                "select treatment_date from registration where id = ?", Date.class, registration.getId());
        assertNotNull("治疗完成应回写挂号治疗时间", treatmentDate);
        Integer cureRows = jdbcTemplate.queryForObject(
                "select count(*) from cure where recipel_detail_id = ?", Integer.class, detailId);
        assertEquals(Integer.valueOf(1), cureRows);
    }

    @Test
    public void labItemChargeCreatesInspectionCheck() throws Exception {
        Patient patient = newPatient("检验申请患者");
        Registration registration = newRegistration(patient);
        CostItem costItem = newCostItem("检验项目-" + System.nanoTime(),
                "treatmentItemType_0", new BigDecimal("30.00"));
        RecipelInfo info = prescribeTreatment(registration, patient, costItem, 1, "诊疗-检验项目");
        charge(registration, patient, info);

        Integer checks = jdbcTemplate.queryForObject(
                "select count(*) from inspection_check where recipel_info_id = ? and type = 0 and status = 0",
                Integer.class, info.getId());
        assertTrue("收费后应生成检验申请", checks != null && checks >= 1);
        Integer infos = jdbcTemplate.queryForObject(
                "select count(*) from inspection_check_info where inspection_check_id in " +
                        "(select id from inspection_check where recipel_info_id = ?)",
                Integer.class, info.getId());
        assertTrue("应生成检验申请明细", infos != null && infos >= 1);
    }

    @Test
    public void infusionExecutionUpdatesDetailAndCureRecord() throws Exception {
        Patient patient = newPatient("输液执行患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info);

        String detailId = jdbcTemplate.queryForObject(
                "select id from recipel_detail where recipel_info_id = ? and del_flag = '0' limit 1",
                String.class, info.getId());
        jdbcTemplate.update("update recipel_detail set stuff_type = '2', infuse_group = 1 where id = ?", detailId);

        CureManagement cure = new CureManagement();
        cure.setCompany(companyService.get(COMPANY_ID));
        cure.setExecutions(1);
        cure.setExecuteDate(new Date());
        cure.setRecipelInfoId(info.getId());
        cure.setInfuseGroup(1);
        cure.setDelType("0");
        RecipelDetail detailRef = new RecipelDetail();
        detailRef.setId(detailId);
        detailRef.setStuffType("2");
        detailRef.setExecutions(new BigDecimal("1"));
        detailRef.setInfuseType(1);
        RecipelInfo infoRef = new RecipelInfo();
        infoRef.setId(info.getId());
        detailRef.setRecipelInfo(infoRef);
        cure.setRecipelDetail(detailRef);

        cureManagementController.save(cure);

        Integer infuseType = jdbcTemplate.queryForObject(
                "select infuse_type from recipel_detail where id = ?", Integer.class, detailId);
        assertEquals(Integer.valueOf(1), infuseType);
        BigDecimal executions = jdbcTemplate.queryForObject(
                "select executions from recipel_detail where id = ?", BigDecimal.class, detailId);
        assertEquals(0, executions.compareTo(BigDecimal.ONE));
        Integer cureRows = jdbcTemplate.queryForObject(
                "select count(*) from cure where recipel_detail_id = ?", Integer.class, detailId);
        assertEquals(Integer.valueOf(1), cureRows);
    }
}
