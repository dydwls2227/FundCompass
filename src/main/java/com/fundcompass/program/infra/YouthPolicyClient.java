package com.fundcompass.program.infra;

import com.fundcompass.program.infra.dto.YouthPolicyResponse;
import com.fundcompass.program.infra.dto.YouthPolicyResponse.YouthPolicyItem;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/** 온통청년 정책 조회. 키가 없으면 부르는 쪽이 {@link #enabled()}로 확인하고 건너뛴다 */
@Slf4j
@Component
public class YouthPolicyClient {

    private static final int PAGE_SIZE = 100;
    /** 응답이 잘못돼 끝나지 않는 상황을 막는 상한. 현재 전체가 약 4천 건(40쪽)이다 */
    private static final int MAX_PAGES = 200;

    private final RestClient restClient;
    private final YouthPolicyProperties properties;
    private final ObjectMapper objectMapper;

    public YouthPolicyClient(YouthPolicyProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = RestClient.builder().baseUrl(properties.baseUrl()).build();
    }

    public boolean enabled() {
        return properties.hasKey();
    }

    /**
     * 전체 정책을 받는다. <b>한 쪽이라도 실패하면 전체가 실패한다.</b>
     * 일부만 받은 것을 전체로 알면 멀쩡한 정책을 "사라졌다"고 처리하게 된다.
     */
    public List<YouthPolicyItem> fetchAll() {
        if (!enabled()) {
            throw new IllegalStateException("온통청년 API 키(YOUTH_API_KEY)가 설정되지 않았습니다");
        }
        List<YouthPolicyItem> all = new ArrayList<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            YouthPolicyResponse.Result result = fetchPage(page);
            List<YouthPolicyItem> items = result.youthPolicyList() == null
                    ? List.of() : result.youthPolicyList();
            all.addAll(items);
            if (items.size() < PAGE_SIZE) {
                Integer total = result.pagging() == null ? null : result.pagging().totCount();
                if (total != null && all.size() < total) {
                    throw new IllegalStateException(
                            "온통청년 응답이 모자랍니다 - 전체 " + total + "건 중 " + all.size() + "건");
                }
                log.info("온통청년 정책 {}건 조회", all.size());
                return all;
            }
        }
        throw new IllegalStateException("온통청년 응답이 " + MAX_PAGES + "쪽을 넘었습니다");
    }

    private YouthPolicyResponse.Result fetchPage(int page) {
        String body;
        try {
            body = restClient.get()
                    .uri(uri -> uri.queryParam("apiKeyNm", properties.key())
                            .queryParam("pageNum", page)
                            .queryParam("pageSize", PAGE_SIZE)
                            .queryParam("rtnType", "json")
                            .build())
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException e) {
            // 원래 메시지에는 키가 들어 있는 주소가 실릴 수 있다. 원인 예외도 붙이지 않는다
            throw new IllegalStateException("온통청년 API 호출 실패 (page=" + page + "): "
                    + e.getClass().getSimpleName());
        }
        YouthPolicyResponse response = objectMapper.readValue(body, YouthPolicyResponse.class);
        if (response.result() == null) {
            throw new IllegalStateException("온통청년 API 오류 (page=" + page + "): " + response.resultMessage());
        }
        return response.result();
    }
}
