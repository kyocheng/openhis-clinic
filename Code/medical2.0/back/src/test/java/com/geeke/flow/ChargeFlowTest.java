package com.geeke.flow;

import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.RecipelInfoEvt;
import com.geeke.outpatient.entity.ReceptionEvt;
import com.geeke.outpatient.entity.Registration;
import com.geeke.outpatient.service.RecipelInfoService;
import com.geeke.toll.entity.TollEvt;
import com.geeke.toll.entity.TollInfo;
import com.geeke.toll.service.TollInfoService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Date;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 流程 4：收费发药（收费环节）。
 *
 * <p>覆盖：已开处方 → 收费单（toll_info）→ 处方状态（已收费）→ 挂号收费状态。</p>
 */
public class ChargeFlowTest extends FlowTestSupport {

    @Autowired
    private TollInfoService tollInfoService;

    @Autowired
    private RecipelInfoService recipelInfoService;

    @Test
    public void cashierChargesPrescription() throws Exception {
        Patient patient = newPatient("收费测试患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, new Date(System.currentTimeMillis() + 365L * 24 * 3600 * 1000));

        RecipelInfo info = prescribe(registration, patient, 10);

        charge(registration, patient, info);

        // 处方已收费
        RecipelInfo charged = recipelInfoService.get(info.getId());
        assertEquals(Integer.valueOf(1), charged.getChargeStatus());
        assertEquals("1", charged.getIsPay());

        // 收费单落库（应收 = 处方金额）
        Integer tollCount = jdbcTemplate.queryForObject(
                "select count(*) from toll_info where recipel_id = ? and amount_status = 'amountStatus_1'",
                Integer.class, info.getId());
        assertTrue("应生成收费单", tollCount != null && tollCount >= 1);
        BigDecimal receivable = jdbcTemplate.queryForObject(
                "select amount_receivable from toll_info where recipel_id = ? and amount_status = 'amountStatus_1' limit 1",
                BigDecimal.class, info.getId());
        assertEquals(0, receivable.compareTo(new BigDecimal("40.00")));

        // 收费后挂号单记录收费时间（单处方收费不强制整单状态）
        Registration afterCharge = registrationService.get(registration.getId());
        assertNotNull("收费后应记录收费时间", afterCharge.getChargeDate());

        // 明细实收金额已按折扣回写
        BigDecimal actual = jdbcTemplate.queryForObject(
                "select actual_payment from recipel_detail where recipel_info_id = ?",
                BigDecimal.class, info.getId());
        assertEquals(0, actual.compareTo(new BigDecimal("40.00")));
    }
}
