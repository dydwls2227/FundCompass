package com.fundcompass.program.service;

import com.fundcompass.common.Sha256;
import com.fundcompass.program.domain.Program;
import com.fundcompass.program.domain.ProgramSource;
import com.fundcompass.program.repository.ProgramRepository;
import com.fundcompass.program.repository.SourceRecordRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 출처가 달라도 같은 방식으로 저장한다. 공고 하나가 트랜잭션 하나라 한 건의 실패가 번지지 않는다 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProgramUpsertService {

    /** 남아 있던 공고가 한 번에 이 비율 넘게 사라지면 출처 응답을 의심한다 */
    private static final double MAX_WITHDRAWN_RATIO = 0.5;

    private final ProgramRepository programRepository;
    private final SourceRecordRepository sourceRecordRepository;

    public enum Change { INSERTED, UPDATED, UNCHANGED }

    public record Upserted(Long programId, Change change) {}

    @Transactional
    public Upserted upsert(Program incoming, String payload, boolean force) {
        LocalDateTime now = LocalDateTime.now();
        String hash = Sha256.hex(payload);
        Program existing = programRepository
                .findBySourceAndSourceId(incoming.getSource(), incoming.getSourceId()).orElse(null);

        Change change;
        Program saved;
        if (existing == null) {
            saved = programRepository.save(incoming);
            change = Change.INSERTED;
        } else {
            saved = existing;
            // 해시가 없는 행은 V10 이전에 저장된 것이다. 그때는 출처의 수정일시로 비교한다
            boolean changed = existing.getContentHash() == null
                    ? existing.needsUpdateFrom(incoming) : !existing.getContentHash().equals(hash);
            change = force || changed ? Change.UPDATED : Change.UNCHANGED;
            if (change == Change.UPDATED) {
                existing.updateFrom(incoming);
            }
        }
        saved.markSeen(hash, now);
        sourceRecordRepository.save(saved.getId(), payload, now);
        return new Upserted(saved.getId(), change);
    }

    /**
     * 목록에서 사라진 공고를 내린다. <b>전체를 빠짐없이 받았을 때만 부른다.</b>
     *
     * @return 새로 내린 공고 수
     */
    @Transactional
    public int withdrawMissing(ProgramSource source, Collection<String> seenIds) {
        Set<String> seen = new HashSet<>(seenIds);
        List<Program> active = programRepository.findBySourceAndWithdrawnAtIsNull(source);
        List<Program> missing = active.stream().filter(p -> !seen.contains(p.getSourceId())).toList();
        if (missing.size() > active.size() * MAX_WITHDRAWN_RATIO) {
            log.error("{} 공고 {}건 중 {}건이 목록에 없습니다. 출처 응답 이상으로 보고 내리지 않습니다",
                    source, active.size(), missing.size());
            return 0;
        }
        LocalDateTime now = LocalDateTime.now();
        missing.forEach(program -> program.markWithdrawn(now));
        return missing.size();
    }
}
