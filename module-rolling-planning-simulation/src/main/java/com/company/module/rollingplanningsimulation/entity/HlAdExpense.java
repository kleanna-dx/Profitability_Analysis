package com.company.module.rollingplanningsimulation.entity;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * HL 장려금·마케팅비 — 광고판촉비 파일('종합_거래처별')을 그대로 올려 고른 년월만 저장. 금액 = 원 (파일 백만원 × 1,000,000)
 * <ul>
 *   <li>CATEGORY: 장려금 / 비용 (거래처 묶음 아래 세부항목) / 브랜드 (사업부 공통 — 거래처 없음, STEP5 마케팅비에 합침)</li>
 *   <li>리테일1·2팀 공동 운영 거래처: RETAIL1_RATIO = 그 줄 리테일1 ÷ (리테일1 + 리테일2), 금액을 비율로 배분</li>
 *   <li>TEAM_SPLIT: null = 한 팀 / SPLIT = 배분 / UNASSIGNED = 두 팀 운영인데 팀 칸이 비어 미배분</li>
 * </ul>
 */
@SQLRestriction("DELETED_YN = 'N'")
@Entity @Table(name="rpsim_hl_ad_expense") @Getter @NoArgsConstructor(access=AccessLevel.PROTECTED)
public class HlAdExpense extends BaseAuditEntity {
    public static final String INCENTIVE = "장려금", COST = "비용", BRAND = "브랜드";
    public static final String SPLIT = "SPLIT", UNASSIGNED = "UNASSIGNED";

    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="EXPENSE_ID") private Long expenseId;
    @Column(name="YM",nullable=false,length=6) private String ym;
    @Column(name="ROW_NO") private Integer rowNo;
    @Column(name="SALES_TEAM",length=100) private String salesTeam;
    @Column(name="CHANNEL",length=100) private String channel;
    @Column(name="CUSTOMER",length=200) private String customer;
    @Column(name="CATEGORY",nullable=false,length=20) private String category;
    @Column(name="MID_CLASS",length=100) private String midClass;
    @Column(name="SMALL_CLASS",length=100) private String smallClass;
    @Column(name="ITEM_NAME",nullable=false,length=200) private String itemName;
    @Column(name="AMOUNT",nullable=false,precision=18,scale=0) private BigDecimal amount;
    @Column(name="RETAIL1_RATIO",precision=9,scale=6) private BigDecimal retail1Ratio;
    @Column(name="RETAIL1_AMT",precision=18,scale=0) private BigDecimal retail1Amt;
    @Column(name="RETAIL2_AMT",precision=18,scale=0) private BigDecimal retail2Amt;
    @Column(name="TEAM_SPLIT",length=20) private String teamSplit;
    @Column(name="NO_DETAIL",nullable=false,length=1) private String noDetail;

    @Builder
    public HlAdExpense(String ym, Integer rowNo, String salesTeam, String channel, String customer, String category,
                       String midClass, String smallClass, String itemName, BigDecimal amount,
                       BigDecimal retail1Ratio, String teamSplit, boolean noDetail) {
        this.ym = ym; this.rowNo = rowNo; this.salesTeam = salesTeam; this.channel = channel; this.customer = customer;
        this.category = category; this.midClass = midClass; this.smallClass = smallClass; this.itemName = itemName;
        this.amount = amount == null ? BigDecimal.ZERO : amount.setScale(0, RoundingMode.HALF_UP);
        this.teamSplit = teamSplit; this.noDetail = noDetail ? "Y" : "N";
        if (retail1Ratio != null) {
            this.retail1Ratio = retail1Ratio.setScale(6, RoundingMode.HALF_UP);
            this.retail1Amt = this.amount.multiply(retail1Ratio).setScale(0, RoundingMode.HALF_UP);
            this.retail2Amt = this.amount.subtract(this.retail1Amt);   // 두 팀 합 = 금액
        }
    }
}
