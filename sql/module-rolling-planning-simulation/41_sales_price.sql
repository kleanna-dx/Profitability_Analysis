-- =====================================================================
-- 41. 판매단가 (PS) — STEP 2 › 판매계획 › 판매단가 · STEP 5 결과 확인(돈의 흐름) 매출액 계산용
--   매출액 = 판매계획 판매량(톤) × 판매단가(원/톤). 단가 없는 줄 = 매출 0 + 경고
--   ※ ddl-auto: none — 수동 실행. seed 데이터 없음. 여러 번 실행해도 안전
-- =====================================================================

USE integration;

CREATE TABLE IF NOT EXISTS rpsim_sales_price (
    PRICE_ID               BIGINT NOT NULL AUTO_INCREMENT COMMENT 'PK',
    YM                     VARCHAR(6) NOT NULL COMMENT '년월 (yyyymm)',
    DIVISION               VARCHAR(20) NOT NULL COMMENT '사업부',
    SALES_TYPE             VARCHAR(100) NOT NULL COMMENT '판매구분 (내수/수출 등)',
    PRODUCT_TYPE           VARCHAR(100) NOT NULL COMMENT '제품유형 (제품/상품 등)',
    GRADE_NAME             VARCHAR(100) NOT NULL COMMENT '판매 지종',
    PRICE_PER_TON          DECIMAL(18,2) NOT NULL COMMENT '판매단가 (원/톤)',
    MEMO                   VARCHAR(500) NULL COMMENT '비고',
    CREATED_BY             VARCHAR(50) NULL COMMENT '등록자 userId',
    CREATED_AT             DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시',
    UPDATED_BY             VARCHAR(50) NULL COMMENT '수정자 userId',
    UPDATED_AT             DATETIME NULL COMMENT '수정일시',
    DELETED_YN             CHAR(1) NOT NULL DEFAULT 'N' COMMENT '삭제 여부 (Y/N, 소프트 삭제)',
    DELETED_BY             VARCHAR(50) NULL COMMENT '삭제자 userId',
    DELETED_AT             DATETIME NULL COMMENT '삭제일시',
    PRIMARY KEY (PRICE_ID),
    UNIQUE KEY UK_SALES_PRICE (YM, DIVISION, SALES_TYPE, PRODUCT_TYPE, GRADE_NAME),
    INDEX IDX_SALES_PRICE_DEL (DELETED_YN)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci
  COMMENT='경영시뮬레이션 – 판매단가 (PS, 판매계획 줄별 원/톤)';
