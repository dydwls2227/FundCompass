package com.fundcompass.chat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class ChatRateLimiterTest {

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final ChatRateLimiter limiter = new ChatRateLimiter(2, now::get);

    @Test
    @DisplayName("1분에 정한 횟수까지만 받고, 1분이 지나면 다시 받는다")
    void 제한() {
        assertThat(limiter.allow("a")).isTrue();
        assertThat(limiter.allow("a")).isTrue();
        assertThat(limiter.allow("a")).isFalse();
        assertThat(limiter.allow("b")).isTrue();
        now.addAndGet(60_000);
        assertThat(limiter.allow("a")).isTrue();
    }

    @Test
    @DisplayName("넘으면 429로 답하고, CORS 사전 요청은 세지 않는다")
    void 응답() throws Exception {
        var options = new MockHttpServletRequest("OPTIONS", "/api/chat");
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.preHandle(options, new MockHttpServletResponse(), this)).isTrue();
        }
        var post = new MockHttpServletRequest("POST", "/api/chat");
        limiter.preHandle(post, new MockHttpServletResponse(), this);
        limiter.preHandle(post, new MockHttpServletResponse(), this);
        var response = new MockHttpServletResponse();
        assertThat(limiter.preHandle(post, response, this)).isFalse();
        assertThat(response.getStatus()).isEqualTo(429);
    }
}
