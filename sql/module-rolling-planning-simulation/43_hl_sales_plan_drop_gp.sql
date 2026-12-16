-- =====================================================================
-- 43_hl_sales_plan_drop_gp.sql
-- HL 판매계획에서 변동비 원가/BAG · GP총액 컬럼 제거 (2026-12-16 요청 — 판매계획 양식에서 필요 없음)
--
-- ※ 이전 버전 42번(VAR_COST·GP_AMT 포함) 또는 이전 43번(43_hl_sales_plan_gp.sql)을 이미 실행한 DB만 해당
--   지금 42번만 실행했다면 이 파일은 안 돌려도 됩니다 (IF EXISTS 라 돌려도 오류 없음)
-- ※ 컬럼이 남아 있어도 서버는 정상 동작합니다 (서버가 읽지 않음) — 정리용
-- ※ ddl-auto: none — 수동 실행. seed 데이터 없음
-- =====================================================================

USE integration;

ALTER TABLE rpsim_hl_sales_plan
    DROP COLUMN IF EXISTS GP_AMT,
    DROP COLUMN IF EXISTS VAR_COST;
