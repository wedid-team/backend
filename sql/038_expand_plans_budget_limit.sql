-- 예산 최대값을 만 원 단위 9자리(999,999,999만 원)로 늘린다
ALTER TABLE public.plans
    DROP CONSTRAINT ck_plans_budget,
    ADD CONSTRAINT ck_plans_budget
        CHECK (
            budget_amount IS NULL
            OR (
                budget_amount BETWEEN 1000000 AND 9999999990000
                AND MOD(budget_amount, 10000) = 0
            )
        );