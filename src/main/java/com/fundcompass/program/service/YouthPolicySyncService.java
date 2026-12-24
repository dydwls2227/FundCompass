package com.fundcompass.program.service;

import com.fundcompass.program.domain.Program;
import com.fundcompass.program.domain.ProgramEligibility;
import com.fundcompass.program.domain.ProgramSource;
import com.fundcompass.program.infra.YouthPolicyClient;
import com.fundcompass.program.infra.dto.YouthPolicyResponse.YouthPolicyItem;
import com.fundcompass.program.repository.ProgramEligibilityRepository;
import com.fundcompass.program.service.ProgramSyncService.SyncResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.List;

/** 온통청년의 창업 관련 정책을 받아 공고와 자격 조건으로 저장한다 */
@Slf4j
@Service
@RequiredArgsConstructor
public class YouthPolicySyncService {

    private final YouthPolicyClient client;
    private final YouthPolicyMapper mapper;
    private final ProgramUpsertService upsertService;
    private final ProgramEligibilityRepository eligibilityRepository;
    private final ObjectMapper objectMapper;

    public boolean enabled() {
        return client.enabled();
    }

    public SyncResult sync() {
        return save(client.fetchAll(), LocalDate.now());
    }

    /** @param all 출처의 <b>전체</b> 목록. 일부만 넘기면 나머지가 내려간 것으로 처리된다 */
    SyncResult save(List<YouthPolicyItem> all, LocalDate today) {
        int inserted = 0, updated = 0, unchanged = 0, failed = 0;
        List<YouthPolicyItem> targets = all.stream().filter(mapper::isStartupRelated).toList();

        for (YouthPolicyItem item : targets) {
            try {
                Program incoming = mapper.toEntity(item, today);
                var result = upsertService.upsert(incoming, objectMapper.writeValueAsString(item), false);
                saveEligibility(result.programId(), item);
                switch (result.change()) {
                    case INSERTED -> inserted++;
                    case UPDATED -> updated++;
                    case UNCHANGED -> unchanged++;
                }
            } catch (Exception e) {
                failed++;
                log.error("정책 처리 실패 (plcyNo={}): {}", item.plcyNo(), e.getMessage());
            }
        }
        int withdrawn = failed > 0 || targets.isEmpty() ? 0
                : upsertService.withdrawMissing(ProgramSource.YOUTH,
                        targets.stream().map(item -> item.plcyNo().trim()).toList());

        log.info("온통청년 동기화 완료 - 전체 {}건 중 창업 관련 {}건 (신규 {}, 갱신 {}, 변경없음 {}, 실패 {}, 내림 {})",
                all.size(), targets.size(), inserted, updated, unchanged, failed, withdrawn);
        return new SyncResult(inserted, updated, unchanged, failed, withdrawn);
    }

    private void saveEligibility(Long programId, YouthPolicyItem item) {
        YouthPolicyMapper.Eligibility eligibility = mapper.toEligibility(item);
        String json = objectMapper.writeValueAsString(eligibility.extraction());
        eligibilityRepository.save(eligibilityRepository.findByProgramId(programId)
                .map(row -> row.replaceWithApiFields(json, YouthPolicyMapper.VERSION, eligibility.invalidFields()))
                .orElseGet(() -> ProgramEligibility.fromApiFields(
                        programId, json, YouthPolicyMapper.VERSION, eligibility.invalidFields())));
    }
}
