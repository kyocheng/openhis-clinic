package com.geeke.flow;

import com.geeke.sys.service.LoginService;
import org.apache.shiro.crypto.hash.Md5Hash;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import static org.junit.Assert.assertEquals;

/**
 * 流程 0：登录鉴权。
 *
 * <p>覆盖：正确口令、错误口令、两种历史密码哈希（6 次迭代 / 10000 次迭代）。</p>
 */
public class AuthFlowTest extends FlowTestSupport {

    @Autowired
    private LoginService loginService;

    @Test
    public void superCanLoginWithDefaultPassword() {
        bindBareSubject();
        assertEquals(HttpStatus.OK, loginService.authLogin("super", "123456", null));
    }

    @Test
    public void wrongPasswordIsRejected() {
        bindBareSubject();
        assertEquals(HttpStatus.UNAUTHORIZED, loginService.authLogin("super", "wrong-password", null));
    }

    @Test
    public void unknownAccountIsRejected() {
        bindBareSubject();
        assertEquals(HttpStatus.UNAUTHORIZED, loginService.authLogin("nobody", "123456", null));
    }

    /**
     * init.sql / 发行 jar 里的老账号是 10000 次迭代哈希，重建后的 UserRealm 必须能兼容。
     */
    @Test
    public void legacy10000IterationHashIsAccepted() {
        String legacyHash = new Md5Hash("123456", SUPER_ID, 10000).toHex();
        jdbcTemplate.update("update sys_user set login_password = ? where id = ?", legacyHash, SUPER_ID);

        bindBareSubject();
        assertEquals(HttpStatus.OK, loginService.authLogin("super", "123456", null));
    }

    @Test
    public void sixIterationHashIsAccepted() {
        String hash = new Md5Hash("123456", SUPER_ID, 6).toHex();
        jdbcTemplate.update("update sys_user set login_password = ? where id = ?", hash, SUPER_ID);

        bindBareSubject();
        assertEquals(HttpStatus.OK, loginService.authLogin("super", "123456", null));
    }
}
