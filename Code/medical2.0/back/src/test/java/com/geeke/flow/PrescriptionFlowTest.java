package com.geeke.flow;

import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelDetail;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.ReceptionEvt;
import com.geeke.outpatient.entity.Registration;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.Date;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 流程 2：医生接诊开方。
 *
 * <p>覆盖：接诊保存病历 + 处方（主表/明细）→ 挂号转「已就诊」→ 处方与明细可回查
 * （回归：医生重新编辑时明细必须能查出来）→ 开方即预占库存。</p>
 */
public class PrescriptionFlowTest extends FlowTestSupport {

    @Test
    public void doctorPrescribesAndPrescriptionDetailsCanBeQueried() throws Exception {
        Patient patient = newPatient("开方测试患者");
        Registration registration = newRegistration(patient);
        // 先入库，保证批次库存有效（deploy.sql 内置批次已过期）
        stockIn(DRUG_ID, 100, new Date(System.currentTimeMillis() + 365L * 24 * 3600 * 1000));

        RecipelInfo info = prescribe(registration, patient, 10);

        // 挂号完成接诊
        Registration saved = registrationService.get(registration.getId());
        assertEquals("registrationStatus_1", saved.getStatus().getValue());

        // 处方主表落库且待收费
        assertNotNull(info.getId());
        assertEquals(0, info.getChargeStatus().intValue());
        assertEquals(new BigDecimal("40.00"), info.getFee());

        // 明细落库
        Integer detailCount = jdbcTemplate.queryForObject(
                "select count(*) from recipel_detail where recipel_info_id = ? and del_flag = '0'",
                Integer.class, info.getId());
        assertEquals(Integer.valueOf(1), detailCount);

        // 回查（医生重新编辑走的就是 allNewQuery）
        ReceptionEvt queried = medicalRecordService.allNewQuery(registration.getId(), null);
        assertNotNull(queried.getRecipelInfoEvtList());
        assertEquals(1, queried.getRecipelInfoEvtList().size());
        assertEquals(1, queried.getRecipelInfoEvtList().get(0).getRecipelDetailEvtList().size());
        RecipelDetail detail = queried.getRecipelInfoEvtList().get(0).getRecipelDetailEvtList().get(0);
        assertEquals(DRUG_NAME, detail.getDrugStuffId().getName());
        assertEquals(10, detail.getTotal().intValue());

        // 开具处方即预占库存
        BigDecimal occupy = jdbcTemplate.queryForObject(
                "select occupy_stock from medicinal_stock_control where drug_stuff_id = ? and company_id = ?",
                BigDecimal.class, DRUG_ID, COMPANY_ID);
        assertTrue("开具处方后应预占库存", occupy.compareTo(BigDecimal.ZERO) > 0);
    }

    @Test
    public void invalidPrescriptionReleasesStockAndMarksRegistration() throws Exception {
        Patient patient = newPatient("处方作废患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, new Date(System.currentTimeMillis() + 365L * 24 * 3600 * 1000));
        RecipelInfo info = prescribe(registration, patient, 10);

        int rows = recipelInfoService.invalid(info.getId());
        assertEquals(1, rows);

        RecipelInfo saved = recipelInfoService.get(info.getId());
        assertEquals(Integer.valueOf(-1), saved.getStatus());

        BigDecimal occupy = jdbcTemplate.queryForObject(
                "select occupy_stock from medicinal_stock_control where drug_stuff_id = ? and company_id = ?",
                BigDecimal.class, DRUG_ID, COMPANY_ID);
        assertEquals("作废后应释放预占", 0, occupy.compareTo(BigDecimal.ZERO));

        Registration after = registrationService.get(registration.getId());
        assertEquals("1", after.getRecipeStatus());
    }
}
