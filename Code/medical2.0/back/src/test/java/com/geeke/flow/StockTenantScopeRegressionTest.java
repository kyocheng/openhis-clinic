package com.geeke.flow;

import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.Registration;
import org.junit.Test;

import java.math.BigDecimal;

import static org.junit.Assert.assertEquals;

/**
 * 库存总控制租户隔离回归：
 * 同一药品在多个诊所有汇总行时，占用/释放必须写到当前诊所那一行。
 */
public class StockTenantScopeRegressionTest extends FlowTestSupport {

    @Test
    public void refundReleasesStockOnCurrentCompanyOnly() throws Exception {
        String otherCompanyId = jdbcTemplate.queryForObject(
                "select id from org_company where del_flag='0' and id <> ? limit 1",
                String.class, COMPANY_ID);
        Patient patient = newPatient("跨店库存患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        BigDecimal realSurplusBefore = jdbcTemplate.queryForObject(
                "select surplus_stock from medicinal_stock_control where drug_stuff_id=? and company_id=?",
                BigDecimal.class, DRUG_ID, COMPANY_ID);

        // 另一个诊所的同药品汇总行：故意把 update_date 设得更晚，旧代码会优先命中它
        jdbcTemplate.update("insert into medicinal_stock_control "
                        + "(id, company_id, drug_stuff_id, drug_stuff_name, type, storage_stock, used_stock, "
                        + "occupy_stock, surplus_stock, reimburse_stock, create_by, create_date, update_by, "
                        + "update_date, del_flag, return_todo_fee_stock) "
                        + "values (?,?,?,?,1,999,0,0,999,0,'test',now(),'test',date_add(now(), interval 1 day),'0',0)",
                Long.MAX_VALUE, otherCompanyId, DRUG_ID, "跨店库存测试");

        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info);

        refund(registration, patient, info);

        BigDecimal realOccupy = jdbcTemplate.queryForObject(
                "select occupy_stock from medicinal_stock_control where drug_stuff_id=? and company_id=?",
                BigDecimal.class, DRUG_ID, COMPANY_ID);
        BigDecimal realSurplus = jdbcTemplate.queryForObject(
                "select surplus_stock from medicinal_stock_control where drug_stuff_id=? and company_id=?",
                BigDecimal.class, DRUG_ID, COMPANY_ID);
        BigDecimal otherOccupy = jdbcTemplate.queryForObject(
                "select occupy_stock from medicinal_stock_control where id=?",
                BigDecimal.class, Long.MAX_VALUE);
        BigDecimal otherSurplus = jdbcTemplate.queryForObject(
                "select surplus_stock from medicinal_stock_control where id=?",
                BigDecimal.class, Long.MAX_VALUE);

        assertEquals("本诊所占用应释放", 0, realOccupy.compareTo(BigDecimal.ZERO));
        assertEquals("本诊所可用库存应恢复", 0, realSurplus.compareTo(realSurplusBefore));
        assertEquals("他店占用不应被改写", 0, otherOccupy.compareTo(BigDecimal.ZERO));
        assertEquals("他店可用库存不应被改写", 0, otherSurplus.compareTo(new BigDecimal("999")));
    }
}
