package com.geeke.flow;

import com.geeke.common.controller.SearchParams;
import com.geeke.common.data.Page;
import com.geeke.common.data.Parameter;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.Registration;
import com.geeke.stock.entity.DispensingEvt;
import com.geeke.stock.entity.DispensingReportEvt;
import com.geeke.stock.entity.DispensingReportTotalEvt;
import com.geeke.stock.service.DispensingService;
import com.geeke.stock.service.SupplierStockService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 发药报表：数量、进价、售价、毛利、退药剔除。
 */
public class DispensingReportFlowTest extends FlowTestSupport {

    @Autowired
    private DispensingService dispensingService;

    @Autowired
    private SupplierStockService supplierStockService;

    @Test
    public void dispensingReportComputesQuantityRevenueCostAndProfit() throws Exception {
        Patient patient = newPatient("发药报表患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info);
        supplierStockService.updateStock(dispensingEvt(registration, info, "0", "1"));

        SearchParams params = searchParams(info.getId());
        Page<DispensingReportEvt> page = dispensingService.reportList(params);
        assertEquals(1L, page.getTotal());
        DispensingReportEvt row = page.getRows().get(0);
        assertEquals("10", row.getNumber());
        assertEquals(0, row.getBidTotal().compareTo(new BigDecimal("40.00")));
        assertEquals(0, row.getPriceTotal().compareTo(new BigDecimal("40.00")));
        assertEquals(0, row.getProfit().compareTo(BigDecimal.ZERO));
        assertEquals(0, row.getPrice().compareTo(new BigDecimal("0.3636")));
        assertEquals(0, row.getPackagePrice().compareTo(new BigDecimal("4.00")));

        DispensingReportTotalEvt total = dispensingService.reportAmount(searchParams(info.getId()));
        assertEquals(0, new BigDecimal(total.getNumberAmount()).compareTo(new BigDecimal("10")));
        assertEquals(0, new BigDecimal(total.getPriceTotalAmount()).compareTo(new BigDecimal("40.00")));
        assertEquals(0, new BigDecimal(total.getProfitAmount()).compareTo(BigDecimal.ZERO));

        Page<DispensingReportEvt> orgPage = dispensingService.getOrganizationList(searchParams(info.getId()));
        assertEquals(1L, orgPage.getTotal());
    }

    @Test
    public void returnedDispensingIsExcludedFromReport() throws Exception {
        Patient patient = newPatient("退药报表患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info);

        supplierStockService.updateStock(dispensingEvt(registration, info, "0", "1"));
        assertEquals(1L, dispensingService.reportList(searchParams(info.getId())).getTotal());

        supplierStockService.updateStock(dispensingEvt(registration, info, "1", "2"));
        Page<DispensingReportEvt> page = dispensingService.reportList(searchParams(info.getId()));
        assertTrue("退药后报表不应再统计", page.getTotal() == 0);
    }

    @Test
    public void softDeletedRecipelDetailIsExcludedFromReport() throws Exception {
        Patient patient = newPatient("软删明细报表患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info);
        supplierStockService.updateStock(dispensingEvt(registration, info, "0", "1"));

        jdbcTemplate.update("update recipel_detail set del_flag='1' where recipel_info_id=?", info.getId());

        assertEquals(0L, dispensingService.reportList(searchParams(info.getId())).getTotal());
        assertEquals(0L, dispensingService.getOrganizationList(searchParams(info.getId())).getTotal());
        DispensingReportTotalEvt total = dispensingService.reportAmount(searchParams(info.getId()));
        assertTrue("软删明细不应计入发药金额",
                total == null || total.getNumberAmount() == null
                        || new BigDecimal(total.getNumberAmount()).compareTo(BigDecimal.ZERO) == 0);
    }

    private SearchParams searchParams(String recipelInfoId) {
        SearchParams params = new SearchParams();
        params.setParams(Collections.singletonList(new Parameter("recipel_info_id", "=", recipelInfoId)));
        params.setOffset(0);
        params.setLimit(10);
        return params;
    }

    private DispensingEvt dispensingEvt(Registration registration, RecipelInfo info,
                                        String type, String status) {
        DispensingEvt evt = new DispensingEvt();
        evt.setRegistrationId(registration.getId());
        evt.setRecipelInfoIdList(Collections.singletonList(info.getId()));
        evt.setDispensingType(type);
        evt.setDispensingStatus(status);
        return evt;
    }
}
