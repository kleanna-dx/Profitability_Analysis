package com.company.module.rollingplanningsimulation.entity;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

/**
 * 판매단가 (PS, 월별) — 판매계획 한 줄(년월 · 판매구분 · 제품유형 · 지종)의 톤당 판매단가(원/톤).
 * 매출액 = 판매계획 판매량(톤) × 판매단가. 단가가 없는 줄은 매출 0 + 경고 (다른 달 값으로 채우지 않음).
 * UK: YM + DIVISION + SALES_TYPE + PRODUCT_TYPE + GRADE_NAME
 */
@SQLRestriction("DELETED_YN = 'N'")
@Entity @Table(name="rpsim_sales_price") @Getter @NoArgsConstructor(access=AccessLevel.PROTECTED)
public class SalesPrice extends BaseAuditEntity {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="PRICE_ID") private Long priceId;
    @Column(name="YM",nullable=false,length=6) private String ym;
    @Column(name="DIVISION",nullable=false,length=20) private String division;
    @Column(name="SALES_TYPE",nullable=false,length=100) private String salesType;
    @Column(name="PRODUCT_TYPE",nullable=false,length=100) private String productType;
    @Column(name="GRADE_NAME",nullable=false,length=100) private String gradeName;
    @Column(name="PRICE_PER_TON",nullable=false,precision=18,scale=2) private BigDecimal pricePerTon;
    @Column(name="MEMO",length=500) private String memo;

    @Builder
    public SalesPrice(String ym, String division, String salesType, String productType, String gradeName, BigDecimal pricePerTon, String memo) {
        this.ym = ym; this.division = division; this.salesType = salesType; this.productType = productType; this.gradeName = gradeName;
        this.pricePerTon = pricePerTon; this.memo = memo;
    }

    public static String key(String salesType, String productType, String gradeName) {
        return norm(salesType) + "|" + norm(productType) + "|" + norm(gradeName);
    }
    static String norm(String s) { return s == null ? "" : s.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT); }
}
