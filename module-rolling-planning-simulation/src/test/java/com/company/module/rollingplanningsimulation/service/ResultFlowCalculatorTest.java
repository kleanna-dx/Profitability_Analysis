package com.company.module.rollingplanningsimulation.service;

import com.company.module.rollingplanningsimulation.service.ResultFlowCalculator.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ResultFlowCalculatorTest {
    static BigDecimal d(String s) { return new BigDecimal(s); }
    static Month m(String ym, String rev, String inc, String mkt, String mat, String sub, String pw, String en, String qty) {
        return new Month(ym, d(rev), BigDecimal.ZERO, d(inc), d(mkt), d(mat), d(sub), d(pw), d(en), d(qty), "톤");
    }
    static BigDecimal step(List<Step> s, String k) { return s.stream().filter(x -> x.key().equals(k)).findFirst().orElseThrow().value(); }

    @Test void flow_netSales_and_margin() {
        Month cur = m("202611", "1000", "50", "30", "400", "100", "80", "60", "10");
        Result r = ResultFlowCalculator.calculate(cur, m("202610", "0", "0", "0", "0", "0", "0", "0", "0"));
        assertEquals(0, d("920").compareTo(step(r.flow(), "netSales")));
        assertEquals(0, d("280").compareTo(step(r.flow(), "margin")));
        assertEquals(0, d("-400").compareTo(step(r.flow(), "material")));
        // 폭포 합 = 한계이익
        BigDecimal sum = step(r.flow(), "revenue");
        for (Step s : r.flow()) if (!s.total()) sum = sum.add(s.value());
        assertEquals(0, sum.compareTo(step(r.flow(), "margin")));
    }

    @Test void bridge_sumsExactly_volumeAndPriceSplit() {
        Month prev = m("202610", "1000", "50", "30", "400", "100", "80", "60", "10");   // 평균단가 100/톤
        Month cur = m("202611", "1320", "60", "30", "450", "110", "80", "70", "12");    // 12톤 × 110
        Result r = ResultFlowCalculator.calculate(cur, prev);
        assertEquals(0, d("200").compareTo(r.volumeEffect()));   // (12−10) × 100
        assertEquals(0, d("120").compareTo(r.priceEffect()));    // 320 − 200
        BigDecimal run = step(r.bridge(), "prevMargin");
        for (Step s : r.bridge()) if (!s.total()) run = run.add(s.value());
        assertEquals(0, run.compareTo(step(r.bridge(), "margin")), "브리지 합계 = 이번 달 한계이익");
        assertEquals(0, d("-10").compareTo(step(r.bridge(), "expense")));
        assertEquals(0, d("-60").compareTo(step(r.bridge(), "materials")));
        assertEquals(0, d("-10").compareTo(step(r.bridge(), "energy")));
    }

    @Test void prevZeroQty_allRevenueChangeIsVolume_andPctNull() {
        Result r = ResultFlowCalculator.calculate(m("202611", "500", "0", "0", "0", "0", "0", "0", "5"), m("202610", "0", "0", "0", "0", "0", "0", "0", "0"));
        assertEquals(0, d("500").compareTo(r.volumeEffect()));
        assertEquals(0, BigDecimal.ZERO.compareTo(r.priceEffect()));
        Item rev = r.items().stream().filter(i -> i.key().equals("revenue")).findFirst().orElseThrow();
        assertNull(rev.diffPct());
        assertNull(rev.prevPerQty());
    }

    @Test void items_diffPct_and_perQty() {
        Result r = ResultFlowCalculator.calculate(m("202611", "1100", "0", "0", "0", "0", "0", "0", "11"), m("202610", "1000", "0", "0", "0", "0", "0", "0", "10"));
        Item rev = r.items().get(0);
        assertEquals(0, d("10").compareTo(rev.diffPct()));
        assertEquals(0, d("100").compareTo(rev.curPerQty()));
        assertEquals(10, r.items().size());
    }

    @Test void psRevenue_missingPrice_warnsAndZero() {
        List<Map<String, Object>> rows = List.of(
                Map.of("salesType", "내수", "productType", "제품", "gradeName", "SC(저)", "qtyTon", d("100")),
                Map.of("salesType", "수출", "productType", "제품", "gradeName", "IV", "qtyTon", d("50")));
        Map<String, BigDecimal> price = new HashMap<>();
        price.put(com.company.module.rollingplanningsimulation.entity.SalesPrice.key("내수", "제품", "SC (저)"), d("900000"));
        List<String> w = new ArrayList<>();
        BigDecimal[] rq = ResultFlowService.psRevenue(rows, price, w, "2026.11 PS ");
        assertEquals(0, d("90000000").compareTo(rq[0]));
        assertEquals(0, d("150").compareTo(rq[1]));
        assertEquals(1, w.size());
        assertTrue(w.get(0).contains("수출·제품·IV"), w.get(0));
    }

    @Test void hl_salesIncentive_inFlowAndBridge() {
        Month prev = new Month("202610", d("1000"), d("50"), d("0"), d("0"), d("0"), d("0"), d("0"), d("0"), d("10"), "BAG");
        Month cur = new Month("202611", d("1000"), d("80"), d("20"), d("10"), d("0"), d("0"), d("0"), d("0"), d("10"), "BAG");
        Result r = ResultFlowCalculator.calculate(cur, prev);
        assertEquals(0, d("890").compareTo(step(r.flow(), "netSales")), "1000 − 80 − 20 − 10");
        assertEquals(0, d("-80").compareTo(step(r.flow(), "salesIncentive")));
        assertEquals(0, d("-30").compareTo(step(r.bridge(), "salesIncentive")));
        assertEquals(0, d("-30").compareTo(step(r.bridge(), "expense")));
        BigDecimal run = step(r.bridge(), "prevMargin");
        for (Step s : r.bridge()) if (!s.total()) run = run.add(s.value());
        assertEquals(0, run.compareTo(step(r.bridge(), "margin")));
    }
}
