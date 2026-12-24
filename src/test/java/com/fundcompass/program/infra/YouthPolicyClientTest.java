package com.fundcompass.program.infra;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 진짜 HTTP로 쪽 넘김과 실패 처리를 확인한다. 외부로 나가지 않는다 */
class YouthPolicyClientTest {

    private HttpServer server;
    private YouthPolicyClient client;
    private int total = 150;
    private int failingPage = -1;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String query = exchange.getRequestURI().getQuery();
            int page = Integer.parseInt(query.replaceAll(".*pageNum=(\\d+).*", "$1"));
            int from = (page - 1) * 100;
            String items = IntStream.range(from, Math.min(from + 100, 150))
                    .mapToObj(i -> "{\"plcyNo\":\"" + i + "\",\"plcyNm\":\"정책\",\"unknown\":1}")
                    .collect(Collectors.joining(","));
            byte[] body = ("{\"resultCode\":200,\"result\":{\"pagging\":{\"totCount\":" + total
                    + "},\"youthPolicyList\":[" + items + "]}}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(page == failingPage ? 500 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        client = new YouthPolicyClient(new YouthPolicyProperties(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/", "secret-key"), new ObjectMapper());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    @DisplayName("끝 쪽까지 모두 받는다")
    void 전체() {
        assertThat(client.fetchAll()).hasSize(150);
    }

    @Test
    @DisplayName("한 쪽이라도 실패하면 전체가 실패하고, 메시지에 키가 남지 않는다")
    void 일부_실패() {
        failingPage = 2;
        assertThatThrownBy(client::fetchAll)
                .hasMessageContaining("page=2")
                .hasMessageNotContaining("secret-key")
                .hasNoCause();
    }

    @Test
    @DisplayName("출처가 말한 전체 건수보다 적게 오면 실패로 본다")
    void 모자람() {
        total = 300;
        assertThatThrownBy(client::fetchAll).hasMessageContaining("모자랍니다");
    }
}
