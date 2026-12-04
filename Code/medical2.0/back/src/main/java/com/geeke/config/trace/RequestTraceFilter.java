package com.geeke.config.trace;

import com.geeke.utils.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 为每个请求生成/透传 X-Request-Id，并写入 MDC。
 * 日志中可通过 requestId 关联同一次请求的 Controller/Service/SQL/异常。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestTraceFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";
    public static final String MDC_KEY = "requestId";
    private static final Logger log = LoggerFactory.getLogger(RequestTraceFilter.class);
    private static final Pattern VALID_ID = Pattern.compile("[A-Za-z0-9_-]{6,64}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String requestId = normalize(request.getHeader(HEADER));
        MDC.put(MDC_KEY, requestId);
        response.setHeader(HEADER, requestId);
        long start = System.currentTimeMillis();
        try {
            filterChain.doFilter(request, response);
        } finally {
            long cost = System.currentTimeMillis() - start;
            if (!isStatic(request.getRequestURI())) {
                log.info("HTTP {} {} -> {} ({}ms) requestId={}",
                        request.getMethod(), request.getRequestURI(), response.getStatus(), cost, requestId);
            }
            MDC.remove(MDC_KEY);
        }
    }

    private String normalize(String value) {
        if (StringUtils.isBlank(value)) {
            return UUID.randomUUID().toString().replace("-", "");
        }
        String trimmed = value.trim();
        // 防止把换行/空格等注入日志
        return VALID_ID.matcher(trimmed).matches()
                ? trimmed
                : UUID.randomUUID().toString().replace("-", "");
    }

    private boolean isStatic(String uri) {
        if (uri == null) {
            return false;
        }
        return uri.startsWith("/static/") || uri.startsWith("/assets/")
                || uri.equals("/favicon.ico") || uri.startsWith("/webjars/");
    }
}
