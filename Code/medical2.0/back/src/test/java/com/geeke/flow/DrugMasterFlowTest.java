package com.geeke.flow;

import com.geeke.common.data.Parameter;
import com.geeke.stock.entity.Drug;
import com.geeke.stock.service.DrugService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 功能：药品主数据（自动编码、库存初始化、重复校验、库存增减）。
 */
public class DrugMasterFlowTest extends FlowTestSupport {

    @Autowired
    private DrugService drugService;

    @Test
    public void drugSaveGeneratesCodeAndInitializesStockControl() {
        Drug drug = drugService.save(newDrug("流程药品A-" + System.currentTimeMillis()));

        assertNotNull(drug.getId());
        assertNotNull("应自动生成药品编码", drug.getCode());
        Integer controls = jdbcTemplate.queryForObject(
                "select count(*) from medicinal_stock_control where drug_stuff_id = ? and company_id = ?",
                Integer.class, drug.getId(), COMPANY_ID);
        assertEquals("应初始化库存总控记录", Integer.valueOf(1), controls);
    }

    @Test
    public void duplicateDrugNameIsRejected() {
        String name = "流程药品重复-" + System.currentTimeMillis();
        drugService.save(newDrug(name));
        try {
            drugService.save(newDrug(name));
            fail("同名药品应被拒绝");
        } catch (RuntimeException expected) {
            assertTrue(expected.getMessage().contains("重复"));
        }
    }

    @Test
    public void inventoryUpdateIsReflectedInDrugAndStockList() {
        Drug drug = drugService.save(newDrug("流程药品库存-" + System.currentTimeMillis()));
        drugService.updateInventory(5, drug.getId());
        assertEquals(5, drugService.get(drug.getId()).getInventory());

        // 库存列表按入库批次统计，需先入库
        stockIn(drug.getId(), 5, new java.util.Date(System.currentTimeMillis() + 365L * 24 * 3600 * 1000));
        List<Parameter> params = new ArrayList<>();
        params.add(new Parameter("company_id", "=", COMPANY_ID));
        assertTrue("有批次的药品应能出现在库存列表",
                drugService.listAllStock(params, "").stream().anyMatch(d -> drug.getId().equals(d.getId())));
    }

    private Drug newDrug(String name) {
        Drug drug = new Drug();
        drug.setCompany(companyService.get(COMPANY_ID));
        drug.setGoodsName(name);
        drug.setType(dict("medicalType_0"));
        drug.setInventory(0);
        drug.setStatus("1");
        return drug;
    }
}
