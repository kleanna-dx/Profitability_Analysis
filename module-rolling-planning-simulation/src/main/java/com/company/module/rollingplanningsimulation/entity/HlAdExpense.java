package com.company.module.rollingplanningsimulation.entity;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * HL 장려금·마케팅비 — 업로드 양식(한 줄 = 한 행) 또는 화면 편집. 금액 = 원 (양식·화면 백만원 × 1,000,000)
 * <ul>
 *   <li>CATEGORY: 장려금 / 비용 / 브랜드 (사업부 공통 — 팀·채널·거래처 없음, STEP5 마케팅비에 합침)</li>
 *   <li>공동 운영 거래처 = 팀별로 두 줄</li>
 *   <li>RETAIL1_* · TEAM_SPLIT: 예전 원본 파일 업로드 데이터에만 있음 (SPLIT = 리테일1·2 배분 / UNASSIGNED = 미배분). 화면에서 고치면 지워짐</li>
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

    /** 화면 수정 — 행 번호는 유지, 예전 원본 파일 방식의 팀 배분 값은 지움 */
    public void edit(HlAdExpense s) {
        this.salesTeam = s.salesTeam; this.channel = s.channel; this.customer = s.customer; this.category = s.category;
        this.midClass = s.midClass; this.smallClass = s.smallClass; this.itemName = s.itemName; this.amount = s.amount;
        this.noDetail = s.noDetail;
        this.retail1Ratio = null; this.retail1Amt = null; this.retail2Amt = null; this.teamSplit = null;
    }
}
