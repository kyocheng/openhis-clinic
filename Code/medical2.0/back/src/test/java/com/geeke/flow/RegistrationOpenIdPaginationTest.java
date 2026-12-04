package com.geeke.flow;

import com.geeke.common.data.Page;
import com.geeke.common.data.Parameter;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.Registration;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;

/**
 * 微信就诊记录分页回归：
 * - offset 是行偏移，不能再乘 limit；
 * - 末页不能越界；
 * - 同一毫秒更新的多条记录不能被 TreeSet 去重丢失。
 */
public class RegistrationOpenIdPaginationTest extends FlowTestSupport {

    @Test
    public void lastPageDoesNotOverflowAndAllRecordsAreKept() {
        Patient patient = newPatient("openId分页患者");
        jdbcTemplate.update("update patient set open_id=? where id=?", "openid-pagination-test", patient.getId());
        for (int i = 0; i < 12; i++) {
            newRegistration(patient);
        }

        List<Parameter> params = new ArrayList<>();
        params.add(new Parameter("company_id", "=", COMPANY_ID));
        params.add(new Parameter("open_id", "=", "openid-pagination-test"));

        Page<Registration> page = registrationService.getRegistrationByOpenId(params, 10, 10, "");
        assertEquals(12L, page.getTotal());
        assertEquals(2, page.getRows().size());
    }
}
