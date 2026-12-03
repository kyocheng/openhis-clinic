package com.geeke.appointment.service;

import com.geeke.admin.entity.User;
import com.geeke.appointment.dao.AppointmentDao;
import com.geeke.appointment.dto.AppointmentConfigVO;
import com.geeke.appointment.dto.AppointmentResultVO;
import com.geeke.appointment.dto.AppointmentSlotVO;
import com.geeke.appointment.dto.AppointmentSubmitDTO;
import com.geeke.appointment.dto.DoctorOptionVO;
import com.geeke.common.dao.ParamConfigDao;
import com.geeke.config.exception.CommonJsonException;
import com.geeke.org.entity.ClinicOffice;
import com.geeke.org.entity.Company;
import com.geeke.outpatient.dao.PatientDao;
import com.geeke.outpatient.dao.RegistrationDao;
import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.Registration;
import com.geeke.queue.entity.QueueTicket;
import com.geeke.queue.service.QueueTicketService;
import com.geeke.sys.entity.DictItem;
import com.geeke.utils.IdGen;
import com.geeke.utils.ResultUtil;
import com.geeke.utils.StringUtils;
import com.geeke.utils.constants.ErrorEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Period;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 扫码登记 / 预约服务。
 *
 * <p>当天登记：直接建“待就诊”挂号并立即排号，H5 返回排队号与前面人数；
 * 未来日期：建“待签到”预约，不排号，到店签到后由叫号服务自动补号。</p>
 *
 * @author openhis
 * @version 2026-12-03
 */
@Service
public class AppointmentService {

    private static final String CFG_QR_TOKEN = "appointmentQrToken";
    private static final String CFG_MAX_DAYS = "appointmentMaxDays";
    private static final String CFG_PER_PHONE = "appointmentPerPhoneDaily";
    private static final String CFG_REQUIRE_SCHEDULE = "appointmentRequireSchedule";
    private static final String CFG_REGISTRATION_FEE = "registrationFee";

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_HM = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter TIME_FLEX = DateTimeFormatter.ofPattern("H:mm");

    /** 匿名接口的粗粒度 IP 限流：每 IP 每分钟最多 30 次提交 */
    private static final int IP_LIMIT_PER_MINUTE = 30;
    private final Map<String, long[]> ipBuckets = new ConcurrentHashMap<>();

    @Autowired
    private AppointmentDao appointmentDao;

    @Autowired
    private ParamConfigDao paramConfigDao;

    @Autowired
    private PatientDao patientDao;

    @Autowired
    private RegistrationDao registrationDao;

    @Autowired
    private QueueTicketService queueTicketService;

    // ------------------------------------------------------------------
    // 初始化配置 / 医生 / 时段
    // ------------------------------------------------------------------

    public AppointmentConfigVO config(String companyId, String token) {
        Company company = requireCompany(companyId, token);
        AppointmentConfigVO vo = new AppointmentConfigVO();
        vo.setClinicName(company.getName());
        vo.setClinicAddress(company.getAddress());
        List<AppointmentConfigVO.DepartmentVO> departments = new ArrayList<>();
        for (ClinicOffice office : appointmentDao.listDepartments(companyId)) {
            AppointmentConfigVO.DepartmentVO d = new AppointmentConfigVO.DepartmentVO();
            d.setId(office.getId());
            d.setName(office.getName());
            departments.add(d);
        }
        vo.setDepartments(departments);
        LocalDate today = LocalDate.now();
        vo.setMinDate(today.format(DATE_FMT));
        vo.setMaxDate(today.plusDays(maxDays(companyId)).format(DATE_FMT));
        vo.setNotice("请如实填写就诊人信息；当天登记提交后自动排号，请注意候诊区大屏叫号");
        return vo;
    }

    public List<DoctorOptionVO> doctors(String companyId, String token, String departmentId) {
        requireCompany(companyId, token);
        if (StringUtils.isBlank(departmentId)) {
            fail("请选择就诊科室");
        }
        requireDepartment(companyId, departmentId);
        List<DoctorOptionVO> result = new ArrayList<>();
        for (User user : appointmentDao.listDoctors(companyId, departmentId)) {
            DoctorOptionVO vo = new DoctorOptionVO();
            vo.setId(user.getId());
            vo.setName(user.getName());
            vo.setOffice(user.getOffice());
            result.add(vo);
        }
        return result;
    }

