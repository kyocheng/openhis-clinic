package com.geeke.flow;

import com.geeke.outpatient.entity.scheduling;
import com.geeke.outpatient.service.schedulingService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.sql.Date;

import static org.junit.Assert.assertEquals;

/**
 * 排班时段回归：同一医生同一天的不同 timeid 应能分别排班、分别删除。
 */
public class SchedulingSlotRegressionTest extends FlowTestSupport {

    @Autowired
    private schedulingService schedulingService;

    @Test
    public void duplicateCheckAndDeleteArePerTimeSlot() {
        long slot1 = Long.MAX_VALUE - 11;
        long slot2 = Long.MAX_VALUE - 12;
        Date day = Date.valueOf("2026-12-10");
        insertSlot(slot1, day, "1");
        insertSlot(slot2, day, "2");

        scheduling query = new scheduling();
        query.setCompanyid(COMPANY_ID);
        query.setUserid(DOCTOR_ID);
        query.setSchedulingtime(day);

        query.setTimeid("1");
        assertEquals("时段 1 只应命中一条", 1, schedulingService.listcount(query));
        query.setTimeid("2");
        assertEquals("时段 2 只应命中一条", 1, schedulingService.listcount(query));

        scheduling delete = new scheduling();
        delete.setCompanyid(COMPANY_ID);
        delete.setUserid(DOCTOR_ID);
        delete.setSchedulingtime(day);
        delete.setTimeid("1");
        schedulingService.delete(delete);

        assertEquals("只应删除时段 1", "1", delFlag(slot1));
        assertEquals("时段 2 应保留", "0", delFlag(slot2));
    }

    private void insertSlot(long id, Date day, String timeId) {
        jdbcTemplate.update("insert into scheduling_data "
                        + "(ID, company_id, userid, schedulingtime, timeid, create_by, create_date, del_flag, is_locked) "
                        + "values (?,?,?,?,?, 'test', now(), '0', '0')",
                id, COMPANY_ID, DOCTOR_ID, day, timeId);
    }

    private String delFlag(long id) {
        return jdbcTemplate.queryForObject(
                "select del_flag from scheduling_data where ID = ?", String.class, id);
    }
}
