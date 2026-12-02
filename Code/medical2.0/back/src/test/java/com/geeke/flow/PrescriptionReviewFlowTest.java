package com.geeke.flow;

import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.RecipelInfoReview;
import com.geeke.outpatient.entity.Registration;
import com.geeke.outpatient.service.RecipelInfoReviewService;
import com.geeke.outpatient.vo.PrescriptionStatisticsVO;
import com.geeke.outpatient.vo.ReviewVO;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 药师审方：审方记录、审方表单、处方审核统计。
 */
public class PrescriptionReviewFlowTest extends FlowTestSupport {

    @Autowired
    private RecipelInfoReviewService reviewService;

    @Test
    public void pharmacistReviewIsSavedAndReviewFormReturnsDetails() throws Exception {
        Patient patient = newPatient("审方患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);

        RecipelInfoReview review = new RecipelInfoReview();
        review.setRecipelInfo(info);
        review.setReviewResult(1);
        review.setReviewContent("处方合理");
        review.setReviewerName("药师001");
        review.setReviewStatus(1);
        reviewService.save(review);
        assertNotNull(review.getId());

        RecipelInfoReview reloaded = reviewService.getByRecipelInfoId(info.getId());
        assertNotNull(reloaded);
        assertEquals("处方合理", reloaded.getReviewContent());
        assertEquals(Integer.valueOf(1), reloaded.getReviewStatus());

        ReviewVO vo = reviewService.reviewForm(info.getId());
        assertNotNull(vo);
        assertNotNull(vo.getRecipelInfoReview());
        assertEquals("处方合理", vo.getRecipelInfoReview().getReviewContent());
        assertNotNull("审方表单应返回处方明细", vo.getRecipelDetails());
        assertEquals(1, vo.getRecipelDetails().size());
    }

    @Test
    public void prescriptionStatisticsCountsReviewedPrescriptions() throws Exception {
        Patient patient = newPatient("审方统计患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);

        RecipelInfoReview review = new RecipelInfoReview();
        review.setRecipelInfo(info);
        review.setReviewResult(1);
        review.setReviewContent("合理");
        review.setReviewerName("药师001");
        review.setReviewStatus(1);
        reviewService.save(review);

        String parentId = companyService.get(COMPANY_ID).getParent().getId();
        PrescriptionStatisticsVO stat = reviewService.prescriptionStatistics(
                parentId, dateTime(startOfDay()), dateTime(daysFromNow(1)));

        assertNotNull(stat);
        assertTrue("应统计到已点评处方", Integer.parseInt(stat.getAlreadyReviewed()) >= 1);
        assertTrue("合格处方数应 >= 1", Integer.parseInt(stat.getGood()) >= 1);
        assertNotNull("合格率应可计算", stat.getRate());
    }
}