    public Map<String, Object> slots(String companyId, String token, String doctorId, String dateText) {
        requireCompany(companyId, token);
        if (StringUtils.isBlank(doctorId)) {
            fail("请选择就诊医生");
        }
        LocalDate date = parseDate(dateText, "请选择就诊日期");
        checkDateRange(companyId, date);

        LocalDate today = LocalDate.now();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("today", date.equals(today));
        if (date.equals(today)) {
            // 当天登记现场排队，不需要选时段
            data.put("scheduled", false);
            data.put("slots", new ArrayList<AppointmentSlotVO>());
            return data;
        }

        boolean scheduled = appointmentDao.countScheduled(companyId, doctorId, date.format(DATE_FMT)) > 0;
        boolean requireSchedule = boolConfig(companyId, CFG_REQUIRE_SCHEDULE, false);
        List<AppointmentSlotVO> slots;
        if (requireSchedule && !scheduled) {
            slots = new ArrayList<>();
        } else {
            slots = normalizedSlots(companyId);
        }
        data.put("scheduled", scheduled);
        data.put("slots", slots);
        return data;
    }

    // ------------------------------------------------------------------
    // 提交
    // ------------------------------------------------------------------

    @Transactional(readOnly = false)
    public AppointmentResultVO submit(AppointmentSubmitDTO dto, String clientIp) {
        checkIp(clientIp);
        if (dto == null) {
            fail("请求参数不能为空");
        }
        String companyId = dto.getC();
        Company company = requireCompany(companyId, dto.getT());

        // ---- 基本信息校验 ----
        String name = trim(dto.getName());
        if (StringUtils.isBlank(name)) {
            fail("请输入就诊人姓名");
        }
        if (name.length() > 20) {
            fail("姓名不能超过20个字符");
        }
        String gender = trim(dto.getGender());
        if (!"gender_0".equals(gender) && !"gender_1".equals(gender)) {
            fail("请选择性别");
        }
        String phone = trim(dto.getPhone());
        if (!phone.matches("^1[3-9]\\d{9}$")) {
            fail("请输入正确的手机号");
        }
        String card = trim(dto.getCard()).toUpperCase();
        if (!StringUtils.isBlank(card)
                && !card.matches("^\\d{14}[\\dX]$") && !card.matches("^\\d{17}[\\dX]$")) {
            fail("请输入正确的身份证号");
        }
        String remark = trim(dto.getRemark());
        if (remark.length() > 200) {
            fail("备注不能超过200字");
        }
        LocalDate birthday = parseDate(dto.getBirthday(), "请选择出生日期");
        LocalDate today = LocalDate.now();
        if (birthday.isAfter(today) || birthday.isBefore(LocalDate.of(1900, 1, 1))) {
            fail("出生日期不正确");
        }
        LocalDate date = parseDate(dto.getDate(), "请选择就诊日期");
        checkDateRange(companyId, date);
        boolean isToday = date.equals(today);

        LocalTime time = null;
        if (!isToday) {
            if (StringUtils.isBlank(dto.getTime())) {
                fail("请选择就诊时段");
            }
            time = parseTime(dto.getTime());
        }

        // ---- 科室/医生校验 ----
        String departmentId = trim(dto.getDepartmentId());
        if (StringUtils.isBlank(departmentId)) {
            fail("请选择就诊科室");
        }
        ClinicOffice office = requireDepartment(companyId, departmentId);
        String doctorId = trim(dto.getDoctorId());
        if (StringUtils.isBlank(doctorId)) {
            fail("请选择就诊医生");
        }
        User doctor = findDoctor(companyId, departmentId, doctorId);
        if (doctor == null) {
            fail("所选医生不属于该科室");
        }
        if (!isToday && boolConfig(companyId, CFG_REQUIRE_SCHEDULE, false)
                && appointmentDao.countScheduled(companyId, doctorId, date.format(DATE_FMT)) == 0) {
            fail("该医生当日未排班，请选择其他日期");
        }

        // ---- 患者复用 + 重复预约 ----
        Patient patient = appointmentDao.findPatientByPhone(companyId, phone);
        if (patient != null) {
            Registration duplicate = isToday
                    ? appointmentDao.findDuplicateToday(companyId, patient.getId(), doctorId)
                    : appointmentDao.findDuplicateFuture(companyId, patient.getId(), doctorId, date.format(DATE_FMT));
            if (duplicate != null) {
                return duplicatedResult(companyId, duplicate, name, office, doctor, isToday, date, time);
            }
        }

        // ---- 限流（重复提交直接返回已有号码，不占限流额度） ----
        int perPhone = intConfig(companyId, CFG_PER_PHONE, 3);
        if (perPhone > 0 && appointmentDao.countTodayByPhone(companyId, phone) >= perPhone) {
            fail("该手机号今日预约次数已达上限");
        }

        Date now = new Date();
        if (patient == null) {
            patient = createPatient(companyId, name, gender, birthday, phone, card, now);
        }

        // ---- 落库 ----
        Date subscribeDate = isToday ? now : toDate(date, time);
        Registration registration = new Registration();
        registration.setId(IdGen.uuid());
        registration.setCompany(companyRef(companyId));
        registration.setClinicOffice(officeRef(departmentId));
        Patient patientRef = new Patient(patient.getId());
        registration.setPatientId(patientRef);
        User doctorRef = new User();
        doctorRef.setId(doctorId);
        registration.setDoctor(doctorRef);
        registration.setSource(dict("registrationSourc_1"));
        registration.setStatus(dict(isToday ? "registrationStatus_0" : "registrationStatus_3"));
        registration.setTreatType(dict("treatType_0"));
        registration.setInfectType(dict("infectType_0"));
        registration.setFreeRegistrationFee("0");
        registration.setRegistrationFee(registrationFee(companyId));
        registration.setChargeStatus("0");
        registration.setDispensingStatus("0");
        registration.setOverlook("0");
        registration.setSubscribeDate(subscribeDate);
        registration.setSubscribeProject(isToday ? "扫码登记" : "线上预约");
        registration.setSignedDate(isToday ? now : null);
        registration.setRemarks(remark);
        registration.setCreateBy("扫码登记");
        registration.setCreateDate(now);
        registration.setUpdateBy("扫码登记");
        registration.setUpdateDate(now);
        registration.setDelFlag("0");
        registrationDao.insert(registration);

        AppointmentResultVO result = new AppointmentResultVO();
        result.setToday(isToday);
        result.setDate(date.format(DATE_FMT));
        result.setTime(isToday ? "" : time.format(TIME_HM));
        result.setDepartmentName(office.getName());
        result.setDoctorName(doctor.getName());
        result.setPatientName(patient.getName());
        result.setDuplicated(false);
        if (isToday) {
            QueueTicket ticket = queueTicketService.issueForRegistration(registration, date.format(DATE_FMT), "扫码登记");
            if (ticket != null) {
                result.setTicketNo(String.format("%03d", ticket.getTicketNo()));
                result.setAhead(queueTicketService.ahead(companyId, doctorId, date.format(DATE_FMT), ticket.getTicketNo()));
                result.setWaiting(queueTicketService.waiting(companyId, doctorId, date.format(DATE_FMT)));
            }
            result.setNotice("请留意候诊区大屏叫号；过号需重新取号");
        } else {
            result.setNotice("预约成功，到店签到后自动排号");
        }
        return result;
    }

