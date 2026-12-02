package com.company.module.rollingplanningsimulation.service;

import com.company.module.rollingplanningsimulation.dto.response.CostUnitRateResponse;
import com.company.module.rollingplanningsimulation.entity.SalesPrice;
import com.company.module.rollingplanningsimulation.repository.SalesPriceRepository;
import com.company.module.rollingplanningsimulation.service.ResultFlowCalculator.Month;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;

/**
 * STEP 5 결과 확인 — 돈의 흐름 · 전월 대비 증감.
 * 전월 = 전월 <b>계획</b>으로 같은 계산을 다시 돌린 값 (실적 아님). 저장하지 않음.
 *
 * <ul>
 *   <li>매출액: PS = 판매계획 판매량(톤) × 판매단가(원/톤) / HL = 총매출 (판매수량 BAG × 총매출판가)</li>
 *   <li>판매 장려금: HL 판매계획 총매출 × 장려금% (PS 없음)</li>
 *   <li>장려금·마케팅비(판매 무관): HL STEP2 장려금·마케팅비 (PS 없음)</li>
 *   <li>원·부재료비: PS = 계획 생산량 × 원단위 (P/L 시뮬레이터와 같은 계산) / HL = 연결 전 (0 + 경고)</li>
 *   <li>전력비: 공장 통합 전력비(엑셀 방식)의 사업부 회계비용 · 에너지비: 공장 통합 스팀 배분의 사업부 몫</li>
 * </ul>
 * 값이 없는 항목은 0 + 경고 (다른 달 값·임의 값으로 채우지 않음).
 */
@Service
@RequiredArgsConstructor
public class ResultFlowService {

    private final SalesPlanService salesPlan;
    private final SalesPriceRepository priceRepo;
    private final HlSalesService hlSales;
    private final SimulationService simulation;
    private final PlantPowerService plantPower;
    private final PlantEnergyService plantEnergy;

    public Map<String, Object> flow(String ymRaw, String divRaw) {
        String ym = PurchasePlanService.normYm(ymRaw);
        if (ym == null) throw new IllegalArgumentException("기준월 형식이 올바르지 않습니다 (yyyy.mm): " + ymRaw);
        String div = SalesPlanService.normDivision(divRaw);
        String prevYm = PurchasePlanService.addMonths(ym, -1);

        List<String> curW = new ArrayList<>(), prevW = new ArrayList<>();
        Map<String, Object> curInfo = new LinkedHashMap<>(), prevInfo = new LinkedHashMap<>();
        Month cur = month(ym, div, curW, curInfo), prev = month(prevYm, div, prevW, prevInfo);
        ResultFlowCalculator.Result r = ResultFlowCalculator.calculate(cur, prev);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("ym", ym);
        res.put("prevYm", prevYm);
        res.put("division", div);
        res.put("qtyUnit", cur.qtyUnit());
        res.put("cur", monthOut(cur, curInfo));
        res.put("prev", monthOut(prev, prevInfo));
        res.put("items", r.items());
        res.put("flow", r.flow());
        res.put("bridge", r.bridge());
        res.put("warnings", curW);
        res.put("prevWarnings", prevW);
        res.put("notice", "전월 = " + dot(prevYm) + " 계획으로 같은 계산을 다시 한 값입니다 (실적 아님). 한계이익 = 매출 − 판매 장려금 − 장려금·마케팅(판매 무관) − 원·부재료 − 전력 − 에너지 "
                + "(인건비·감가상각·물류비 등 고정비는 아직 연결 전).");
        return res;
    }

    static String dot(String ym) { return ym.substring(0, 4) + "." + ym.substring(4); }

    static Map<String, Object> monthOut(Month m, Map<String, Object> info) {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("ym", m.ym()); o.put("qty", m.qty()); o.put("qtyUnit", m.qtyUnit());
        o.put("netSales", m.netSales()); o.put("variableCost", m.variableCost()); o.put("margin", m.margin());
        o.putAll(info);
        return o;
    }

