package com.geeke.flow;

import com.geeke.common.dao.ParamConfigDao;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.Registration;
import com.geeke.queue.dao.QueueTicketDao;
import com.geeke.queue.entity.QueueTicket;
import com.geeke.queue.service.QueueTicketService;
import com.geeke.queue.vo.QueueBoardVO;
import com.geeke.queue.vo.QueueCallVO;
import com.geeke.queue.vo.QueueMineVO;
import com.geeke.queue.vo.QueueRoomVO;
import com.geeke.queue.vo.QueueTicketVO;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 流程：扫码/现场登记后的自动排号、医生叫号、空叫同步大屏。
 */
public class QueueFlowTest extends FlowTestSupport {

    private static final String SCREEN_TOKEN = "test-screen-token-0000000001";

    @Autowired
    private QueueTicketService queueTicketService;

    @Autowired
    private QueueTicketDao queueTicketDao;

    @Autowired
    private ParamConfigDao paramConfigDao;

    @Before
    public void prepareScreenToken() {
        int rows = paramConfigDao.update(COMPANY_ID, "queueScreenToken", SCREEN_TOKEN, "test");
        if (rows == 0) {
            paramConfigDao.insert("9000000000000000002", COMPANY_ID,
                    "queueScreenToken", SCREEN_TOKEN, "test");
        }
    }

    @Test
    public void numbersAreAllocatedInSignInOrder() {
        Registration first = newRegistration(newPatient("排队甲"));
        Registration second = newRegistration(newPatient("排队乙"));

        queueTicketService.ensureTickets(COMPANY_ID, today());
        queueTicketService.ensureTickets(COMPANY_ID, today());

        QueueTicket t1 = queueTicketDao.getEntityByRegistrationId(first.getId());
        QueueTicket t2 = queueTicketDao.getEntityByRegistrationId(second.getId());
        assertNotNull(t1);
        assertNotNull(t2);
        assertEquals(Integer.valueOf(1), t1.getTicketNo());
        assertEquals(Integer.valueOf(2), t2.getTicketNo());

        List<QueueTicketVO> all = queueTicketDao.listByDate(COMPANY_ID, today());
        long mine = all.stream().filter(v -> DOCTOR_ID.equals(v.getDoctorId())).count();
        assertEquals(2L, mine);
    }

    @Test
    public void callNextFinishesPreviousTicket() {
        Registration first = newRegistration(newPatient("叫号甲"));
        Registration second = newRegistration(newPatient("叫号乙"));
        queueTicketService.ensureTickets(COMPANY_ID, today());

        QueueTicketVO called1 = queueTicketService.callNext(COMPANY_ID, DOCTOR_ID, "医生001");
        assertNotNull(called1);
        assertEquals("001", called1.getTicketNo());

        QueueTicketVO called2 = queueTicketService.callNext(COMPANY_ID, DOCTOR_ID, "医生001");
        assertNotNull(called2);
        assertEquals("002", called2.getTicketNo());

        QueueTicket finished = queueTicketDao.getEntityByRegistrationId(first.getId());
        assertEquals("3", finished.getStatus());
        QueueTicket current = queueTicketDao.getEntityByRegistrationId(second.getId());
        assertEquals("1", current.getStatus());
        assertEquals(Integer.valueOf(1), current.getCallCount());
    }

    @Test
    public void emptyCallClearsCurrentAndBoardShowsIdle() {
        newRegistration(newPatient("空叫甲"));
        queueTicketService.ensureTickets(COMPANY_ID, today());

        QueueTicketVO called = queueTicketService.callNext(COMPANY_ID, DOCTOR_ID, "医生001");
        assertNotNull(called);

        QueueTicketVO empty = queueTicketService.callNext(COMPANY_ID, DOCTOR_ID, "医生001");
        assertNull(empty);

        QueueBoardVO board = queueTicketService.board(COMPANY_ID);
        QueueRoomVO room = board.getRooms().stream()
                .filter(r -> DOCTOR_ID.equals(r.getDoctorId()))
                .findFirst().orElse(null);
        assertNotNull(room);
        assertEquals("idle", room.getState());
        assertNull(room.getCurrent());
        assertEquals(Integer.valueOf(0), room.getWaiting());
    }

