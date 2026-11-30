package com.company.module.rollingplanningsimulation.entity;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

/**
 * 기준정보 › 월 전력 기준정보 (공장 공통, 년월 1행) — 「전력비 이동계획」 05.이동계획 시트의 월 입력 칸.
 * 요금 단가 · 최대수요전력 · 지상역률 · 부하별 시간당 사용량 · ESS 충/방전 보증량 · 라미네이팅 · 정산금(DR·복합보일러·삼성보상금) · SPC 지급금(선택)
 * 비어 있는 칸 = 미등록 (0으로 계산 + 경고). UK: YM
 */
@SQLRestriction("DELETED_YN = 'N'")
@Entity @Table(name="rpsim_pw_month_basis") @Getter @NoArgsConstructor(access=AccessLevel.PROTECTED)
public class PwMonthBasis extends BaseAuditEntity {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="BASIS_ID") private Long basisId;
    @Column(name="YM",nullable=false,length=6) private String ym;
    @Column(name="SATURDAYS") private Integer saturdays;
    @Column(name="HOLIDAYS") private Integer holidays;
    @Column(name="BASE_RATE",precision=14,scale=4) private BigDecimal baseRate;
    @Column(name="LIGHT_RATE",precision=14,scale=4) private BigDecimal lightRate;
    @Column(name="MID_RATE",precision=14,scale=4) private BigDecimal midRate;
    @Column(name="PEAK_RATE",precision=14,scale=4) private BigDecimal peakRate;
    @Column(name="CLIMATE_RATE",precision=14,scale=4) private BigDecimal climateRate;
    @Column(name="FUEL_ADJ_RATE",precision=14,scale=4) private BigDecimal fuelAdjRate;
    @Column(name="RATE_INCREASE",precision=14,scale=4) private BigDecimal rateIncrease;
    @Column(name="PEAK_DEMAND_KW",precision=16,scale=4) private BigDecimal peakDemandKw;
    @Column(name="DIFF_RATE",precision=10,scale=6) private BigDecimal diffRate;
    @Column(name="POWER_FACTOR",precision=8,scale=6) private BigDecimal powerFactor;
    @Column(name="LIGHT_HOURLY_KWH",precision=18,scale=6) private BigDecimal lightHourlyKwh;
    @Column(name="MID_HOURLY_KWH",precision=18,scale=6) private BigDecimal midHourlyKwh;
    @Column(name="PEAK_HOURLY_KWH",precision=18,scale=6) private BigDecimal peakHourlyKwh;
    @Column(name="ESS_CHARGE_KWH",precision=18,scale=6) private BigDecimal essChargeKwh;
    @Column(name="ESS_DISCHARGE_KWH",precision=18,scale=6) private BigDecimal essDischargeKwh;
    @Column(name="ESS_PEAK_REDUCTION_YN",nullable=false,length=1) private String essPeakReductionYn;
    @Column(name="LAMINATING_KWH",precision=18,scale=4) private BigDecimal laminatingKwh;
    @Column(name="SPC_MANUAL_KRW",precision=18,scale=2) private BigDecimal spcManualKrw;
    @Column(name="DR_KRW",precision=18,scale=2) private BigDecimal drKrw;
    @Column(name="BOILER_DEDUCT_KRW",precision=18,scale=2) private BigDecimal boilerDeductKrw;
    @Column(name="OTHER_COMP_KRW",precision=18,scale=2) private BigDecimal otherCompKrw;
    @Column(name="MEMO",length=1000) private String memo;

    @Builder
    public PwMonthBasis(String ym, Integer saturdays, Integer holidays, BigDecimal baseRate, BigDecimal lightRate, BigDecimal midRate,
                        BigDecimal peakRate, BigDecimal climateRate, BigDecimal fuelAdjRate, BigDecimal rateIncrease, BigDecimal peakDemandKw,
                        BigDecimal diffRate, BigDecimal powerFactor, BigDecimal lightHourlyKwh, BigDecimal midHourlyKwh, BigDecimal peakHourlyKwh,
                        BigDecimal essChargeKwh, BigDecimal essDischargeKwh, String essPeakReductionYn, BigDecimal laminatingKwh,
                        BigDecimal spcManualKrw, BigDecimal drKrw, BigDecimal boilerDeductKrw, BigDecimal otherCompKrw, String memo) {
        this.ym = ym; this.saturdays = saturdays; this.holidays = holidays; this.baseRate = baseRate; this.lightRate = lightRate;
        this.midRate = midRate; this.peakRate = peakRate; this.climateRate = climateRate; this.fuelAdjRate = fuelAdjRate;
        this.rateIncrease = rateIncrease; this.peakDemandKw = peakDemandKw; this.diffRate = diffRate; this.powerFactor = powerFactor;
        this.lightHourlyKwh = lightHourlyKwh; this.midHourlyKwh = midHourlyKwh; this.peakHourlyKwh = peakHourlyKwh;
        this.essChargeKwh = essChargeKwh; this.essDischargeKwh = essDischargeKwh;
        this.essPeakReductionYn = essPeakReductionYn == null ? "N" : essPeakReductionYn; this.laminatingKwh = laminatingKwh;
        this.spcManualKrw = spcManualKrw; this.drKrw = drKrw; this.boilerDeductKrw = boilerDeductKrw; this.otherCompKrw = otherCompKrw; this.memo = memo;
    }
}
