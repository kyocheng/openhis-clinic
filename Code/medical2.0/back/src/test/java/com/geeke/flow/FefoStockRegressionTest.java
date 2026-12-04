package com.geeke.flow;

import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.Registration;
import com.geeke.stock.entity.Drug;
import com.geeke.stock.entity.SupplierStorage;
import org.junit.Test;

import java.math.BigDecimal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

/**
 * 批次选择回归：
 * - 同一药品多批次时优先消耗近效期批次（FEFO）；
 * - 未填有效期的批次不应变成永远发不出的死库存。
 */
public class FefoStockRegressionTest extends FlowTestSupport {

    @Test
    public void nearExpiryBatchIsPreferred() throws Exception {
        Drug drug = newDrug("FEFO测试药品", new BigDecimal("4.00"), "1", "0", "30");
        SupplierStorage near = stockIn(drug.getId(), 10, daysFromNow(10));
        SupplierStorage far = stockIn(drug.getId(), 10, daysFromNow(300));
        String nearStockId = stockIdOf(near.getId());
        String farStockId = stockIdOf(far.getId());
        assertNotNull(nearStockId);
        assertNotNull(farStockId);

        Patient patient = newPatient("FEFO患者");
        Registration registration = newRegistration(patient);
        RecipelInfo info = prescribeWithDrug(registration, patient, drug.getId(), 5);

        String usedStockId = jdbcTemplate.queryForObject(
                "select storage_id from medicinal_stock_record "
                        + "where recipel_info_id=? and operation_type=2 limit 1",
                String.class, info.getId());
        assertEquals("应先消耗近效期批次", nearStockId, usedStockId);
    }

    @Test
    public void nullEndDateBatchIsUsable() throws Exception {
        Drug drug = newDrug("无有效期测试药品", new BigDecimal("4.00"), "1", "0", "30");
        stockIn(drug.getId(), 10, null);

        Patient patient = newPatient("无有效期患者");
        Registration registration = newRegistration(patient);
        prescribeWithDrug(registration, patient, drug.getId(), 5);

        BigDecimal occupy = jdbcTemplate.queryForObject(
                "select occupy_stock from medicinal_stock_control where drug_stuff_id=? and company_id=?",
                BigDecimal.class, drug.getId(), COMPANY_ID);
        assertEquals("未填有效期的批次也应可发药", 0, occupy.compareTo(new BigDecimal("5")));
    }

    private String stockIdOf(String supplierStorageId) {
        return jdbcTemplate.queryForObject(
                "select id from supplier_stock where supplier_storage_id=? limit 1",
                String.class, supplierStorageId);
    }
}
