package com.geeke.flow;

import com.geeke.outpatient.entity.DrugStuffEvt;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelDetail;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.RecipelInfoEvt;
import com.geeke.outpatient.entity.Registration;
import com.geeke.toll.entity.TollEvt;
import com.geeke.toll.entity.TollInfo;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Date;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 收费计算：折扣、重复收费拦截、盘点期间收费拦截、零售收费。
 */
public class ChargeCalculationFlowTest extends FlowTestSupport {

    @Test
    public void discountedChargeWritesReceivableReceivedAndDetailPayment() throws Exception {
        Patient patient = newPatient("折扣收费患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);

        charge(registration, patient, info, 0.9F, "payType_0");

        BigDecimal receivable = jdbcTemplate.queryForObject(
                "select amount_receivable from toll_info where recipel_id = ? and amount_status = 'amountStatus_1' limit 1",
                BigDecimal.class, info.getId());
        BigDecimal received = jdbcTemplate.queryForObject(
                "select amount_received from toll_info where recipel_id = ? and amount_status = 'amountStatus_1' limit 1",
                BigDecimal.class, info.getId());
        BigDecimal discounted = jdbcTemplate.queryForObject(
                "select amount_discounted from toll_info where recipel_id = ? and amount_status = 'amountStatus_1' limit 1",
                BigDecimal.class, info.getId());
        BigDecimal actual = jdbcTemplate.queryForObject(
                "select actual_payment from recipel_detail where recipel_info_id = ?",
                BigDecimal.class, info.getId());

        assertEquals(0, receivable.compareTo(new BigDecimal("40.00")));
        assertEquals(0, received.compareTo(new BigDecimal("36.00")));
        assertEquals(0, discounted.compareTo(new BigDecimal("4.00")));
        assertEquals(0, actual.compareTo(new BigDecimal("36.00")));

        BigDecimal receivedTotal = jdbcTemplate.queryForObject(
                "select amount_received_total from recipel_info where id = ?",
                BigDecimal.class, info.getId());
        assertEquals(0, receivedTotal.compareTo(new BigDecimal("36.00")));

        String payType = jdbcTemplate.queryForObject(
                "select payment_type from toll_info where recipel_id = ? and amount_status = 'amountStatus_1' limit 1",
                String.class, info.getId());
        assertEquals("payType_0", payType);
    }

    @Test
    public void duplicateChargeIsRejected() throws Exception {
        Patient patient = newPatient("重复收费患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info);

        try {
            charge(registration, patient, info);
            fail("同一处方重复收费应被拒绝");
        } catch (RuntimeException expected) {
            assertTrue(expected.getMessage() == null || expected.getMessage().contains("重复提交"));
        }

        Integer tolls = jdbcTemplate.queryForObject(
                "select count(*) from toll_info where recipel_id = ? and amount_status = 'amountStatus_1'",
                Integer.class, info.getId());
        assertEquals(Integer.valueOf(1), tolls);
    }

    @Test
    public void chargeIsBlockedDuringInventoryVerification() throws Exception {
        Patient patient = newPatient("盘点收费拦截患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);
        inventoryVerificationService.save("0", "0");

        try {
            charge(registration, patient, info);
            fail("盘点期间收费应被拒绝");
        } catch (RuntimeException expected) {
            assertTrue(expected.getMessage() == null || expected.getMessage().contains("盘点"));
        }

        Integer tolls = jdbcTemplate.queryForObject(
                "select count(*) from toll_info where recipel_id = ?",
                Integer.class, info.getId());
        assertEquals(Integer.valueOf(0), tolls);
    }

    @Test
    public void retailChargeCreatesRetailPrescriptionAndOccupiesStock() {
        Patient patient = newPatient("零售收费患者");
        stockIn(DRUG_ID, 100, daysFromNow(365));

        RecipelInfoEvt infoEvt = new RecipelInfoEvt();
        RecipelInfo info = new RecipelInfo();
        info.setName("西药处方1");
        info.setRecipelType(dict("recipelType_0"));
        info.setFee(new BigDecimal("40.00"));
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
        detail.setAllFee(new BigDecimal("40.00"));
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
        tollInfo.setDiscount(1.0F);
        tollInfo.setAmountReceivable(new BigDecimal("40.00"));
        tollInfo.setAmountReceived(new BigDecimal("40.00"));

        TollEvt evt = new TollEvt();
        evt.setTollInfo(tollInfo);
        evt.setRecipelInfos(Collections.singletonList(infoEvt));
        evt.setChargeStatus("2");
        tollInfoService.saveToll(evt, "null");

        Integer tolls = jdbcTemplate.queryForObject(
                "select count(*) from toll_info where toll_type = 'tollType_5' and company_id = ?",
                Integer.class, COMPANY_ID);
        assertTrue("应生成零售收费单", tolls != null && tolls >= 1);

        Integer retailRecipels = jdbcTemplate.queryForObject(
                "select count(*) from recipel_info where recipel_type = 'recipelType_5' and company_id = ?",
                Integer.class, COMPANY_ID);
        assertTrue("应生成零售处方", retailRecipels != null && retailRecipels >= 1);

        BigDecimal occupy = jdbcTemplate.queryForObject(
                "select occupy_stock from medicinal_stock_control where drug_stuff_id = ? and company_id = ?",
                BigDecimal.class, DRUG_ID, COMPANY_ID);
        assertNotNull(occupy);
        assertEquals(0, occupy.compareTo(new BigDecimal("10")));
    }
}
