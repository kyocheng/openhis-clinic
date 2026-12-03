package com.geeke.appointment.controller;

import com.alibaba.fastjson.JSONObject;
import com.geeke.appointment.dto.AppointmentSubmitDTO;
import com.geeke.appointment.service.AppointmentService;
import com.geeke.sys.controller.BaseController;
import com.geeke.utils.ResultUtil;
import com.geeke.utils.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;

/**
 * 扫码登记/预约（匿名接口，机构 + 二维码令牌校验在 Service 内完成）。
 *
 * @author openhis
 * @version 2026-12-03
 */
@RestController
@RequestMapping("/appointment")
public class AppointmentController extends BaseController {

    @Autowired
    private AppointmentService appointmentService;

    @GetMapping("/config")
    public ResponseEntity<JSONObject> config(
            @RequestParam(value = "c", required = false) String companyId,
            @RequestParam(value = "t", required = false) String token) {
        return ResponseEntity.ok(ResultUtil.successJson(appointmentService.config(companyId, token)));
    }

    @GetMapping("/doctors")
    public ResponseEntity<JSONObject> doctors(
            @RequestParam(value = "c", required = false) String companyId,
            @RequestParam(value = "t", required = false) String token,
            @RequestParam(value = "departmentId", required = false) String departmentId) {
        return ResponseEntity.ok(ResultUtil.successJson(
                appointmentService.doctors(companyId, token, departmentId)));
    }

    @GetMapping("/slots")
    public ResponseEntity<JSONObject> slots(
            @RequestParam(value = "c", required = false) String companyId,
            @RequestParam(value = "t", required = false) String token,
            @RequestParam(value = "doctorId", required = false) String doctorId,
            @RequestParam(value = "date", required = false) String date) {
        return ResponseEntity.ok(ResultUtil.successJson(
                appointmentService.slots(companyId, token, doctorId, date)));
    }

    @PostMapping("/submit")
    public ResponseEntity<JSONObject> submit(@RequestBody AppointmentSubmitDTO dto,
                                             HttpServletRequest request) {
        return ResponseEntity.ok(ResultUtil.successJson(
                appointmentService.submit(dto, clientIp(request))));
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.isNotBlank(forwarded)) {
            String first = forwarded.split(",")[0].trim();
            if (StringUtils.isNotBlank(first)) {
                return first;
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (StringUtils.isNotBlank(realIp)) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }
}
