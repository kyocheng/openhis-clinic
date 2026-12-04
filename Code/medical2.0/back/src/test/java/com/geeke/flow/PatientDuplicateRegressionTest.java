package com.geeke.flow;

import com.geeke.config.exception.CommonJsonException;
import com.geeke.outpatient.entity.Patient;
import org.junit.Test;

import static org.junit.Assert.fail;

/**
 * 患者查重回归：同诊所内手机号不允许重复（新增与修改都要生效）。
 */
public class PatientDuplicateRegressionTest extends FlowTestSupport {

    @Test
    public void duplicatePhoneOnInsertIsRejected() {
        Patient first = newPatient("查重甲");
        Patient second = new Patient();
        second.setCompany(companyService.get(COMPANY_ID));
        second.setName("查重乙");
        second.setGender(dict("gender_1"));
        second.setAge("30");
        second.setMonth("0");
        second.setCard("");
        second.setPhone(first.getPhone());

        try {
            patientService.save(second);
            fail("同诊所重复手机号应被拒绝");
        } catch (CommonJsonException expected) {
            // expected
        }
    }

    @Test
    public void duplicatePhoneOnUpdateIsRejected() {
        Patient first = newPatient("查重丙");
        Patient second = newPatient("查重丁");

        first.setPhone(second.getPhone());
        try {
            patientService.save(first);
            fail("修改为他人手机号应被拒绝");
        } catch (CommonJsonException expected) {
            // expected
        }
    }
}
