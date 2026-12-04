package com.geeke.config.trace;

import org.junit.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

/**
 * 请求链路 ID：无 header 时生成，响应回写；请求结束后清理 MDC。
 */
public class RequestTraceFilterTest {

    @Test
    public void generatesRequestIdWhenHeaderMissing() throws Exception {
        RequestTraceFilter filter = new RequestTraceFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/toll/tollInfo/list");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) ->
                assertNotNull("请求处理期间 MDC 应存在 requestId", MDC.get(RequestTraceFilter.MDC_KEY)));

        String requestId = response.getHeader(RequestTraceFilter.HEADER);
        assertNotNull("响应应回写 X-Request-Id", requestId);
        assertEquals(32, requestId.length());
        assertNull("请求结束后应清理 MDC", MDC.get(RequestTraceFilter.MDC_KEY));
    }

    @Test
    public void reusesValidHeader() throws Exception {
        RequestTraceFilter filter = new RequestTraceFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/toll/tollInfo/list");
        request.addHeader(RequestTraceFilter.HEADER, "req-abc-123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
        });

        assertEquals("req-abc-123", response.getHeader(RequestTraceFilter.HEADER));
    }

    @Test
    public void replacesHeaderInjectionAttempt() throws Exception {
        RequestTraceFilter filter = new RequestTraceFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/toll/tollInfo/list");
        request.addHeader(RequestTraceFilter.HEADER, "bad id\nforged");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
        });

        String requestId = response.getHeader(RequestTraceFilter.HEADER);
        assertNotNull(requestId);
        assertEquals(32, requestId.length());
    }
}
