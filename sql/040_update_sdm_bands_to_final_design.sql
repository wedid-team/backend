-- 스드메 예산대 금액 변경 (2027-01): 250만 · 350만 · 450만 원
--
-- 바꾼 이유: 최종 디자인의 스드메 예산대 구간(베이직 · 스탠다드 · 프리미엄 · 럭셔리)이 250 · 350 · 450만 원 기준이라 이에 맞춘다.
-- 035의 경계(360 · 420 · 530만 원, 공개 가격 조합 합계의 사분위수 기준)는 RETIRED로 남긴다.
--
-- 포함 · 미포함 규칙 (원 단위)
--   BASIC     250만 원 이하             하한 없음, 상한 250만 포함
--   STANDARD  250만 초과 ~ 350만 이하    하한 미포함, 상한 포함
--   PREMIUM   350만 초과 ~ 450만 미만    하한 미포함, 상한 미포함
--   LUXURY    450만 원 이상             하한 450만 포함, 상한 없음
--   경계값은 250만 = BASIC, 350만 = STANDARD, 450만 = LUXURY. 구간 사이에 빈틈이나 겹침이 없다.
--   하한 · 상한이 없는 쪽(NULL)의 포함 여부 값은 계산에 쓰지 않으며 035와 같게 둔다(BASIC 하한 TRUE, LUXURY 상한 FALSE).
--
-- 기본 예산대는 STANDARD 그대로. 경계와 포함 여부는 이 표에서 읽으므로 계산 코드는 바꾸지 않는다.
--
-- 적용 순서: 이미 쓴 정책 버전은 고치지 않는다(계획 · 계산 기록이 035 예산대를 참조한다).
--   1) 기존 ACTIVE(2026-11-active-1)를 RETIRED로 바꾼다. ACTIVE는 하나만 둘 수 있어(부분 UNIQUE) 반드시 먼저 한다.
--   2) 새 버전 2027-01-active-1을 ACTIVE로 추가한다.
--   3) 새 버전의 예산대 4개를 넣는다.
--   두 번 실행해도 된다. 1은 새 버전이 이미 있으면 건너뛰고, 2 · 3은 이미 있으면 넣지 않는다(ON CONFLICT DO NOTHING).
--   한 트랜잭션으로 실행한다: psql -v ON_ERROR_STOP=1 --single-transaction -f sql/040_update_sdm_bands_to_final_design.sql
--
-- 이전 정책으로 저장된 계획: 조회는 저장 당시 예산대 · 예상 비용을 그대로 보여 주고, 조건을 수정하면 같은 코드의 새 예산대로 다시 계산한다.
-- 조합 조회는 계획의 예산대 코드로 ACTIVE 정책의 예산대를 고른다.

UPDATE public.calculation_policies
SET status = 'RETIRED'
WHERE version = '2026-11-active-1'
  AND status = 'ACTIVE'
  AND NOT EXISTS (
      SELECT 1 FROM public.calculation_policies WHERE version = '2027-01-active-1'
  );

INSERT INTO public.calculation_policies (version, status, settings, effective_at)
VALUES (
    '2027-01-active-1',
    'ACTIVE',
    '{
        "defaultSdmBandCode": "STANDARD",
        "sdmBandBoundaries": "DECIDED",
        "notes": ["최종 디자인 기준 스드메 예산대 경계 2027-01 (250 · 350 · 450만 원, 250만 이하 BASIC · 350만 이하 STANDARD · 450만 이상 LUXURY)", "Q-03 범위 금액 반올림 단위 미정"]
    }'::JSONB,
    CURRENT_TIMESTAMP
)
ON CONFLICT (version) DO NOTHING;

INSERT INTO public.sdm_budget_bands (
    policy_id, code, label,
    lower_amount, upper_amount, lower_inclusive, upper_inclusive, sort_order
)
SELECT p.id, b.code, b.label, b.lower_amount, b.upper_amount, b.lower_inclusive, b.upper_inclusive, b.sort_order
FROM public.calculation_policies p
CROSS JOIN (
    VALUES
        ('BASIC', '베이직', NULL::NUMERIC, 2500000::NUMERIC, TRUE, TRUE, 1),
        ('STANDARD', '스탠다드', 2500000, 3500000, FALSE, TRUE, 2),
        ('PREMIUM', '프리미엄', 3500000, 4500000, FALSE, FALSE, 3),
        ('LUXURY', '럭셔리', 4500000, NULL, TRUE, FALSE, 4)
) AS b (code, label, lower_amount, upper_amount, lower_inclusive, upper_inclusive, sort_order)
WHERE p.version = '2027-01-active-1'
ON CONFLICT (policy_id, code) DO NOTHING;
