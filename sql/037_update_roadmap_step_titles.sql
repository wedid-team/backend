-- 로드맵 단계 제목을 최종 디자인에 맞춘다
UPDATE public.roadmap_step_templates AS t
SET title = v.title
FROM (
    VALUES
        ('BUDGET_AGREEMENT', '예산 일정 합의 · 상견례'),
        ('SHOOTING_TRAVEL', '촬영 · 신혼여행 예약'),
        ('INVITATIONS_GUESTS', '청첩장 전달')
) AS v (code, title)
WHERE t.code = v.code;