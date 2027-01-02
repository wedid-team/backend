-- 계약 업체 저장 테스트용 우리 DB 업체(예식장 1곳 · 스드메 유형별 1곳). plan-fixture.sql 다음에 쓰며, 테스트 트랜잭션과 함께 롤백된다.
-- ID는 실데이터 DB(wedid · wedid_full)와 다른 테스트 fixture와 겹치지 않는 범위(9911xx)를 쓴다. 업체 이름은 테스트용 예시다.

INSERT INTO public.source_files (id, dataset, original_filename, sha256) OVERRIDING SYSTEM VALUE VALUES
    (991001, 'contract_vendor_fixture', 'contract_vendor_fixture.xlsx', repeat('c', 64));

INSERT INTO public.source_rows (id, source_file_id, sheet_name, excel_row_number, cells, parse_status) OVERRIDING SYSTEM VALUE VALUES
    (991101, 991001, '계약 업체', 1, '["CV-FIXTURE-H01"]'::jsonb, 'READY'),
    (991102, 991001, '계약 업체', 2, '["CV-FIXTURE-S01"]'::jsonb, 'READY'),
    (991103, 991001, '계약 업체', 3, '["CV-FIXTURE-D01"]'::jsonb, 'READY'),
    (991104, 991001, '계약 업체', 4, '["CV-FIXTURE-M01"]'::jsonb, 'READY');

INSERT INTO public.vendors (id, source_dataset, source_vendor_id, source_row_id, name, category)
OVERRIDING SYSTEM VALUE VALUES
    (991101, 'wedding_venues', 'CV-FIXTURE-H01', 991101, '테스트 웨딩홀', 'WEDDING_HALL'),
    (991102, 'sdm_vendors', 'CV-FIXTURE-S01', 991102, '테스트 스튜디오', 'STUDIO'),
    (991103, 'sdm_vendors', 'CV-FIXTURE-D01', 991103, '테스트 드레스', 'DRESS'),
    (991104, 'sdm_vendors', 'CV-FIXTURE-M01', 991104, '테스트 메이크업', 'MAKEUP');
