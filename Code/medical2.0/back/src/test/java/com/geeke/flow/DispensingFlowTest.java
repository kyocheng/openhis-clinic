package com.geeke.flow;

import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.Registration;
import com.geeke.stock.entity.DispensingEvt;
import com.geeke.stock.service.SupplierStockService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Date;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 流程 5：出库（发药）与消耗、退药。
 *
 * <p>覆盖：收费后发药 → 占用转已用（消耗）+ 发药明细 → 退药（已用回退、待退费库存）。
 * 对应「药品出库 / 消耗」链路。</p>
 */
public class DispensingFlowTest extends FlowTestSupport {

    @Autowired
    private SupplierStockService supplierStockService;

    @Test
    public void dispenseConsumesStockAndReturnRestoresIt() throws Exception {
        Patient patient = newPatient("发药测试患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, new Date(System.currentTimeMillis() + 365L * 24 * 3600 * 1000));

        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info);

        // 发药（出库，占用转已用）
        supplierStockService.updateStock(dispensingEvt(registration, info, "0", "1"));

        RecipelInfo dispensed = recipelInfoService.get(info.getId());
        assertEquals("1", dispensed.getIsDispension());
        assertEquals(Integer.valueOf(1), dispensed.getDispensionStatus());

        Integer dispensingRows = jdbcTemplate.queryForObject(
                "select count(*) from dispensing where recipel_info_id = ? and del_flag = '0'",
                Integer.class, info.getId());
        assertEquals(Integer.valueOf(1), dispensingRows);

        assertStock("used_stock", new BigDecimal("10"));
        assertStock("occupy_stock", BigDecimal.ZERO);
        assertEquals(Integer.valueOf(1), stockRecordCount(3));

        // 退药：已用回退为「待退费库存」
        supplierStockService.updateStock(dispensingEvt(registration, info, "1", "2"));

        RecipelInfo returned = recipelInfoService.get(info.getId());
        assertEquals("2", returned.getIsDispension());
        assertEquals(Integer.valueOf(-1), returned.getDispensionStatus());

        assertStock("used_stock", BigDecimal.ZERO);
        assertStock("return_todo_fee_stock", new BigDecimal("10"));
        assertEquals(Integer.valueOf(1), stockRecordCount(4));

        Integer activeDispensing = jdbcTemplate.queryForObject(
                "select count(*) from dispensing where recipel_info_id = ? and del_flag = '0'",
                Integer.class, info.getId());
        assertEquals("退药后发药明细应作废", Integer.valueOf(0), activeDispensing);
    }

    private DispensingEvt dispensingEvt(Registration registration, RecipelInfo info,
                                        String type, String status) {
        DispensingEvt evt = new DispensingEvt();
        evt.setRegistrationId(registration.getId());
        evt.setRecipelInfoIdList(Collections.singletonList(info.getId()));
        evt.setDispensingType(type);
        evt.setDispensingStatus(status);
        return evt;
    }

    private void assertStock(String column, BigDecimal expected) {
        BigDecimal actual = jdbcTemplate.queryForObject(
                "select " + column + " from medicinal_stock_control where drug_stuff_id = ? and company_id = ?",
                BigDecimal.class, DRUG_ID, COMPANY_ID);
        assertEquals(column + " 不符合预期", 0, actual.compareTo(expected));
    }

    private Integer stockRecordCount(int operationType) {
        return jdbcTemplate.queryForObject(
                "select count(*) from medicinal_stock_record where drug_stuff_id = ? and operation_type = ?",
                Integer.class, DRUG_ID, operationType);
    }
}
