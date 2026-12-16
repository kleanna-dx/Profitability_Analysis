-- =====================================================================
-- 44_hl_ad_expense.sql
-- HL 장려금·마케팅비 — 광고판촉비 파일('종합_거래처별')을 그대로 올려 고른 년월만 저장
--   화면이 머리글(팀·채널·거래처·구분 / YYYY년 › N월 › 예상·실적 / 리테일1·리테일2)과
--   행 이름(총매출+·장려금+·비용+·세부항목)으로 읽음 — 셀 주소 안 씀
--   금액 = 원 (파일 백만원 × 1,000,000)
--   CATEGORY = 장려금 / 비용 / 브랜드(사업부 공통 — 거래처 없음, STEP5 마케팅비에 합침)
--   리테일1·2팀 공동 운영 거래처: 팀 칸 비율로 배분 (RETAIL1_RATIO · RETAIL1_AMT · RETAIL2_AMT)
--
-- 확인 알림 (있으면 [이대로 저장]을 눌러야 저장, 넘긴 알림은 rpsim_hl_ad_expense_upload.ALERTS 에 기록)
--   A 팀 칸 합 ≠ 금액        → 금액 유지, 팀 칸 비율로 배분
--   B 팀 칸 비어 있음        → 팀 미배분
--   C 세부 합 ≠ 합계 줄      → 세부 합으로 저장
--   F 거래처 칸 ≠ 묶음 이름  → 묶음 이름으로 저장
--
-- ※ 이전 장려금·마케팅비 테이블 rpsim_hl_customer_expense 는 더 이상 쓰지 않음 (삭제하지 않고 남겨 둠)
-- ※ ddl-auto: none — 수동 실행. seed 데이터 없음
-- =====================================================================

USE integration;

CREATE TABLE IF NOT EXISTS rpsim_hl_ad_expense (
    EXPENSE_ID      BIGINT NOT NULL AUTO_INCREMENT COMMENT 'PK',
    YM              VARCHAR(6) NOT NULL COMMENT '년월 (YYYYMM)',
    ROW_NO          INT NULL COMMENT '원본 파일 행 번호',
    SALES_TEAM      VARCHAR(100) NULL COMMENT '팀 (파일 그대로, 예: 리테일1,2팀)',
    CHANNEL         VARCHAR(100) NULL COMMENT '채널',
    CUSTOMER        VARCHAR(200) NULL COMMENT '거래처 (묶음 이름 · 채널 공통이면 (채널 공통) · 브랜드는 NULL)',
    CATEGORY        VARCHAR(20) NOT NULL COMMENT '장려금 / 비용 / 브랜드',
    MID_CLASS       VARCHAR(100) NULL COMMENT '중분류 (예: 계약수수료)',
    SMALL_CLASS     VARCHAR(100) NULL COMMENT '소분류 (예: 물류비)',
    ITEM_NAME       VARCHAR(200) NOT NULL COMMENT '세부항목',
    AMOUNT          DECIMAL(18,0) NOT NULL COMMENT '금액 (원)',
    RETAIL1_RATIO   DECIMAL(9,6) NULL COMMENT '리테일1팀 비율 (공동 운영 거래처)',
    RETAIL1_AMT     DECIMAL(18,0) NULL COMMENT '리테일1팀 금액 (원)',
    RETAIL2_AMT     DECIMAL(18,0) NULL COMMENT '리테일2팀 금액 (원, 금액 − 리테일1)',
    TEAM_SPLIT      VARCHAR(20) NULL COMMENT 'NULL = 한 팀 / SPLIT = 배분 / UNASSIGNED = 팀 칸 비어 미배분',
    NO_DETAIL       CHAR(1) NOT NULL DEFAULT 'N' COMMENT 'Y = 세부항목 없이 합계 줄만 있는 거래처',
    CREATED_BY      VARCHAR(50) NULL COMMENT '등록자 userId',
    CREATED_AT      DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시',
    UPDATED_BY      VARCHAR(50) NULL COMMENT '수정자 userId',
    UPDATED_AT      DATETIME NULL COMMENT '수정일시',
    DELETED_YN      CHAR(1) NOT NULL DEFAULT 'N' COMMENT '삭제 여부 (Y/N, 소프트 삭제)',
    DELETED_BY      VARCHAR(50) NULL COMMENT '삭제자 userId',
    DELETED_AT      DATETIME NULL COMMENT '삭제일시',
    PRIMARY KEY (EXPENSE_ID),
    INDEX IDX_HL_AD_EXPENSE_YM (YM, DELETED_YN),
    INDEX IDX_HL_AD_EXPENSE_CUST (YM, CUSTOMER)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci
  COMMENT='경영시뮬레이션 – HL 장려금·마케팅비 (광고판촉비 파일, 년월 단위 교체)';

CREATE TABLE IF NOT EXISTS rpsim_hl_ad_expense_upload (
    UPLOAD_ID       BIGINT NOT NULL AUTO_INCREMENT COMMENT 'PK',
    YM              VARCHAR(6) NOT NULL COMMENT '년월 (YYYYMM)',
    FILE_NAME       VARCHAR(300) NULL COMMENT '올린 파일 이름',
    VALUE_KIND      VARCHAR(20) NULL COMMENT '읽은 열 (예상 / 실적)',
    ROW_COUNT       INT NOT NULL COMMENT '저장 줄 수',
    INCENTIVE_AMT   DECIMAL(18,0) NOT NULL COMMENT '장려금 합계 (원)',
    COST_AMT        DECIMAL(18,0) NOT NULL COMMENT '비용 합계 (원)',
    BRAND_AMT       DECIMAL(18,0) NOT NULL COMMENT '브랜드 (사업부 공통, 원)',
    ALERT_COUNT     INT NOT NULL DEFAULT 0 COMMENT '넘긴 확인 알림 수',
    ALERTS          TEXT NULL COMMENT '넘긴 확인 알림 내용 ([A] … → 금액 유지, 팀 칸 비율로 배분)',
    CREATED_BY      VARCHAR(50) NULL COMMENT '등록자 userId',
    CREATED_AT      DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시',
    UPDATED_BY      VARCHAR(50) NULL COMMENT '수정자 userId',
    UPDATED_AT      DATETIME NULL COMMENT '수정일시',
    DELETED_YN      CHAR(1) NOT NULL DEFAULT 'N' COMMENT '삭제 여부 (Y/N, 소프트 삭제)',
    DELETED_BY      VARCHAR(50) NULL COMMENT '삭제자 userId',
    DELETED_AT      DATETIME NULL COMMENT '삭제일시',
    PRIMARY KEY (UPLOAD_ID),
    INDEX IDX_HL_AD_EXPENSE_UPLOAD_YM (YM)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci
  COMMENT='경영시뮬레이션 – HL 장려금·마케팅비 업로드 이력';
