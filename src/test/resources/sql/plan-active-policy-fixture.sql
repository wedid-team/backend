-- 예산대 경계가 확정된 뒤의 동작을 확인하기 위한 테스트 전용 ACTIVE 정책.
-- 경계와 포함 여부는 최종 디자인(sql/040)과 같다: 250만 이하 BASIC · 350만 이하 STANDARD · 450만 미만 PREMIUM · 450만 이상 LUXURY.
-- 마이그레이션 정책이 나중에 또 바뀌어도 이 파일을 쓰는 테스트의 기대값이 흔들리지 않도록 테스트 전용 버전으로 따로 둔다.

-- ACTIVE는 하나만 둘 수 있어(부분 UNIQUE) 로컬 DB의 ACTIVE 정책(sql/035 · 040)은 이 트랜잭션 안에서만 물러난다.
UPDATE public.calculation_policies SET status = 'RETIRED' WHERE status = 'ACTIVE';

INSERT INTO public.calculation_policies (version, status, settings)
VALUES ('plan-test-active', 'ACTIVE', '{"defaultSdmBandCode": "STANDARD"}');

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
WHERE p.version = 'plan-test-active';
