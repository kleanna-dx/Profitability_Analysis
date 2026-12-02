package com.company.module.rollingplanningsimulation.entity;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * HL 판매계획 (SKU별) — 년월 × 팀 × 사업장 × 고객7(이름) × 자재코드 = 판매수량(BAG) · 총매출판가(BAG당) · 장려금%
 * <pre>
 * 총매출   = 판매수량(BAG) × 총매출판가          (서버 계산)
 * 장려금액 = 총매출 × 장려금% ÷ 100             (판매에 붙는 장려금 — STEP2 장려금·마케팅비(판매 무관)와 별개)
 * 순매출   = 총매출 − 장려금액
 *
 * 기존 엑셀 산식 그대로 (AD=판매수량, AE=총매출판가, AF=장려금%, W=변동비 원가/BAG)
 *   장려금(액)/BAG   = AE × AF
 *   순매출판가       = AE − 장려금/BAG
 *   변동비 원가/BAG  = W  (입력 — 비어 있으면 0으로 계산하고 경고)
 *   GP(상품수익)/BAG = 순매출판가 − 변동비 원가/BAG
 *   순매출총액       = 순매출판가 × AD   (= 총매출 − 장려금액)
 *   GP총액           = GP/BAG × AD
 *   GP율             = GP/BAG ÷ 순매출판가
 *   장려금액         = AD × AE × AF
 * 단가(BAG당) 값은 반올림하지 않고 총액에서만 원 단위 소수 2자리로 맞춤 — 엑셀과 같은 결과
 * </pre>
 */
@SQLRestriction("DELETED_YN = 'N'")
@Entity @Table(name="rpsim_hl_sales_plan") @Getter @NoArgsConstructor(access=AccessLevel.PROTECTED)
public class HlSalesPlan extends BaseAuditEntity {
    static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="PLAN_ID") private Long planId;
    @Column(name="YM",nullable=false,length=6) private String ym;
    @Column(name="SALES_TEAM",nullable=false,length=100) private String salesTeam;
    @Column(name="SITE",nullable=false,length=100) private String site;
    @Column(name="CUSTOMER7",nullable=false,length=200) private String customer7;
    @Column(name="CATEGORY",length=100) private String category;
    @Column(name="MATERIAL_CODE",nullable=false,length=50) private String materialCode;
    @Column(name="MATERIAL_NAME",length=200) private String materialName;
    @Column(name="BAG_QTY",nullable=false,precision=14,scale=2) private BigDecimal bagQty;
    @Column(name="BAG_PRICE",nullable=false,precision=14,scale=2) private BigDecimal bagPrice;
    @Column(name="INCENTIVE_PCT",nullable=false,precision=7,scale=4) private BigDecimal incentivePct;
    @Column(name="GROSS_SALES",nullable=false,precision=18,scale=2) private BigDecimal grossSales;
    @Column(name="INCENTIVE_AMT",nullable=false,precision=18,scale=2) private BigDecimal incentiveAmt;
    @Column(name="NET_SALES",nullable=false,precision=18,scale=2) private BigDecimal netSales;
    /** 변동비 원가 (원/BAG) — null = 미입력 (0으로 계산 + 경고) */
    @Column(name="VAR_COST",precision=16,scale=4) private BigDecimal varCost;
    @Column(name="GP_AMT",nullable=false,precision=18,scale=2) private BigDecimal gpAmt;

    @Builder
    public HlSalesPlan(String ym, String salesTeam, String site, String customer7, String category, String materialCode,
                       String materialName, BigDecimal bagQty, BigDecimal bagPrice, BigDecimal incentivePct, BigDecimal varCost) {
        this.ym = ym; this.salesTeam = salesTeam; this.site = site; this.customer7 = customer7; this.materialCode = materialCode;
        change(category, materialName, bagQty, bagPrice, incentivePct, varCost);
    }

    /** 키(년월·팀·사업장·고객7·자재코드)를 뺀 값만 바꿈. 총매출·장려금액·순매출·GP총액은 다시 계산 */
    public void change(String category, String materialName, BigDecimal bagQty, BigDecimal bagPrice, BigDecimal incentivePct, BigDecimal varCost) {
        this.category = category; this.materialName = materialName;
        this.bagQty = bagQty == null ? BigDecimal.ZERO : bagQty;
        this.bagPrice = bagPrice == null ? BigDecimal.ZERO : bagPrice;
        this.incentivePct = incentivePct == null ? BigDecimal.ZERO : incentivePct;
        this.grossSales = gross(this.bagQty, this.bagPrice);
        this.incentiveAmt = incentive(this.grossSales, this.incentivePct);
        this.netSales = this.grossSales.subtract(this.incentiveAmt);
        this.varCost = varCost;
        this.gpAmt = getGpPerBag().multiply(this.bagQty).setScale(2, RoundingMode.HALF_UP);
    }

    // ── BAG당 값 (계산값 — 저장하지 않음, 화면 응답에 같이 나감) ──
    /** 장려금(액)/BAG = 총매출판가 × 장려금% */
    public BigDecimal getIncentivePerBag() { return nz(bagPrice).multiply(nz(incentivePct)).divide(HUNDRED, 8, RoundingMode.HALF_UP); }
    /** 순매출판가 = 총매출판가 − 장려금/BAG */
    public BigDecimal getNetPrice() { return nz(bagPrice).subtract(getIncentivePerBag()); }
    /** GP(상품수익)/BAG = 순매출판가 − 변동비 원가/BAG (미입력 = 0) */
    public BigDecimal getGpPerBag() { return getNetPrice().subtract(nz(varCost)); }
    /** GP율 (%) = GP/BAG ÷ 순매출판가 × 100. 순매출판가 0이면 null (엑셀 IFERROR → 빈칸) */
    public BigDecimal getGpRate() {
        BigDecimal np = getNetPrice();
        return np.signum() == 0 ? null : getGpPerBag().multiply(HUNDRED).divide(np, 4, RoundingMode.HALF_UP);
    }
    /** 변동비 원가 미입력 여부 */
    public boolean isVarCostMissing() { return varCost == null; }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    public static BigDecimal gross(BigDecimal qty, BigDecimal price) {
        if (qty == null || price == null) return BigDecimal.ZERO;
        return qty.multiply(price).setScale(2, RoundingMode.HALF_UP);
    }

    /** 장려금액 = 총매출 × 장려금% ÷ 100 */
    public static BigDecimal incentive(BigDecimal gross, BigDecimal pct) {
        if (gross == null || pct == null) return BigDecimal.ZERO;
        return gross.multiply(pct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }
}
