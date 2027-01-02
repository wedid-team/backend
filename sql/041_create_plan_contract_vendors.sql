-- 로드맵 단계별 계약 업체
-- 예식장 단계(cost_kind VENUE)는 VENUE, 스드메 단계(cost_kind SDM)는 STUDIO · DRESS · MAKEUP 칸을 쓴다.
-- 단계와 칸의 짝은 서버가 확인한다. 한 단계에 칸마다 업체는 하나만 둔다.
-- vendor_id는 우리 DB 업체를 고른 경우에만 있고, 그때 name은 vendors.name을 복사해 둔다.
-- 금액은 원 단위이며 plan_steps.actual_amount와 같은 한도(1만 원 이상, 999,999,999만 원까지)를 쓴다.
-- 업체 금액을 바꾸면 서버가 그 단계의 actual_amount를 업체 금액 합계로 다시 맞춘다.
-- 계획 삭제 · 교체(REPLACED)와 짝꿍 연결 해제는 행을 지우지 않으므로 계약 업체도 그대로 남는다.
CREATE TABLE public.plan_contract_vendors (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    plan_step_id UUID NOT NULL,
    slot TEXT NOT NULL,
    vendor_id BIGINT,
    name TEXT NOT NULL,
    amount NUMERIC(18, 0),
    link TEXT,
    updated_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_plan_contract_vendors_step_slot
        UNIQUE (plan_step_id, slot),

    CONSTRAINT fk_plan_contract_vendors_plan_step
        FOREIGN KEY (plan_step_id)
        REFERENCES public.plan_steps (id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_plan_contract_vendors_vendor
        FOREIGN KEY (vendor_id)
        REFERENCES public.vendors (id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_plan_contract_vendors_updated_by
        FOREIGN KEY (updated_by)
        REFERENCES public.users (id)
        ON DELETE RESTRICT,

    CONSTRAINT ck_plan_contract_vendors_slot
        CHECK (slot IN ('VENUE', 'STUDIO', 'DRESS', 'MAKEUP')),

    CONSTRAINT ck_plan_contract_vendors_name
        CHECK (char_length(name) BETWEEN 1 AND 50),

    CONSTRAINT ck_plan_contract_vendors_amount
        CHECK (amount IS NULL OR amount BETWEEN 10000 AND 9999999990000),

    CONSTRAINT ck_plan_contract_vendors_link
        CHECK (link IS NULL OR char_length(link) <= 500)
);

CREATE INDEX idx_plan_contract_vendors_vendor_id
    ON public.plan_contract_vendors (vendor_id);

CREATE INDEX idx_plan_contract_vendors_updated_by
    ON public.plan_contract_vendors (updated_by);
