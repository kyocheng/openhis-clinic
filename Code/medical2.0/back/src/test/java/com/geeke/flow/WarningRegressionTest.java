package com.geeke.flow;

import com.geeke.common.controller.SearchParams;
import com.geeke.common.data.Page;
import com.geeke.common.data.Parameter;
import com.geeke.stock.entity.Drug;
import com.geeke.stock.entity.SupplierStock;
import com.geeke.stock.service.WarningService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 效期预警回归：
 * - 未设置预警天数的药品也要按默认 30 天预警（不能因 indate 为 NULL 整体漏报）；
 * - 已用完/作废批次不应进入预警。
 */
public class WarningRegressionTest extends FlowTestSupport {

    @Autowired
    private WarningService warningService;

    @Test
    public void expiredBatchWithNullIndateIsWarned() {
        Drug drug = newDrug("无预警天数药品", new java.math.BigDecimal("4.00"), "1", "0", null);
        stockIn(drug.getId(), 10, daysFromNow(-1));

        List<SupplierStock> rows = drugWarningRows();
        assertTrue("indate 为 NULL 的药品也应出现在效期预警中",
                rows.stream().anyMatch(r -> r.getDrug() != null && drug.getId().equals(r.getDrug().getId())));
    }

    @Test
    public void usedUpBatchIsNotWarned() {
        Drug drug = newDrug("已用完批次药品", new java.math.BigDecimal("4.00"), "1", "0", null);
        stockIn(drug.getId(), 10, daysFromNow(5));
        jdbcTemplate.update("update medicinal_storage_control set used_stock=10, surplus_stock=0 "
                + "where drug_stuff_id=? and company_id=?", drug.getId(), COMPANY_ID);

        List<SupplierStock> rows = drugWarningRows();
        assertFalse("已用完的批次不应出现在效期预警中",
                rows.stream().anyMatch(r -> r.getDrug() != null && drug.getId().equals(r.getDrug().getId())));
    }

    @Test
    public void materialWarningIsTenantScoped() {
        String stuffId = jdbcTemplate.queryForObject(
                "select id from stuff where company_id=? and del_flag='0' limit 1",
                String.class, COMPANY_ID);
        String otherCompanyId = jdbcTemplate.queryForObject(
                "select id from org_company where del_flag='0' and is_institution=0 and id <> ? limit 1",
                String.class, COMPANY_ID);
        insertStuffBatch(Long.MAX_VALUE - 20, COMPANY_ID, stuffId, 10);
        insertStuffBatch(Long.MAX_VALUE - 21, otherCompanyId, stuffId, 10);

        List<Parameter> params = new ArrayList<>();
        params.add(new Parameter("`company_id`", "=", COMPANY_ID));
        Page<SupplierStock> page = warningService.getStuffIndateWarning(params, 0, 100, "");
        assertFalse("材料效期预警不应为空", page.getRows() == null || page.getRows().isEmpty());
        String institutionId = companyService.getInstitution(COMPANY_ID);
        assertTrue("材料效期预警只能包含当前诊所（或其机构）批次", page.getRows().stream()
                .allMatch(r -> r.getCompany() != null
                        && (COMPANY_ID.equals(r.getCompany().getId())
                        || (institutionId != null && institutionId.equals(r.getCompany().getId())))));
        assertFalse("不应包含其他诊所的材料批次", page.getRows().stream()
                .anyMatch(r -> r.getCompany() != null && otherCompanyId.equals(r.getCompany().getId())));
        assertTrue("应包含当前诊所的材料批次", page.getRows().stream()
                .anyMatch(r -> r.getStuff() != null && stuffId.equals(r.getStuff().getId())));
    }

    private void insertStuffBatch(long stockId, String companyId, String stuffId, int number) {
        jdbcTemplate.update("insert into supplier_stock "
                        + "(id, company_id, stuff_id, batch_no, produce_date, end_date, number, bid, least_bid, "
                        + "retail_price, all_bid, all_retail_price, create_by, create_date, update_by, update_date, "
                        + "del_flag, initial, cancellation) "
                        + "values (?,?,?,?,now(),date_add(now(), interval 5 day),?,1,1,1,?,?, 'test',now(),'test',now(),"
                        + "'0',?,'0')",
                stockId, companyId, stuffId, "UT-STUFF-" + stockId, number, number, number, number);
        jdbcTemplate.update("insert into medicinal_storage_control "
                        + "(id, company_id, storage_id, drug_stuff_id, drug_stuff_name, type, storage_stock, "
                        + "used_stock, occupy_stock, surplus_stock, reimburse_stock, create_by, create_date, "
                        + "update_by, update_date, del_flag, return_todo_fee_stock) "
                        + "values (?,?,?,?,?,2,?,0,0,?,0,'test',now(),'test',now(),'0',0)",
                stockId + 1, companyId, stockId, stuffId, "UT-STUFF", number, number);
    }

    @Test
    public void lowerInventoryWarningIsTenantScopedAndCountMatchesList() {
        Drug drug = newDrug("低库存预警药", new java.math.BigDecimal("4.00"), "1", "100", "30");
        stockIn(drug.getId(), 10, daysFromNow(365));
        String otherCompanyId = jdbcTemplate.queryForObject(
                "select id from org_company where del_flag='0' and is_institution=0 and id <> ? limit 1",
                String.class, COMPANY_ID);
        jdbcTemplate.update("insert into medicinal_stock_control "
                        + "(id, company_id, drug_stuff_id, drug_stuff_name, type, storage_stock, used_stock, "
                        + "occupy_stock, surplus_stock, reimburse_stock, create_by, create_date, update_by, "
                        + "update_date, del_flag, return_todo_fee_stock) "
                        + "values (?,?,?,?,1,999,0,0,999,0,'test',now(),'test',now(),'0',0)",
                Long.MAX_VALUE - 30, otherCompanyId, drug.getId(), "他店低库存测试");

        List<Parameter> params = new ArrayList<>();
        // SearchParams.getParams() 会自动为列名加反引号，这里传裸列名
        params.add(new Parameter("company_id", "=", COMPANY_ID));
        SearchParams searchParams = new SearchParams();
        searchParams.setParams(params);
        searchParams.setOffset(0);
        searchParams.setLimit(100);

        Page<Drug> page = warningService.getDrugInventoryWarning(searchParams);
        assertTrue("低库存药品应出现在预警中", page.getRows() != null && page.getRows().stream()
                .anyMatch(r -> drug.getId().equals(r.getId())));
        assertTrue("count 与 list 口径应一致，不能出现 total>0 但列表为空",
                page.getRows() == null || page.getTotal() == page.getRows().size());
    }

    private List<SupplierStock> drugWarningRows() {
        List<Parameter> params = new ArrayList<>();
        params.add(new Parameter("`company_id`", "=", COMPANY_ID));
        Page<SupplierStock> page = warningService.getDrugIndateWarning(params, 0, 100, "");
        return page.getRows() == null ? new ArrayList<>() : page.getRows();
    }
}
