package com.geeke.flow;

import com.alibaba.fastjson.JSONObject;
import com.geeke.outpatient.controller.schedulingController;
import com.geeke.outpatient.entity.scheduling;
import com.geeke.outpatient.service.schedulingService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;

import java.util.Date;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

/**
 * 功能：医生排班（排班记录保存与查询）。
 */
public class SchedulingFlowTest extends FlowTestSupport {

    @Autowired
    private schedulingService schedulingService;

    @Autowired
    private schedulingController schedulingController;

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

    @Test
    public void duplicateScheduleForSameDoctorAndTimeIsRejected() {
        Date time = new Date((System.currentTimeMillis() / 1000) * 1000);
        scheduling first = newSchedule(time);
        ResponseEntity<JSONObject> firstResponse = schedulingController.save(first);
        assertNotNull("首次排班应成功", firstResponse.getBody().get("data"));

        scheduling second = newSchedule(time);
        ResponseEntity<JSONObject> secondResponse = schedulingController.save(second);
        assertEquals("重复排班应返回空 ID", null, secondResponse.getBody().get("data"));

        assertEquals(1, schedulingService.listcount(second));
    }

    @Test
    public void deletedScheduleIsExcludedFromDuplicateCheck() {
        Date time = new Date((System.currentTimeMillis() / 1000) * 1000);
        scheduling entity = newSchedule(time);
        schedulingService.save(entity);
        assertEquals(1, schedulingService.listcount(entity));

        schedulingService.delete(entity);

        String delFlag = jdbcTemplate.queryForObject(
                "select del_flag from scheduling_data where id = ?", String.class, entity.getId());
        assertEquals("1", delFlag);
        assertEquals(0, schedulingService.listcount(entity));
    }

    private scheduling newSchedule(Date time) {
        scheduling entity = new scheduling();
        entity.setCompanyid(COMPANY_ID);
        entity.setUserid(DOCTOR_ID);
        entity.setSchedulingtime(time);
        entity.setTimeid("1");
        entity.setIsLocked("0");
        return entity;
    }
}
