package com.geeke.flow;

import com.geeke.outpatient.entity.scheduling;
import com.geeke.outpatient.service.schedulingService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Date;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

/**
 * 功能：医生排班（排班记录保存与查询）。
 */
public class SchedulingFlowTest extends FlowTestSupport {

    @Autowired
    private schedulingService schedulingService;

    @Test
    public void schedulingRowCanBeSavedAndLoaded() {
        scheduling entity = new scheduling();
        entity.setCompanyid(COMPANY_ID);
        entity.setUserid(DOCTOR_ID);
        entity.setSchedulingtime(new Date());
        entity.setTimeid("1");
        entity.setIsLocked("0");

        schedulingService.save(entity);
        assertNotNull(entity.getId());

        scheduling loaded = schedulingService.get(entity.getId());
        assertNotNull(loaded);
        assertEquals(COMPANY_ID, loaded.getCompanyid());
        assertEquals(DOCTOR_ID, loaded.getUserid());
    }
}