    @Test
    public void emptyCallMarksPassedInsteadOfFinishedAndCanBeRecalled() {
        Registration registration = newRegistration(newPatient("空叫过号甲"));
        queueTicketService.ensureTickets(COMPANY_ID, today());

        QueueTicketVO called = queueTicketService.callNext(COMPANY_ID, DOCTOR_ID, "医生001");
        assertNotNull(called);
        QueueTicketVO empty = queueTicketService.callNext(COMPANY_ID, DOCTOR_ID, "医生001");
        assertNull(empty);

        QueueTicket ticket = queueTicketDao.getEntityByRegistrationId(registration.getId());
        assertEquals("空叫应置为过号而不是已就诊", "2", ticket.getStatus());

        QueueTicketVO recalled = queueTicketService.recall(COMPANY_ID, ticket.getId(), "医生001");
        assertNotNull(recalled);
        assertEquals("1", recalled.getStatus());
    }

    @Test
    public void passRemovesNumberFromWaiting() {
        Registration first = newRegistration(newPatient("过号甲"));
        newRegistration(newPatient("过号乙"));
        queueTicketService.ensureTickets(COMPANY_ID, today());

        QueueTicket firstTicket = queueTicketDao.getEntityByRegistrationId(first.getId());
        queueTicketService.pass(COMPANY_ID, firstTicket.getId(), "医生001");

        QueueTicketVO called = queueTicketService.callNext(COMPANY_ID, DOCTOR_ID, "医生001");
        assertNotNull(called);
        assertEquals("002", called.getTicketNo());
    }

    @Test
    public void boardMasksPatientNameAndChecksToken() {
        newRegistration(newPatient("脱敏甲"));
        queueTicketService.ensureTickets(COMPANY_ID, today());
        queueTicketService.callNext(COMPANY_ID, DOCTOR_ID, "医生001");

        assertTrue(queueTicketService.checkBoardToken(COMPANY_ID, SCREEN_TOKEN));
        assertFalse(queueTicketService.checkBoardToken(COMPANY_ID, "wrong"));
        assertFalse(queueTicketService.checkBoardToken(COMPANY_ID, null));

        QueueBoardVO board = queueTicketService.board(COMPANY_ID);
        QueueRoomVO room = board.getRooms().stream()
                .filter(r -> DOCTOR_ID.equals(r.getDoctorId()))
                .findFirst().orElse(null);
        assertNotNull(room);
        assertEquals("calling", room.getState());
        assertNotNull(room.getCurrent());
        assertTrue(room.getCurrent().getPatientName().endsWith("*"));
        assertTrue(board.isMaskName());
    }

    @Test
    public void mineReturnsCurrentAndWaitingNumbers() {
        newRegistration(newPatient("工作台甲"));
        newRegistration(newPatient("工作台乙"));
        queueTicketService.ensureTickets(COMPANY_ID, today());

        QueueTicketVO called = queueTicketService.callNext(COMPANY_ID, DOCTOR_ID, "医生001");
        assertNotNull(called);

        QueueMineVO mine = queueTicketService.mine(COMPANY_ID, DOCTOR_ID, DOCTOR_ID);
        assertNotNull(mine.getCurrent());
        assertEquals("002", mine.getWaitingNos().get(0));
        assertEquals(Integer.valueOf(1), mine.getWaiting());
        assertFalse(mine.getEmpty());
    }

    @Test
    public void callSpecificPatientFinishesCurrent() {
        Registration first = newRegistration(newPatient("指定甲"));
        Registration second = newRegistration(newPatient("指定乙"));
        queueTicketService.ensureTickets(COMPANY_ID, today());

        QueueTicketVO firstCall = queueTicketService.callNext(COMPANY_ID, DOCTOR_ID, "医生001");
        assertEquals("001", firstCall.getTicketNo());

        QueueTicketVO specific = queueTicketService.callRegistration(
                COMPANY_ID, DOCTOR_ID, second.getId(), "医生001");
        assertEquals("002", specific.getTicketNo());

        QueueTicket finished = queueTicketDao.getEntityByRegistrationId(first.getId());
        assertEquals("3", finished.getStatus());
        QueueTicket current = queueTicketDao.getEntityByRegistrationId(second.getId());
        assertEquals("1", current.getStatus());
    }

