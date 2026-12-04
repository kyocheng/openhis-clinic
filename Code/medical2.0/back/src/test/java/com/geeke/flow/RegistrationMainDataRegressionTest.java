package com.geeke.flow;

import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.Registration;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * 挂号主数据回归：普通保存不能把 “处方已全部作废” 标记重置为 0。
 */
public class RegistrationMainDataRegressionTest extends FlowTestSupport {

    @Test
    public void savingRegistrationDoesNotResetRecipeStatus() {
        Patient patient = newPatient("处方状态保留患者");
        Registration registration = newRegistration(patient);
        registrationService.updateRecipeStatus(registration.getId());

        Registration loaded = registrationService.get(registration.getId());
        assertEquals("1", loaded.getRecipeStatus());

        registrationService.save(loaded);

        String status = jdbcTemplate.queryForObject(
                "select recipe_status from registration where id = ?", String.class, registration.getId());
        assertEquals("保存挂号不应重置处方作废标记", "1", status);
    }
}
