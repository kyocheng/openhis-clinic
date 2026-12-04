package com.geeke.toll.service;



import com.geeke.common.data.Page;
import com.geeke.config.exception.CommonJsonException;
import com.geeke.outpatient.entity.Patient;
import com.geeke.toll.dao.OutpatientLogDao;
import com.geeke.toll.entity.*;
import com.geeke.utils.ResultUtil;
import com.geeke.utils.SessionUtils;
import com.geeke.utils.StringUtils;
import com.geeke.utils.constants.ErrorEnum;
import com.geeke.utils.excel.ExcelUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.util.List;

/**
 * 门诊日志Service
 * @author lc
 * @version 2022-06-15
 */
 
@Service("outpatientLogService")
@Transactional(readOnly = false)
public class OutpatientLogService {
    @Autowired
    private OutpatientLogDao outpatientLogDao;

    public OutpatientLog getLogs(String id) {
        OutpatientLog log = outpatientLogDao.getLogs(id);
        assertTenant(log == null ? null : log.getCompanyId());
        return log;
    }

    public Page<OutpatientLog> listLog(OutpatientLogRc outpatientLogRc){
        applyTenant(outpatientLogRc);
        int total = outpatientLogDao.countOutpatientLog(outpatientLogRc);
        List<OutpatientLog> list = null;
        if (total > 0) {
            list = outpatientLogDao.getOutpatientLog(outpatientLogRc);
            Patient patient = new Patient();
            List<Patient> povert = outpatientLogDao.getPovert(patient);
            for (OutpatientLog student : list) {
                for (Patient po : povert) {
                    if (student.getCertificate() != null && student.getCertificate().equals(po.getCard())) {
                        student.setPoverty(po.getPoverty());
                    }
                }
            }
        }
        return new Page<>((long) total, list);
    }

    public int updateLog(OutpatientLog outpatientLogRc) {
        OutpatientLog existing = outpatientLogDao.getLogs(outpatientLogRc.getId());
        assertTenant(existing == null ? null : existing.getCompanyId());
        outpatientLogRc.setCompanyId(SessionUtils.getLoginTenantId());
        return outpatientLogDao.updateLog(outpatientLogRc);
    }

    public List<Patient> getPoverty(String patientId) {
        List<Patient> poverty = outpatientLogDao.getPoverty(patientId);
        return poverty;
    }

    public void exportExcel(OutpatientLogRc outpatientLogRc, HttpServletResponse response) throws Exception {
        applyTenant(outpatientLogRc);
        List<OutpatientLog> list = outpatientLogDao.getOutpatientLogAll(outpatientLogRc);
        ByteArrayOutputStream outputStream = ExcelUtils.writeExcel(list);
        ExcelUtils.writeResponse(outputStream,response,"门诊日志.xlsx");
    }

    /**
     * 租户/机构视图由服务端决定，避免客户端传 companyId 直接查询其他诊所。
     */
    private void applyTenant(OutpatientLogRc rc) {
        if (StringUtils.isBlank(rc.getJgid()) && StringUtils.isBlank(rc.getJgzt())) {
            rc.setCompanyId(SessionUtils.getLoginTenantId());
        }
    }

    private void assertTenant(String companyId) {
        String currentTenant = SessionUtils.getLoginTenantId();
        if (companyId == null || !companyId.equals(currentTenant)) {
            throw new CommonJsonException(ResultUtil.warningJson(ErrorEnum.E_50001, "无权访问其他诊所的门诊日志"));
        }
    }
}
