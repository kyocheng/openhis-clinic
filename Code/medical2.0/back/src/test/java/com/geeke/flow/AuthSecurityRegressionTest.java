package com.geeke.flow;

import com.geeke.admin.controller.UserController;
import com.geeke.admin.entity.User;
import com.geeke.config.exception.CommonJsonException;
import com.geeke.sys.service.LoginService;
import com.geeke.utils.SessionUtils;
import org.apache.shiro.crypto.hash.Md5Hash;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 认证/租户安全回归：
 * - 改密接口只能本人或管理员调用；
 * - 非管理员不能把会话切换到未授权的诊所。
 */
public class AuthSecurityRegressionTest extends FlowTestSupport {

    @Autowired
    private UserController userController;

    @Autowired
    private LoginService loginService;

    @Test
    public void nonAdminCannotResetAnotherUsersPassword() {
        bindSession(DOCTOR_ID, COMPANY_ID);
        String before = jdbcTemplate.queryForObject(
                "select login_password from sys_user where id = ?", String.class, SUPER_ID);

        try {
            userController.changeLoginPassword(SUPER_ID, "NewPass123");
            fail("非管理员不应能修改他人密码");
        } catch (CommonJsonException expected) {
            // expected
        }

        String after = jdbcTemplate.queryForObject(
                "select login_password from sys_user where id = ?", String.class, SUPER_ID);
        assertEquals("非管理员改密不得改变目标用户口令", before, after);
    }

    @Test
    public void selfCanResetOwnPassword() {
        bindSession(DOCTOR_ID, COMPANY_ID);
        userController.changeLoginPassword(DOCTOR_ID, "NewPass123");

        String expected = new Md5Hash("NewPass123", DOCTOR_ID, 6).toHex();
        String actual = jdbcTemplate.queryForObject(
                "select login_password from sys_user where id = ?", String.class, DOCTOR_ID);
        assertEquals(expected, actual);
    }

    @Test
    public void adminCanResetAnotherUsersPassword() {
        bindSession(SUPER_ID, null);
        userController.changeLoginPassword(DOCTOR_ID, "NewPass123");

        String expected = new Md5Hash("NewPass123", DOCTOR_ID, 6).toHex();
        String actual = jdbcTemplate.queryForObject(
                "select login_password from sys_user where id = ?", String.class, DOCTOR_ID);
        assertEquals(expected, actual);
    }

    @Test
    public void nonAdminCannotSwitchToOtherTenant() {
        String otherCompanyId = jdbcTemplate.queryForObject(
                "select id from org_company where del_flag='0' and id <> ? limit 1",
                String.class, COMPANY_ID);
        String loginName = jdbcTemplate.queryForObject(
                "select login_name from sys_user where id = ?", String.class, DOCTOR_ID);
        jdbcTemplate.update("update sys_user set login_password = ? where id = ?",
                new Md5Hash("TempPass123", DOCTOR_ID, 6).toHex(), DOCTOR_ID);

        bindBareSubject();
        try {
            loginService.authLogin(loginName, "TempPass123", otherCompanyId);
            fail("普通用户不应能切换到未授权的诊所");
        } catch (CommonJsonException expected) {
            // expected
        }
    }

    @Test
    public void loginStatusDoesNotExposePasswordHash() {
        bindSession(DOCTOR_ID, COMPANY_ID);
        List<User> users = loginService.loginUser();
        assertFalse("登录状态列表不应为空", users.isEmpty());
        for (User user : users) {
            assertTrue("登录状态接口不应返回口令哈希",
                    user.getLoginPassword() == null || user.getLoginPassword().isEmpty());
        }
    }

    @Test
    public void adminCanSwitchToOtherTenant() {
        String otherCompanyId = jdbcTemplate.queryForObject(
                "select id from org_company where del_flag='0' and id <> ? limit 1",
                String.class, COMPANY_ID);

        bindBareSubject();
        assertEquals(HttpStatus.OK, loginService.authLogin("super", "123456", otherCompanyId));
        assertEquals(otherCompanyId, SessionUtils.getLoginTenantId());
    }
}
