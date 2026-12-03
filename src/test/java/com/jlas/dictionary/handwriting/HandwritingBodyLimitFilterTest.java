package com.jlas.dictionary.handwriting;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class HandwritingBodyLimitFilterTest {
    private final HandwritingBodyLimitFilter filter = new HandwritingBodyLimitFilter();

    private static MockHttpServletRequest post(byte[] body) {
        var request = new MockHttpServletRequest("POST", HandwritingBodyLimitFilter.PATH);
        request.setRequestURI(HandwritingBodyLimitFilter.PATH);
        request.setContent(body);
        return request;
    }

    @Test void declaredOversizedBodyIsRejectedBeforeReading() throws Exception {
        var response = new MockHttpServletResponse();
        AtomicReference<ServletRequest> reached = new AtomicReference<>();
        filter.doFilter(post(new byte[HandwritingBodyLimitFilter.MAX_BODY_BYTES + 1]), response,
                (ServletRequest req, ServletResponse res) -> reached.set(req));
        assertThat(reached.get()).isNull();
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getContentAsString()).contains("PAYLOAD_TOO_LARGE");
    }

    @Test void bodyWithinLimitIsReadable() throws Exception {
        byte[] body = "{\"strokes\":[]}".getBytes();
        AtomicReference<byte[]> read = new AtomicReference<>();
        filter.doFilter(post(body), new MockHttpServletResponse(),
                (req, res) -> read.set(req.getInputStream().readAllBytes()));
        assertThat(read.get()).isEqualTo(body);
    }

    @Test void streamStopsWhenUndeclaredBodyExceedsLimit() throws Exception {
        var request = post(new byte[HandwritingBodyLimitFilter.MAX_BODY_BYTES + 10]);
        request.removeHeader("Content-Length");
        var lying = new jakarta.servlet.http.HttpServletRequestWrapper(request) {
            @Override public long getContentLengthLong() { return -1; }
            @Override public int getContentLength() { return -1; }
        };
        AtomicReference<Throwable> failure = new AtomicReference<>();
        filter.doFilter(lying, new MockHttpServletResponse(), (req, res) -> {
            try {
                req.getInputStream().readAllBytes();
            } catch (IOException e) {
                failure.set(e);
            }
        });
        assertThat(failure.get()).isInstanceOf(IOException.class).hasMessageContaining("exceeds");
    }

    @Test void otherRequestsAreNotWrapped() throws Exception {
        var request = new MockHttpServletRequest("GET", HandwritingBodyLimitFilter.PATH);
        request.setRequestURI(HandwritingBodyLimitFilter.PATH);
        AtomicReference<ServletRequest> reached = new AtomicReference<>();
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> reached.set(req));
        assertThat(reached.get()).isSameAs(request);
    }
}
