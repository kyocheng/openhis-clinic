package com.geeke.flow;

import com.geeke.common.data.Page;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.Registration;
import com.geeke.stock.entity.DispensingEvt;
import com.geeke.stock.entity.Drug;
import com.geeke.stock.service.SupplierStockService;
import com.geeke.toll.entity.Ypjxc;
import com.geeke.toll.entity.YpjxcRc;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 进销存勾稽回归：
 * 本期入库的批次，期初必须为 0；期末 = 期初 + 入库 - 出库 + 盘盈盘亏。
 */
public class InventoryReconciliationRegressionTest extends FlowTestSupport {

    @Autowired
    private SupplierStockService supplierStockService;

    @Test
    public void inPeriodBatchReconcilesOpeningInboundOutboundAndClosing() throws Exception {
        Drug drug = newDrug("进销存勾稽药", new BigDecimal("4.00"), "1", null, null);
        stockIn(drug.getId(), 10, daysFromNow(365));

        Patient patient = newPatient("进销存勾稽患者");
        Registration registration = newRegistration(patient);
        RecipelInfo info = prescribeWithDrug(registration, patient, drug.getId(), 3);
        charge(registration, patient, info);
        DispensingEvt evt = new DispensingEvt();
        evt.setRegistrationId(registration.getId());
        evt.setRecipelInfoIdList(Collections.singletonList(info.getId()));
        evt.setDispensingType("0");
        evt.setDispensingStatus("1");
        supplierStockService.updateStock(evt);

        YpjxcRc rc = new YpjxcRc();
        rc.setCompanyId(COMPANY_ID);
        rc.setKssj(dateTime(startOfDay()));
        rc.setJssj(dateTime(daysFromNow(1)));
        rc.setSpm(drug.getGoodsName());
        rc.setLimit(20);
        rc.setOffset(0);

        Page<Ypjxc> page = tollInfoService.getypjxcmanagement(rc);
        assertTrue("应能查到勾稽药品", page.getTotal() > 0);
        Ypjxc row = page.getRows().get(0);
        assertNotNull(row);

        assertEquals("本期入库批次期初应为 0", 0, row.getQcsl().compareTo(new BigDecimal("0")));
        assertEquals("本期入库应为 10", 0, row.getBqrk().compareTo(new BigDecimal("10")));
        assertEquals("本期出库应为 3", 0, row.getBqcksl().compareTo(new BigDecimal("3")));
        assertEquals("期末数量应为 7", 0, row.getQmsl().compareTo(new BigDecimal("7")));
        assertEquals("期末 = 期初 + 入库 - 出库 + 盘盈亏", 0,
                row.getQmsl().compareTo(row.getQcsl().add(row.getBqrk())
                        .subtract(row.getBqcksl()).add(row.getBqpdsl())));
    }
}
