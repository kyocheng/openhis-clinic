package com.geeke.config.system;

import java.io.IOException;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Component;

/**
 * 跨域过滤器：只允许显式配置的来源，不再使用通配符 + 凭据。
 * 同源部署（前端 7020 反代 /api 到 7016）不需要跨域，这里仅为本地直连开发保留白名单。
 */
@Component
public class CorsFilter implements Filter {

    final static org.slf4j.Logger logger = org.slf4j.LoggerFactory.getLogger(CorsFilter.class);

    private static final String ALLOWED_ORIGINS = System.getenv().getOrDefault(
            "CORS_ALLOWED_ORIGIN", "http://127.0.0.1:7020,http://localhost:7020");

    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain) throws IOException, ServletException {
        HttpServletResponse response = (HttpServletResponse) res;
        String origin = req instanceof HttpServletRequest ? ((HttpServletRequest) req).getHeader("Origin") : null;
        if (origin != null) {
            for (String allowed : ALLOWED_ORIGINS.split(",")) {
                if (allowed.trim().equals(origin)) {
                    response.setHeader("Access-Control-Allow-Origin", origin);
                    response.setHeader("Vary", "Origin");
                    response.setHeader("Access-Control-Allow-Methods", "POST, PUT, GET, OPTIONS, DELETE");
                    response.setHeader("Access-Control-Max-Age", "3600");
                    response.setHeader("Access-Control-Allow-Headers", "Content-Type, X-Token");
                    break;
                }
            }
        }
        chain.doFilter(req, res);
    }

    public void init(FilterConfig filterConfig) {
    }

    public void destroy() {
    }
}
