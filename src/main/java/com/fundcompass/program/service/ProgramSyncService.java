package com.fundcompass.program.service;

import com.fundcompass.program.domain.Program;
import com.fundcompass.program.domain.ProgramSource;
import com.fundcompass.program.infra.BizinfoClient;
import com.fundcompass.program.infra.dto.BizinfoProgramItem;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProgramSyncService {

    private final BizinfoClient bizinfoClient;
    private final BizinfoProgramMapper mapper;
    private final ProgramUpsertService upsertService;
    private final ObjectMapper objectMapper;

    /** @param withdrawn 전체를 받았는데 목록에 없어 내린 공고 수 */
    public record SyncResult(int inserted, int updated, int skipped, int failed, int withdrawn) {
        int total() {
            return inserted + updated + skipped + failed;
        }
    }

    public SyncResult sync(int count) {
        return sync(count, false);
    }

    /**
     * @param count 받을 공고 수. 0이면 전체
     * @param force true면 변경 여부와 무관하게 모든 공고를 갱신한다.
     *              스키마에 컬럼을 추가한 뒤 기존 행을 다시 채울 때 사용한다.
     */
    public SyncResult sync(int count, boolean force) {
        List<BizinfoProgramItem> items = bizinfoClient.fetch(count);

        int inserted = 0, updated = 0, skipped = 0, failed = 0;
        for (BizinfoProgramItem item : items) {
            try {
                Program incoming = mapper.toEntity(item);
                switch (upsertService.upsert(incoming, objectMapper.writeValueAsString(item), force).change()) {
                    case INSERTED -> inserted++;
                    case UPDATED -> updated++;
                    case UNCHANGED -> skipped++;
                }
            } catch (Exception e) {
                failed++;
                log.error("공고 처리 실패 (pblancId={}): {}", item.pblancId(), e.getMessage());
            }
        }

        // 일부만 받았거나 처리에 실패한 것이 있으면 "사라졌다"고 말할 수 없다
        int withdrawn = count != 0 || failed > 0 || items.isEmpty() ? 0
                : upsertService.withdrawMissing(ProgramSource.BIZINFO,
                        items.stream().map(BizinfoProgramItem::pblancId).toList());

        SyncResult result = new SyncResult(inserted, updated, skipped, failed, withdrawn);
        log.info("공고 동기화 완료{} - 전체 {}건 (신규 {}, 갱신 {}, 변경없음 {}, 실패 {}, 내림 {})",
                force ? " [강제]" : "", result.total(), inserted, updated, skipped, failed, withdrawn);
        return result;
    }
}
