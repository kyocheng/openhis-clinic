package com.geeke.flow;

import com.geeke.config.shiro.AjaxPermissionsAuthorizationFilter;
import com.geeke.utils.JwtUtils;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 安全回归：认证过滤器不得因为客户端可控的 User-Id 头而跳过会话校验。
 *
 * <p>历史问题：过滤器内置了 2 个公众号诊所白名单，请求头 `User-Id` 命中即 return true，
 * 导致会话失效后仍可访问受保护接口。本测试锁定「必须存在会话用户」这一约束。</p>
 */
public class AuthBypassRegressionTest extends FlowTestSupport {

    private static final String LEGACY_WHITELIST_ID = "998324809623052308";

    @Autowired
    private JwtUtils jwtUtils;

    @Test
    public void staleSessionWithLegacyWhitelistHeaderIsDenied() {
        bindBareSubject(); // 无会话用户
        String token = tokenFor(SUPER_ID);

        MockHttpServletRequest request = request(token);
        request.addHeader("User-Id", LEGACY_WHITELIST_ID);

        assertFalse("会话失效时，带白名单 User-Id 也必须拒绝",
                new ExposedFilter(jwtUtils).allowed(request, new MockHttpServletResponse()));
    }

    @Test
    public void staleSessionWithoutHeaderIsDenied() {
        bindBareSubject();
        MockHttpServletRequest request = request(tokenFor(SUPER_ID));

        assertFalse("会话失效时应拒绝",
                new ExposedFilter(jwtUtils).allowed(request, new MockHttpServletResponse()));
    }

    @Test
    public void validSessionIsAllowed() {
        bindSession(DOCTOR_ID, COMPANY_ID);
        MockHttpServletRequest request = request(tokenFor(DOCTOR_ID));

        assertTrue("会话有效时应放行",
                new ExposedFilter(jwtUtils).allowed(request, new MockHttpServletResponse()));
    }

    private String tokenFor(String userId) {
        String subject = "{\"host\":\"127.0.0.1\",\"sessionId\":\"test-session-" + userId + "\",\"userId\":\"" + userId + "\"}";
        return jwtUtils.createJWT(subject);
    }

    private MockHttpServletRequest request(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin/router/listAll");
        request.setRemoteHost("127.0.0.1");
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Token", token);
        return request;
    }

    /** 暴露 protected 的 isAccessAllowed 供断言使用。 */
    private static class ExposedFilter extends AjaxPermissionsAuthorizationFilter {
        ExposedFilter(JwtUtils jwtUtils) {
            super(jwtUtils);
        }

        boolean allowed(HttpServletRequest request, HttpServletResponse response) {
            return isAccessAllowed(request, response, null);
        }
    }
}