    private AppointmentResultVO duplicatedResult(String companyId, Registration duplicate,
                                                 String name, ClinicOffice office, User doctor,
                                                 boolean isToday, LocalDate date, LocalTime time) {
        AppointmentResultVO result = new AppointmentResultVO();
        result.setToday(isToday);
        result.setDepartmentName(office.getName());
        result.setDoctorName(doctor.getName());
        result.setPatientName(StringUtils.isBlank(name) ? "" : name);
        result.setDuplicated(true);
        if (isToday) {
            queueTicketService.ensureTickets(companyId, date.format(DATE_FMT));
            QueueTicket ticket = queueTicketService.findByRegistration(duplicate.getId());
            result.setDate(date.format(DATE_FMT));
            result.setTime("");
            if (ticket != null) {
                result.setTicketNo(String.format("%03d", ticket.getTicketNo()));
                result.setAhead(queueTicketService.ahead(companyId, doctor.getId(),
                        date.format(DATE_FMT), ticket.getTicketNo()));
                result.setWaiting(queueTicketService.waiting(companyId, doctor.getId(), date.format(DATE_FMT)));
            }
            result.setNotice("您今天已登记过该医生，请留意大屏叫号；过号需重新取号");
        } else {
            LocalDateTime subscribe = duplicate.getSubscribeDate() == null ? null
                    : duplicate.getSubscribeDate().toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
            result.setDate(subscribe == null ? date.format(DATE_FMT) : subscribe.toLocalDate().format(DATE_FMT));
            result.setTime(subscribe == null ? (time == null ? "" : time.format(TIME_HM))
                    : subscribe.toLocalTime().format(TIME_HM));
            result.setNotice("您当日已预约该医生，到店签到后自动排号");
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private Company requireCompany(String companyId, String token) {
        if (StringUtils.isBlank(companyId) || StringUtils.isBlank(token)) {
            fail("预约链接无效，请联系诊所前台");
        }
        Company company = appointmentDao.getCompany(companyId);
        if (company == null || !"0".equals(company.getDelFlag())) {
            fail("预约链接无效，请联系诊所前台");
        }
        if (company.getStatus() == null || company.getStatus() != 1) {
            fail("该诊所暂未开放线上预约");
        }
        if (company.getExpireDate() != null) {
            long startOfToday = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
            if (company.getExpireDate().getTime() < startOfToday) {
                fail("该诊所线上预约已到期");
            }
        }
        String expected = paramConfigDao.getValue(companyId, CFG_QR_TOKEN);
        if (StringUtils.isBlank(expected) || !expected.equals(token)) {
            fail("预约链接已失效，请扫描诊所最新二维码");
        }
        return company;
    }

    private ClinicOffice requireDepartment(String companyId, String departmentId) {
        for (ClinicOffice office : appointmentDao.listDepartments(companyId)) {
            if (office.getId().equals(departmentId)) {
                return office;
            }
        }
        fail("就诊科室不存在或已停用");
        return null;
    }

    private User findDoctor(String companyId, String departmentId, String doctorId) {
        for (User user : appointmentDao.listDoctors(companyId, departmentId)) {
            if (doctorId.equals(user.getId())) {
                return user;
            }
        }
        return null;
    }

    private Patient createPatient(String companyId, String name, String gender, LocalDate birthday,
                                  String phone, String card, Date now) {
        Patient patient = new Patient();
        patient.setId(IdGen.uuid());
        patient.setCompany(companyRef(companyId));
        patient.setName(name);
        patient.setGender(dict(gender));
        patient.setAge(String.valueOf(Math.max(0, Period.between(birthday, LocalDate.now()).getYears())));
        patient.setMonth("0");
        patient.setBirthday(java.sql.Date.valueOf(birthday));
        patient.setPhone(phone);
        patient.setCard(StringUtils.isBlank(card) ? "" : card);
        patient.setAddress("");
        patient.setRemarks("");
        patient.setCreateBy("扫码登记");
        patient.setCreateDate(now);
        patient.setUpdateBy("扫码登记");
        patient.setUpdateDate(now);
        patient.setDelFlag("0");
        patientDao.insert(patient);
        return patient;
    }

    private List<AppointmentSlotVO> normalizedSlots(String companyId) {
        List<AppointmentSlotVO> slots = new ArrayList<>();
        for (AppointmentSlotVO item : appointmentDao.listSchedulingTimes(companyId)) {
            String start = normalizeTime(item.getTime());
            String end = normalizeTime(item.getEndTime());
            if (start == null) {
                continue;
            }
            AppointmentSlotVO slot = new AppointmentSlotVO();
            slot.setTime(start);
            slot.setEndTime(end);
            slot.setName(StringUtils.isBlank(item.getName())
                    ? (end == null ? start : start + "-" + end) : item.getName());
            slots.add(slot);
        }
        if (!slots.isEmpty()) {
            return slots;
        }
        addSlots(slots, LocalTime.of(8, 0), LocalTime.of(12, 0));
        addSlots(slots, LocalTime.of(14, 0), LocalTime.of(17, 30));
        return slots;
    }

    private void addSlots(List<AppointmentSlotVO> slots, LocalTime start, LocalTime end) {
        LocalTime cursor = start;
        while (!cursor.plusMinutes(30).isAfter(end)) {
            LocalTime next = cursor.plusMinutes(30);
            AppointmentSlotVO slot = new AppointmentSlotVO();
            slot.setTime(cursor.format(TIME_HM));
            slot.setEndTime(next.format(TIME_HM));
            slot.setName(cursor.format(TIME_HM) + "-" + next.format(TIME_HM));
            slots.add(slot);
            cursor = next;
        }
    }

    private String normalizeTime(String value) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() >= 5) {
            trimmed = trimmed.substring(0, 5);
        }
        try {
            return LocalTime.parse(trimmed, TIME_HM).format(TIME_HM);
        } catch (DateTimeParseException e) {
            try {
                return LocalTime.parse(trimmed, TIME_FLEX).format(TIME_HM);
            } catch (DateTimeParseException ignored) {
                return null;
            }
        }
    }

