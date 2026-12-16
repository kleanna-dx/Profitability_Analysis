package com.company.module.rollingplanningsimulation.entity;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

/** HL 장려금·마케팅비 업로드 이력 — 어느 파일·어느 열(예상/실적)로, 어떤 알림을 넘기고 저장했는지 */
@SQLRestriction("DELETED_YN = 'N'")
@Entity @Table(name="rpsim_hl_ad_expense_upload") @Getter @NoArgsConstructor(access=AccessLevel.PROTECTED)
public class HlAdExpenseUpload extends BaseAuditEntity {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="UPLOAD_ID") private Long uploadId;
    @Column(name="YM",nullable=false,length=6) private String ym;
    @Column(name="FILE_NAME",length=300) private String fileName;
    @Column(name="VALUE_KIND",length=20) private String valueKind;
    @Column(name="ROW_COUNT",nullable=false) private Integer rowCount;
    @Column(name="INCENTIVE_AMT",nullable=false,precision=18,scale=0) private BigDecimal incentiveAmt;
    @Column(name="COST_AMT",nullable=false,precision=18,scale=0) private BigDecimal costAmt;
    @Column(name="BRAND_AMT",nullable=false,precision=18,scale=0) private BigDecimal brandAmt;
    @Column(name="ALERT_COUNT",nullable=false) private Integer alertCount;
    @Column(name="ALERTS",columnDefinition="TEXT") private String alerts;

    @Builder
    public HlAdExpenseUpload(String ym, String fileName, String valueKind, Integer rowCount, BigDecimal incentiveAmt,
                             BigDecimal costAmt, BigDecimal brandAmt, Integer alertCount, String alerts) {
        this.ym = ym; this.fileName = fileName; this.valueKind = valueKind; this.rowCount = rowCount;
        this.incentiveAmt = incentiveAmt; this.costAmt = costAmt; this.brandAmt = brandAmt;
        this.alertCount = alertCount; this.alerts = alerts;
    }
}
