package com.company.module.rollingplanningsimulation.controller;

import com.company.core.common.response.ApiResponse;
import com.company.module.rollingplanningsimulation.entity.PwMonthBasis;
import com.company.module.rollingplanningsimulation.repository.PwMonthBasisRepository;
import com.company.module.rollingplanningsimulation.service.PurchasePlanService;
import com.company.module.rollingplanningsimulation.support.AuditSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.*;

/**
 * 기준정보 › 월 전력 기준정보 (공장 공통, 년월 1행) — 전력비(엑셀 방식) 계산 입력
 * <ul>
 *   <li>GET  /pw-month-basis?ym=202601      — 그 달 1행 (없으면 data = null)</li>
 *   <li>GET  /pw-month-basis?year=2026      — 그 해 전체</li>
 *   <li>POST /pw-month-basis                — 등록/덮어쓰기 (년월 기준). 빈칸 = 미등록(null)</li>
 *   <li>DELETE /pw-month-basis/{id}         — 소프트 삭제</li>
 * </ul>
 */
@RestController @RequestMapping("/rolling-planning-simulation-api/pw-month-basis") @RequiredArgsConstructor
public class PwMonthBasisController {
    private final PwMonthBasisRepository repo;
    private final AuditSupport auditSupport;
    static final String[] UK = {"ym"};

    @GetMapping public ResponseEntity<ApiResponse<Object>> get(@RequestParam(required = false) String ym, @RequestParam(required = false) Integer year) {
        if (ym != null && !ym.isBlank()) return ResponseEntity.ok(ApiResponse.success(repo.findFirstByYm(normYm(ym)).orElse(null)));
        if (year == null) throw new IllegalArgumentException("ym 또는 year 를 지정하세요");
        return ResponseEntity.ok(ApiResponse.success(repo.findByYmStartingWithOrderByYmAsc(String.valueOf(year))));
    }

    @PostMapping public ResponseEntity<ApiResponse<PwMonthBasis>> save(@RequestBody Map<String, Object> b) {
        return ResponseEntity.ok(ApiResponse.success(auditSupport.upsert(repo, build(b), UK)));
    }

    @DeleteMapping("/{id}") public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        auditSupport.softDelete(repo, id);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    static String normYm(Object o) {
        String v = PurchasePlanService.normYm(o);
        if (v == null) throw new IllegalArgumentException("년월 형식이 올바르지 않습니다 (yyyy.mm): " + o);
        return v;
    }

    static PwMonthBasis build(Map<String, Object> b) {
        String ym = normYm(b.get("ym"));
        Integer sat = days(b.get("saturdays"), "토요일 일수"), hol = days(b.get("holidays"), "휴일 일수");
        BigDecimal pf = nonNeg(b.get("powerFactor"), "지상역률");
        if (pf != null && pf.compareTo(BigDecimal.ONE) > 0)
            throw new IllegalArgumentException("지상역률은 0~1 사이 비율입니다 (예: 92% → 0.92): " + pf.toPlainString());
        String ess = str(b.get("essPeakReductionYn"));
        ess = ess == null ? "N" : ess.toUpperCase(Locale.ROOT);
        if (!"Y".equals(ess) && !"N".equals(ess)) throw new IllegalArgumentException("ESS 최대수요전력 감축 적용은 Y/N 입니다: " + ess);
        String memo = str(b.get("memo"));
        if (memo != null && memo.length() > 1000) memo = memo.substring(0, 1000);
        PwMonthBasis e = PwMonthBasis.builder().ym(ym).saturdays(sat).holidays(hol)
                .baseRate(nonNeg(b.get("baseRate"), "기본요금 단가")).lightRate(nonNeg(b.get("lightRate"), "경부하 단가"))
                .midRate(nonNeg(b.get("midRate"), "중부하 단가")).peakRate(nonNeg(b.get("peakRate"), "최대부하 단가"))
                .climateRate(nonNeg(b.get("climateRate"), "기후환경 단가")).fuelAdjRate(num(b.get("fuelAdjRate"), "연료비조정 단가"))
                .rateIncrease(num(b.get("rateIncrease"), "단가 인상(예상)"))
                .peakDemandKw(nonNeg(b.get("peakDemandKw"), "최대수요전력")).diffRate(nonNeg(b.get("diffRate"), "차등적용률")).powerFactor(pf)
                .lightHourlyKwh(nonNeg(b.get("lightHourlyKwh"), "경부하 시간당 사용량")).midHourlyKwh(nonNeg(b.get("midHourlyKwh"), "중부하 시간당 사용량"))
                .peakHourlyKwh(nonNeg(b.get("peakHourlyKwh"), "최대부하 시간당 사용량"))
                .essChargeKwh(nonNeg(b.get("essChargeKwh"), "ESS 충전 보증량")).essDischargeKwh(nonNeg(b.get("essDischargeKwh"), "ESS 방전 보증량"))
                .essPeakReductionYn(ess).laminatingKwh(nonNeg(b.get("laminatingKwh"), "라미네이팅 전력사용량"))
                .spcManualKrw(nonNeg(b.get("spcManualKrw"), "SPC 지급금")).drKrw(num(b.get("drKrw"), "DR정산금"))
                .boilerDeductKrw(num(b.get("boilerDeductKrw"), "복합보일러 차감비")).otherCompKrw(num(b.get("otherCompKrw"), "삼성보상금(기타)"))
                .memo(memo).build();
        if (b.get("createdBy") != null) e.setCreatedBy(b.get("createdBy").toString());
        return e;
    }

    static String str(Object o) { if (o == null) return null; String s = o.toString().trim(); return s.isEmpty() ? null : s; }
    /** 빈칸 = 미등록(null) — 0으로 바꾸지 않음 */
    static BigDecimal num(Object o, String label) {
        String s = str(o);
        if (s == null) return null;
        try { return new BigDecimal(s.replace(",", "")); }
        catch (NumberFormatException e) { throw new IllegalArgumentException(label + " 숫자가 아닙니다: " + s); }
    }
    static BigDecimal nonNeg(Object o, String label) {
        BigDecimal v = num(o, label);
        if (v != null && v.signum() < 0) throw new IllegalArgumentException(label + "은(는) 0 이상이어야 합니다: " + v.toPlainString());
        return v;
    }
    static Integer days(Object o, String label) {
        BigDecimal v = nonNeg(o, label);
        if (v == null) return null;
        if (v.stripTrailingZeros().scale() > 0 || v.compareTo(BigDecimal.valueOf(31)) > 0) throw new IllegalArgumentException(label + "은(는) 0~31 정수입니다: " + v.toPlainString());
        return v.intValue();
    }
}
