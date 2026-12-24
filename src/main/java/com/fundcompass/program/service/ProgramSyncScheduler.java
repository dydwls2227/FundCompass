package com.fundcompass.program.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "fundcompass.scheduler.program-sync.enabled",
        havingValue = "true"
)
public class ProgramSyncScheduler {
    private final ProgramSyncService programSyncService;
    private final YouthPolicySyncService youthPolicySyncService;

    @Scheduled(cron = "${fundcompass.scheduler.program-sync.cron}", zone = "Asia/Seoul")
    public void syncPrograms() {
        log.info("공고 동기화 배치 시작");
        try{
            ProgramSyncService.SyncResult result = programSyncService.sync(0);
            log.info("공고 동기화 배치 완료 - {}", result);
        }catch (Exception e){
            log.error("공고 동기화 배치 실패", e);
        }
        // 한쪽 출처가 멈춰도 다른 쪽은 갱신한다
        if (youthPolicySyncService.enabled()) {
            try {
                youthPolicySyncService.sync();
            } catch (Exception e) {
                log.error("온통청년 동기화 배치 실패", e);
            }
        }
    }
}
