package com.company.module.rollingplanningsimulation.service;

import com.company.module.rollingplanningsimulation.entity.HlAdExpense;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** HL 장려금·마케팅비 업로드 양식 검사·합계 — 테스트 전용 값 (금액 단위: 백만원) */
class HlAdExpenseServiceTest {
    static BigDecimal d(String v) { return new BigDecimal(v); }
    static Map<String, Object> m(Object... kv) { Map<String, Object> x = new HashMap<>(); for (int i = 0; i < kv.length; i += 2) x.put((String) kv[i], kv[i + 1]); return x; }
    static String joined(HlAdExpenseService.Checked c) { return String.join("\n", c.errors()); }

    @Test void millionToWon_brandCommon_zeroSkipped_channelCommon() {
        var c = HlAdExpenseService.check("202612", List.of(
                m("rowNo", 2, "ym", "202612", "team", "리테일3팀", "channel", "대형마트", "customer", "롯데마트", "category", "장려금", "item", "진열장려금", "amount", 34.5),
                m("rowNo", 3, "ym", "2026.12", "team", "리테일3팀", "channel", "대형마트", "customer", "롯데마트", "category", "비용", "mid", "계약수수료", "small", "물류비", "item", "물류비", "amount", "15.8"),
                m("rowNo", 4, "team", "리테일3팀", "channel", "대형마트", "customer", "롯데마트", "category", "비용", "item", "행사비", "amount", 0),
                m("rowNo", 5, "team", "리테일3팀", "channel", "대형마트", "category", "장려금", "item", "공통장려금", "amount", 1),
                m("rowNo", 6, "category", "브랜드", "item", "디자인 도급", "amount", 150)));
        assertTrue(c.ok(), joined(c));
        assertEquals(4, c.rows().size());                                          // 0원 줄 제외
        assertEquals(0, d("34500000").compareTo(c.rows().get(0).getAmount()));     // 백만원 → 원
        assertEquals(2, c.rows().get(0).getRowNo());
        assertEquals("(채널 공통)", c.rows().get(2).getCustomer());                 // 거래처 빈칸
        HlAdExpense brand = c.rows().get(3);
        assertEquals(HlAdExpense.BRAND, brand.getCategory());
        assertNull(brand.getCustomer());
        assertNull(brand.getTeamSplit());

        Map<String, Object> t = HlAdExpenseService.totals(c.rows());
        assertEquals(0, d("35500000").compareTo((BigDecimal) t.get("incentiveAmt")));
        assertEquals(0, d("15800000").compareTo((BigDecimal) t.get("costAmt")));
        assertEquals(0, d("165800000").compareTo((BigDecimal) t.get("marketingAmt")));   // 비용 + 브랜드 → STEP5 마케팅비
    }

    @Test void jointCustomer_twoLinesByTeam_teamTotals() {
        var c = HlAdExpenseService.check("202612", List.of(
                m("rowNo", 2, "team", "리테일1팀", "channel", "대리점", "customer", "대리점", "category", "비용", "item", "생리대장려금", "amount", 12),
                m("rowNo", 3, "team", "리테일2팀", "channel", "대리점", "customer", "대리점", "category", "비용", "item", "생리대장려금", "amount", 23),
                m("rowNo", 4, "channel", "홈쇼핑", "category", "비용", "item", "방송비", "amount", 2)));
        assertTrue(c.ok(), joined(c));                                             // 팀이 다르면 중복 아님
        @SuppressWarnings("unchecked") List<Map<String, Object>> teams = (List<Map<String, Object>>) HlAdExpenseService.totals(c.rows()).get("teams");
        assertEquals(List.of("리테일1팀", "리테일2팀", "(팀 없음)"), teams.stream().map(x -> x.get("team")).toList());
        assertEquals(0, d("23000000").compareTo((BigDecimal) teams.get(1).get("costAmt")));
    }

