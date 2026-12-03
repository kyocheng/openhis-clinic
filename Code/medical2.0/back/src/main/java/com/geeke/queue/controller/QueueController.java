package com.geeke.queue.controller;

import com.alibaba.fastjson.JSONObject;
import com.geeke.queue.service.QueueTicketService;
import com.geeke.queue.vo.QueueBoardVO;
import com.geeke.queue.vo.QueueMineVO;
import com.geeke.queue.vo.QueueTicketVO;
import com.geeke.sys.controller.BaseController;
import com.geeke.utils.ResultUtil;
import com.geeke.utils.SessionUtils;
import com.geeke.utils.StringUtils;
import com.geeke.utils.constants.ErrorEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 叫号相关接口。
 *
 * <p>除 <code>/queue/board</code> 为大屏免登录（机构 + 大屏令牌校验）外，
 * 其余接口均要求登录，并按当前登录诊所隔离。</p>
 *
 * @author openhis
 * @version 2026-12-03
 */
@RestController
@RequestMapping("/queue")
public class QueueController extends BaseController {

    @Autowired
    private QueueTicketService queueTicketService;

    /**
     * 医生工作台：当前叫号 + 今日票 + 候诊号码。
     */
    @GetMapping("/mine")
    public ResponseEntity<JSONObject> mine(
            @RequestParam(value = "doctorId", required = false) String doctorId) {
        String companyId = SessionUtils.getLoginTenantId();
        String currentUserId = currentUserId();
        String requested = StringUtils.isBlank(doctorId) ? currentUserId : doctorId;
        QueueMineVO mine = queueTicketService.mine(companyId, requested, currentUserId);
        return ResponseEntity.ok(ResultUtil.successJson(mine));
    }

    /**
     * 医生叫下一位。没有候诊患者时返回 empty=true，并结束当前号（大屏同步清空）。
     */
    @PostMapping("/next")
    public ResponseEntity<JSONObject> next(@RequestBody(required = false) JSONObject body) {
        String companyId = SessionUtils.getLoginTenantId();
        String doctorId = resolveDoctorId(body, companyId);
        QueueTicketVO ticket = queueTicketService.callNext(companyId, doctorId, operator());
        JSONObject data = new JSONObject();
        data.put("empty", ticket == null);
        data.put("current", ticket);
        return ResponseEntity.ok(ResultUtil.successJson(data));
    }

    /**
     * 医生叫指定患者（工作台待就诊列表上的“叫号”）。
     */
    @PostMapping("/call")
    public ResponseEntity<JSONObject> call(@RequestBody JSONObject body) {
        String companyId = SessionUtils.getLoginTenantId();
        String doctorId = resolveDoctorId(body, companyId);
        String registrationId = body.getString("registrationId");
        if (StringUtils.isBlank(registrationId)) {
            return ResponseEntity.ok(ResultUtil.warningJson(ErrorEnum.E_90003, "缺少挂号id"));
        }
        QueueTicketVO ticket = queueTicketService.callRegistration(
                companyId, doctorId, registrationId, operator());
        return ResponseEntity.ok(ResultUtil.successJson(ticket));
    }

    @PostMapping("/{id}/recall")
    public ResponseEntity<JSONObject> recall(@PathVariable("id") String id) {
        String companyId = SessionUtils.getLoginTenantId();
        QueueTicketVO ticket = queueTicketService.recall(companyId, id, operator());
        return ResponseEntity.ok(ResultUtil.successJson(ticket));
    }

    @PostMapping("/{id}/pass")
    public ResponseEntity<JSONObject> pass(@PathVariable("id") String id) {
        String companyId = SessionUtils.getLoginTenantId();
        queueTicketService.pass(companyId, id, operator());
        return ResponseEntity.ok(ResultUtil.successJson(Boolean.TRUE));
    }

    /**
     * 前台只读监控：与“叫号大屏”同结构，姓名脱敏。
     */
    @GetMapping("/desk")
    public ResponseEntity<JSONObject> desk() {
        String companyId = SessionUtils.getLoginTenantId();
        QueueBoardVO board = queueTicketService.desk(companyId);
        return ResponseEntity.ok(ResultUtil.successJson(board));
    }

    /**
     * 获取大屏/预约二维码令牌与相对地址（首次访问自动生成）。
     */
    @GetMapping("/settings")
    public ResponseEntity<JSONObject> settings() {
        String companyId = SessionUtils.getLoginTenantId();
        Map<String, Object> data = queueTicketService.settings(companyId, operator());
        return ResponseEntity.ok(ResultUtil.successJson(data));
    }

    /**
     * 轮换令牌：type=screen 或 appointment；旧链接立即失效。
     */
    @PostMapping("/settings/token/reset")
    public ResponseEntity<JSONObject> resetToken(@RequestBody JSONObject body) {
        String companyId = SessionUtils.getLoginTenantId();
        String type = body == null ? null : body.getString("type");
        Map<String, Object> data = queueTicketService.resetToken(companyId, type, operator());
        return ResponseEntity.ok(ResultUtil.successJson(data));
    }

    /**
     * 大屏数据（免登录）：必须同时带机构 id 与大屏令牌。
     */
    @GetMapping("/board")
    public ResponseEntity<JSONObject> board(@RequestParam(value = "c", required = false) String companyId,
                                            @RequestParam(value = "token", required = false) String token) {
        if (!queueTicketService.checkBoardToken(companyId, token)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ResultUtil.errorJson(ErrorEnum.E_502, "无效的大屏令牌"));
        }
        QueueBoardVO board = queueTicketService.board(companyId);
        return ResponseEntity.ok(ResultUtil.successJson(board));
    }

    // ------------------------------------------------------------------

    private String currentUserId() {
        try {
            return SessionUtils.getUser().getId();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 解析本次操作的目标医生：
     * 医生只能操作自己的队列；管理员/前台（非医生）可以按传入的 doctorId 代叫。
     */
    private String resolveDoctorId(JSONObject body, String companyId) {
        String userId = currentUserId();
        String doctorId = body == null ? null : body.getString("doctorId");
        if (StringUtils.isBlank(doctorId)) {
            return userId;
        }
        if (queueTicketService.isDoctor(companyId, userId) && !userId.equals(doctorId)) {
            throw new com.geeke.config.exception.CommonJsonException(
                    ResultUtil.warningJson(ErrorEnum.E_502, "只能操作自己的叫号队列"));
        }
        return doctorId;
    }

    private String operator() {
        try {
            String name = SessionUtils.getUser().getName();
            return StringUtils.isBlank(name) ? "医生" : name;
        } catch (Exception e) {
            return "医生";
        }
    }
}
