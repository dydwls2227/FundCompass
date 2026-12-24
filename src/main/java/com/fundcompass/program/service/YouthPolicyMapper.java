package com.fundcompass.program.service;

import com.fundcompass.program.domain.ConditionStatus;
import com.fundcompass.program.domain.DeadlineType;
import com.fundcompass.program.domain.Program;
import com.fundcompass.program.domain.ProgramSource;
import com.fundcompass.program.infra.dto.EligibilityExtraction;
import com.fundcompass.program.infra.dto.EligibilityExtraction.ListCondition;
import com.fundcompass.program.infra.dto.EligibilityExtraction.RangeCondition;
import com.fundcompass.program.infra.dto.YouthPolicyResponse.YouthPolicyItem;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 온통청년 정책을 공고와 자격 조건으로 바꾼다. LLM을 쓰지 않는다.
 *
 * <p>API가 주는 조건은 나이와 지역뿐이다. 업력·유형 같은 나머지는 본문에 글로만 있으므로
 * 비워 두고, 판정기가 "아직 뽑지 않은 조건"으로 다룬다. 없는 조건으로 읽으면 안 된다.
 */
@Component
public class YouthPolicyMapper {

    /** 변환 규칙을 고치면 올린다. {@code prompt_version} 칸에 저장된다 */
    public static final String VERSION = "youth-1";

    /** 전국 사업은 시도 코드를 사실상 전부 나열한다 */
    private static final int NATIONWIDE_PROVINCES = 15;

    /** 제목에 이 말이 있으면 창업 관련 정책으로 본다 */
    private static final Pattern STARTUP_TITLE = Pattern.compile(
            "창업|스타트업|start-?up|소상공인|사업화|벤처|스케일업|청년\\s*사업자", Pattern.CASE_INSENSITIVE);
    /** 제목에 드러나지 않아도 본문이 창업자를 대상으로 못박은 경우. "취·창업 지원"은 취업 정책이라 뺀다 */
    private static final Pattern STARTUP_BODY = Pattern.compile(
            "업력\\s*\\d|(?<![취·‧ㆍ,])창업\\s*(후\\s*)?\\d+\\s*년"
                    + "|(?<![취·‧ㆍ,])(청년|초기)\\s*창업\\s*(기업|자|가)");

    private static final Pattern PERIOD = Pattern.compile("(\\d{8})\\s*~\\s*(\\d{8})");

    private static final String GWANGJU_JEONNAM = "전남광주통합특별시";

    /** 시군구 코드 앞 두 자리 → 시도. 42·45는 특별자치도가 되기 전, 12는 2026년 통합 뒤의 코드다 */
    private static final Map<String, String> PROVINCE = Map.ofEntries(
            Map.entry("11", "서울특별시"), Map.entry("26", "부산광역시"), Map.entry("27", "대구광역시"),
            Map.entry("28", "인천광역시"), Map.entry("29", "광주광역시"), Map.entry("30", "대전광역시"),
            Map.entry("31", "울산광역시"), Map.entry("36", "세종특별자치시"), Map.entry("41", "경기도"),
            Map.entry("42", "강원특별자치도"), Map.entry("51", "강원특별자치도"),
            Map.entry("43", "충청북도"), Map.entry("44", "충청남도"),
            Map.entry("45", "전북특별자치도"), Map.entry("52", "전북특별자치도"),
            Map.entry("46", "전라남도"), Map.entry("47", "경상북도"), Map.entry("48", "경상남도"),
            Map.entry("50", "제주특별자치도"), Map.entry("12", GWANGJU_JEONNAM));

    /** 시도 전체라고 볼 수 있는 시군구 코드 수. 실제 시군구 수보다 적으면 일부 지역 사업이다 */
    private static final Map<String, Integer> DISTRICTS = Map.ofEntries(
            Map.entry("서울특별시", 25), Map.entry("부산광역시", 16), Map.entry("대구광역시", 9),
            Map.entry("인천광역시", 10), Map.entry("광주광역시", 5), Map.entry("대전광역시", 5),
            Map.entry("울산광역시", 5), Map.entry("세종특별자치시", 1), Map.entry("경기도", 31),
            Map.entry("강원특별자치도", 18), Map.entry("충청북도", 11), Map.entry("충청남도", 15),
            Map.entry("전북특별자치도", 14), Map.entry("전라남도", 22), Map.entry("경상북도", 22),
            Map.entry("경상남도", 18), Map.entry("제주특별자치도", 2), Map.entry(GWANGJU_JEONNAM, 27));

    /** @param invalidFields 출처 값이 비정상인 필드 이름 */
    public record Eligibility(EligibilityExtraction extraction, List<String> invalidFields) {}

    public boolean isStartupRelated(YouthPolicyItem item) {
        return item.plcyNm() != null && (STARTUP_TITLE.matcher(item.plcyNm()).find()
                || STARTUP_BODY.matcher(item.plcyExplnCn() + "\n" + item.plcySprtCn()).find());
    }

