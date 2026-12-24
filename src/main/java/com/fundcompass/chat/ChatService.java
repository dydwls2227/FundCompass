package com.fundcompass.chat;

import com.fundcompass.chat.AnswerGenerator.Generated;
import com.fundcompass.chat.AnswerGenerator.Quote;
import com.fundcompass.chat.AnswerGenerator.Source;
import com.fundcompass.chat.ChatRequest.Role;
import com.fundcompass.chat.ChatResponse.Citation;
import com.fundcompass.matching.domain.ConditionResult;
import com.fundcompass.matching.domain.ConditionVerdict;
import com.fundcompass.matching.domain.EligibilityVerdict;
import com.fundcompass.matching.domain.FounderProfile;
import com.fundcompass.matching.dto.MatchResponse;
import com.fundcompass.matching.dto.ProgramMatch;
import com.fundcompass.matching.service.ExplanationService;
import com.fundcompass.matching.service.MatchingService;
import com.fundcompass.program.chunk.ChunkRepository.Hit;
import com.fundcompass.program.service.EvidenceVerifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 공고문을 근거로 질문에 답한다.
 *
 * <p>순서가 곧 안전장치다.
 * <ol>
 *   <li>규칙으로 판정해 <b>신청할 수 없는 공고를 먼저 뺀다.</b> 질문과 아무리 비슷해도 검색되지 않는다</li>
 *   <li>남은 공고 안에서만 문단을 찾고, 관련 있는 문단이 없으면 모델을 부르지 않고 없다고 답한다</li>
 *   <li>모델이 답과 함께 낸 인용이 원문에 그대로 있는지 코드로 확인한다. 하나도 없으면 답을 버린다</li>
 * </ol>
 *
 * <p>질문과 프로필은 저장하지 않고 로그에도 남기지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService {

    /** 공고문이 아니라 우리 판정 결과를 가리키는 자료 번호 */
    static final long VERDICT_SOURCE = 0;
    private static final int EXCERPT = 200;
    /** 특정 공고를 찾던 사람이 "없는 사업"으로 오해하지 않게, 뺀 공고가 있다는 것을 알린다 */
    private static final String NOT_FOUND = "신청을 검토할 수 있는 공고에서는 답을 찾지 못했어요. "
            + "신청 불가로 판정된 공고는 찾는 범위에서 빠져 있으니, 찾는 공고가 있다면 '신청 불가' 목록에서 이유를 확인해 주세요.";

    private final MatchingService matchingService;
    private final ChunkSearcher searcher;
    private final AnswerGenerator generator;
    private final ExplanationService explanationService;
    private final ChatProperties properties;

    /** 찾기 — 신청을 검토할 수 있는 공고 전체에서 답을 찾는다 */
    public ChatResponse find(ChatRequest request) {
        long started = System.currentTimeMillis();
        FounderProfile profile = request.profile().toProfile();
        MatchResponse matched = matchingService.match(profile, null, Integer.MAX_VALUE);
        Map<Long, ProgramMatch> candidates = matched.items().stream()
                .filter(m -> m.verdict() != EligibilityVerdict.INELIGIBLE)
                .collect(Collectors.toMap(ProgramMatch::programId, Function.identity()));
        if (candidates.isEmpty()) {
            return done(started, 0, null, 0, ChatResponse.notice(
                    ChatStatus.NO_CANDIDATE, noCandidate(matched.items()), matched.asOf()));
        }
        if (!searcher.enabled()) {
            return done(started, candidates.size(), null, 0, unavailable(matched.asOf()));
        }
        List<Hit> hits;
        try {
            hits = searcher.searchAcross(searchText(request), candidates.keySet());
        } catch (RuntimeException e) {
            log.warn("상담 검색 실패: {}", e.getMessage());
            return done(started, candidates.size(), null, 0, unavailable(matched.asOf()));
        }
        Double top = hits.isEmpty() ? null : hits.getFirst().similarity();
        List<Hit> relevant = hits.stream().filter(h -> h.similarity() >= properties.minSimilarity()).toList();
        if (relevant.isEmpty()) {
            return done(started, candidates.size(), top, 0, ChatResponse.notice(ChatStatus.NO_EVIDENCE,
                    NOT_FOUND, matched.asOf()));
        }
        return answer(started, request, candidates, relevant, List.of(), top, NOT_FOUND, matched.asOf());
    }

    /**
     * 묻기 — 공고 하나에 대해 답한다. 부적격 공고도 "왜 안 되는지" 물을 수 있어야 하므로 받는다.
     *
     * @return 판정할 수 없는 공고면 빈 값
     */
    public Optional<ChatResponse> ask(long programId, ChatRequest request) {
        long started = System.currentTimeMillis();
        LocalDate today = LocalDate.now();
        ProgramMatch match = matchingService.matchOne(programId, request.profile().toProfile());
        if (match == null) {
            return Optional.empty();
        }
        List<Hit> hits;
        try {
            hits = searcher.searchWithin(searchText(request), programId);
        } catch (RuntimeException e) {
            log.warn("상담 검색 실패 (programId={}): {}", programId, e.getMessage());
            return Optional.of(done(started, 1, null, 0, unavailable(today)));
        }
        // "왜 안 돼?"의 답은 공고문이 아니라 판정 결과에 있다
        Source verdict = new Source(VERDICT_SOURCE, match.name(), label(match.verdict()), "자격 판정 결과",
                explanationService.buildPrompt(match));
        Double top = hits.isEmpty() ? null : hits.getFirst().similarity();
        return Optional.of(answer(started, request, Map.of(programId, match), hits, List.of(verdict), top,
                "공고문에서 이 질문의 답을 찾지 못했어요. 공고 원문이나 문의처에서 확인해 주세요.", today));
    }

    private ChatResponse answer(long started, ChatRequest request, Map<Long, ProgramMatch> matches,
                                List<Hit> hits, List<Source> extra, Double top, String notFound,
                                LocalDate asOf) {
        List<Source> sources = new ArrayList<>(extra);
        hits.forEach(h -> sources.add(new Source(h.id(), matches.get(h.programId()).name(),
                label(matches.get(h.programId()).verdict()), h.heading(), h.content())));

        Generated generated;
        try {
            generated = generator.generate(request.question(), request.historyOrEmpty(), sources);
        } catch (RuntimeException e) {
            log.warn("상담 답변 생성 실패: {}", AnswerGenerator.cause(e));
            return done(started, matches.size(), top, 0, sourceOnly(matches, hits, asOf));
        }
        var draft = generated.draft();
        if (!Boolean.TRUE.equals(draft.answerable())) {
            return done(started, matches.size(), top, generated.tokens(), ChatResponse.notice(
                    ChatStatus.NO_EVIDENCE, notFound, asOf));
        }
        List<Citation> citations = verify(draft.citations(), sources, hits, matches);
        if (citations.isEmpty() || draft.answer() == null || draft.answer().isBlank()) {
            return done(started, matches.size(), top, generated.tokens(), sourceOnly(matches, hits, asOf));
        }
        List<ProgramMatch> cited = citations.stream().map(Citation::programId).distinct().map(matches::get).toList();
        return done(started, matches.size(), top, generated.tokens(),
                new ChatResponse(ChatStatus.ANSWERED, draft.answer().strip(), cited, citations, asOf));
    }

    /**
     * 이번에 준 자료의 문장을 그대로 옮긴 인용만 남긴다.
     *
     * <p>조건 추출과 달리 표를 건너뛰며 읽은 인용은 받지 않는다. 화면에 원문이라고 보여줄
     * 문장이므로 실제로 이어져 있어야 한다.
     */
    static List<Citation> verify(List<Quote> quotes, List<Source> sources, List<Hit> hits,
                                 Map<Long, ProgramMatch> matches) {
        if (quotes == null) {
            return List.of();
        }
        Map<Long, Source> byId = sources.stream()
                .collect(Collectors.toMap(Source::chunkId, Function.identity(), (a, b) -> a));
        Map<Long, Long> programOf = hits.stream().collect(Collectors.toMap(Hit::id, Hit::programId, (a, b) -> a));
        List<Citation> result = new ArrayList<>();
        for (Quote quote : quotes) {
            Source source = quote == null || quote.chunkId() == null ? null : byId.get(quote.chunkId());
            if (source == null || !EvidenceVerifier.verify(quote.quote(), source.content()).allMatched()) {
                continue;
            }
            long programId = programOf.getOrDefault(source.chunkId(), matches.keySet().iterator().next());
            result.add(new Citation(source.chunkId(), programId, source.programName(), source.heading(),
                    quote.quote().strip()));
        }
        return result.stream().distinct().toList();
    }

    private ChatResponse sourceOnly(Map<Long, ProgramMatch> matches, List<Hit> hits, LocalDate asOf) {
        if (hits.isEmpty()) {
            return unavailable(asOf);
        }
        List<Citation> excerpts = hits.stream().limit(3).map(h -> new Citation(h.id(), h.programId(),
                matches.get(h.programId()).name(), h.heading(),
                h.content().length() <= EXCERPT ? h.content() : h.content().substring(0, EXCERPT) + "…")).toList();
        return new ChatResponse(ChatStatus.SOURCE_ONLY,
                "확인된 답을 만들지 못했어요. 대신 질문과 가까운 공고문 내용을 보여드려요.",
                excerpts.stream().map(Citation::programId).distinct().map(matches::get).toList(), excerpts, asOf);
    }

    private ChatResponse unavailable(LocalDate asOf) {
        return ChatResponse.notice(ChatStatus.UNAVAILABLE,
                "지금은 상담을 이용할 수 없어요. 판정 결과와 공고 목록은 그대로 볼 수 있어요.", asOf);
    }

    /** 가장 많이 걸린 조건과, 기다리면 풀리는 경우 그 시점을 알려 준다 */
    static String noCandidate(List<ProgramMatch> matches) {
        Optional<String> reason = matches.stream()
                .flatMap(m -> m.conditions().stream())
                .filter(c -> c.verdict() == ConditionVerdict.VIOLATED)
                .collect(Collectors.groupingBy(ConditionResult::label, Collectors.counting()))
                .entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey);
        Optional<LocalDate> from = matches.stream().map(ProgramMatch::eligibleFrom)
                .filter(Objects::nonNull).min(Comparator.naturalOrder());
        return "지금 입력하신 정보로는 신청을 검토할 수 있는 공고가 없어요."
                + reason.map(r -> " 가장 많이 맞지 않은 조건은 '" + r + "'이에요.").orElse("")
                + from.map(d -> " 가장 빠르게는 " + d + "부터 신청할 수 있는 공고가 있어요.").orElse("");
    }

    /** "그건 서류가 뭐야?"처럼 앞 질문 없이는 찾을 수 없는 질문이 있어 직전 질문을 붙인다 */
    static String searchText(ChatRequest request) {
        return request.historyOrEmpty().stream().filter(m -> m.role() == Role.USER)
                .reduce((a, b) -> b).map(m -> m.content() + "\n" + request.question())
                .orElse(request.question());
    }

    private static String label(EligibilityVerdict verdict) {
        return switch (verdict) {
            case ELIGIBLE -> "신청 가능";
            case NEEDS_REVIEW -> "확인 필요 (맞지 않는 조건은 없지만 직접 확인할 조건이 남음)";
            case INELIGIBLE -> "신청 불가";
        };
    }

    private ChatResponse done(long started, int candidates, Double top, int tokens, ChatResponse response) {
        log.info("상담 완료 - {}, 후보 {}건, 최고 유사도 {}, 인용 {}개, 토큰 {}, {}ms", response.status(), candidates,
                top == null ? "-" : String.format("%.3f", top), response.citations().size(), tokens,
                System.currentTimeMillis() - started);
        return response;
    }
}
