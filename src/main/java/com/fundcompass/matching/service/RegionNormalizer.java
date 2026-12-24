package com.fundcompass.matching.service;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

/**
 * 공고의 지역 문자열을 프로필과 비교 가능한 형태로 맞춘다.
 *
 * <p>실측: `regions`가 SPECIFIED인 공고에서 <b>고유값 458개 / 총 출현 1,460회</b>.
 * 같은 지역이 여러 표기로 나온다 — {@code 충청북도}(29) 와 {@code 충북}(22),
 * {@code 울산광역시}(20) 와 {@code 울산}(29) 와 {@code 대구시}(10).
 * 문자열 그대로 비교하면 절반 가까이 놓친다.
 *
 * <p>시군구만 적힌 값은 {@link CityDirectory}로 시도를 찾는다. 처음에는 표 없이 비교했지만,
 * 시군구를 입력하지 않은 사용자를 전부 불일치로 처리하는 문제가 있어 넣었다.
 */
@Component
public class RegionNormalizer {

    /** 제한이 없다는 뜻의 값. 실측 {@code 국내} 35회, {@code 전국} 13회 */
    private static final Set<String> NATIONWIDE = Set.of("전국", "국내", "전국일원", "제한없음");

    /** 시도 별칭 -> 정식명. 실측에 나온 표기를 모두 넣었다 */
    private static final Map<String, String> PROVINCE_ALIAS = Map.ofEntries(
            Map.entry("서울", "서울특별시"), Map.entry("서울시", "서울특별시"),
            Map.entry("부산", "부산광역시"), Map.entry("부산시", "부산광역시"),
            Map.entry("대구", "대구광역시"), Map.entry("대구시", "대구광역시"),
            Map.entry("인천", "인천광역시"), Map.entry("인천시", "인천광역시"),
            Map.entry("광주", "광주광역시"), Map.entry("광주시", "광주광역시"),
            Map.entry("대전", "대전광역시"), Map.entry("대전시", "대전광역시"),
            Map.entry("울산", "울산광역시"), Map.entry("울산시", "울산광역시"),
            Map.entry("세종", "세종특별자치시"), Map.entry("세종시", "세종특별자치시"),
            Map.entry("경기", "경기도"),
            Map.entry("강원", "강원특별자치도"), Map.entry("강원도", "강원특별자치도"),
            Map.entry("충북", "충청북도"), Map.entry("충남", "충청남도"),
            Map.entry("전북", "전북특별자치도"), Map.entry("전라북도", "전북특별자치도"),
            Map.entry("전남", "전라남도"),
            Map.entry("경북", "경상북도"), Map.entry("경남", "경상남도"),
            Map.entry("제주", "제주특별자치도"), Map.entry("제주도", "제주특별자치도"));

    private static final Set<String> PROVINCES = Set.of(
            "서울특별시", "부산광역시", "대구광역시", "인천광역시", "광주광역시", "대전광역시",
            "울산광역시", "세종특별자치시", "경기도", "강원특별자치도", "충청북도", "충청남도",
            "전북특별자치도", "전라남도", "경상북도", "경상남도", "제주특별자치도");

    /** 어느 시의 구인지 알 수 없는 단독 구 이름. 실측 {@code 서구} 5회 */
    private static final Set<String> AMBIGUOUS_DISTRICTS = Set.of(
            "서구", "동구", "남구", "북구", "중구", "중앙구");

    public enum Kind {
        /** 전국·국내 — 지역 제한이 없다 */
        NATIONWIDE,
        /** 시도 단위 */
        PROVINCE,
        /** 시군구 단위. "경기도 용인시"처럼 시도가 함께 적혀 있으면 그 시도도 담는다 */
        CITY,
        /** 시도의 일부 시군구인데 어디인지 모른다. 다른 시도 사용자에게만 불일치라고 말할 수 있다 */
        PARTIAL_PROVINCE,
        /** 해석 실패. 판정하지 않는다 */
        UNRESOLVED
    }

    /**
     * @param value     시도 정식명 또는 시군구 이름
     * @param provinces 이 값이 가리키는 시도. 시군구 이름만으로 시도를 모르면 비어 있다
     */
    public record Region(Kind kind, String value, Set<String> provinces) {}

    /** 여러 시도를 한 번에 가리키는 이름 */
    private static final Set<String> CAPITAL_AREA = Set.of("서울특별시", "인천광역시", "경기도");
    private static final Map<String, Set<String>> PROVINCE_GROUPS = Map.of(
            "수도권", CAPITAL_AREA,
            "비수도권", PROVINCES.stream().filter(p -> !CAPITAL_AREA.contains(p))
                    .collect(java.util.stream.Collectors.toUnmodifiableSet()),
            "전남광주통합특별시", Set.of("광주광역시", "전라남도"));

    private static final String PARTIAL_SUFFIX = "일부시군구";

    public Region normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return new Region(Kind.UNRESOLVED, null, Set.of());
        }
        String text = raw.replaceAll("\\s", "");

        if (NATIONWIDE.contains(text)) {
            return new Region(Kind.NATIONWIDE, text, Set.of());
        }
        Set<String> group = PROVINCE_GROUPS.get(text);
        if (group != null) {
            return new Region(Kind.PROVINCE, text, group);
        }
        if (text.endsWith(PARTIAL_SUFFIX)) {
            Region whole = normalize(text.substring(0, text.length() - PARTIAL_SUFFIX.length()));
            return whole.kind() == Kind.PROVINCE
                    ? new Region(Kind.PARTIAL_PROVINCE, text, whole.provinces())
                    : new Region(Kind.UNRESOLVED, text, Set.of());
        }
        String province = provinceOf(text);
        if (province != null) {
            return new Region(Kind.PROVINCE, province, Set.of(province));
        }
        // "경기도용인시", "광주서구" — 시도가 앞에 붙어 있으면 떼어 낸다.
        // 붙은 채로 비교하면 용인시 사용자가 경기도용인시와 달라 틀린 부적격이 된다
        for (int end = Math.min(text.length() - 2, 7); end >= 2; end--) {
            String prefix = provinceOf(text.substring(0, end));
            String rest = text.substring(end);
            if (prefix != null && isCityName(rest) && !text.equals("부산진구")) {
                return new Region(Kind.CITY, rest, Set.of(prefix));
            }
        }
        // 단독 구 이름은 어느 시인지 알 수 없어 판정에 쓸 수 없다
        if (AMBIGUOUS_DISTRICTS.contains(text) || !isCityName(text)) {
            return new Region(Kind.UNRESOLVED, text, Set.of());
        }
        return new Region(Kind.CITY, text, CityDirectory.provincesOf(text));
    }

    private static String provinceOf(String text) {
        return PROVINCES.contains(text) ? text : PROVINCE_ALIAS.get(text);
    }

    private static boolean isCityName(String text) {
        return text.length() >= 2
                && (text.endsWith("시") || text.endsWith("군") || text.endsWith("구"));
    }
}
