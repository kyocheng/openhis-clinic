package com.geeke.flow;

import com.geeke.outpatient.entity.DrugStuffEvt;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelDetail;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.Registration;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.Date;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 挂号生命周期：退号、超时失效、快速接诊。
 */
public class RegistrationLifecycleFlowTest extends FlowTestSupport {

    @Test
    public void refundRegistrationFeeUpdatesStatusAndRefundFields() {
        Patient patient = newPatient("退号患者");
        Registration registration = newRegistration(patient);
        Date exitDate = new Date();

        int rows = registrationService.refundRegistrationPay(
                registration.getId(), "registrationStatus_2", "payType_0", "患者取消", exitDate);
        assertEquals(1, rows);

        Registration saved = registrationService.get(registration.getId());
        assertEquals("registrationStatus_2", saved.getStatus().getValue());
        assertEquals("payType_0", jdbcTemplate.queryForObject(
                "select refund_registration_pay_type from registration where id = ?",
                String.class, registration.getId()));
        assertEquals("患者取消", jdbcTemplate.queryForObject(
                "select refund_registration_remarks from registration where id = ?",
                String.class, registration.getId()));
        assertNotNull(jdbcTemplate.queryForObject(
                "select exit_number_date from registration where id = ?",
                Date.class, registration.getId()));
    }

    @Test
    public void stalePendingRegistrationIsAutoExpired() {
        Patient patient = newPatient("过期挂号患者");
        Registration registration = newRegistration(patient);
        jdbcTemplate.update("update registration set create_date = ? where id = ?",
                new Date(System.currentTimeMillis() - 2L * 24 * 3600 * 1000), registration.getId());

        registrationService.updateStatusByCompanyId(COMPANY_ID);

        String status = jdbcTemplate.queryForObject(
                "select status from registration where id = ?", String.class, registration.getId());
        assertEquals("registrationStatus_4", status);
    }

    @Test
    public void quickVisitCreatesPatientRegistrationAndPrescription() throws Exception {
        stockIn(DRUG_ID, 100, daysFromNow(365));

        Patient patient = new Patient();
        patient.setCompany(companyService.get(COMPANY_ID));
        patient.setName("快速接诊患者");
        patient.setGender(dict("gender_1"));
        patient.setAge("30");
        patient.setMonth("0");
        patient.setCard("");
        patient.setPhone("13900009999");

        RecipelInfo info = new RecipelInfo();
        info.setName("西药处方1");
        info.setRecipelType(dict("recipelType_0"));
        info.setFee(new BigDecimal("40.00"));

        RecipelDetail detail = new RecipelDetail();
        DrugStuffEvt drug = new DrugStuffEvt();
        drug.setDrugStuffId(DRUG_ID);
        detail.setDrugStuffId(drug);
        detail.setStuffType("0");
        detail.setSingleDosage(BigDecimal.ONE);
        detail.setTotal(10);
        detail.setUnitPrice(DRUG_PRICE);
        detail.setAllFee(new BigDecimal("40.00"));
        detail.setIsExtra(0);
        detail.setSeq(1);
        detail.setIsUnpackSell(0);
        detail.setFrequency(dict("chineseMedicineRecipelTakeFrequency_1"));
        detail.setDays(dict("chineseMedicineRecipelDays_1"));
        detail.setWesternMedicineUse(dict("westernMedicineUse_0"));

        Registration registration = quickVisit(patient, info, detail);
        assertNotNull("快速接诊应生成挂号单", registration);
        assertNotNull("快速接诊应生成患者", registration.getPatientId());
        assertEquals("registrationSource_2", registration.getSource().getValue());
        assertEquals("registrationStatus_1", registration.getStatus().getValue());
        assertEquals(0, registration.getRegistrationFee().compareTo(BigDecimal.ZERO));

        Integer prescriptions = jdbcTemplate.queryForObject(
                "select count(*) from recipel_info where registration_id = ? and charge_status = 0",
                Integer.class, registration.getId());
        assertEquals(Integer.valueOf(1), prescriptions);

        BigDecimal occupy = jdbcTemplate.queryForObject(
                "select occupy_stock from medicinal_stock_control where drug_stuff_id = ? and company_id = ?",
                BigDecimal.class, DRUG_ID, COMPANY_ID);
        assertTrue("快速接诊开方应预占库存", occupy.compareTo(new BigDecimal("10")) == 0);
    }
}
