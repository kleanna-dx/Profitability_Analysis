-- =====================================================================
-- 43_hl_sales_plan_gp.sql
-- HL 판매계획에 변동비 원가/BAG · GP총액 추가 (기존 엑셀 산식과 같게)
--   장려금(액)/BAG   = 총매출판가 × 장려금%
--   순매출판가       = 총매출판가 − 장려금/BAG
--   GP(상품수익)/BAG = 순매출판가 − 변동비 원가/BAG
--   순매출총액       = 순매출판가 × 판매수량
--   GP총액           = GP/BAG × 판매수량        ← GP_AMT (서버 계산 · 저장)
--   GP율             = GP/BAG ÷ 순매출판가      (화면 계산)
--   장려금액         = 판매수량 × 총매출판가 × 장려금%
-- 변동비 원가 미입력(NULL)은 0으로 계산하고 화면·업로드 결과에 경고 (가짜 값 넣지 않음)
--
-- ※ 42번을 이미 실행한 DB용. 42번을 아직 안 돌렸다면 42번만 실행해도 됩니다
--   (42번에 같은 컬럼이 들어 있음 · 이 파일은 IF NOT EXISTS 라 같이 돌려도 오류 없음)
-- ※ ddl-auto: none — 수동 실행. seed 데이터 없음
-- =====================================================================

USE integration;

ALTER TABLE rpsim_hl_sales_plan
    ADD COLUMN IF NOT EXISTS VAR_COST DECIMAL(16,4) NULL
        COMMENT '변동비 원가 (원/BAG, NULL = 미입력 → 0으로 계산 + 경고)' AFTER NET_SALES,
    ADD COLUMN IF NOT EXISTS GP_AMT DECIMAL(18,2) NOT NULL DEFAULT 0
        COMMENT 'GP총액 (원, (순매출판가 − 변동비 원가/BAG) × 판매수량 — 서버 계산)' AFTER VAR_COST;

-- 이미 올라가 있던 행: 변동비 원가 미입력 = 0 → GP총액 = 순매출
UPDATE rpsim_hl_sales_plan SET GP_AMT = NET_SALES WHERE VAR_COST IS NULL AND GP_AMT = 0;
