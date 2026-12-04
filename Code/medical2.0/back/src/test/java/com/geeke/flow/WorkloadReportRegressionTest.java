package com.geeke.flow;

import com.geeke.common.data.Page;
import com.geeke.common.data.Parameter;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.Registration;
import com.geeke.toll.entity.TollInfo;
import com.geeke.toll.entity.WorkLoad;
import com.geeke.toll.entity.WorkLoadStat;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 医生工作量回归：
 * 未完成接诊 / 无病历的挂号费收费单也必须计入工作量，不能被 su.name 过滤掉。
 */
public class WorkloadReportRegressionTest extends FlowTestSupport {

    @Test
    public void registrationFeeOfIncompleteVisitIsIncluded() {
        Patient patient = newPatient("未接诊工作量患者");
        Registration registration = newRegistration(patient);
        // 挂号仍为待就诊，未生成病历
        TollInfo toll = new TollInfo();
        toll.setCompany(companyService.get(COMPANY_ID));
        toll.setPatient(patient);
        toll.setRegistrationFeeId(registration.getId());
        toll.setAmountStatus(dict("amountStatus_1"));
        toll.setTollType(dict("tollType_4"));
        toll.setPaymentType(dict("payType_0"));
        toll.setDiscount(1.0F);
        toll.setAmountReceivable(new BigDecimal("10.00"));
        toll.setAmountReceived(new BigDecimal("10.00"));
        toll.setAmountDiscounted(BigDecimal.ZERO);
        tollInfoService.save(toll);

        List<Parameter> params = new ArrayList<>();
        params.add(new Parameter("a.company_id", "=", COMPANY_ID));
        params.add(new Parameter("a.update_date", "between",
                new Object[]{dateTime(startOfDay()), dateTime(daysFromNow(1))}));

        Page<WorkLoad> page = tollInfoService.getWorkload(params, 0, 50, null);
        assertTrue("挂号费收费单不应因未接诊而从工作量中消失", page.getTotal() > 0);
        WorkLoad row = page.getRows().stream()
                .filter(r -> "未归属".equals(r.getName()) || userService.get(DOCTOR_ID).getName().equals(r.getName()))
                .findFirst().orElse(null);
        assertNotNull("应能查到该挂号费对应的工作量行", row);
        assertTrue("工作量金额应包含挂号费 10 元",
                row.getGrossAmount() != null && row.getGrossAmount().compareTo(new BigDecimal("10.00")) >= 0);

        WorkLoadStat stat = tollInfoService.getWorkLoadStat(params, 0, 50, null);
        assertNotNull(stat);
        assertTrue("汇总金额应包含挂号费 10 元",
                stat.getGrossAmount() != null && stat.getGrossAmount().compareTo(new BigDecimal("10.00")) >= 0);
    }
}
