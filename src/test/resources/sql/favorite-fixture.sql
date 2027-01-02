-- 관심 업체 테스트용 업체. plan-fixture.sql(회원) 다음에 쓰며, 테스트 트랜잭션과 함께 롤백된다.
-- 예식장 · 스튜디오 · 드레스 · 메이크업 업체 하나씩과 스튜디오 하나를 더 둔다. 가격은 없다.

INSERT INTO public.source_files (id, dataset, original_filename, sha256) OVERRIDING SYSTEM VALUE VALUES
    (990601, 'favorite_fixture', 'favorite_fixture.xlsx', repeat('f', 64));

INSERT INTO public.source_rows (id, source_file_id, sheet_name, excel_row_number, cells, parse_status) OVERRIDING SYSTEM VALUE VALUES
    (990611, 990601, '관심 업체', 1, '["FAV-H01"]'::jsonb, 'READY'),
    (990612, 990601, '관심 업체', 2, '["FAV-S01"]'::jsonb, 'READY'),
    (990613, 990601, '관심 업체', 3, '["FAV-D01"]'::jsonb, 'READY'),
    (990614, 990601, '관심 업체', 4, '["FAV-M01"]'::jsonb, 'READY'),
    (990615, 990601, '관심 업체', 5, '["FAV-S02"]'::jsonb, 'READY');

INSERT INTO public.vendors (id, source_dataset, source_vendor_id, source_row_id, name, category)
OVERRIDING SYSTEM VALUE VALUES
    (990621, 'wedding_venues', 'FAV-H01', 990611, '관심 웨딩홀', 'WEDDING_HALL'),
    (990622, 'sdm_vendors', 'FAV-S01', 990612, '관심 스튜디오', 'STUDIO'),
    (990623, 'sdm_vendors', 'FAV-D01', 990613, '관심 드레스', 'DRESS'),
    (990624, 'sdm_vendors', 'FAV-M01', 990614, '관심 메이크업', 'MAKEUP'),
    (990625, 'sdm_vendors', 'FAV-S02', 990615, '관심 스튜디오 둘', 'STUDIO');
