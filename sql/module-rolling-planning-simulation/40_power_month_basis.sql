-- =====================================================================
-- 40. 전력비 엑셀 방식 (「전력비 이동계획」 05.이동계획) 전환
--   1) rpsim_pw_month_basis 생성 — 월 전력 기준정보 (공장 공통, 년월 1행)
--   2) rpsim_pw_line_kw.PROD_UNIT 추가 — 전력비 원단위 단위 (TON/EA)
--   ※ ddl-auto: none — 수동 실행. seed 데이터 없음.
-- =====================================================================

-- 1) 월 전력 기준정보
CREATE TABLE IF NOT EXISTS rpsim_pw_month_basis (
    BASIS_ID               BIGINT NOT NULL AUTO_INCREMENT COMMENT 'PK',
    YM                     VARCHAR(6) NOT NULL COMMENT '년월 (yyyymm)',
    SATURDAYS              INT NULL COMMENT '토요일 일수',
    HOLIDAYS               INT NULL COMMENT '휴일(일요일·공휴일) 일수',
    BASE_RATE              DECIMAL(14,4) NULL COMMENT '기본요금 단가 (원/kW)',
    LIGHT_RATE             DECIMAL(14,4) NULL COMMENT '경부하 요금 단가 (원/kWh)',
    MID_RATE               DECIMAL(14,4) NULL COMMENT '중간부하 요금 단가 (원/kWh)',
    PEAK_RATE              DECIMAL(14,4) NULL COMMENT '최대부하 요금 단가 (원/kWh)',
    CLIMATE_RATE           DECIMAL(14,4) NULL COMMENT '기후환경요금 단가 (원/kWh)',
    FUEL_ADJ_RATE          DECIMAL(14,4) NULL COMMENT '연료비조정 단가 (원/kWh)',
    RATE_INCREASE          DECIMAL(14,4) NULL COMMENT '요금 인상 예상 (원/kWh)',
    PEAK_DEMAND_KW         DECIMAL(16,4) NULL COMMENT '최대수요전력 (kW)',
    DIFF_RATE              DECIMAL(10,6) NULL COMMENT '차등적용률',
    POWER_FACTOR           DECIMAL(8,6) NULL COMMENT '지상역률 (0~1)',
    LIGHT_HOURLY_KWH       DECIMAL(18,6) NULL COMMENT '경부하 시간당 사용량 (kWh)',
    MID_HOURLY_KWH         DECIMAL(18,6) NULL COMMENT '중간부하 시간당 사용량 (kWh)',
    PEAK_HOURLY_KWH        DECIMAL(18,6) NULL COMMENT '최대부하 시간당 사용량 (kWh)',
    ESS_CHARGE_KWH         DECIMAL(18,6) NULL COMMENT 'ESS 충전 보증량 (kWh/일)',
    ESS_DISCHARGE_KWH      DECIMAL(18,6) NULL COMMENT 'ESS 방전 보증량 (kWh/일)',
    ESS_PEAK_REDUCTION_YN  CHAR(1) NOT NULL DEFAULT 'N' COMMENT 'ESS 최대수요전력 감축 적용 (Y/N)',
    LAMINATING_KWH         DECIMAL(18,4) NULL COMMENT '라미네이팅 전력사용량 (kWh)',
    SPC_MANUAL_KRW         DECIMAL(18,2) NULL COMMENT 'SPC 지급금 직접 입력 (원, 비우면 ESS 절감액 × 96%)',
    DR_KRW                 DECIMAL(18,2) NULL COMMENT 'DR 정산금 (원)',
    BOILER_DEDUCT_KRW      DECIMAL(18,2) NULL COMMENT '복합보일러 차감비 (원)',
    OTHER_COMP_KRW         DECIMAL(18,2) NULL COMMENT '삼성보상금 등 기타 (원)',
    MEMO                   VARCHAR(1000) NULL COMMENT '비고',
    CREATED_BY             VARCHAR(50) NULL COMMENT '등록자 userId',
    CREATED_AT             DATETIME NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시',
    UPDATED_BY             VARCHAR(50) NULL COMMENT '수정자 userId',
    UPDATED_AT             DATETIME NULL COMMENT '수정일시',
    DELETED_YN             CHAR(1) NOT NULL DEFAULT 'N' COMMENT '삭제 여부 (Y/N, 소프트 삭제)',
    DELETED_BY             VARCHAR(50) NULL COMMENT '삭제자 userId',
    DELETED_AT             DATETIME NULL COMMENT '삭제일시',
    PRIMARY KEY (BASIS_ID),
    UNIQUE KEY UK_PW_MONTH_BASIS (YM),
    INDEX IDX_PW_MONTH_BASIS_DEL (DELETED_YN)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci
  COMMENT='경영시뮬레이션 – 월 전력 기준정보 (공장 공통, 엑셀 방식 전력비)';

-- 2) 호기별 전력 kW — 생산량 단위 (원단위 계산용: TON = 천원/ton, EA = 원/EA)
ALTER TABLE rpsim_pw_line_kw
    ADD COLUMN IF NOT EXISTS PROD_UNIT VARCHAR(10) NULL COMMENT '생산량 단위 (TON/EA) — 전력비 원단위용' AFTER IDLE_KW;
