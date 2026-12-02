package com.geeke.flow;

import com.geeke.common.data.Page;
import com.geeke.common.data.Parameter;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.Registration;
import com.geeke.toll.entity.DrugSales;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 药品销售报表：按处方过滤的数量与金额统计。
 */
public class DrugSalesReportFlowTest extends FlowTestSupport {

    @Test
    public void drugSalesReportAndStatAggregateChargedPrescription() throws Exception {
        Patient patient = newPatient("药品销售患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info);

        List<Parameter> params = Collections.singletonList(new Parameter("ri.id", "=", info.getId()));
        Page<DrugSales> page = tollInfoService.getDrugSales(params, 0, 20, null);
        assertEquals(1L, page.getTotal());
        DrugSales row = page.getRows().get(0);
        assertEquals(DRUG_NAME, row.getName());
        assertEquals(10, row.getTotal());
        assertEquals(0, row.getAllFee().compareTo(new BigDecimal("40.00")));

        DrugSales stat = tollInfoService.getDrugSalesStat(params, 0, 20, null);
        assertNotNull(stat);
        assertTrue(stat.getAllFee() != null);
        assertEquals(0, stat.getAllFee().compareTo(new BigDecimal("40.00")));
    }
}
