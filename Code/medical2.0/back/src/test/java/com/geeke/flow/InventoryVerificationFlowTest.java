package com.geeke.flow;

import com.geeke.stock.entity.InventoryVerification;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.Date;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 流程 7：库存盘点。
 *
 * <p>覆盖：发起盘点（生成盘点明细快照）→ 录入盘盈 → 完成盘点（按盈亏增减库存、写盘点流水）。</p>
 */
public class InventoryVerificationFlowTest extends FlowTestSupport {

    @Test
    public void inventoryVerificationAdjustsStockByProfitAndLoss() {
        stockIn(DRUG_ID, 100, new Date(System.currentTimeMillis() + 365L * 24 * 3600 * 1000));
        BigDecimal before = stockTotal();

        // 发起盘点：type=0（全部）、variety=0（药品）
        InventoryVerification verification = inventoryVerificationService.save("0", "0");
        assertNotNull(verification.getId());
        assertEquals("0", verification.getStatus());

        Integer details = jdbcTemplate.queryForObject(
                "select count(*) from inventory_verification_detail where inventory_verification_id = ? and drug_id = ?",
                Integer.class, verification.getId(), DRUG_ID);
        assertTrue("应生成药品盘点明细", details != null && details >= 1);

        // 只对其中一个批次录入盘盈 5（一条盘点明细 = 一个入库批次）
        String detailId = jdbcTemplate.queryForObject(
                "select id from inventory_verification_detail " +
                        "where inventory_verification_id = ? and drug_id = ? limit 1",
                String.class, verification.getId(), DRUG_ID);
        int updated = jdbcTemplate.update(
                "update inventory_verification_detail " +
                        "set check_inventory = current_inventory + 5, profit_and_loss = 5, profit_and_loss_price = 20 " +
                        "where id = ?", detailId);
        assertEquals(1, updated);

        verification.setType("0");
        inventoryVerificationService.accomplishInventoryVerification(verification);

        BigDecimal after = stockTotal();
        assertEquals("盘盈后库存应增加 5", 0, after.subtract(before).compareTo(new BigDecimal("5")));

        String status = jdbcTemplate.queryForObject(
                "select status from inventory_verification where id = ?", String.class, verification.getId());
        assertEquals("盘点完成后状态应为已盘点", "1", status);

        Integer records = jdbcTemplate.queryForObject(
                "select count(*) from medicinal_stock_record where drug_stuff_id = ? and operation_type = 5",
                Integer.class, DRUG_ID);
        assertTrue("应写入盘盈流水", records != null && records >= 1);
    }

    private BigDecimal stockTotal() {
        return jdbcTemplate.queryForObject(
                "select storage_stock from medicinal_stock_control where drug_stuff_id = ? and company_id = ?",
                BigDecimal.class, DRUG_ID, COMPANY_ID);
    }
}
