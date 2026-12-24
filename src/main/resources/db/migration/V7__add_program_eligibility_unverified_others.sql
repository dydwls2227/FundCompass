-- v6부터 판정 필드 밖의 자격요건(otherRequirements)을 함께 추출한다.
-- 이 항목은 판정하지 않고 "신청 전 확인 사항"으로 사용자에게 보여준다.
-- 근거가 원문과 어긋난 항목을 보여주면 존재하지 않는 요건을 안내하게 되므로 걸러야 한다.
--
-- unverified_fields와 같은 이유로 extraction(모델 원본)은 고치지 않고 위치만 따로 적는다.
ALTER TABLE program_eligibility
    ADD COLUMN unverified_other_indexes VARCHAR(100);

COMMENT ON COLUMN program_eligibility.unverified_other_indexes
    IS 'evidence 대조에 실패한 otherRequirements 항목의 위치(0부터, 쉼표 구분). 이 항목은 노출하지 않는다';
