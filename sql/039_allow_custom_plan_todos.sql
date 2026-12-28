-- 회원이 단계에 할 일을 직접 추가할 수 있게 한다
--
-- 직접 추가한 할 일은 기본 할 일 템플릿이 없어 todo_template_id가 NULL이다.
-- uq_plan_todos_step_template(plan_step_id, todo_template_id)는 NULL끼리 겹치지 않는 것으로 보므로
-- 한 단계에 직접 추가한 할 일을 여러 개 둘 수 있고, 기본 할 일의 중복 방지는 그대로다.
-- created_at은 직접 추가한 할 일을 추가한 순서대로 보여주는 데 쓴다. 기존 행은 적용 시각으로 채워진다.
ALTER TABLE public.plan_todos
    ALTER COLUMN todo_template_id DROP NOT NULL,
    ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
