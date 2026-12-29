-- 스드메 업체 목록 · 상세 · 비교 테스트용. sdm-fixture.sql 다음에 쓰며, 테스트 트랜잭션과 함께 롤백된다.
-- 스드메 업체에는 region_id가 없어 시도 · 시군구로 지역을 나눈다(서울 강남 · 서초 · 송파구 = SEOUL_GANGNAM).
-- 주소 · 전화 · 메모는 테스트용 예시 값이다.

-- 지역 코드: 없을 때만 넣는다(실데이터 DB에는 이미 있다)
INSERT INTO public.regions (id, code, display_name, source_names, sort_order)
SELECT r.id, r.code, r.display_name, r.source_names::jsonb, r.sort_order
FROM (VALUES
    (32011, 'SEOUL_GANGNAM', '서울(강남)', '["서울(강남)", "강남"]', 32011),
    (32012, 'SEOUL_OTHER', '서울(강남외)', '["서울(강남외)"]', 32012),
    (32013, 'GYEONGGI', '경기도', '["경기도"]', 32013)
) AS r (id, code, display_name, source_names, sort_order)
WHERE NOT EXISTS (SELECT 1 FROM public.regions x WHERE x.code = r.code);

-- 이브로제하우스(스튜디오)를 경기로 옮긴다. 일드한남(스튜디오)은 원래 용산구라 서울(강남외)
UPDATE public.vendors
SET sido_raw = '경기', sigungu_raw = '성남시 분당구', dong_raw = NULL, address = '경기 성남시 분당구 테스트로 5'
WHERE id = 990005;

-- 상세에서 볼 연락처 · 메모 (르안)
UPDATE public.vendors SET phone = '02-0000-0001', notes = '테스트 메모' WHERE id = 990001;

INSERT INTO public.source_rows (id, source_file_id, sheet_name, excel_row_number, cells, parse_status) OVERRIDING SYSTEM VALUE VALUES
    (990191, 990001, '스드메 업체', 9001, '["FIXTURE-NP01"]'::jsonb, 'READY'),
    (990192, 990001, '스드메 업체', 9002, '["FIXTURE-NP02"]'::jsonb, 'READY'),
    (990193, 990001, '스드메 업체', 9003, '["FIXTURE-NP03"]'::jsonb, 'READY'),
    (990194, 990001, '스드메 업체', 9004, '["FIXTURE-NP04"]'::jsonb, 'READY'),
    (990195, 990001, '스드메 업체', 9005, '["FIXTURE-H01"]'::jsonb, 'READY'),
    (990196, 990002, '스드메 가격', 9001, '["FIXTURE-NP01-P1"]'::jsonb, 'READY');

-- 대표 구성 공개 가격이 없는 업체 4곳과 예식장 1곳
INSERT INTO public.vendors (id, source_dataset, source_vendor_id, source_row_id, name, category, sido_raw, sigungu_raw,
                            address, source_agency_count, source_price_row_count)
OVERRIDING SYSTEM VALUE VALUES
    -- 서울(강남) 서초구. 리허설 가격만 있어 단품가가 없다
    (990091, 'sdm_vendors', 'FIXTURE-NP01', 990191, '가람스냅', 'STUDIO', '서울', '서초구', '서울 서초구 테스트로 1', 1, 1),
    -- 지역을 알 수 없다
    (990092, 'sdm_vendors', 'FIXTURE-NP02', 990192, '나비사진관', 'STUDIO', NULL, NULL, NULL, NULL, 0),
    -- 경기
    (990093, 'sdm_vendors', 'FIXTURE-NP03', 990193, '다온스튜디오', 'STUDIO', '경기', '수원시 영통구', '경기 수원시 영통구 테스트로 3', 0, 0),
    -- 서울(강남) 드레스
    (990094, 'sdm_vendors', 'FIXTURE-NP04', 990194, '가나드레스', 'DRESS', '서울', '강남구', '서울 강남구 테스트로 4', 0, 0),
    -- 예식장: 스드메 업체 API에서는 404
    (990095, 'wedding_venues', 'FIXTURE-H01', 990195, '테스트웨딩홀', 'WEDDING_HALL', '서울', '강남구', '서울 강남구 테스트로 9', NULL, NULL);

INSERT INTO public.products (id, product_kind, source_dataset, source_product_key, source_row_id, vendor_id, name, category,
                             product_type_raw, product_type_standard, composition_raw, staff_grade_raw)
OVERRIDING SYSTEM VALUE VALUES
    (992091, 'SDM_BASE', 'sdm_prices', 'FIXTURE-NP01-P1', 990196, 990091, '가람스냅', 'STUDIO', '리허설', '리허설', NULL, NULL);

INSERT INTO public.price_records (id, source_dataset, source_price_id, source_row_id, product_id, agency_id, price_type, vat_status,
                                  source_url, source_detail_raw, file_reference_raw, collected_at, conditions_raw)
OVERRIDING SYSTEM VALUE
SELECT 993091, 'sdm_prices', 'FIXTURE-NP01-P1', 990196, 992091, a.id, 'PLANNER', 'INCLUDED',
       'https://www.price.go.kr/', NULL, NULL, '2026-10-11'::date, NULL
FROM public.agencies a WHERE a.source_name = '더리본';

INSERT INTO public.product_price_details (price_record_id, amount_min, amount_max) VALUES
    (993091, 1000000, 1200000);