    private LocalDate parseDate(String value, String message) {
        if (StringUtils.isBlank(value)) {
            fail(message);
        }
        try {
            return LocalDate.parse(value.trim(), DATE_FMT);
        } catch (DateTimeParseException e) {
            fail(message);
            return null;
        }
    }

    private LocalTime parseTime(String value) {
        try {
            return LocalTime.parse(value.trim(), TIME_HM);
        } catch (DateTimeParseException e) {
            try {
                return LocalTime.parse(value.trim(), TIME_FLEX);
            } catch (DateTimeParseException ignored) {
                fail("就诊时段格式不正确");
                return null;
            }
        }
    }

    private void checkDateRange(String companyId, LocalDate date) {
        LocalDate today = LocalDate.now();
        if (date.isBefore(today)) {
            fail("就诊日期不能早于今天");
        }
        LocalDate max = today.plusDays(maxDays(companyId));
        if (date.isAfter(max)) {
            fail("只能预约 " + maxDays(companyId) + " 天内的日期");
        }
    }

    private Date toDate(LocalDate date, LocalTime time) {
        LocalDateTime dateTime = LocalDateTime.of(date, time);
        return Date.from(dateTime.atZone(ZoneId.systemDefault()).toInstant());
    }

    private int maxDays(String companyId) {
        return Math.max(1, intConfig(companyId, CFG_MAX_DAYS, 14));
    }