    @Test
    public void recallIncrementsCallCountAndKeepsCurrent() {
        newRegistration(newPatient("重呼甲"));
        queueTicketService.ensureTickets(COMPANY_ID, today());

        QueueTicketVO called = queueTicketService.callNext(COMPANY_ID, DOCTOR_ID, "医生001");
        assertNotNull(called);
        QueueTicketVO recalled = queueTicketService.recall(COMPANY_ID, called.getTicketId(), "医生001");

        assertEquals("1", recalled.getStatus());
        assertEquals(Integer.valueOf(2), recalled.getCallCount());
    }

    @Test
    public void boardRecentHasNoDuplicateAndExcludesCurrent() {
        newRegistration(newPatient("最近甲"));
        newRegistration(newPatient("最近乙"));
        queueTicketService.ensureTickets(COMPANY_ID, today());

        QueueTicketVO firstCall = queueTicketService.callNext(COMPANY_ID, DOCTOR_ID, "医生001");
        queueTicketService.recall(COMPANY_ID, firstCall.getTicketId(), "医生001");
        QueueTicketVO secondCall = queueTicketService.callNext(COMPANY_ID, DOCTOR_ID, "医生001");
        assertEquals("002", secondCall.getTicketNo());

        QueueBoardVO board = queueTicketService.board(COMPANY_ID);
        QueueRoomVO room = board.getRooms().stream()
                .filter(r -> DOCTOR_ID.equals(r.getDoctorId()))
                .findFirst().orElse(null);
        assertNotNull(room);
        assertNotNull(room.getCurrent());
        assertEquals("002", room.getCurrent().getTicketNo());
        assertFalse(room.getRecent().isEmpty());
        Set<String> keys = new HashSet<>();
        for (QueueCallVO call : room.getRecent()) {
            String key = call.getTicketNo() + "|" + call.getCalledAt();
            assertTrue("最近叫号不应重复: " + key, keys.add(key));
            assertNotEquals("最近叫号不应包含当前号", "002", call.getTicketNo());
        }
        assertEquals(1, room.getRecent().size());
    }

    @Test
    public void mineAutoSelectsDoctorForNonDoctorUser() {
        newRegistration(newPatient("自动选医生甲"));
        queueTicketService.ensureTickets(COMPANY_ID, today());

        QueueMineVO mine = queueTicketService.mine(COMPANY_ID, SUPER_ID, SUPER_ID);
        assertFalse(mine.isCurrentUserIsDoctor());
        assertNotNull(mine.getDoctorId());
        assertFalse(mine.getDoctors().isEmpty());
        assertTrue(mine.getWaiting() >= 1);
        assertEquals(DOCTOR_ID, mine.getDoctorId());
    }

    @Test
    public void aheadCountsOnlyWaitingBeforeTicket() {
        Registration first = newRegistration(newPatient("前面计数甲"));
        Registration second = newRegistration(newPatient("前面计数乙"));
        queueTicketService.ensureTickets(COMPANY_ID, today());
        QueueTicket t1 = queueTicketDao.getEntityByRegistrationId(first.getId());
        QueueTicket t2 = queueTicketDao.getEntityByRegistrationId(second.getId());

        assertEquals(0, queueTicketService.ahead(COMPANY_ID, DOCTOR_ID, today(), t1.getTicketNo()));
        assertEquals(1, queueTicketService.ahead(COMPANY_ID, DOCTOR_ID, today(), t2.getTicketNo()));

        queueTicketService.callNext(COMPANY_ID, DOCTOR_ID, "医生001");
        assertEquals(0, queueTicketService.ahead(COMPANY_ID, DOCTOR_ID, today(), t2.getTicketNo()));
    }

    private String today() {
        return LocalDate.now().toString();
    }
}
