package com.geeke.flow;

import com.geeke.config.exception.CommonJsonException;
import com.geeke.stock.entity.InventoryVerification;
import org.junit.Test;

import java.math.BigDecimal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/**
 * 盘点账务回归：
 * - 盘盈/盘亏只按 delta 调整可用库存，不能把可用库存改写为入库总量；
 * - 完成盘点必须幂等。
 */
public class InventoryAccountingRegressionTest extends FlowTestSupport {

    @Test
    public void inventoryProfitIncreasesSurplusByDeltaOnly() {
        stockIn(DRUG_ID, 100, daysFromNow(365));
        String storageId = latestStorageId();
        BigDecimal totalBefore = total("storage_stock");
        simulateConsumed(storageId, 60);
        BigDecimal totalSurplusBefore = total("surplus_stock");

        InventoryVerification verification = prepareVerification(storageId, 5);

        inventoryVerificationService.accomplishInventoryVerification(verification);

        assertEquals("批次入库总量只应增加 5", 0,
                batch(storageId, "storage_stock").compareTo(new BigDecimal("105")));
        assertEquals("批次可用库存应为原可用 + 5", 0,
                batch(storageId, "surplus_stock").compareTo(new BigDecimal("45")));
        assertEquals("已使用量不应被盘点改写", 0,
                batch(storageId, "used_stock").compareTo(new BigDecimal("60")));
        assertEquals(0, total("storage_stock").compareTo(totalBefore.add(new BigDecimal("5"))));
        assertEquals(0, total("surplus_stock").compareTo(totalSurplusBefore.add(new BigDecimal("5"))));
    }

    @Test
    public void inventoryLossDecreasesSurplusByDelta() {
        stockIn(DRUG_ID, 100, daysFromNow(365));
        String storageId = latestStorageId();
        simulateConsumed(storageId, 60);

        InventoryVerification verification = prepareVerification(storageId, -5);

        inventoryVerificationService.accomplishInventoryVerification(verification);

        assertEquals(0, batch(storageId, "storage_stock").compareTo(new BigDecimal("95")));
        assertEquals(0, batch(storageId, "surplus_stock").compareTo(new BigDecimal("35")));
    }

    @Test
    public void inventoryCompletionIsIdempotent() {
        stockIn(DRUG_ID, 100, daysFromNow(365));
        String storageId = latestStorageId();
        simulateConsumed(storageId, 60);
        InventoryVerification verification = prepareVerification(storageId, 5);

        inventoryVerificationService.accomplishInventoryVerification(verification);
        BigDecimal storageAfterFirst = batch(storageId, "storage_stock");
        BigDecimal surplusAfterFirst = batch(storageId, "surplus_stock");

        try {
            inventoryVerificationService.accomplishInventoryVerification(verification);
            fail("重复完成盘点应被拒绝");
        } catch (CommonJsonException expected) {
            // expected
        }

        assertEquals(0, batch(storageId, "storage_stock").compareTo(storageAfterFirst));
        assertEquals(0, batch(storageId, "surplus_stock").compareTo(surplusAfterFirst));
    }

    private InventoryVerification prepareVerification(String storageId, int profitAndLoss) {
        InventoryVerification verification = inventoryVerificationService.save("0", "0");
        int current = 40;
        int check = current + profitAndLoss;
        String detailId = jdbcTemplate.queryForObject(
                "select id from inventory_verification_detail "
                        + "where inventory_verification_id=? and medicinal_storage_id=? limit 1",
                String.class, verification.getId(), storageId);
        jdbcTemplate.update("update inventory_verification_detail "
                        + "set check_inventory=?, profit_and_loss=?, profit_and_loss_price=? where id=?",
                check, profitAndLoss, profitAndLoss * 4, detailId);
        verification.setType("0");
        return verification;
    }

    private void simulateConsumed(String storageId, int used) {
        jdbcTemplate.update("update medicinal_storage_control "
                        + "set used_stock=?, surplus_stock=? where id=?",
                used, 100 - used, storageId);
        jdbcTemplate.update("update medicinal_stock_control "
                        + "set used_stock=?, surplus_stock=? where drug_stuff_id=? and company_id=?",
                used, 100 - used, DRUG_ID, COMPANY_ID);
    }

    private String latestStorageId() {
        return jdbcTemplate.queryForObject(
                "select id from medicinal_storage_control where drug_stuff_id=? and company_id=? "
                        + "order by create_date desc limit 1",
                String.class, DRUG_ID, COMPANY_ID);
    }

    private BigDecimal batch(String storageId, String column) {
        return jdbcTemplate.queryForObject(
                "select " + column + " from medicinal_storage_control where id=?",
                BigDecimal.class, storageId);
    }

    private BigDecimal total(String column) {
        return jdbcTemplate.queryForObject(
                "select " + column + " from medicinal_stock_control where drug_stuff_id=? and company_id=?",
                BigDecimal.class, DRUG_ID, COMPANY_ID);
    }
}
