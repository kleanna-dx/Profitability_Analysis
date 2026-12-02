package com.company.module.rollingplanningsimulation.service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.*;

/**
 * STEP 5 결과 확인 — 돈의 흐름 · 전월 대비 증감 (순수 계산, DB 의존 없음)
 *
 * <pre>
 * 매출액(총매출) − 판매 장려금(HL 장려금%) − 장려금(판매 무관) − 마케팅비 = 차감 후 매출
 * 순매출 − 원재료비 − 부재료비 − 전력비 − 에너지비 = 한계이익 (변동비만 뺀 이익 — 고정비는 연결 전)
 * 전월 대비: 전월 한계이익 → 판매량 효과 → 판매단가 효과 → 장려금·마케팅 → 원·부재료 → 전력 → 에너지 → 이번 달 한계이익
 *   판매량 효과 = (이번 달 판매량 − 전월 판매량) × 전월 평균단가 (전월 총매출 ÷ 전월 판매량)
 *   판매단가 효과 = 매출 증감 − 판매량 효과   → 합계가 정확히 맞음
 * </pre>
 * 금액 단위 = 원. 값이 없는 항목은 0 (호출하는 쪽이 경고를 붙임).
 */
public final class ResultFlowCalculator {
    private ResultFlowCalculator() {}

    static final MathContext MC = MathContext.DECIMAL128;

    /** 한 달 값 — qty = 판매량 (PS 톤 / HL BAG), qtyUnit = "톤"/"BAG". salesIncentive = 판매에 붙는 장려금(HL 장려금%), incentive = 판매 무관 장려금 */
    public record Month(String ym, BigDecimal revenue, BigDecimal salesIncentive, BigDecimal incentive, BigDecimal marketing,
                        BigDecimal material, BigDecimal subMaterial, BigDecimal power, BigDecimal energy,
                        BigDecimal qty, String qtyUnit) {
        public BigDecimal netSales() { return z(revenue).subtract(z(salesIncentive)).subtract(z(incentive)).subtract(z(marketing)); }
        public BigDecimal variableCost() { return z(material).add(z(subMaterial)).add(z(power)).add(z(energy)); }
        public BigDecimal margin() { return netSales().subtract(variableCost()); }
    }

    /** 항목표 한 줄 — sign: +1 = 들어오는 돈(매출), −1 = 나가는 돈(비용), 0 = 합계 */
    public record Item(String key, String label, int sign, boolean total, BigDecimal prev, BigDecimal cur, BigDecimal diff,
                       BigDecimal diffPct, BigDecimal prevPerQty, BigDecimal curPerQty, BigDecimal curShare) {}
    /** 폭포·브리지 막대 — total=true 면 0부터 그 값까지 */
    public record Step(String key, String label, BigDecimal value, boolean total) {}
    public record Result(String ym, String prevYm, String qtyUnit, List<Item> items, List<Step> flow, List<Step> bridge,
                         BigDecimal volumeEffect, BigDecimal priceEffect) {}

    static BigDecimal z(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
    static BigDecimal div(BigDecimal a, BigDecimal b) { return b == null || b.signum() == 0 ? null : a.divide(b, MC); }

    public static Result calculate(Month cur, Month prev) {
        String[][] defs = {
                {"revenue", "매출액", "1"}, {"salesIncentive", "판매 장려금", "-1"}, {"incentive", "장려금(판매 무관)", "-1"}, {"marketing", "마케팅비", "-1"}, {"netSales", "차감 후 매출", "0"},
                {"material", "원재료비", "-1"}, {"subMaterial", "부재료비", "-1"}, {"power", "전력비", "-1"}, {"energy", "에너지비", "-1"},
                {"margin", "한계이익", "0"}};
        List<Item> items = new ArrayList<>();
        for (String[] d : defs) {
            BigDecimal p = pick(prev, d[0]), c = pick(cur, d[0]), df = c.subtract(p);
            items.add(new Item(d[0], d[1], Integer.parseInt(d[2]), "0".equals(d[2]), p, c, df,
                    p.signum() == 0 ? null : df.divide(p.abs(), MC).multiply(BigDecimal.valueOf(100)),
                    div(p, prev.qty()), div(c, cur.qty()), div(c, z(cur.revenue()))));
        }
        List<Step> flow = List.of(
                new Step("revenue", "매출액", z(cur.revenue()), true),
                new Step("salesIncentive", "판매 장려금", z(cur.salesIncentive()).negate(), false),
                new Step("incentive", "장려금", z(cur.incentive()).negate(), false),
                new Step("marketing", "마케팅비", z(cur.marketing()).negate(), false),
                new Step("netSales", "차감 후 매출", cur.netSales(), true),
                new Step("material", "원재료비", z(cur.material()).negate(), false),
                new Step("subMaterial", "부재료비", z(cur.subMaterial()).negate(), false),
                new Step("power", "전력비", z(cur.power()).negate(), false),
                new Step("energy", "에너지비", z(cur.energy()).negate(), false),
                new Step("margin", "한계이익", cur.margin(), true));

        BigDecimal dRev = z(cur.revenue()).subtract(z(prev.revenue()));
        BigDecimal avg0 = div(z(prev.revenue()), prev.qty());
        BigDecimal vol = avg0 == null ? dRev : z(cur.qty()).subtract(z(prev.qty())).multiply(avg0, MC);
        BigDecimal price = dRev.subtract(vol);
        List<Step> bridge = List.of(
                new Step("prevMargin", "전월 한계이익", prev.margin(), true),
                new Step("volume", "판매량", vol, false),
                new Step("price", "판매단가", price, false),
                new Step("salesIncentive", "판매 장려금", z(cur.salesIncentive()).subtract(z(prev.salesIncentive())).negate(), false),
                new Step("expense", "장려금·마케팅", z(cur.incentive()).add(z(cur.marketing())).subtract(z(prev.incentive())).subtract(z(prev.marketing())).negate(), false),
                new Step("materials", "원·부재료", z(cur.material()).add(z(cur.subMaterial())).subtract(z(prev.material())).subtract(z(prev.subMaterial())).negate(), false),
                new Step("power", "전력", z(cur.power()).subtract(z(prev.power())).negate(), false),
                new Step("energy", "에너지", z(cur.energy()).subtract(z(prev.energy())).negate(), false),
                new Step("margin", "이번 달 한계이익", cur.margin(), true));
        return new Result(cur.ym(), prev.ym(), cur.qtyUnit(), List.copyOf(items), flow, bridge, vol, price);
    }

    static BigDecimal pick(Month m, String k) {
        return switch (k) {
            case "revenue" -> z(m.revenue()); case "salesIncentive" -> z(m.salesIncentive()); case "incentive" -> z(m.incentive()); case "marketing" -> z(m.marketing());
            case "netSales" -> m.netSales(); case "material" -> z(m.material()); case "subMaterial" -> z(m.subMaterial());
            case "power" -> z(m.power()); case "energy" -> z(m.energy()); case "margin" -> m.margin();
            default -> BigDecimal.ZERO;
        };
    }
}