    public Program toEntity(YouthPolicyItem item, LocalDate today) {
        if (blank(item.plcyNo()) || blank(item.plcyNm())) {
            throw new IllegalArgumentException("정책 번호나 이름이 없습니다");
        }
        LocalDate[] period = period(item.aplyYmd(), today);
        return Program.builder()
                .source(ProgramSource.YOUTH)
                .sourceId(item.plcyNo().trim())
                .name(cut(item.plcyNm().trim(), 500))
                .detailUrl(url(item.aplyUrlAddr(), item.refUrlAddr1(), item.refUrlAddr2()))
                .summaryHtml(body(item))
                .applyPeriodRaw(cut(item.aplyYmd(), 200))
                // 빈 신청기간을 상시로 읽지 않는다. 상시인지 등록을 안 한 것인지 알 수 없다
                .deadlineType(period == null ? DeadlineType.UNKNOWN : DeadlineType.FIXED_PERIOD)
                .applyStartDate(period == null ? null : period[0])
                .applyEndDate(period == null ? null : period[1])
                .supervisingInstitution(cut(item.sprvsnInstCdNm(), 200))
                .executingInstitution(cut(item.operInstCdNm(), 200))
                .fieldLarge("청년정책")
                .applyMethod(item.plcyAplyMthdCn())
                .build();
    }

    public Eligibility toEligibility(YouthPolicyItem item) {
        List<String> invalid = new ArrayList<>();
        RangeCondition age = age(item);
        if (age == null) {
            invalid.add("age");
        }
        ListCondition regions = regions(item.zipCd());
        if (regions == null) {
            invalid.add("regions");
        }
        return new Eligibility(
                new EligibilityExtraction(null, null, null, regions, null, null, null, age), invalid);
    }

    /** 비정상이면 {@code null} */
    private RangeCondition age(YouthPolicyItem item) {
        if ("N".equalsIgnoreCase(trim(item.sprtTrgtAgeLmtYn()))) {
            return new RangeCondition(ConditionStatus.NOT_REQUIRED, null, true, null, true,
                    "등록 정보: 나이 제한 없음");
        }
        Integer min = number(item.sprtTrgtMinAge());
        Integer max = number(item.sprtTrgtMaxAge());
        // "0세 ~ 0세"는 제한이 없다는 뜻인지 값을 안 넣은 것인지 알 수 없다
        boolean noMin = min == null || min == 0;
        boolean noMax = max == null || max == 0;
        if ((noMin && noMax) || (!noMin && !noMax && min > max)) {
            return null;
        }
        return new RangeCondition(ConditionStatus.SPECIFIED,
                noMin ? null : Double.valueOf(min), true,
                noMax ? null : Double.valueOf(max), true,
                "등록 정보: 만 " + (noMin ? "" : min + "세 ") + "~" + (noMax ? "" : " " + max + "세"));
    }

    /** 비어 있거나 모르는 코드가 섞여 있으면 {@code null} */
    private ListCondition regions(String zipCd) {
        if (blank(zipCd)) {
            return null;
        }
        Map<String, Integer> byProvince = new TreeMap<>();
        for (String code : Arrays.stream(zipCd.split(",")).map(String::trim)
                .filter(code -> !code.isEmpty()).distinct().toList()) {
            String province = code.length() < 2 ? null : PROVINCE.get(code.substring(0, 2));
            if (province == null) {
                return null;
            }
            byProvince.merge(province, 1, Integer::sum);
        }
        if (byProvince.isEmpty()) {
            return null;
        }
        if (byProvince.size() >= NATIONWIDE_PROVINCES) {
            return new ListCondition(ConditionStatus.SPECIFIED, List.of("전국"), "등록 정보: 전국");
        }
        // 시군구 하나짜리 사업을 시도 전체로 넓히면 옆 도시 사용자에게 틀린 적격이 나간다
        List<String> values = byProvince.entrySet().stream()
                .map(e -> e.getValue() >= DISTRICTS.get(e.getKey()) ? e.getKey() : e.getKey() + " 일부 시군구")
                .toList();
        return new ListCondition(ConditionStatus.SPECIFIED, values,
                "등록 정보: " + String.join(", ", values));
    }

    /** 여러 차수가 있으면 아직 끝나지 않은 가장 이른 차수, 모두 끝났으면 마지막 차수 */
    private LocalDate[] period(String raw, LocalDate today) {
        if (raw == null) {
            return null;
        }
        List<LocalDate[]> periods = new ArrayList<>();
        Matcher matcher = PERIOD.matcher(raw);
        while (matcher.find()) {
            try {
                LocalDate start = LocalDate.parse(matcher.group(1), DateTimeFormatter.BASIC_ISO_DATE);
                LocalDate end = LocalDate.parse(matcher.group(2), DateTimeFormatter.BASIC_ISO_DATE);
                if (!end.isBefore(start)) {
                    periods.add(new LocalDate[]{start, end});
                }
            } catch (DateTimeParseException ignored) {
                // 달력에 없는 날짜. 이 차수는 쓰지 않는다
            }
        }
        periods.sort(Comparator.comparing(p -> p[1]));
        return periods.stream().filter(p -> !p[1].isBefore(today)).findFirst()
                .orElse(periods.isEmpty() ? null : periods.getLast());
    }

    /** 다른 곳에서 HTML로 읽는 칸이라 꺾쇠를 이스케이프해 둔다 */
    private String body(YouthPolicyItem item) {
        StringBuilder body = new StringBuilder();
        for (String part : new String[]{item.plcyExplnCn(), item.plcySprtCn()}) {
            if (!blank(part)) {
                body.append(HtmlUtils.htmlEscape(part.trim(), "UTF-8")).append("\n\n");
            }
        }
        return body.toString().trim();
    }

    /** 화면에서 링크로 쓰이므로 웹 주소만 받는다 */
    private String url(String... candidates) {
        for (String candidate : candidates) {
            String value = trim(candidate);
            if (value != null && value.length() <= 500 && value.matches("(?i)https?://\\S+")) {
                return value;
            }
        }
        return null;
    }

    private Integer number(String value) {
        String text = trim(value);
        return text == null || !text.matches("\\d{1,3}") ? null : Integer.valueOf(text);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