    /** 한 달 값 모으기 — 항목별로 실패해도 0 + 경고로 계속 */
    Month month(String ym, String div, List<String> w, Map<String, Object> info) {
        String t = dot(ym) + " " + div + " ";
        BigDecimal revenue = BigDecimal.ZERO, salesInc = BigDecimal.ZERO, incentive = BigDecimal.ZERO, marketing = BigDecimal.ZERO, qty = BigDecimal.ZERO;
        BigDecimal material = BigDecimal.ZERO, sub = BigDecimal.ZERO, power = BigDecimal.ZERO, energy = BigDecimal.ZERO;
        boolean hl = "HL".equals(div);
        // ── 매출
        try {
            if (hl) {
                Map<String, Object> s = hlSales.summary(ym);
                revenue = bd(s.get("grossSales")); salesInc = bd(s.get("salesIncentiveAmt"));
                incentive = bd(s.get("incentiveAmt")); marketing = bd(s.get("marketingAmt")); qty = bd(s.get("bagQty"));
                if (((Number) s.getOrDefault("planRows", 0)).intValue() == 0) w.add(t + "판매계획이 없습니다 — 매출 0 ([STEP 2 › 판매계획])");
                if (((Number) s.getOrDefault("expenseRows", 0)).intValue() == 0) w.add(t + "장려금·마케팅비가 없습니다 — 0 ([STEP 2 › 장려금·마케팅비])");
            } else {
                BigDecimal[] rq = psRevenue(ym, div, w, t);
                revenue = rq[0]; qty = rq[1];
            }
        } catch (RuntimeException e) { w.add(t + "매출을 계산하지 못했습니다 — 0: " + e.getMessage()); }
        // ── 원·부재료
        if (hl) w.add(t + "원·부재료비는 아직 연결 전입니다 (HL 원가 데이터 없음) — 0");
        else try {
            CostUnitRateResponse c = simulation.getCostUnitRates(ym, "ALL", div);
            if (c.getTotals() != null) { material = bd(c.getTotals().getMaterialCost()); sub = bd(c.getTotals().getSubMaterialCost()); }
            info.put("prodTon", c.getBaseProdTon());
            info.put("prodSource", c.getBaseProdSource());
            if (!"PLAN".equals(c.getBaseProdSource()))
                w.add(t + "STEP 3 생산계획이 없어 원·부재료비 생산량을 " + ("ACTUAL".equals(c.getBaseProdSource()) ? "실적으로 대신했습니다" : "0으로 두었습니다") + " — 생산계획을 등록하세요");
            if (c.getWarnings() != null) for (String x : c.getWarnings()) w.add(t + x);
        } catch (RuntimeException e) { w.add(t + "원·부재료비를 계산하지 못했습니다 — 0: " + e.getMessage()); }
        // ── 전력비 (공장 통합 → 사업부 회계비용)
        try {
            Map<String, Object> p = plantPower.calculate(new HashMap<>(Map.of("ym", ym, "division", div)));
            Object dv = p.get("divisions") instanceof Map<?, ?> m ? m.get(div) : null;
            if (dv instanceof Map<?, ?> m) power = bd(m.get("accounting"));
            info.put("powerProvisional", p.get("provisional"));
            if (Boolean.FALSE.equals(p.get("hasBasis"))) w.add(t + "월 전력 기준정보가 없어 전력비 미등록 항목을 0으로 계산했습니다");
            if (power.signum() == 0) w.add(t + "전력비 0 — 호기별 전력 kW·월 전력 기준정보를 확인하세요 (STEP 4 › 전력비)");
        } catch (RuntimeException e) { w.add(t + "전력비를 계산하지 못했습니다 — 0: " + e.getMessage()); }
        // ── 에너지비 (공장 통합 → 사업부 몫)
        try {
            Map<String, Object> e = plantEnergy.calculate(new HashMap<>(Map.of("ym", ym, "division", div)));
            if (e.get("sim") instanceof PlantSteamCalculator.Result s && s.divisions() != null)
                for (PlantSteamCalculator.DivisionResult d : s.divisions()) if (div.equals(d.division())) energy = bd(d.total());
            info.put("energyProvisional", e.get("provisional"));
            if (energy.signum() == 0) w.add(t + "에너지비 0 — 스팀 원단위·보일러 기준정보를 확인하세요 (STEP 4 › 에너지비)");
        } catch (RuntimeException ex) { w.add(t + "에너지비를 계산하지 못했습니다 — 0: " + ex.getMessage()); }
        return new Month(ym, revenue, salesInc, incentive, marketing, material, sub, power, energy, qty, hl ? "BAG" : "톤");
    }

    /** PS 매출 = Σ 판매계획 판매량 × 판매단가 → [매출, 판매량] */
    BigDecimal[] psRevenue(String ym, String div, List<String> w, String t) {
        Map<String, Object> cur = salesPlan.current(ym, div);
        if (!Boolean.TRUE.equals(cur.get("found"))) { w.add(t + "판매계획이 없습니다 — 매출 0 ([STEP 2 › 판매계획])"); return new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO}; }
        Map<String, BigDecimal> price = new HashMap<>();
        for (SalesPrice p : priceRepo.findByYmAndDivisionOrderBySalesTypeAscProductTypeAscGradeNameAsc(ym, div))
            price.put(SalesPrice.key(p.getSalesType(), p.getProductType(), p.getGradeName()), p.getPricePerTon());
        return psRevenue(cur.get("rows"), price, w, t);
    }

    static BigDecimal[] psRevenue(Object rowsObj, Map<String, BigDecimal> price, List<String> w, String t) {
        BigDecimal rev = BigDecimal.ZERO, qty = BigDecimal.ZERO, noPriceQty = BigDecimal.ZERO;
        List<String> noPrice = new ArrayList<>();
        if (rowsObj instanceof List<?> rows) for (Object o : rows) if (o instanceof Map<?, ?> r) {
            BigDecimal q = bd(r.get("qtyTon"));
            qty = qty.add(q);
            String k = SalesPrice.key(s(r.get("salesType")), s(r.get("productType")), s(r.get("gradeName")));
            BigDecimal p = price.get(k);
            if (p == null) { if (q.signum() > 0) { noPrice.add(s(r.get("salesType")) + "·" + s(r.get("productType")) + "·" + s(r.get("gradeName"))); noPriceQty = noPriceQty.add(q); } }
            else rev = rev.add(q.multiply(p));
        }
        if (!noPrice.isEmpty())
            w.add(t + "판매단가가 없는 판매계획 " + noPrice.size() + "줄(" + noPriceQty.stripTrailingZeros().toPlainString() + "톤)은 매출 0으로 계산했습니다: "
                    + String.join(", ", noPrice.subList(0, Math.min(8, noPrice.size()))) + (noPrice.size() > 8 ? " 외" : "") + " — [STEP 2 › 판매계획 › 판매단가]");
        return new BigDecimal[]{rev, qty};
    }

    static String s(Object o) { return o == null ? "" : o.toString(); }
    static BigDecimal bd(Object o) {
        if (o == null) return BigDecimal.ZERO;
        if (o instanceof BigDecimal b) return b;
        if (o instanceof Number n) return new BigDecimal(n.toString());
        try { return new BigDecimal(o.toString().replace(",", "")); } catch (NumberFormatException e) { return BigDecimal.ZERO; }
    }
}
