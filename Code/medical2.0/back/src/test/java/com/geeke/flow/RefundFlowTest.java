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
 * 流程 6：退费（未发药直接退费、退药后退费）。
 *
 * <p>覆盖：收费 → 退费（释放预占库存）→ 收费/发药/退药 → 退费（恢复可用库存）。</p>
 */
public class RefundFlowTest extends FlowTestSupport {

    @Autowired
    private SupplierStockService supplierStockService;

    @Test
    public void refundBeforeDispensingReleasesOccupiedStock() throws Exception {
        Patient patient = newPatient("退费测试患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, new Date(System.currentTimeMillis() + 365L * 24 * 3600 * 1000));

        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info);
        assertEquals("收费后应预占 10", 0, stock("occupy_stock").compareTo(new BigDecimal("10")));

        refund(registration, patient, info);

        RecipelInfo refunded = recipelInfoService.get(info.getId());
        assertEquals(Integer.valueOf(-1), refunded.getChargeStatus());
        assertEquals("2", refunded.getIsPay());

        // 退费单（return_type=1）
        Integer refundRows = jdbcTemplate.queryForObject(
                "select count(*) from toll_info where recipel_id = ? and return_type = 1",
                Integer.class, info.getId());
        assertTrue("应生成退费单", refundRows != null && refundRows >= 1);

        // 预占释放，可用库存恢复
        assertEquals("退费后不应再预占", 0, stock("occupy_stock").compareTo(BigDecimal.ZERO));
        assertEquals("退费后可用库存应恢复", 0, stock("surplus_stock").compareTo(new BigDecimal("155")));
        assertEquals("预占流水应清除", Integer.valueOf(0), recordCount(2));
    }

    @Test
    public void refundAfterReturnRestoresSurplus() throws Exception {
        Patient patient = newPatient("退药后退费测试患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, new Date(System.currentTimeMillis() + 365L * 24 * 3600 * 1000));

        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info);

        // 发药
        supplierStockService.updateStock(dispensingEvt(registration, info, "0", "1"));
        // 退药
        supplierStockService.updateStock(dispensingEvt(registration, info, "1", "2"));
        assertEquals("退药后应为待退费库存", 0, stock("return_todo_fee_stock").compareTo(new BigDecimal("10")));

        // 退费（处方已退药，应走 goBackFee 恢复可用库存）
        refund(registration, patient, info);

        RecipelInfo refunded = recipelInfoService.get(info.getId());
        assertEquals(Integer.valueOf(-1), refunded.getChargeStatus());

        assertEquals("退费后待退费库存应清零", 0, stock("return_todo_fee_stock").compareTo(BigDecimal.ZERO));
        assertEquals("退费后可用库存应恢复", 0, stock("surplus_stock").compareTo(new BigDecimal("155")));
        assertEquals("已用库存应清零", 0, stock("used_stock").compareTo(BigDecimal.ZERO));
        assertEquals("退药流水应清除", Integer.valueOf(0), recordCount(4));
    }

    @Test
    public void refundAfterReturnToleratesNullTodoStock() throws Exception {
        Patient patient = newPatient("退药退费空值患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, new Date(System.currentTimeMillis() + 365L * 24 * 3600 * 1000));

        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info);
        supplierStockService.updateStock(dispensingEvt(registration, info, "0", "1"));
        supplierStockService.updateStock(dispensingEvt(registration, info, "1", "2"));

        jdbcTemplate.update("update medicinal_storage_control set return_todo_fee_stock=null "
                + "where drug_stuff_id=? and company_id=?", DRUG_ID, COMPANY_ID);
        jdbcTemplate.update("update medicinal_stock_control set return_todo_fee_stock=null "
                + "where drug_stuff_id=? and company_id=?", DRUG_ID, COMPANY_ID);

        refund(registration, patient, info);

        RecipelInfo refunded = recipelInfoService.get(info.getId());
        assertEquals(Integer.valueOf(-1), refunded.getChargeStatus());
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

    private BigDecimal stock(String column) {
        return jdbcTemplate.queryForObject(
                "select " + column + " from medicinal_stock_control where drug_stuff_id = ? and company_id = ?",
                BigDecimal.class, DRUG_ID, COMPANY_ID);
    }

    private Integer recordCount(int operationType) {
        return jdbcTemplate.queryForObject(
                "select count(*) from medicinal_stock_record where drug_stuff_id = ? and operation_type = ?",
                Integer.class, DRUG_ID, operationType);
    }
}
