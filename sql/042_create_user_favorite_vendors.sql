-- 회원별 관심 업체(하트)
-- 계획이 아니라 회원에 붙는다. 짝꿍과 공유하지 않고, 계획이 없어도 저장할 수 있다.
-- 계획 삭제 · 교체(REPLACED)와 짝꿍 연결 해제는 이 표를 건드리지 않으므로 관심 업체는 그대로 남는다.
-- 예식장 · 스튜디오 · 드레스 · 메이크업 업체만 저장하며, 유형은 서버가 vendors.category로 확인한다.
-- 같은 업체를 다시 저장하면 아무것도 바꾸지 않는다(INSERT ... ON CONFLICT DO NOTHING). created_at은 처음 저장한 시각이다.
CREATE TABLE public.user_favorite_vendors (
    user_id UUID NOT NULL,
    vendor_id BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_user_favorite_vendors
        PRIMARY KEY (user_id, vendor_id),

    CONSTRAINT fk_user_favorite_vendors_user
        FOREIGN KEY (user_id)
        REFERENCES public.users (id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_user_favorite_vendors_vendor
        FOREIGN KEY (vendor_id)
        REFERENCES public.vendors (id)
        ON DELETE RESTRICT
);

CREATE INDEX idx_user_favorite_vendors_vendor_id
    ON public.user_favorite_vendors (vendor_id);