    private BigDecimal registrationFee(String companyId) {
        String value = paramConfigDao.getValue(companyId, CFG_REGISTRATION_FEE);
        if (StringUtils.isBlank(value)) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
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

    private boolean boolConfig(String companyId, String name, boolean defaultValue) {
        String value = paramConfigDao.getValue(companyId, name);
        if (StringUtils.isBlank(value)) {
            return defaultValue;
        }
        return !("false".equalsIgnoreCase(value) || "0".equals(value));
    }

    private void checkIp(String ip) {
        if (StringUtils.isBlank(ip)) {
            return;
        }
        long now = System.currentTimeMillis();
        long[] bucket = ipBuckets.computeIfAbsent(ip, k -> new long[]{now, 0L});
        synchronized (bucket) {
            if (now - bucket[0] > 60_000L) {
                bucket[0] = now;
                bucket[1] = 0L;
            }
            bucket[1]++;
            if (bucket[1] > IP_LIMIT_PER_MINUTE) {
                fail("操作过于频繁，请稍后再试");
            }
        }
        if (ipBuckets.size() > 5000) {
            ipBuckets.clear();
        }
    }

    private void fail(String message) {
        throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_50002, message));
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private DictItem dict(String value) {
        DictItem item = new DictItem();
        item.setValue(value);
        return item;
    }

    private Company companyRef(String companyId) {
        Company company = new Company();
        company.setId(companyId);
        return company;
    }

    private ClinicOffice officeRef(String officeId) {
        ClinicOffice office = new ClinicOffice();
        office.setId(officeId);
        return office;
    }
}
