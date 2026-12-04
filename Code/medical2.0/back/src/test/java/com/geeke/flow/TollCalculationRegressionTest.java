package com.geeke.flow;

import com.geeke.config.exception.CommonJsonException;
import com.geeke.outpatient.entity.DrugStuffEvt;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelDetail;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.RecipelInfoEvt;
import com.geeke.outpatient.entity.ReceptionEvt;
import com.geeke.outpatient.entity.Registration;
import com.geeke.toll.entity.TollEvt;
import com.geeke.toll.entity.TollInfo;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 收费金额回归：
 * - 折扣 0 不再把明细实付清零；
 * - 零售 8/10 折不再按 8/10 倍计算；
 * - 退费不改写历史明细实付；
 * - 未收费不能退费、不能重复退费，退费后允许重新收费。
 */
public class TollCalculationRegressionTest extends FlowTestSupport {

    @Test
    public void zeroDiscountKeepsFullDetailPayment() throws Exception {
        Patient patient = newPatient("零折扣患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);

        charge(registration, patient, info, 0F, null);

        assertEquals(0, amount("amount_received", info.getId()).compareTo(new BigDecimal("40.00")));
        assertEquals(0, detailPayment(info.getId()).compareTo(new BigDecimal("40.00")));
    }

    @Test
    public void retailTenPointDiscountIsNotTenTimes() {
        Patient patient = newPatient("零售十折患者");
        stockIn(DRUG_ID, 100, daysFromNow(365));

        retailCharge(patient, new BigDecimal("40.00"), 10F);

        String recipelId = latestRetailRecipelId();
        assertEquals(0, amount("amount_received", recipelId).compareTo(new BigDecimal("40.00")));
        assertEquals(0, detailPayment(recipelId).compareTo(new BigDecimal("40.00")));
    }

    @Test
    public void retailEightPointDiscountUsesPointEight() {
        Patient patient = newPatient("零售八折患者");
        stockIn(DRUG_ID, 100, daysFromNow(365));

        retailCharge(patient, new BigDecimal("40.00"), 8F);

        String recipelId = latestRetailRecipelId();
        assertEquals(0, amount("amount_received", recipelId).compareTo(new BigDecimal("32.00")));
        assertEquals(0, detailPayment(recipelId).compareTo(new BigDecimal("32.00")));
    }

    @Test
    public void refundDoesNotRewriteDetailPayment() throws Exception {
        Patient patient = newPatient("退费不改写实付患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);

        charge(registration, patient, info, 0.9F, null);
        assertEquals(0, detailPayment(info.getId()).compareTo(new BigDecimal("36.00")));

        refund(registration, patient, info);
        assertEquals("退费后历史明细实付不应被改写",
                0, detailPayment(info.getId()).compareTo(new BigDecimal("36.00")));
    }

    @Test
    public void refundOfUnchargedPrescriptionIsRejected() throws Exception {
        Patient patient = newPatient("未收费退费患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        prescribe(registration, patient, 10);

        ReceptionEvt queried = medicalRecordService.allNewQuery(registration.getId(), null);
        RecipelInfoEvt infoEvt = queried.getRecipelInfoEvtList().get(0);
        try {
            saveToll(registration, patient, queried, infoEvt, "amountStatus_2", "4", 1.0F, null);
            fail("未收费的处方不应允许退费");
        } catch (CommonJsonException expected) {
            assertTrue(expected.getMessage() == null || expected.getMessage().contains("未收费"));
        }
    }

    @Test
    public void doubleRefundIsRejected() throws Exception {
        Patient patient = newPatient("重复退费患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);

        charge(registration, patient, info);
        refund(registration, patient, info);

        try {
            refund(registration, patient, info);
            fail("同一处方不应允许重复退费");
        } catch (CommonJsonException expected) {
            assertTrue(expected.getMessage() == null || expected.getMessage().contains("未收费"));
        }
    }

    @Test
    public void prescriptionCanBeChargedAgainAfterRefund() throws Exception {
        Patient patient = newPatient("退费后重收患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);

        charge(registration, patient, info);
        refund(registration, patient, info);
        charge(registration, patient, info);

        Integer activeTolls = jdbcTemplate.queryForObject(
                "select count(*) from toll_info where recipel_id=? and amount_status='amountStatus_1' "
                        + "and return_type=0", Integer.class, info.getId());
        assertEquals(Integer.valueOf(1), activeTolls);
    }

    @Test
    public void normalTreatmentChargeDoesNotWriteMemberCardRemark() throws Exception {
        Patient patient = newPatient("诊疗备注患者");
        Registration registration = newRegistration(patient);
        com.geeke.treatment.entity.CostItem costItem = newCostItem(
                "诊疗项目A", "treatmentItemType_2", new BigDecimal("20.00"));
        RecipelInfo info = prescribeTreatment(registration, patient, costItem, 2, "诊疗项目A");

        charge(registration, patient, info);

        String remarks = jdbcTemplate.queryForObject(
                "select remarks from toll_info where recipel_id=? and amount_status='amountStatus_1' limit 1",
                String.class, info.getId());
        assertTrue("正常诊疗收费不应被标记为体验卡扣减",
                remarks == null || !"体验卡扣减".equals(remarks));
    }

    private BigDecimal amount(String column, String recipelId) {
        return jdbcTemplate.queryForObject(
                "select " + column + " from toll_info where recipel_id=? and amount_status='amountStatus_1' "
                        + "order by create_date desc limit 1",
                BigDecimal.class, recipelId);
    }

    private BigDecimal detailPayment(String recipelId) {
        return jdbcTemplate.queryForObject(
                "select actual_payment from recipel_detail where recipel_info_id=? limit 1",
                BigDecimal.class, recipelId);
    }

    private String latestRetailRecipelId() {
        return jdbcTemplate.queryForObject(
                "select id from recipel_info where recipel_type='recipelType_5' and company_id=? "
                        + "order by create_date desc limit 1",
                String.class, COMPANY_ID);
    }

    private void retailCharge(Patient patient, BigDecimal fee, Float discount) {
        RecipelInfoEvt infoEvt = new RecipelInfoEvt();
        RecipelInfo info = new RecipelInfo();
        info.setName("西药处方1");
        info.setRecipelType(dict("recipelType_0"));
        info.setFee(fee);
        info.setCompany(companyService.get(COMPANY_ID));
        infoEvt.setRecipelInfo(info);

        RecipelDetail detail = new RecipelDetail();
        DrugStuffEvt drug = new DrugStuffEvt();
        drug.setDrugStuffId(DRUG_ID);
        detail.setDrugStuffId(drug);
        detail.setStuffType("0");
        detail.setSingleDosage(BigDecimal.ONE);
        detail.setTotal(10);
        detail.setUnitPrice(DRUG_PRICE);
        detail.setAllFee(fee);
        detail.setIsExtra(0);
        detail.setSeq(1);
        detail.setIsUnpackSell(0);
        detail.setFrequency(dict("chineseMedicineRecipelTakeFrequency_1"));
        detail.setDays(dict("chineseMedicineRecipelDays_1"));
        detail.setWesternMedicineUse(dict("westernMedicineUse_0"));
        infoEvt.setRecipelDetailEvtList(Collections.singletonList(detail));

        TollInfo tollInfo = new TollInfo();
        tollInfo.setCompany(companyService.get(COMPANY_ID));
        tollInfo.setPatient(patient);
        tollInfo.setAmountStatus(dict("amountStatus_1"));
        tollInfo.setTollType(dict("tollType_5"));
        tollInfo.setPaymentType(dict("payType_0"));
        tollInfo.setDiscount(discount);
        tollInfo.setAmountReceivable(fee);
        tollInfo.setAmountReceived(fee);

        TollEvt evt = new TollEvt();
        evt.setTollInfo(tollInfo);
        evt.setRecipelInfos(Collections.singletonList(infoEvt));
        evt.setChargeStatus("2");
        tollInfoService.saveToll(evt, "null");
    }
}
