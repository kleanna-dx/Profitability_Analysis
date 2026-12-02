-- =====================================================================
-- 42_hl_sales_plan_new_form.sql
-- HL 판매계획 양식 변경 — 거래처코드·거래처명·BOX 수량·BOX당 단가 →
--   년월 · 팀 · 사업장 · 고객7(이름) · 카테고리구분 · 자재코드 · 자재명 · 판매수량(BAG) · 총매출판가(BAG당) · 장려금%
--   총매출 = BAG 수량 × 총매출판가 / 장려금액 = 총매출 × 장려금% ÷ 100 / 순매출 = 총매출 − 장려금액 (서버 계산)
--   ※ 판매 장려금(장려금%)은 STEP2 장려금·마케팅비(판매 무관, rpsim_hl_customer_expense)와 별개
-- 기존 HL 판매계획은 새 양식으로 다시 올리기로 함 (2026-12-02 요청) → 테이블을 새로 만듦
--   기존 행을 보관하려면 실행 전에 백업: CREATE TABLE rpsim_hl_sales_plan_bak_20261202 AS SELECT * FROM rpsim_hl_sales_plan;
-- ※ ddl-auto: none — 수동 실행. seed 데이터 없음
-- =====================================================================

USE integration;

DROP TABLE IF EXISTS rpsim_hl_sales_plan;

CREATE TABLE rpsim_hl_sales_plan (
    PLAN_ID                BIGINT NOT NULL AUTO_INCREMENT COMMENT 'PK',
    YM                     VARCHAR(6) NOT NULL COMMENT '년월 (YYYYMM)',
    SALES_TEAM             VARCHAR(100) NOT NULL COMMENT '팀 (영업팀)',
    SITE                   VARCHAR(100) NOT NULL COMMENT '사업장',
    CUSTOMER7              VARCHAR(200) NOT NULL COMMENT '고객7 (이름)',
    CATEGORY               VARCHAR(100) NULL COMMENT '카테고리구분',
    MATERIAL_CODE          VARCHAR(50) NOT NULL COMMENT '자재코드',
    MATERIAL_NAME          VARCHAR(200) NULL COMMENT '자재명 (적은 그대로 — 환산은 자재코드로 HL 자재 마스터 사용)',
    BAG_QTY                DECIMAL(14,2) NOT NULL COMMENT '판매수량 (BAG)',
    BAG_PRICE              DECIMAL(14,2) NOT NULL COMMENT '총매출판가 (원/BAG)',
    INCENTIVE_PCT          DECIMAL(7,4) NOT NULL DEFAULT 0 COMMENT '장려금% (0~100, 5% = 5)',
    GROSS_SALES            DECIMAL(18,2) NOT NULL COMMENT '총매출 (원, BAG 수량 × 총매출판가 — 서버 계산)',
    INCENTIVE_AMT          DECIMAL(18,2) NOT NULL COMMENT '판매 장려금 (원, 총매출 × 장려금% — 서버 계산)',
    NET_SALES              DECIMAL(18,2) NOT NULL COMMENT '순매출 (원, 총매출 − 판매 장려금 — 서버 계산)',
    VAR_COST               DECIMAL(16,4) NULL COMMENT '변동비 원가 (원/BAG, NULL = 미입력 → 0으로 계산 + 경고)',
    GP_AMT                 DECIMAL(18,2) NOT NULL DEFAULT 0 COMMENT 'GP총액 (원, (순매출판가 − 변동비 원가/BAG) × 판매수량 — 서버 계산)',
    CREATED_BY             VARCHAR(50) NULL COMMENT '등록자 userId',
    CREATED_AT             DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시',
    UPDATED_BY             VARCHAR(50) NULL COMMENT '수정자 userId',
    UPDATED_AT             DATETIME NULL COMMENT '수정일시',
    DELETED_YN             CHAR(1) NOT NULL DEFAULT 'N' COMMENT '삭제 여부 (Y/N, 소프트 삭제)',
    DELETED_BY             VARCHAR(50) NULL COMMENT '삭제자 userId',
    DELETED_AT             DATETIME NULL COMMENT '삭제일시',
    PRIMARY KEY (PLAN_ID),
    UNIQUE KEY UK_HL_SALES_PLAN (YM, SALES_TEAM, SITE, CUSTOMER7, MATERIAL_CODE),
    INDEX IDX_HL_SALES_PLAN_YM (YM, SALES_TEAM),
    INDEX IDX_HL_SALES_PLAN_DEL (DELETED_YN)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci
  COMMENT='경영시뮬레이션 – HL 판매계획 (SKU별, BAG 기준·장려금%)';
