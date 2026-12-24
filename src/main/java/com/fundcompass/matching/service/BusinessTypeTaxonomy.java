package com.fundcompass.matching.service;

import com.fundcompass.matching.domain.FounderProfile;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 공고가 요구하는 사업자 유형을 프로필이 충족하는지 판정한다.
 *
 * <p><b>문자열 비교로는 안 된다.</b> 실측 1위가 {@code 중소기업}(728회)인데 소상공인 사용자는
 * 이 요건을 충족한다 — {@code 소공인 ⊂ 소상공인 ⊂ 소기업 ⊂ 중소기업}이기 때문이다.
 *
 * <h2>이 필드는 축이 섞여 있다</h2>
 * <pre>
 *   규모    중소기업 728, 중견기업 189, 소상공인 183, 소기업 20, 대기업 17
 *   형태    개인사업자 42, 법인사업자 21, 법인 14
 *   단계    예비창업자 42, 창업기업 40, 스타트업 13
 *   인증    벤처기업 47, 사회적기업 29, 협동조합 22, 마을기업 20
 *   비기업  대학 23, 공공기관 16, 연구기관 10
 * </pre>
 *
 * <p><b>틀렸다고 말하려면 그 축을 알아야 한다.</b> 사용자가 규모만 골랐다면 "법인" 요건은
 * 불일치가 아니라 모르는 것이다. 벤처 인증처럼 묻지 않은 자격도 마찬가지다.
 *
 * <p>요구 목록은 OR이다. 하나라도 맞으면 충족이지만, 전부 틀렸다고 하려면
 * <b>모든 항목을 해석했어야 한다.</b> 해석하지 못한 항목이 남아 있으면 판정을 미룬다.
 */
@Component
public class BusinessTypeTaxonomy {

    /** 좁은 규모부터. 뒤의 요건은 앞의 유형을 모두 받아들인다. 중견·대기업은 포함 관계가 없다 */
    private static final List<String> SME_SCALE = List.of("소공인", "소상공인", "소기업", "중소기업");
    private static final Set<String> LARGE = Set.of("중견기업", "대기업");
    private static final Set<String> LEGAL = Set.of("개인사업자", "법인사업자");

    /** 이름만 다른 값을 하나로 모은다 */
    private static final Map<String, String> ALIAS = Map.ofEntries(
            Map.entry("창업예정자", "예비창업자"), Map.entry("예비창업기업", "예비창업자"),
            Map.entry("예비창업인", "예비창업자"), Map.entry("예비창업팀", "예비창업자"),
            Map.entry("스타트업", "창업기업"), Map.entry("기창업자", "창업기업"),
            Map.entry("창업기업인", "창업기업"),
            Map.entry("중소벤처기업", "중소기업"), Map.entry("중·소기업", "중소기업"),
            Map.entry("개인기업", "개인사업자"),
            Map.entry("법인", "법인사업자"), Map.entry("법인기업", "법인사업자"));

    /** 유형을 제한하지 않는 것과 같은 값. 단 사업자가 있어야 하므로 창업 전에는 해당하지 않는다 */
    private static final Set<String> ANY_BUSINESS = Set.of("기업", "기관", "단체", "사업자", "업체");

    /** 창업자 개인이나 그 회사가 될 수 없는 주체 */
    private static final Set<String> NOT_A_FOUNDER = Set.of(
            "대학", "공공기관", "연구기관", "지방공기업", "지방자치단체", "공익법인",
            "사회복지법인", "비영리법인", "비영리단체", "비영리민간단체", "의료기관");

    /** 사용자가 직접 골라야 알 수 있는 인증·조직 형태 */
    private static final Set<String> CERTIFICATIONS = Set.of(
            "벤처기업", "사회적기업", "예비사회적기업", "협동조합", "사회적협동조합",
            "마을기업", "자활기업");
    private static final Set<String> SOCIAL_ECONOMY = Set.of(
            "사회적기업", "예비사회적기업", "협동조합", "사회적협동조합", "마을기업", "자활기업");

    public enum Match {
        /** 프로필이 이 요건을 충족한다 */
        SATISFIED,
        /** 요구 항목을 전부 해석했고 모두 맞지 않는다 */
        NOT_SATISFIED,
        /** 사용자가 답하면 정해진다 (규모·형태·창업일 미입력) */
        PROFILE_INCOMPLETE,
        /** 우리가 해석할 수 없는 값이 있어 판정하지 않는다 */
        UNRESOLVED
    }

    public Match match(List<String> required, FounderProfile profile, LocalDate asOf) {
        if (required == null || required.isEmpty()) {
            return Match.UNRESOLVED;
        }
        boolean incomplete = false;
        boolean unresolved = false;
        for (String raw : required) {
            switch (matchOne(raw, profile, asOf)) {
                case SATISFIED -> {
                    return Match.SATISFIED;
                }
                case PROFILE_INCOMPLETE -> incomplete = true;
                case UNRESOLVED -> unresolved = true;
                case NOT_SATISFIED -> { }
            }
        }
        // 해석 못 한 항목이 남았으면 사용자가 답해도 확정되지 않으므로 그쪽을 먼저 알린다
        return unresolved ? Match.UNRESOLVED
                : incomplete ? Match.PROFILE_INCOMPLETE : Match.NOT_SATISFIED;
    }

