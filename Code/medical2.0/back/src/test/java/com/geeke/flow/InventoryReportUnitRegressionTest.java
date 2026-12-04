package com.geeke.flow;

import com.geeke.toll.dao.TollInfoDao;
import com.geeke.toll.entity.Ypjxc;
import com.geeke.toll.entity.YpjxcRc;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

/**
 * 进销存成本口径回归：
 * 库存数量是最小单位，成本必须用最小单位进价 least_bid，而不能用包装进价 bid。
 */
public class InventoryReportUnitRegressionTest extends FlowTestSupport {

    private static final long STOCK_ID = Long.MAX_VALUE - 2;
    private static final long CONTROL_ID = Long.MAX_VALUE - 3;
    private static final String BATCH_NO = "UT-BATCH";

    @Autowired
    private TollInfoDao tollInfoDao;

    @Test
    public void inventoryCostUsesLeastBidInsteadOfPackBid() {
        // 药品 preparation=11；包装进价 110，最小单位进价 10；数量 11（最小单位）
        jdbcTemplate.update("insert into supplier_stock "
                        + "(id, company_id, drug_id, batch_no, produce_date, end_date, number, bid, least_bid, "
                        + "retail_price, all_bid, all_retail_price, create_by, create_date, update_by, update_date, "
                        + "del_flag, initial, cancellation) "
                        + "values (?,?,?,?,now(),date_add(now(), interval 365 day),11,115.5,10.5,115.5,115.5,115.5,"
                        + "'test',now(),'test',now(),'0',11,'0')",
                STOCK_ID, COMPANY_ID, DRUG_ID, BATCH_NO);
        jdbcTemplate.update("insert into medicinal_storage_control "
                        + "(id, company_id, storage_id, drug_stuff_id, drug_stuff_name, type, storage_stock, "
                        + "used_stock, occupy_stock, surplus_stock, reimburse_stock, create_by, create_date, "
                        + "update_by, update_date, del_flag, return_todo_fee_stock) "
                        + "values (?,?,?,?,?,1,11,0,0,11,0,'test',now(),'test',now(),'0',0)",
                CONTROL_ID, COMPANY_ID, STOCK_ID, DRUG_ID, DRUG_NAME);

        YpjxcRc rc = new YpjxcRc();
        rc.setCompanyId(COMPANY_ID);
        rc.setKssj("2020-01-01 00:00:00");
        rc.setJssj("2030-01-01 00:00:00");
        rc.setLimit(1000);
        rc.setOffset(0);

        List<Ypjxc> list = tollInfoDao.getypjxcmanagement(rc);
        Ypjxc row = null;
        for (Ypjxc item : list) {
            if (BATCH_NO.equals(item.getPh())) {
                row = item;
                break;
            }
        }
        assertNotNull("应能查到测试批次", row);
        assertEquals("期末数量应为 11 个最小单位", 0, row.getQmsl().compareTo(new java.math.BigDecimal("11")));
        assertEquals("期末成本应为 11×10.5=115.5，不能被截断为整数", 0, row.getQmcb().compareTo(new java.math.BigDecimal("115.5")));
        assertEquals("期末销售额应为 11×(115.5/11)=115.5", 0, row.getQmxse().compareTo(new java.math.BigDecimal("115.5")));
    }
}
