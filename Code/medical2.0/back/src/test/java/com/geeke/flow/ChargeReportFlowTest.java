package com.geeke.flow;

import com.alibaba.fastjson.JSONObject;
import com.geeke.common.controller.SearchParams;
import com.geeke.common.data.Page;
import com.geeke.common.data.Parameter;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.Registration;
import com.geeke.toll.entity.TollVo;
import com.geeke.toll.entity.WorkLoad;
import com.geeke.toll.entity.WorkLoadStat;
import org.junit.Test;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 收费报表：收费汇总、收费明细、医生工作量。
 */
public class ChargeReportFlowTest extends FlowTestSupport {

    @Test
    public void chargeSummaryReportTotalsByPatientAndPaymentType() throws Exception {
        Patient patient = newPatient("收费汇总患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info, 1.0F, "payType_0");

        SearchParams params = new SearchParams();
        params.setParams(Collections.singletonList(new Parameter("patient_id", "=", patient.getId())));
        params.setOffset(0);
        params.setLimit(10);

        TollVo vo = data(tollInfoService.tollTotalForm(params));
        assertNotNull(vo);
        assertEquals(1, vo.getPage().getTotal());
        assertEquals(0, vo.getAmountReceivableTotal().compareTo(new BigDecimal("40.00")));
        assertEquals(0, vo.getAmountReceivedTotal().compareTo(new BigDecimal("40.00")));
        assertEquals(0, vo.getCashTotal().compareTo(new BigDecimal("40.00")));
        assertEquals(0, vo.getWeChatTotal().compareTo(BigDecimal.ZERO));
    }

    @Test
    public void chargeDetailReportTotalsByPatient() throws Exception {
        Patient patient = newPatient("收费明细患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info, 1.0F, "payType_0");

        SearchParams params = new SearchParams();
        params.setParams(Collections.singletonList(new Parameter("patient_id", "=", patient.getId())));
        params.setOffset(0);
        params.setLimit(10);

        TollVo vo = data(tollInfoService.tollDetailForm(params));
        assertNotNull(vo);
        assertEquals(1, vo.getPage().getTotal());
        assertEquals(0, vo.getAmountReceivableTotal().compareTo(new BigDecimal("40.00")));
        assertEquals(0, vo.getAmountReceivedTotal().compareTo(new BigDecimal("40.00")));
    }

    @Test
    public void doctorWorkloadReportAndStatAggregateVisitsAndAmounts() throws Exception {
        Patient patient = newPatient("工作量患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info, 1.0F, "payType_0");

        List<Parameter> params = new ArrayList<>();
        params.add(new Parameter("a.company_id", "=", COMPANY_ID));
        params.add(new Parameter("a.update_date", "between",
                new Object[]{dateTime(startOfDay()), dateTime(daysFromNow(1))}));
        params.add(new Parameter("su.name", "=", userService.get(DOCTOR_ID).getName()));

        Page<WorkLoad> page = tollInfoService.getWorkload(params, 0, 20, null);
        assertTrue("工作量报表应有数据", page.getTotal() > 0);
        WorkLoad row = page.getRows().get(0);
        assertEquals(userService.get(DOCTOR_ID).getName(), row.getName());
        assertTrue(Integer.parseInt(row.getCount()) >= 1);
        assertEquals(0, row.getGrossAmount().compareTo(new BigDecimal("40.00")));
        assertEquals(0, row.getActual().compareTo(new BigDecimal("40.00")));

        WorkLoadStat stat = tollInfoService.getWorkLoadStat(params, 0, 20, null);
        assertNotNull(stat);
        assertTrue(Integer.parseInt(stat.getCount()) >= 1);
        assertEquals(0, stat.getActual().compareTo(new BigDecimal("40.00")));
    }

    private TollVo data(ResponseEntity<JSONObject> response) {
        return (TollVo) response.getBody().get("data");
    }
}
