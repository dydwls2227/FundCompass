package com.fundcompass.program.service;

import com.fundcompass.program.domain.ProgramSource;
import com.fundcompass.program.infra.dto.YouthPolicyResponse.YouthPolicyItem;
import com.fundcompass.program.repository.ProgramRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** 실제 DB에서 확인하고 되돌린다. 외부 호출은 없다 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class YouthPolicySyncServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 25);

    @Autowired YouthPolicySyncService syncService;
    @Autowired ProgramRepository programRepository;

    private YouthPolicyItem policy(int id, String name) {
        return new YouthPolicyItem("TEST-" + id, name, "설명", "내용", null, "19", "39", "Y",
                null, null, null, null, null, null, null, null, null, null, null, "41460");
    }

    @Test
    @DisplayName("신규 → 변경없음 → 갱신, 창업과 무관한 정책은 저장하지 않는다")
    void 멱등() {
        programRepository.findBySourceAndWithdrawnAtIsNull(ProgramSource.YOUTH)
                .forEach(p -> p.markWithdrawn(java.time.LocalDateTime.now()));
        var first = syncService.save(List.of(policy(1, "청년 창업 지원"), policy(2, "청년 월세 지원")), TODAY);
        var second = syncService.save(List.of(policy(1, "청년 창업 지원")), TODAY);
        var third = syncService.save(List.of(policy(1, "청년 창업 지원금")), TODAY);

        assertThat(first.inserted()).isEqualTo(1);
        assertThat(second.skipped()).isEqualTo(1);
        assertThat(third.updated()).isEqualTo(1);
        assertThat(programRepository.findBySourceAndSourceId(ProgramSource.YOUTH, "TEST-2")).isEmpty();
        assertThat(programRepository.findBySourceAndSourceId(ProgramSource.YOUTH, "TEST-1").orElseThrow().getName())
                .isEqualTo("청년 창업 지원금");
    }

    @Test
    @DisplayName("목록에서 빠진 정책만 내리고, 한꺼번에 많이 사라지면 내리지 않는다")
    void 내림() {
        programRepository.findBySourceAndWithdrawnAtIsNull(ProgramSource.YOUTH)
                .forEach(p -> p.markWithdrawn(java.time.LocalDateTime.now()));
        List<YouthPolicyItem> ten = IntStream.range(0, 10).mapToObj(i -> policy(i, "창업 " + i)).toList();
        syncService.save(ten, TODAY);

        assertThat(syncService.save(ten.subList(0, 9), TODAY).withdrawn()).isEqualTo(1);
        assertThat(programRepository.findBySourceAndSourceId(ProgramSource.YOUTH, "TEST-9").orElseThrow()
                .isClosed(TODAY)).isTrue();
        assertThat(syncService.save(ten.subList(0, 1), TODAY).withdrawn()).isZero();
        assertThat(syncService.save(ten, TODAY).failed()).isZero();
        assertThat(programRepository.findBySourceAndSourceId(ProgramSource.YOUTH, "TEST-9").orElseThrow()
                .getWithdrawnAt()).isNull();
    }
}
