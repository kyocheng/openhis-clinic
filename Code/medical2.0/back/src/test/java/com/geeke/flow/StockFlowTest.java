package com.geeke.flow;

import com.geeke.stock.entity.SupplierStorage;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.Date;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 流程 3：管理员添加库存（供应商入库）。
 *
 * <p>覆盖：入库单 + 入库明细 → 批次库存(medicinal_storage_control) → 库存汇总(medicinal_stock_control)
 * → 入库流水(medicinal_stock_record)。</p>
 */
public class StockFlowTest extends FlowTestSupport {

    private static final String DRUG_ID = "2085072945667923980";

    @Test
    public void adminStockInIncreasesInventoryAndWritesRecord() {
        BigDecimal before = stockTotal();

        Date endDate = new Date(System.currentTimeMillis() + 365L * 24 * 3600 * 1000);
        stockIn(DRUG_ID, 100, endDate);

        BigDecimal after = stockTotal();
        assertEquals("入库后库存汇总应增加 100",
                0, after.subtract(before).compareTo(new BigDecimal("100")));

        BigDecimal batchSurplus = jdbcTemplate.queryForObject(
                "select coalesce(sum(surplus_stock), 0) from medicinal_storage_control " +
                        "where drug_stuff_id = ? and company_id = ? and surplus_stock > 0",
                BigDecimal.class, DRUG_ID, COMPANY_ID);
        assertTrue("应生成可用批次库存", batchSurplus.compareTo(new BigDecimal("100")) >= 0);

        Integer records = jdbcTemplate.queryForObject(
                "select count(*) from medicinal_stock_record where drug_stuff_id = ? and operation_type = 1",
                Integer.class, DRUG_ID);
        assertTrue("应写入入库流水", records != null && records >= 1);
    }

    @Test
    public void cancellingInboundRestoresBatchAndSummaryStock() {
        BigDecimal before = stockTotal();
        SupplierStorage storage = stockIn(DRUG_ID, 100, daysFromNow(365));

        supplierStorageService.cancel(storage.getId());

        BigDecimal after = stockTotal();
        assertEquals("入库作废后汇总库存应恢复到入库前",
                0, before.compareTo(after));

        String examine = jdbcTemplate.queryForObject(
                "select examine from supplier_storage where id = ?", String.class, storage.getId());
        assertEquals("supplierStorageExamineStatus_2", examine);

        BigDecimal batchStock = jdbcTemplate.queryForObject(
                "select storage_stock from medicinal_storage_control where storage_id in " +
                        "(select id from supplier_stock where supplier_storage_id = ?)",
                BigDecimal.class, storage.getId());
        assertEquals(0, batchStock.compareTo(BigDecimal.ZERO));

        Integer cancelRecords = jdbcTemplate.queryForObject(
                "select count(*) from medicinal_stock_record where drug_stuff_id = ? and operation_type = -1",
                Integer.class, DRUG_ID);
        assertTrue("应写入入库作废流水", cancelRecords != null && cancelRecords >= 1);
    }

    private BigDecimal stockTotal() {
        return jdbcTemplate.queryForObject(
                "select storage_stock from medicinal_stock_control where drug_stuff_id = ? and company_id = ?",
                BigDecimal.class, DRUG_ID, COMPANY_ID);
    }
}
