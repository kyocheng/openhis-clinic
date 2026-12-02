package com.geeke.flow;

import com.geeke.outpatient.entity.Patient;
import com.geeke.outpatient.entity.RecipelInfo;
import com.geeke.outpatient.entity.Registration;
import com.geeke.toll.entity.OutpatientLog;
import com.geeke.toll.service.OutpatientLogService;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Date;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 门诊日志：查询接诊日志、编辑回写患者与病历。
 */
public class OutpatientLogFlowTest extends FlowTestSupport {

    @Autowired
    private OutpatientLogService outpatientLogService;

    @Test
    public void outpatientLogReturnsVisitDiagnosisAndPatientInfo() throws Exception {
        Patient patient = newPatient("门诊日志患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        RecipelInfo info = prescribe(registration, patient, 10);
        charge(registration, patient, info);

        OutpatientLog log = outpatientLogService.getLogs(registration.getId());
        assertNotNull(log);
        assertEquals(patient.getName(), log.getPatientName());
        assertEquals("头痛三天", log.getSymptom());
        assertEquals(userService.get(DOCTOR_ID).getName(), log.getSignature());
    }

    @Test
    public void outpatientLogUpdateWritesBackPatientAndMedicalRecord() throws Exception {
        Patient patient = newPatient("日志编辑患者");
        Registration registration = newRegistration(patient);
        stockIn(DRUG_ID, 100, daysFromNow(365));
        prescribe(registration, patient, 10);

        OutpatientLog log = new OutpatientLog();
        log.setId(registration.getId());
        log.setPatientName("日志改名患者");
        log.setPatriarchName("");
        log.setSex("gender_1");
        log.setAge("31");
        log.setNation("");
        log.setOccupation("");
        log.setAddress("");
        log.setVisitDate(new Date());
        log.setInitialVisit("registrationSource_0");
        log.setBloodPressure("120/80");
        log.setSymptom("复诊主诉");
        log.setFever("36.5");
        log.setEpidemicDisease("");
        log.setChinaDiagnose("");
        log.setWesternDiagnose("复诊诊断");
        log.setCertificate("");
        log.setInfect("infectType_0");
        log.setHandle("");
        log.setUnit("");
        log.setSignature(userService.get(DOCTOR_ID).getName());
        log.setTelephone("13900000000");
        log.setMorbidityDate(new Date());
        log.setHealthEducation("");

        int rows = outpatientLogService.updateLog(log);
        assertTrue("日志更新应生效", rows >= 1);

        String patientName = jdbcTemplate.queryForObject(
                "select name from patient where id = ?", String.class, patient.getId());
        String symptom = jdbcTemplate.queryForObject(
                "select patient_tell from medical_record where registration_id = ? limit 1",
                String.class, registration.getId());
        String westernDiagnose = jdbcTemplate.queryForObject(
                "select western_diagnose from medical_record where registration_id = ? limit 1",
                String.class, registration.getId());
        assertEquals("日志改名患者", patientName);
        assertEquals("复诊主诉", symptom);
        assertEquals("复诊诊断", westernDiagnose);
    }
}
