package com.fundcompass.chat;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * IP별 1분 호출 제한. 로그인 없이 쓰는 유료 API라 한 사람이 비용을 무한정 쓰지 못하게 한다.
 *
 * <p>서버 한 대의 메모리에만 둔다. 서버를 여러 대로 늘리면 공용 저장소로 옮겨야 한다.
 * 프록시 뒤에 두면 모두 같은 IP로 보이므로, 배포할 때 전달 헤더 설정이 함께 필요하다.
 */
public class ChatRateLimiter implements HandlerInterceptor {

    private static final long WINDOW_MS = 60_000;
    /** 주소를 바꿔 가며 보내도 메모리가 계속 늘지 않게 한다 */
    private static final int MAX_TRACKED = 10_000;

    private record Window(long startedAt, int count) {}

    private final int limit;
    private final LongSupplier clock;
    private final Map<String, Window> windows = new LinkedHashMap<>();

    public ChatRateLimiter(int limit) {
        this(limit, System::currentTimeMillis);
    }

    ChatRateLimiter(int limit, LongSupplier clock) {
        this.limit = limit;
        this.clock = clock;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if (!"POST".equals(request.getMethod()) || allow(request.getRemoteAddr())) {
            return true;
        }
        response.setStatus(429);
        response.setHeader("Retry-After", "60");
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"message\":\"질문이 너무 잦습니다. 1분 뒤에 다시 시도해 주세요.\"}");
        return false;
    }

    synchronized boolean allow(String key) {
        long now = clock.getAsLong();
        Window window = windows.get(key);
        if (window == null || now - window.startedAt() >= WINDOW_MS) {
            windows.remove(key);                       // 다시 넣어 가장 최근 것으로 만든다
            evict();
            windows.put(key, new Window(now, 1));
            return true;
        }
        if (window.count() >= limit) {
            return false;
        }
        windows.put(key, new Window(window.startedAt(), window.count() + 1));
        return true;
    }

    private void evict() {
        Iterator<String> oldest = windows.keySet().iterator();
        while (windows.size() >= MAX_TRACKED && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
    }
}