    private Match matchOne(String raw, FounderProfile profile, LocalDate asOf) {
        if (raw == null || raw.isBlank()) {
            return Match.UNRESOLVED;
        }
        String text = raw.replaceAll("\\s", "");
        if (text.startsWith("(예비)창업")) {
            // "(예비)창업자"는 예비창업자와 창업기업을 함께 가리킨다
            return profile.isPreFounder() ? Match.SATISFIED : exact("창업기업", profile, asOf);
        }
        String value = ALIAS.getOrDefault(text, text);
        Match exact = exact(value, profile, asOf);
        return exact != null ? exact : qualified(value, profile, asOf);
    }

    /** 아는 값이면 판정하고, 모르는 값이면 {@code null} */
    private Match exact(String value, FounderProfile profile, LocalDate asOf) {
        boolean pre = profile.isPreFounder();
        Set<String> types = profile.effectiveTypes(asOf);

        if (value.equals(FounderProfile.PRE_FOUNDER_TYPE)) {
            return pre ? Match.SATISFIED
                    : profile.founderStage() == null ? Match.PROFILE_INCOMPLETE : Match.NOT_SATISFIED;
        }
        if (value.equals("창업자")) {
            return pre ? Match.SATISFIED : startup(profile, types, asOf);
        }
        if (value.equals(FounderProfile.STARTUP_TYPE)) {
            return pre ? Match.NOT_SATISFIED : startup(profile, types, asOf);
        }
        if (NOT_A_FOUNDER.contains(value)) {
            return Match.NOT_SATISFIED;
        }
        boolean needsBusiness = SME_SCALE.contains(value) || LARGE.contains(value) || LEGAL.contains(value)
                || ANY_BUSINESS.contains(value) || CERTIFICATIONS.contains(value) || value.equals("사회적경제기업");
        if (!needsBusiness) {
            return null;
        }
        if (pre) {
            return Match.NOT_SATISFIED;
        }
        if (profile.founderStage() == null) {
            return Match.PROFILE_INCOMPLETE;
        }
        if (ANY_BUSINESS.contains(value)) {
            return Match.SATISFIED;
        }
        if (LEGAL.contains(value)) {
            return axis(types, LEGAL, Set.of(value));
        }
        if (SME_SCALE.contains(value) || LARGE.contains(value)) {
            Set<String> accepted = LARGE.contains(value) ? Set.of(value)
                    : Set.copyOf(SME_SCALE.subList(0, SME_SCALE.indexOf(value) + 1));
            Set<String> axis = new java.util.HashSet<>(SME_SCALE);
            axis.addAll(LARGE);
            return axis(types, axis, accepted);
        }
        // 인증은 고르지 않았다고 해서 없다고 단정할 수 없다
        Set<String> accepted = switch (value) {
            case "사회적경제기업" -> SOCIAL_ECONOMY;
            case "협동조합" -> Set.of("협동조합", "사회적협동조합");
            default -> Set.of(value);
        };
        return types.stream().anyMatch(accepted::contains) ? Match.SATISFIED : Match.UNRESOLVED;
    }

    private Match axis(Set<String> types, Set<String> axis, Set<String> accepted) {
        if (types.stream().anyMatch(accepted::contains)) {
            return Match.SATISFIED;
        }
        return types.stream().anyMatch(axis::contains) ? Match.NOT_SATISFIED : Match.PROFILE_INCOMPLETE;
    }

    private Match startup(FounderProfile profile, Set<String> types, LocalDate asOf) {
        if (types.contains(FounderProfile.STARTUP_TYPE)) {
            return Match.SATISFIED;
        }
        if (profile.foundedOn() == null) {
            return Match.PROFILE_INCOMPLETE;
        }
        // 신산업 분야는 10년까지 창업기업으로 본다. 7~10년 사이는 분야를 모르므로 단정하지 않는다
        return asOf.isAfter(profile.foundedPlusYears(10)) ? Match.NOT_SATISFIED : Match.UNRESOLVED;
    }

    /**
     * {@code 기술창업기반 예비창업자}, {@code 우수 중소기업}처럼 앞에 조건이 붙은 값.
     * 바탕이 안 맞으면 전체도 안 맞는다. 바탕이 맞아도 붙은 조건은 모르므로 충족이라고 하지 않는다.
     */
    private Match qualified(String value, FounderProfile profile, LocalDate asOf) {
        for (int start = 1; start < value.length() - 1; start++) {
            String base = value.substring(start);
            Match match = exact(ALIAS.getOrDefault(base, base), profile, asOf);
            if (match != null) {
                return match == Match.SATISFIED ? Match.UNRESOLVED : match;
            }
        }
        return Match.UNRESOLVED;
    }
}