    @Test void errors_required_category_number_ym_brand() {
        var c = HlAdExpenseService.check("202612", List.of(
                m("rowNo", 2, "team", "리테일1팀", "channel", "대형마트", "category", "판촉", "item", "x", "amount", 1),
                m("rowNo", 3, "channel", "대형마트", "category", "장려금", "amount", 1),
                m("rowNo", 4, "channel", "대형마트", "category", "장려금", "item", "x", "amount", "abc"),
                m("rowNo", 5, "ym", "202611", "channel", "대형마트", "category", "장려금", "item", "x", "amount", 1),
                m("rowNo", 6, "team", "리테일1팀", "category", "브랜드", "item", "디자인", "amount", 1),
                m("rowNo", 7, "category", "장려금", "item", "x", "amount", 1),
                m("rowNo", 8, "channel", "대형마트", "item", "x", "amount", 1)));
        String e = joined(c);
        assertEquals(7, c.errors().size(), e);
        assertTrue(e.contains("2행: 구분은 장려금 / 비용 / 브랜드 중 하나여야 합니다: 판촉"), e);
        assertTrue(e.contains("3행: 세부항목이 비어 있습니다"), e);
        assertTrue(e.contains("4행: 금액이 숫자가 아닙니다: abc"), e);
        assertTrue(e.contains("5행: 년월 202611 ≠ 고른 년월 202612"), e);
        assertTrue(e.contains("6행: 브랜드(사업부 공통)는 팀·채널·거래처를 비워야 합니다"), e);
        assertTrue(e.contains("7행: 채널이 비어 있습니다"), e);
        assertTrue(e.contains("8행: 구분이 비어 있습니다"), e);
        assertTrue(c.rows().isEmpty());
    }

    @Test void duplicate_sameKey_reportsFirstRow() {
        var c = HlAdExpenseService.check("202612", List.of(
                m("rowNo", 2, "team", "리테일1팀", "channel", "대형마트", "customer", "이마트", "category", "장려금", "item", "진열장려금", "amount", 1),
                m("rowNo", 3, "team", "리테일1팀", "channel", "대형마트", "customer", "이마트", "category", "비용", "item", "진열장려금", "amount", 1),
                m("rowNo", 4, "team", "리테일1팀", "channel", "대형마트", "customer", "이마트", "category", "장려금", "item", "진열장려금", "amount", 2),
                m("rowNo", 5, "channel", "대형마트", "category", "장려금", "item", "공통", "amount", 1),
                m("rowNo", 6, "channel", "대형마트", "customer", "(채널 공통)", "category", "장려금", "item", "공통", "amount", 1)));
        assertEquals(2, c.errors().size(), joined(c));
        assertTrue(c.errors().get(0).startsWith("4행: 리테일1팀 · 대형마트 · 이마트 · 장려금 · 진열장려금 — 2행과 중복"), joined(c));
        assertTrue(c.errors().get(1).startsWith("6행: (팀 없음) · 대형마트 · (채널 공통)"), joined(c));   // 빈칸 = (채널 공통)
    }

    @Test void noDetailItem_flagged() {
        var c = HlAdExpenseService.check("202612", List.of(
                m("rowNo", 2, "team", "이커머스", "channel", "쿠팡", "customer", "쿠팡", "category", "장려금", "item", "(세부 없음)", "amount", 3)));
        assertTrue(c.ok(), joined(c));
        assertEquals("Y", c.rows().get(0).getNoDetail());
    }

    @Test void legacySplitRows_stillCountedByTeam() {
        // 예전 원본 파일 업로드로 저장된 배분 행도 팀별 합계에 그대로 반영
        HlAdExpense old = HlAdExpense.builder().ym("202612").salesTeam("리테일1,2팀").channel("대리점").customer("대리점")
                .category("비용").itemName("x").amount(d("35000000")).retail1Ratio(d("0.4")).teamSplit(HlAdExpense.SPLIT).noDetail(false).build();
        @SuppressWarnings("unchecked") List<Map<String, Object>> teams = (List<Map<String, Object>>) HlAdExpenseService.totals(List.of(old)).get("teams");
        assertEquals(List.of("리테일1팀", "리테일2팀"), teams.stream().map(x -> x.get("team")).toList());
        assertEquals(0, d("14000000").compareTo((BigDecimal) teams.get(0).get("costAmt")));
    }

    @Test void edit_clearsLegacySplit() {
        HlAdExpense old = HlAdExpense.builder().ym("202612").rowNo(9).salesTeam("리테일1,2팀").channel("대리점").customer("대리점")
                .category("비용").itemName("x").amount(d("35000000")).retail1Ratio(d("0.4")).teamSplit(HlAdExpense.SPLIT).noDetail(false).build();
        List<String> errs = new ArrayList<>();
        HlAdExpense n = HlAdExpenseService.toRow("202612", m("team", "리테일1팀", "channel", "대리점", "customer", "대리점", "category", "비용", "item", "x", "amount", 20), "", errs);
        assertTrue(errs.isEmpty(), errs.toString());
        old.edit(n);
        assertEquals("리테일1팀", old.getSalesTeam());
        assertEquals(0, d("20000000").compareTo(old.getAmount()));
        assertNull(old.getTeamSplit());
        assertNull(old.getRetail1Amt());
        assertEquals(9, old.getRowNo());
    }
}
