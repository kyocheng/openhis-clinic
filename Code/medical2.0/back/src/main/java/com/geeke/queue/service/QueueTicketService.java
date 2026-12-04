package com.geeke.queue.service;

import com.geeke.admin.entity.User;
import com.geeke.admin.service.UserService;
import com.geeke.common.dao.ParamConfigDao;
import com.geeke.config.exception.CommonJsonException;
import com.geeke.org.entity.ClinicOffice;
import com.geeke.org.entity.Company;
import com.geeke.org.service.CompanyService;
import com.geeke.outpatient.entity.Registration;
import com.geeke.queue.dao.QueueTicketDao;
import com.geeke.queue.entity.QueueTicket;
import com.geeke.queue.vo.QueueBoardVO;
import com.geeke.queue.vo.QueueCallVO;
import com.geeke.queue.vo.QueueDoctorVO;
import com.geeke.queue.vo.QueueMineVO;
import com.geeke.queue.vo.QueueRoomVO;
import com.geeke.queue.vo.QueueTicketVO;
import com.geeke.utils.IdGen;
import com.geeke.utils.ResultUtil;
import com.geeke.utils.StringUtils;
import com.geeke.utils.constants.ErrorEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 叫号服务。
 *
 * <p>排队号按 (company_id, doctor_id, ticket_date) 每日从 1 递增；
 * 医生在医生工作台叫号，大屏每 3 秒轮询 {@link #board(String)}。</p>
 *
 * <p>关键规则：同一医生同一时刻只有一个“当前叫号”（status=1）；
 * 叫下一位时先把旧当前号置为已完成（status=3）。如果叫号时已无候诊，
 * 当前号会被清空，大屏因此显示“暂无待叫号”。</p>
 *
 * @author openhis
 * @version 2026-12-03
 */
@Service
public class QueueTicketService {

    public static final String STATUS_WAITING = "0";
    public static final String STATUS_CALLED = "1";
    public static final String STATUS_PASSED = "2";
    public static final String STATUS_FINISHED = "3";

    private static final String CFG_SCREEN_TOKEN = "queueScreenToken";
    private static final String CFG_APPOINTMENT_TOKEN = "appointmentQrToken";
    private static final String CFG_MASK_NAME = "queueMaskName";
    private static final String CFG_VOICE = "queueVoiceEnabled";
    private static final String CFG_RECENT = "queueRecentCount";

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final SecureRandom random = new SecureRandom();

    @Autowired
    private QueueTicketDao ticketDao;

    @Autowired
    private ParamConfigDao paramConfigDao;

    @Autowired
    private CompanyService companyService;

    @Autowired
    private UserService userService;

    public static String today() {
        return LocalDate.now().format(DATE_FMT);
    }

    // ------------------------------------------------------------------
    // 发号
    // ------------------------------------------------------------------

    /**
     * 给今天进入“待就诊”但还没有票的挂号补号。
     */
    @Transactional(readOnly = false)
    public void ensureTickets(String companyId, String date) {
        List<Registration> candidates = ticketDao.listQueueCandidates(companyId, date);
        for (Registration reg : candidates) {
            try {
                issue(reg, companyId, date, "系统");
            } catch (DuplicateKeyException ignored) {
                // 并发下另一个请求已发号，唯一索引兜底
            }
        }
    }

    /**
     * 当天登记（status=0）后立即发号；已存在则直接返回。
     */
    @Transactional(readOnly = false)
    public QueueTicket issueForRegistration(Registration registration, String date, String operator) {
        if (registration == null || registration.getStatus() == null
                || !"registrationStatus_0".equals(registration.getStatus().getValue())) {
            return null;
        }
        return issue(registration, registration.getCompany().getId(), date,
                StringUtils.isBlank(operator) ? "系统" : operator);
    }

    public QueueTicket findByRegistration(String registrationId) {
        if (StringUtils.isBlank(registrationId)) {
            return null;
        }
        return ticketDao.getEntityByRegistrationId(registrationId);
    }

    public int ahead(String companyId, String doctorId, String date, int ticketNo) {
        return ticketDao.countAhead(companyId, doctorId, date, ticketNo);
    }

    public int waiting(String companyId, String doctorId, String date) {
        return ticketDao.countWaiting(companyId, doctorId, date);
    }

    private QueueTicket issue(Registration reg, String companyId, String date, String operator) {        QueueTicket existing = ticketDao.getEntityByRegistrationId(reg.getId());
        if (existing != null) {
            return existing;
        }
        String doctorId = reg.getDoctor() != null ? reg.getDoctor().getId() : null;
        if (StringUtils.isBlank(doctorId)) {
            return null;
        }
        Date now = new Date();
        for (int attempt = 0; attempt < 5; attempt++) {
            int nextNo = ticketDao.maxNo(companyId, doctorId, date) + 1;
            QueueTicket ticket = new QueueTicket();
            ticket.setId(IdGen.uuid());
            ticket.setCompany(companyRef(companyId));
            ticket.setDepartment(officeRef(reg.getClinicOffice() != null ? reg.getClinicOffice().getId() : null));
            ticket.setDoctor(userRef(doctorId));
            ticket.setRegistrationId(reg.getId());
            ticket.setTicketDate(java.sql.Date.valueOf(LocalDate.parse(date, DATE_FMT)));
            ticket.setTicketNo(nextNo);
            ticket.setStatus(STATUS_WAITING);
            ticket.setCallCount(0);
            ticket.setCreateBy(operator);
            ticket.setCreateDate(now);
            ticket.setUpdateBy(operator);
            ticket.setUpdateDate(now);
            ticket.setDelFlag("0");
            try {
                ticketDao.insert(ticket);
                return ticket;
            } catch (DuplicateKeyException e) {
                QueueTicket again = ticketDao.getEntityByRegistrationId(reg.getId());
                if (again != null) {
                    return again;
                }
                // 号码被并发占用，重试
            }
        }
        throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_50002, "排队号生成失败，请重试"));
    }

    // ------------------------------------------------------------------
    // 叫号
    // ------------------------------------------------------------------

    /**
     * 医生“叫下一位”。
     *
     * @return 新当前号；如果没有候诊患者返回 null（此时旧当前号已被结束，供大屏同步清空）
     */
    @Transactional(readOnly = false)
    public QueueTicketVO callNext(String companyId, String doctorId, String operator) {
        String date = today();
        ensureTickets(companyId, date);
        QueueTicketVO current = ticketDao.currentForUpdate(companyId, doctorId, date);
        QueueTicketVO next = ticketDao.firstWaitingForUpdate(companyId, doctorId, date);
        Date now = new Date();
        if (next == null) {
            if (current != null) {
                // 空叫说明当前患者未到，置为过号而不是已就诊，之后仍可通过“重呼”恢复
                ticketDao.passTicket(current.getTicketId(), operator, now);
            }
            return null;
        }
        if (current != null && !current.getTicketId().equals(next.getTicketId())) {
            ticketDao.finishTicket(current.getTicketId(), operator, now);
        }
        int rows = ticketDao.callTicket(next.getTicketId(), now, operator);
        if (rows == 0) {
            // 并发下被其他会话叫走，重新读取
            return ticketDao.getVOById(next.getTicketId());
        }
        return ticketDao.getVOById(next.getTicketId());
    }

    /**
     * 医生指定某位患者叫号。
     */    @Transactional(readOnly = false)
    public QueueTicketVO callRegistration(String companyId, String doctorId,
                                          String registrationId, String operator) {
        ensureTickets(companyId, today());
        QueueTicket ticket = ticketDao.getEntityByRegistrationId(registrationId);
        if (ticket == null || !"0".equals(ticket.getDelFlag())) {
            throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_50002, "该患者尚未排号，请稍后重试"));
        }
        if (!companyId.equals(ticket.getCompany().getId())) {
            throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_50002, "无权操作该叫号记录"));
        }
        if (StringUtils.isNotBlank(doctorId) && !doctorId.equals(ticket.getDoctor().getId())) {
            throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_50002, "该患者不属于当前医生"));
        }
        String date = today();
        QueueTicketVO current = ticketDao.currentForUpdate(companyId, ticket.getDoctor().getId(), date);
        Date now = new Date();
        if (current != null && !current.getTicketId().equals(ticket.getId())) {
            ticketDao.finishTicket(current.getTicketId(), operator, now);
        }
        if (STATUS_CALLED.equals(ticket.getStatus())) {
            ticketDao.recallTicket(ticket.getId(), now, operator);
        } else if (STATUS_WAITING.equals(ticket.getStatus()) || STATUS_PASSED.equals(ticket.getStatus())) {
            int rows = ticketDao.callTicket(ticket.getId(), now, operator);
            if (rows == 0) {
                throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_50002, "该患者当前不可叫号"));
            }
        } else {
            throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_50002, "该患者已就诊或已作废，不能叫号"));
        }
        return ticketDao.getVOById(ticket.getId());
    }

    @Transactional(readOnly = false)
    public QueueTicketVO recall(String companyId, String ticketId, String operator) {
        QueueTicket ticket = requireTicket(companyId, ticketId);
        Date now = new Date();
        if (STATUS_CALLED.equals(ticket.getStatus())) {
            ticketDao.recallTicket(ticketId, now, operator);
        } else if (STATUS_PASSED.equals(ticket.getStatus())) {
            int rows = ticketDao.callTicket(ticketId, now, operator);
            if (rows == 0) {
                throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_50002, "该号码当前不可重呼"));
            }
        } else {
            throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_50002, "只有当前叫号或过号可以重呼"));
        }
        return ticketDao.getVOById(ticketId);
    }

    @Transactional(readOnly = false)
    public void pass(String companyId, String ticketId, String operator) {
        requireTicket(companyId, ticketId);
        int rows = ticketDao.passTicket(ticketId, operator, new Date());
        if (rows == 0) {
            throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_50002, "该号码已结束，不能过号"));
        }
    }

    private QueueTicket requireTicket(String companyId, String ticketId) {
        QueueTicket ticket = ticketDao.getEntity(ticketId);
        if (ticket == null || !"0".equals(ticket.getDelFlag())) {
            throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_50002, "叫号记录不存在"));
        }
        if (!companyId.equals(ticket.getCompany().getId())) {
            throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_50002, "无权操作该叫号记录"));
        }
        return ticket;
    }

    // ------------------------------------------------------------------
    // 医生工作台
    // ------------------------------------------------------------------

    /**
     * 医生工作台叫号数据。
     *
     * <p>医生只能看/叫自己的队列；管理员、前台可以切换医生。
     * 传入的 doctorId 不是本机构医生时（例如管理员默认用自己 id 进入），
     * 自动挑选一个“有候诊”的医生，避免出现“大屏有号但叫号为空”。</p>
     */
    @Transactional(readOnly = false)
    public QueueMineVO mine(String companyId, String requestedDoctorId, String currentUserId) {
        String date = today();
        ensureTickets(companyId, date);
        List<QueueTicketVO> all = ticketDao.listByDate(companyId, date);

        List<User> doctorUsers = new ArrayList<>();
        try {
            List<User> queried = userService.getUserByCompanyIdAndJob(companyId, "医生");
            if (queried != null) {
                doctorUsers = queried;
            }
        } catch (Exception ignored) {
            // 医生信息查询失败时，仍按传入的 doctorId 展示
        }

        Map<String, List<QueueTicketVO>> byDoctor = new LinkedHashMap<>();
        for (QueueTicketVO vo : all) {
            byDoctor.computeIfAbsent(vo.getDoctorId(), k -> new ArrayList<>()).add(vo);
        }

        boolean currentIsDoctor = false;
        boolean requestedIsDoctor = false;
        String effectiveDoctorId = requestedDoctorId;
        String effectiveDoctorName = null;
        List<QueueDoctorVO> doctorOptions = new ArrayList<>();

        for (User user : doctorUsers) {
            if (user == null || StringUtils.isBlank(user.getId())) {
                continue;
            }
            if (user.getId().equals(currentUserId)) {
                currentIsDoctor = true;
            }
            if (user.getId().equals(requestedDoctorId)) {
                requestedIsDoctor = true;
                effectiveDoctorName = user.getName();
            }
            List<QueueTicketVO> list = byDoctor.get(user.getId());
            int waitingCount = 0;
            QueueTicketVO currentTicket = null;
            if (list != null) {
                for (QueueTicketVO vo : list) {
                    if (STATUS_WAITING.equals(vo.getStatus())
                            && "registrationStatus_0".equals(vo.getRegistrationStatus())) {
                        waitingCount++;
                    }
                    if (STATUS_CALLED.equals(vo.getStatus())
                            && ("registrationStatus_0".equals(vo.getRegistrationStatus())
                            || "registrationStatus_1".equals(vo.getRegistrationStatus()))) {
                        if (currentTicket == null || compareTime(vo.getCallTime(), currentTicket.getCallTime()) > 0) {
                            currentTicket = vo;
                        }
                    }
                }
            }
            QueueDoctorVO option = new QueueDoctorVO();
            option.setDoctorId(user.getId());
            option.setDoctorName(user.getName());
            option.setWaiting(waitingCount);
            option.setCurrentNo(currentTicket == null ? null : currentTicket.getTicketNo());
            option.setState(currentTicket != null ? "calling" : (waitingCount > 0 ? "waiting" : "idle"));
            doctorOptions.add(option);
        }

        if (!requestedIsDoctor && !doctorOptions.isEmpty()) {
            QueueDoctorVO picked = null;
            for (QueueDoctorVO option : doctorOptions) {
                if ("waiting".equals(option.getState())) {
                    picked = option;
                    break;
                }
            }
            if (picked == null) {
                for (QueueDoctorVO option : doctorOptions) {
                    if ("calling".equals(option.getState())) {
                        picked = option;
                        break;
                    }
                }
            }
            if (picked == null) {
                picked = doctorOptions.get(0);
            }
            effectiveDoctorId = picked.getDoctorId();
            effectiveDoctorName = picked.getDoctorName();
        }

        List<QueueTicketVO> tickets = new ArrayList<>();
        QueueTicketVO current = null;
        List<String> waitingNos = new ArrayList<>();
        int waiting = 0;
        if (StringUtils.isNotBlank(effectiveDoctorId)) {
            List<QueueTicketVO> list = byDoctor.get(effectiveDoctorId);
            if (list != null) {
                for (QueueTicketVO vo : list) {
                    tickets.add(vo);
                    if (STATUS_CALLED.equals(vo.getStatus())
                            && ("registrationStatus_0".equals(vo.getRegistrationStatus())
                            || "registrationStatus_1".equals(vo.getRegistrationStatus()))) {
                        if (current == null || compareTime(vo.getCallTime(), current.getCallTime()) > 0) {
                            current = vo;
                        }
                    }
                    if (STATUS_WAITING.equals(vo.getStatus())
                            && "registrationStatus_0".equals(vo.getRegistrationStatus())) {
                        waiting++;
                        if (waitingNos.size() < 5) {
                            waitingNos.add(vo.getTicketNo());
                        }
                    }
                }
            }
        }

        QueueMineVO result = new QueueMineVO();
        result.setDoctorId(effectiveDoctorId);
        result.setDoctorName(effectiveDoctorName);
        result.setCurrentUserIsDoctor(currentIsDoctor);
        result.setDoctors(doctorOptions);
        result.setCurrent(current);
        result.setTickets(tickets);
        result.setWaiting(waiting);
        result.setWaitingNos(waitingNos);
        result.setEmpty(waiting == 0);
        return result;
    }

    /** 当前登录人是否本机构医生（医生只能叫自己的号；管理员/前台可切换医生） */
    public boolean isDoctor(String companyId, String userId) {
        if (StringUtils.isBlank(userId)) {
            return false;
        }
        try {
            List<User> doctors = userService.getUserByCompanyIdAndJob(companyId, "医生");
            if (doctors != null) {
                for (User user : doctors) {
                    if (userId.equals(user.getId())) {
                        return true;
                    }
                }
            }
        } catch (Exception ignored) {
            // 查询失败按非医生处理
        }
        return false;
    }

    // ------------------------------------------------------------------
    // 大屏 / 前台监控
    // ------------------------------------------------------------------

    public boolean checkBoardToken(String companyId, String token) {
        if (StringUtils.isBlank(companyId) || StringUtils.isBlank(token)) {
            return false;
        }
        String expected = paramConfigDao.getValue(companyId, CFG_SCREEN_TOKEN);
        return expected != null && expected.equals(token);
    }

    @Transactional(readOnly = false)
    public QueueBoardVO board(String companyId) {
        return buildBoard(companyId, true);
    }

    /**
     * 前台监控：与大屏同结构，姓名脱敏，不做令牌校验（调用方已登录）。
     */
    @Transactional(readOnly = false)
    public QueueBoardVO desk(String companyId) {
        return buildBoard(companyId, true);
    }

    private QueueBoardVO buildBoard(String companyId, boolean maskName) {
        String date = today();
        ensureTickets(companyId, date);

        boolean mask = maskName && boolConfig(companyId, CFG_MASK_NAME, true);
        boolean voice = boolConfig(companyId, CFG_VOICE, true);
        int recentLimit = intConfig(companyId, CFG_RECENT, 3);

        List<QueueTicketVO> all = ticketDao.listByDate(companyId, date);
        Map<String, List<QueueTicketVO>> byDoctor = new LinkedHashMap<>();
        for (QueueTicketVO vo : all) {
            byDoctor.computeIfAbsent(vo.getDoctorId(), k -> new ArrayList<>()).add(vo);
        }

        List<QueueRoomVO> rooms = new ArrayList<>();
        for (Map.Entry<String, List<QueueTicketVO>> entry : byDoctor.entrySet()) {
            List<QueueTicketVO> list = entry.getValue();
            QueueTicketVO current = null;
            List<QueueTicketVO> waiting = new ArrayList<>();
            List<QueueTicketVO> called = new ArrayList<>();
            for (QueueTicketVO vo : list) {
                if (STATUS_CALLED.equals(vo.getStatus())
                        && ("registrationStatus_0".equals(vo.getRegistrationStatus())
                        || "registrationStatus_1".equals(vo.getRegistrationStatus()))) {
                    if (current == null || compareTime(vo.getCallTime(), current.getCallTime()) > 0) {
                        current = vo;
                    }
                }
                if (STATUS_WAITING.equals(vo.getStatus())
                        && "registrationStatus_0".equals(vo.getRegistrationStatus())) {
                    waiting.add(vo);
                }
                if (vo.getCallTime() != null && !STATUS_WAITING.equals(vo.getStatus())) {
                    called.add(vo);
                }
            }
            waiting.sort(Comparator.comparingInt((QueueTicketVO vo) -> parseNo(vo.getTicketNo())));
            called.sort((a, b) -> compareTime(b.getCallTime(), a.getCallTime()));

            QueueRoomVO room = new QueueRoomVO();
            room.setDoctorId(entry.getKey());
            room.setDoctorName(list.get(0).getDoctorName());
            room.setOfficeName(StringUtils.isBlank(list.get(0).getOfficeName())
                    ? "门诊" : list.get(0).getOfficeName());
            room.setWaiting(waiting.size());
            room.setWaitingNos(new ArrayList<>());
            for (int i = 0; i < waiting.size() && i < 5; i++) {
                room.getWaitingNos().add(waiting.get(i).getTicketNo());
            }

            if (current != null) {
                room.setState("calling");
                room.setCurrent(toCall(current, mask));
            } else if (!waiting.isEmpty()) {
                room.setState("waiting");
            } else {
                room.setState("idle");
            }

            List<QueueCallVO> recent = new ArrayList<>();
            for (QueueTicketVO vo : called) {
                if (current != null && current.getTicketId().equals(vo.getTicketId())) {
                    continue;
                }
                if (recent.size() >= recentLimit) {
                    break;
                }
                recent.add(toCall(vo, mask));
            }
            room.setRecent(recent);
            rooms.add(room);
        }

        rooms.sort((a, b) -> {
            int i = safe(a.getOfficeName()).compareTo(safe(b.getOfficeName()));
            return i != 0 ? i : safe(a.getDoctorName()).compareTo(safe(b.getDoctorName()));
        });

        QueueBoardVO board = new QueueBoardVO();
        board.setClinicName(clinicName(companyId));
        board.setNow(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()));
        board.setMaskName(mask);
        board.setVoice(voice);
        // 大屏上展示“微信扫码登记”二维码；首次访问大屏时自动生成预约令牌
        String appointmentToken = getOrCreateToken(companyId, CFG_APPOINTMENT_TOKEN, "系统");
        board.setRegisterPath("/static/h5/appointment/index.html?c=" + companyId
                + "&t=" + appointmentToken);
        board.setRooms(rooms);
        return board;
    }

    private QueueCallVO toCall(QueueTicketVO vo, boolean mask) {
        QueueCallVO call = new QueueCallVO();
        call.setTicketNo(vo.getTicketNo());
        call.setPatientName(mask ? maskName(vo.getPatientName()) : vo.getPatientName());
        call.setCalledAt(vo.getCallTime() == null ? null
                : new SimpleDateFormat("HH:mm:ss").format(vo.getCallTime()));
        call.setCallCount(vo.getCallCount());
        return call;
    }

    // ------------------------------------------------------------------
    // 令牌/设置
    // ------------------------------------------------------------------

    @Transactional(readOnly = false)
    public Map<String, Object> settings(String companyId, String operator) {
        String screenToken = getOrCreateToken(companyId, CFG_SCREEN_TOKEN, operator);
        String appointmentToken = getOrCreateToken(companyId, CFG_APPOINTMENT_TOKEN, operator);
        return settingsPayload(companyId, screenToken, appointmentToken);
    }

    @Transactional(readOnly = false)
    public Map<String, Object> resetToken(String companyId, String type, String operator) {
        String configName;
        if ("screen".equalsIgnoreCase(type)) {
            configName = CFG_SCREEN_TOKEN;
        } else if ("appointment".equalsIgnoreCase(type)) {
            configName = CFG_APPOINTMENT_TOKEN;
        } else {
            throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_50002, "未知的令牌类型"));
        }
        String token = randomToken();
        upsertToken(companyId, configName, token, operator);
        String screenToken = CFG_SCREEN_TOKEN.equals(configName) ? token
                : getOrCreateToken(companyId, CFG_SCREEN_TOKEN, operator);
        String appointmentToken = CFG_APPOINTMENT_TOKEN.equals(configName) ? token
                : getOrCreateToken(companyId, CFG_APPOINTMENT_TOKEN, operator);
        return settingsPayload(companyId, screenToken, appointmentToken);
    }

    private Map<String, Object> settingsPayload(String companyId, String screenToken, String appointmentToken) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("screenToken", screenToken);
        data.put("appointmentToken", appointmentToken);
        data.put("screenPath", "/static/queue/board.html?c=" + companyId + "&token=" + screenToken);
        data.put("appointmentPath",
                "/static/h5/appointment/index.html?c=" + companyId + "&t=" + appointmentToken);
        return data;
    }

    public String getOrCreateToken(String companyId, String configName, String operator) {
        String token = paramConfigDao.getValue(companyId, configName);
        if (StringUtils.isNotBlank(token)) {
            return token;
        }
        token = randomToken();
        upsertToken(companyId, configName, token, operator);
        return token;
    }

    private void upsertToken(String companyId, String configName, String value, String operator) {
        int rows = paramConfigDao.update(companyId, configName, value, operator);
        if (rows == 0) {
            try {
                paramConfigDao.insert(IdGen.uuid(), companyId, configName, value, operator);
            } catch (DuplicateKeyException e) {
                // 并发首次生成：改为更新
                paramConfigDao.update(companyId, configName, value, operator);
            }
        }
    }

    private String randomToken() {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(32);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private String clinicName(String companyId) {
        Company company = companyService.get(companyId);
        return company == null || StringUtils.isBlank(company.getName()) ? "门诊叫号" : company.getName();
    }

    private boolean boolConfig(String companyId, String name, boolean defaultValue) {
        String value = paramConfigDao.getValue(companyId, name);
        if (StringUtils.isBlank(value)) {
            return defaultValue;
        }
        return !("false".equalsIgnoreCase(value) || "0".equals(value));
    }

    private int intConfig(String companyId, String name, int defaultValue) {
        String value = paramConfigDao.getValue(companyId, name);
        if (StringUtils.isBlank(value)) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private String maskName(String name) {
        if (StringUtils.isBlank(name)) {
            return "";
        }
        String trimmed = name.trim();
        return trimmed.length() <= 1 ? trimmed : trimmed.charAt(0) + "*";
    }

    private int compareTime(Date a, Date b) {
        if (a == null && b == null) {
            return 0;
        }
        if (a == null) {
            return -1;
        }
        if (b == null) {
            return 1;
        }
        return a.compareTo(b);
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private int parseNo(String ticketNo) {
        if (StringUtils.isBlank(ticketNo)) {
            return 0;
        }
        try {
            return Integer.parseInt(ticketNo.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private Company companyRef(String companyId) {
        Company company = new Company();
        company.setId(companyId);
        return company;
    }

    private ClinicOffice officeRef(String officeId) {
        if (StringUtils.isBlank(officeId)) {
            return null;
        }
        ClinicOffice office = new ClinicOffice();
        office.setId(officeId);
        return office;
    }

    private User userRef(String userId) {
        User user = new User();
        user.setId(userId);
        return user;
    }
}
