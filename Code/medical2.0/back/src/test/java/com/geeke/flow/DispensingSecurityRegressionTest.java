package com.geeke.flow;

import com.geeke.config.exception.CommonJsonException;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.Registration;
import com.geeke.stock.entity.DispensingEvt;
import com.geeke.stock.service.SupplierStockService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/**
 * 发药/退药归属回归：不能用挂号 B 去退挂号 A 的处方。
 */
public class DispensingSecurityRegressionTest extends FlowTestSupport {

    @Autowired
    private SupplierStockService supplierStockService;

    @Test
    public void returnRejectsPrescriptionFromAnotherRegistration() throws Exception {
        Patient patientA = newPatient("挂号A患者");
        Registration registrationA = newRegistration(patientA);
        Patient patientB = newPatient("挂号B患者");
        Registration registrationB = newRegistration(patientB);
        stockIn(DRUG_ID, 100, daysFromNow(365));

        RecipelInfo info = prescribe(registrationA, patientA, 10);
        charge(registrationA, patientA, info);
        supplierStockService.updateStock(dispensingEvt(registrationA, info, "0", "1"));

        try {
            supplierStockService.updateStock(dispensingEvt(registrationB, info, "1", "2"));
            fail("跨挂号退药应被拒绝");
        } catch (CommonJsonException expected) {
            // expected
        }

        assertEquals("越权退药不得改变处方状态", "1",
                recipelInfoService.get(info.getId()).getIsDispension());
    }

    private DispensingEvt dispensingEvt(Registration registration, RecipelInfo info,
                                        String type, String status) {
        DispensingEvt evt = new DispensingEvt();
        evt.setRegistrationId(registration.getId());
        evt.setRecipelInfoIdList(Collections.singletonList(info.getId()));
        evt.setDispensingType(type);
        evt.setDispensingStatus(status);
        return evt;
    }
}
