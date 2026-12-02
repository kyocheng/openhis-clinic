package com.geeke.flow;

import com.geeke.common.controller.SearchParams;
import com.geeke.common.data.Page;
import com.geeke.common.data.Parameter;
import com.geeke.stock.entity.Drug;
import com.geeke.stock.entity.SupplierStock;
import com.geeke.stock.service.CurrentInventoryService;
import com.geeke.stock.service.WarningService;
import com.geeke.toll.entity.Ypjxc;
import com.geeke.toll.entity.YpjxcRc;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 库存报表：效期预警、库存下限预警、当前库存估值、药品进销存。
 */
public class StockReportFlowTest extends FlowTestSupport {

    @Autowired
    private WarningService warningService;

    @Autowired
    private CurrentInventoryService currentInventoryService;

    @Test
    public void expiryWarningListsBatchWithinRetentionWindow() {
        String drugId = "2077588810535026690"; // indate=9
        String drugName = "花山的药品001";
        stockIn(drugId, 10, daysFromNow(5));
        String batchNo = jdbcTemplate.queryForObject(
                "select batch_no from supplier_stock where drug_id = ? order by create_date desc limit 1",
                String.class, drugId);

        SearchParams sp = new SearchParams();
        sp.setParams(new ArrayList<>(Arrays.asList(
                new Parameter("company_id", "=", COMPANY_ID),
                new Parameter("drug.goods_name", "=", drugName))));
        Page<SupplierStock> page = warningService.getDrugIndateWarning(sp.getParams(), 0, 50, null);

        assertTrue("效期预警应有数据", page.getTotal() > 0);
        assertTrue("应包含本次入库批次",
                page.getRows().stream().anyMatch(r -> batchNo.equals(r.getBatchNo())));
        assertTrue("预警数量应大于 0",
                page.getRows().stream().anyMatch(r -> r.getNumber() != null && r.getNumber() > 0));
    }

    @Test
    public void inventoryFloorWarningListsLowStockDrug() {
        Drug drug = newDrug("下限预警药品-" + System.nanoTime(), new BigDecimal("4.00"), "1", "10", null);
        stockIn(drug.getId(), 5, daysFromNow(365));

        SearchParams sp = new SearchParams();
        sp.setParams(new ArrayList<>(Arrays.asList(
                new Parameter("company_id", "=", COMPANY_ID),
                new Parameter("goods_name", "=", drug.getGoodsName()))));
        Page<Drug> page = warningService.getDrugInventoryWarning(sp);

        assertTrue("库存下限预警应有数据", page.getTotal() > 0);
        assertTrue("应包含低库存药品",
                page.getRows().stream().anyMatch(r -> drug.getId().equals(r.getId())));
    }

    @Test
    public void currentInventoryValuationUsesBatchCostAndUnitPrice() {
        Drug drug = newDrug("估值药品-" + System.nanoTime(), new BigDecimal("4.00"), "2", null, null);
        stockIn(drug.getId(), 10, daysFromNow(365));

        SearchParams sp = new SearchParams();
        sp.setParams(new ArrayList<>(Arrays.asList(
                new Parameter("company_id", "=", COMPANY_ID),
                new Parameter("goods_name", "=", drug.getGoodsName()))));
        List<Parameter> params = sp.getParams();

        HashMap<String, BigDecimal> total = currentInventoryService.getAllDrugs(params, "");
        assertNotNull(total);
        assertEquals("批次进价合计应为 10 × 4.00",
                0, total.get("totalPrice").compareTo(new BigDecimal("40.00")));
        assertEquals("售价合计应为 10 × (4.00 / 2)",
                0, total.get("totalSellingPrice").compareTo(new BigDecimal("20.00")));
    }

    @Test
    public void purchaseSalesInventoryReportListsDrugWithStock() {
        Drug drug = newDrug("进销存药品-" + System.nanoTime(), new BigDecimal("4.00"), "1", null, null);
        stockIn(drug.getId(), 10, daysFromNow(365));

        YpjxcRc rc = new YpjxcRc();
        rc.setCompanyId(COMPANY_ID);
        rc.setKssj(dateTime(startOfDay()));
        rc.setJssj(dateTime(daysFromNow(1)));
        rc.setSpm(drug.getGoodsName());
        rc.setLimit(20);
        rc.setOffset(0);

        Page<Ypjxc> page = tollInfoService.getypjxcmanagement(rc);
        assertTrue("进销存报表应有数据", page.getTotal() > 0);
        assertTrue("应包含本次入库药品",
                page.getRows().stream().anyMatch(r -> drug.getGoodsName().equals(r.getYpmc())));
    }
}
