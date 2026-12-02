package com.company.module.rollingplanningsimulation.controller;

import com.company.core.common.response.ApiResponse;
import com.company.module.rollingplanningsimulation.entity.SalesPrice;
import com.company.module.rollingplanningsimulation.repository.SalesPriceRepository;
import com.company.module.rollingplanningsimulation.service.PurchasePlanService;
import com.company.module.rollingplanningsimulation.service.SalesPlanService;
import com.company.module.rollingplanningsimulation.support.AuditSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.*;

/**
 * STEP 2 › 판매계획 › 판매단가 (PS) — 판매계획 줄별 톤당 단가
 * <ul>
 *   <li>GET  /sales-prices?ym=202611&division=PS</li>
 *   <li>POST /sales-prices          — 1건 등록/덮어쓰기 (UK 기준)</li>
 *   <li>POST /sales-prices/bulk     — {ym, division, rows:[{salesType, productType, gradeName, pricePerTon, memo}]} 한 행이라도 오류면 전부 저장 안 함.
 *       pricePerTon 빈칸 = 그 줄 단가 삭제 (미등록으로)</li>
 *   <li>DELETE /sales-prices/{id}</li>
 * </ul>
 */
@RestController @RequestMapping("/rolling-planning-simulation-api/sales-prices") @RequiredArgsConstructor
public class SalesPriceController {
    private final SalesPriceRepository repo;
    private final AuditSupport auditSupport;
    static final String[] UK = {"ym", "division", "salesType", "productType", "gradeName"};

    @GetMapping public ResponseEntity<ApiResponse<List<SalesPrice>>> list(@RequestParam String ym, @RequestParam String division) {
        return ResponseEntity.ok(ApiResponse.success(repo.findByYmAndDivisionOrderBySalesTypeAscProductTypeAscGradeNameAsc(normYm(ym), SalesPlanService.normDivision(division))));
    }

    @PostMapping public ResponseEntity<ApiResponse<SalesPrice>> save(@RequestBody Map<String, Object> b) {
        SalesPrice e = build(b);
        if (e == null) throw new IllegalArgumentException("판매단가(원/톤)를 입력하세요");
        return ResponseEntity.ok(ApiResponse.success(auditSupport.upsert(repo, e, UK)));
    }

    @DeleteMapping("/{id}") public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        auditSupport.softDelete(repo, id);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @Transactional
    @PostMapping("/bulk") public ResponseEntity<ApiResponse<Map<String, Object>>> bulk(@RequestBody Map<String, Object> body) {
        String ym = normYm(body.get("ym"));
        String div = SalesPlanService.normDivision(body.get("division"));
        List<SalesPrice> save = new ArrayList<>();
        List<String> clear = new ArrayList<>();
        int i = 0;
        if (body.get("rows") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> m) {
            i++;
            @SuppressWarnings("unchecked") Map<String, Object> r = new HashMap<>((Map<String, Object>) m);
            r.put("ym", ym); r.put("division", div);
            try {
                SalesPrice e = build(r);
                if (e == null) clear.add(SalesPrice.key(str(r.get("salesType")), str(r.get("productType")), str(r.get("gradeName"))));
                else save.add(e);
            } catch (IllegalArgumentException ex) { throw new IllegalArgumentException(i + "행: " + ex.getMessage()); }
        }
        if (save.isEmpty() && clear.isEmpty()) throw new IllegalArgumentException("저장할 행이 없습니다");
        int over = 0, deleted = 0;
        for (SalesPrice e : save) if (auditSupport.upsert(repo, e, UK).isUpserted()) over++;
        if (!clear.isEmpty())
            for (SalesPrice p : repo.findByYmAndDivisionOrderBySalesTypeAscProductTypeAscGradeNameAsc(ym, div))
                if (clear.contains(SalesPrice.key(p.getSalesType(), p.getProductType(), p.getGradeName()))) { auditSupport.softDelete(repo, p.getPriceId()); deleted++; }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("saved", save.size()); res.put("overwritten", over); res.put("deleted", deleted);
        return ResponseEntity.ok(ApiResponse.success(res));
    }

    static String normYm(Object o) {
        String v = PurchasePlanService.normYm(o);
        if (v == null) throw new IllegalArgumentException("년월 형식이 올바르지 않습니다 (yyyy.mm): " + o);
        return v;
    }

    /** 단가 빈칸 = null 반환 (삭제 대상) */
    static SalesPrice build(Map<String, Object> b) {
        String ym = normYm(b.get("ym"));
        String div = SalesPlanService.normDivision(b.get("division"));
        String st = str(b.get("salesType")), pt = str(b.get("productType")), g = str(b.get("gradeName"));
        if (st == null || pt == null || g == null) throw new IllegalArgumentException("판매구분·제품유형·지종을 모두 입력하세요");
        String ps = str(b.get("pricePerTon"));
        if (ps == null) return null;
        BigDecimal p;
        try { p = new BigDecimal(ps.replace(",", "")); } catch (NumberFormatException e) { throw new IllegalArgumentException("판매단가가 숫자가 아닙니다: " + ps); }
        if (p.signum() < 0) throw new IllegalArgumentException("판매단가는 0 이상이어야 합니다: " + ps);
        String memo = str(b.get("memo"));
        if (memo != null && memo.length() > 500) memo = memo.substring(0, 500);
        SalesPrice e = SalesPrice.builder().ym(ym).division(div).salesType(cut(st)).productType(cut(pt)).gradeName(cut(g)).pricePerTon(p).memo(memo).build();
        if (b.get("createdBy") != null) e.setCreatedBy(b.get("createdBy").toString());
        return e;
    }

    static String cut(String s) { return s.length() > 100 ? s.substring(0, 100) : s; }
    static String str(Object o) { if (o == null) return null; String s = o.toString().trim(); return s.isEmpty() ? null : s; }
}
