package com.geeke.flow;

import com.geeke.stock.entity.Drug;
import com.geeke.stock.entity.OutboundEvt;
import com.geeke.stock.entity.Supplier;
import com.geeke.stock.entity.SupplierOutbound;
import com.geeke.stock.entity.SupplierOutboundDetail;
import com.geeke.stock.entity.MedicinalStorageControl;
import com.geeke.stock.service.SupplierOutboundService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 供应商出库：建单、审核消耗、撤销释放、库存不足拦截。
 */
public class SupplierOutboundFlowTest extends FlowTestSupport {

    @Autowired
    private SupplierOutboundService supplierOutboundService;

    @Test
    public void outboundAuditConsumesReservedStockAndWritesRecord() {
        stockIn(DRUG_ID, 100, daysFromNow(365));
        String storageId = latestStorageId();
        SupplierOutbound outbound = createOutbound(storageId, 20);

        supplierOutboundService.examine(outbound.getId());

        SupplierOutbound audited = supplierOutboundService.get(outbound.getId());
        assertEquals(Integer.valueOf(2), audited.getStatus());

        BigDecimal used = jdbcTemplate.queryForObject(
                "select used_stock from medicinal_storage_control where id = ?", BigDecimal.class, storageId);
        BigDecimal surplus = jdbcTemplate.queryForObject(
                "select surplus_stock from medicinal_storage_control where id = ?", BigDecimal.class, storageId);
        assertEquals(0, used.compareTo(new BigDecimal("20")));
        assertEquals(0, surplus.compareTo(new BigDecimal("80")));

        Integer records = jdbcTemplate.queryForObject(
                "select count(*) from medicinal_stock_record where drug_stuff_id = ? and operation_type = 6",
                Integer.class, DRUG_ID);
        assertTrue(records != null && records >= 1);
    }

    @Test
    public void outboundCancelReleasesReservedStock() {
        stockIn(DRUG_ID, 100, daysFromNow(365));
        String storageId = latestStorageId();
        SupplierOutbound outbound = createOutbound(storageId, 20);

        BigDecimal occupied = jdbcTemplate.queryForObject(
                "select occupy_stock from medicinal_storage_control where id = ?", BigDecimal.class, storageId);
        assertEquals(0, occupied.compareTo(new BigDecimal("20")));

        supplierOutboundService.cancel(outbound.getId());

        SupplierOutbound cancelled = supplierOutboundService.get(outbound.getId());
        assertEquals(Integer.valueOf(3), cancelled.getStatus());
        BigDecimal occupyAfter = jdbcTemplate.queryForObject(
                "select occupy_stock from medicinal_storage_control where id = ?", BigDecimal.class, storageId);
        BigDecimal surplusAfter = jdbcTemplate.queryForObject(
                "select surplus_stock from medicinal_storage_control where id = ?", BigDecimal.class, storageId);
        assertEquals(0, occupyAfter.compareTo(BigDecimal.ZERO));
        assertEquals(0, surplusAfter.compareTo(new BigDecimal("100")));
    }

    @Test
    public void outboundWithInsufficientStockIsRejected() {
        stockIn(DRUG_ID, 10, daysFromNow(365));
        String storageId = latestStorageId();
        try {
            createOutbound(storageId, 20);
            fail("出库数量超过可用库存应被拒绝");
        } catch (RuntimeException expected) {
            assertTrue(expected.getMessage() == null || expected.getMessage().contains("库存不够")
                    || expected.getMessage().contains("库存不足"));
        }
    }

    @Test
    public void saveReservesOccupyWithoutReducingSurplus() {
        stockIn(DRUG_ID, 100, daysFromNow(365));
        String storageId = latestStorageId();

        createOutbound(storageId, 60);

        BigDecimal surplus = jdbcTemplate.queryForObject(
                "select surplus_stock from medicinal_storage_control where id = ?", BigDecimal.class, storageId);
        BigDecimal occupy = jdbcTemplate.queryForObject(
                "select occupy_stock from medicinal_storage_control where id = ?", BigDecimal.class, storageId);
        assertEquals(0, surplus.compareTo(new BigDecimal("100")));
        assertEquals(0, occupy.compareTo(new BigDecimal("60")));
    }

    @Test
    public void secondOutboundCannotExceedRemainingAvailable() {
        stockIn(DRUG_ID, 100, daysFromNow(365));
        String storageId = latestStorageId();
        createOutbound(storageId, 60);

        try {
            createOutbound(storageId, 50);
            fail("第二张出库单不应再占用已被锁定的可用库存");
        } catch (RuntimeException expected) {
            assertTrue(expected.getMessage() == null || expected.getMessage().contains("库存不够"));
        }
    }

    private String latestStorageId() {
        String storageId = jdbcTemplate.queryForObject(
                "select id from medicinal_storage_control where drug_stuff_id = ? and company_id = ? " +
                        "order by create_date desc limit 1",
                String.class, DRUG_ID, COMPANY_ID);
        assertNotNull(storageId);
        return storageId;
    }

    private SupplierOutbound createOutbound(String storageId, int number) {
        String supplierId = jdbcTemplate.queryForObject(
                "select id from supplier where company_id = ? and del_flag = '0' limit 1",
                String.class, COMPANY_ID);
        Supplier supplier = new Supplier();
        supplier.setId(supplierId);

        SupplierOutbound outbound = new SupplierOutbound();
        outbound.setCompany(companyService.get(COMPANY_ID));
        outbound.setSupplier(supplier);
        outbound.setType("1");
        outbound.setMethod("1");
        outbound.setReason("流程测试出库");
        outbound.setNumber(number);
        outbound.setBreed(1);

        SupplierOutboundDetail detail = new SupplierOutboundDetail();
        detail.setCompany(companyService.get(COMPANY_ID));
        detail.setSupplier(supplier);
        Drug drug = new Drug();
        drug.setId(DRUG_ID);
        detail.setDrug(drug);
        detail.setNumber(new BigDecimal(number));
        detail.setCurrentStock(100);
        MedicinalStorageControl storage = new MedicinalStorageControl();
        storage.setId(storageId);
        detail.setMedicinalStorage(storage);

        OutboundEvt evt = new OutboundEvt(outbound, Collections.singletonList(detail));
        return supplierOutboundService.save(evt);
    }
}
