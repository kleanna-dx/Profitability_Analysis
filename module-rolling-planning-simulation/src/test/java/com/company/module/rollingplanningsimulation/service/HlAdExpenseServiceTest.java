package com.company.module.rollingplanningsimulation.service;

import com.company.module.rollingplanningsimulation.entity.HlAdExpense;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** HL 장려금·마케팅비 (광고판촉비 파일) 검사·배분·합계 — 테스트 전용 값 (금액 단위: 파일 백만원) */
class HlAdExpenseServiceTest {
    static BigDecimal d(String v) { return new BigDecimal(v); }
    static Map<String, Object> m(Object... kv) { Map<String, Object> x = new HashMap<>(); for (int i = 0; i < kv.length; i += 2) x.put((String) kv[i], kv[i + 1]); return x; }
    static List<String> codes(HlAdExpenseService.Checked c) { return c.alerts().stream().map(HlAdExpenseService.Alert::code).toList(); }

    @Test void millionToWon_brandIsCommonLine_zeroSkipped() {
        var c = HlAdExpenseService.check("202612", m(
                "brandAmt", 150, "brandRow", 11,
                "blocks", List.of(m("row", 146, "customer", "롯데마트", "incentiveSum", 45, "costSum", 15.8)),
                "rows", List.of(
                        m("rowNo", 150, "blockRow", 146, "team", "리테일3팀", "channel", "대형마트", "customer", "롯데마트", "category", "장려금", "item", "진열장려금", "amount", 34.5),
                        m("rowNo", 151, "blockRow", 146, "team", "리테일3팀", "customer", "롯데마트", "category", "장려금", "item", "신상품장려금", "amount", 10.5),
                        m("rowNo", 156, "blockRow", 146, "team", "리테일3팀", "customer", "롯데마트", "category", "비용", "mid", "계약수수료", "small", "물류비", "item", "물류비", "amount", 15.8),
                        m("rowNo", 157, "blockRow", 146, "team", "리테일3팀", "customer", "롯데마트", "category", "비용", "item", "행사비", "amount", 0))));
        assertTrue(c.ok(), c.errors().toString());
        assertTrue(c.alerts().isEmpty(), c.alerts().toString());
        assertEquals(4, c.rows().size());                                       // 0원 줄 제외 + 브랜드 1줄
        assertEquals(0, d("34500000").compareTo(c.rows().get(0).getAmount()));  // 백만원 → 원
        HlAdExpense brand = c.rows().get(3);
        assertEquals(HlAdExpense.BRAND, brand.getCategory());
        assertNull(brand.getCustomer());
        assertEquals(0, d("150000000").compareTo(brand.getAmount()));

        Map<String, Object> t = HlAdExpenseService.totals(c.rows());
        assertEquals(0, d("45000000").compareTo((BigDecimal) t.get("incentiveAmt")));
        assertEquals(0, d("15800000").compareTo((BigDecimal) t.get("costAmt")));
        assertEquals(0, d("165800000").compareTo((BigDecimal) t.get("marketingAmt")));   // 비용 + 브랜드 → STEP5 마케팅비
    }

    @Test void A_teamCellsNotEqualAmount_keepAmount_splitByRatio() {
        // 대리점 생리대장려금: 리테일1 12 + 리테일2 25 = 37 / 금액 35 → 금액 유지, 12:25 로 배분
        var c = HlAdExpenseService.check("202612", m("rows", List.of(
                m("rowNo", 65, "team", "리테일1,2팀", "customer", "대리점", "category", "비용", "item", "생리대장려금", "amount", 35, "r1", 12, "r2", 25),
                m("rowNo", 66, "team", "리테일1,2팀", "customer", "대리점", "category", "비용", "item", "판촉인건비", "amount", 6, "r1", 6, "r2", 0))));
        assertEquals(List.of("A"), codes(c));
        assertTrue(c.alerts().get(0).text().contains("65행: 대리점 생리대장려금  리테일1 12.0 + 리테일2 25.0 = 37.0 / 금액 35.0"), c.alerts().toString());
        HlAdExpense e = c.rows().get(0);
        assertEquals(HlAdExpense.SPLIT, e.getTeamSplit());
        assertEquals(0, d("35000000").compareTo(e.getAmount()));
        assertEquals(0, d("11351351").compareTo(e.getRetail1Amt()));                 // 35,000,000 × 12/37
        assertEquals(0, e.getAmount().compareTo(e.getRetail1Amt().add(e.getRetail2Amt())));   // 두 팀 합 = 금액
        HlAdExpense one = c.rows().get(1);                                          // 리테일1 100%
        assertEquals(0, d("6000000").compareTo(one.getRetail1Amt()));
        assertEquals(0, BigDecimal.ZERO.compareTo(one.getRetail2Amt()));

        Map<String, Object> t = HlAdExpenseService.totals(c.rows());
        @SuppressWarnings("unchecked") List<Map<String, Object>> teams = (List<Map<String, Object>>) t.get("teams");
        assertEquals(List.of("리테일1팀", "리테일2팀"), teams.stream().map(x -> x.get("team")).toList());
    }

    @Test void B_twoTeamsButBlank_unassigned() {
        var c = HlAdExpenseService.check("202612", m("rows", List.of(
                m("rowNo", 68, "team", "리테일1,2팀", "customer", "대리점", "category", "비용", "item", "EDI수수료(서원)", "amount", 0.03))));
        assertEquals(List.of("B"), codes(c));
        assertTrue(c.alerts().get(0).text().endsWith("금액 0.030"), c.alerts().get(0).text());
        HlAdExpense e = c.rows().get(0);
        assertEquals(HlAdExpense.UNASSIGNED, e.getTeamSplit());
        assertNull(e.getRetail1Amt());
        assertEquals(0, d("30000").compareTo(e.getAmount()));
        @SuppressWarnings("unchecked") List<Map<String, Object>> teams = (List<Map<String, Object>>) HlAdExpenseService.totals(c.rows()).get("teams");
        assertEquals("팀 미배분 (리테일1,2팀)", teams.get(0).get("team"));
    }

    @Test void C_detailSumNotEqualFileSum_saveDetail() {
        // 우아한형제들: 광고비 20 인데 파일 비용+ 0 / 장려금은 맞음
        var c = HlAdExpenseService.check("202611", m(
                "blocks", List.of(m("row", 380, "customer", "우아한형제들", "incentiveSum", 2, "costSum", 0)),
                "rows", List.of(
                        m("rowNo", 382, "blockRow", 380, "customer", "우아한형제들", "category", "장려금", "item", "장려금", "amount", 2),
                        m("rowNo", 384, "blockRow", 380, "customer", "우아한형제들", "category", "비용", "item", "광고비", "amount", 20))));
        assertEquals(List.of("C"), codes(c));
        assertEquals("380행: 우아한형제들 비용  세부 합 20.0 / 합계 줄 0.0", c.alerts().get(0).text());
        assertEquals(0, d("20000000").compareTo(c.rows().get(1).getAmount()));     // 세부 합으로 저장
    }

    @Test void C_noDetailCustomer_storedAsOneLine_noAlert() {
        var c = HlAdExpenseService.check("202611", m(
                "blocks", List.of(m("row", 72, "customer", "신세기", "incentiveSum", 26, "costSum", 0)),
                "rows", List.of(m("rowNo", 74, "blockRow", 72, "team", "리테일1팀", "customer", "신세기", "category", "장려금",
                        "item", "(세부 없음 — 장려금 합계)", "amount", 26, "noDetail", true))));
        assertTrue(c.alerts().isEmpty(), c.alerts().toString());
        assertEquals("Y", c.rows().get(0).getNoDetail());
    }

    @Test void F_rowCustomerDiffers_groupedOnce_saveBlockName() {
        var c = HlAdExpenseService.check("202610", m("rows", List.of(
                m("rowNo", 446, "customer", "올리브영 위수탁", "rowCustomer", "카카오", "category", "비용", "item", "광고비,행사비", "amount", 12),
                m("rowNo", 447, "customer", "올리브영 위수탁", "rowCustomer", "카카오", "category", "비용", "item", "수수료", "amount", 15.6),
                m("rowNo", 448, "customer", "카카오", "rowCustomer", "카카오", "category", "비용", "item", "수수료", "amount", 1))));
        assertEquals(List.of("F"), codes(c));
        assertEquals("446·447행: 거래처 칸 '카카오' / 묶음 이름 '올리브영 위수탁'", c.alerts().get(0).text());
        assertEquals("올리브영 위수탁", c.rows().get(0).getCustomer());
    }

    @Test void errors_badCategoryItemNumber() {
        var c = HlAdExpenseService.check("202612", m("brandAmt", "x", "rows", List.of(
                m("rowNo", 10, "category", "기타", "item", "A", "amount", 1),
                m("rowNo", 11, "category", "비용", "amount", 1),
                m("rowNo", 12, "category", "비용", "item", "광고비", "amount", "abc"))));
        String all = String.join("\n", c.errors());
        assertTrue(all.contains("10행: 구분은 장려금 또는 비용"), all);
        assertTrue(all.contains("11행: 세부항목이 비어 있습니다"), all);
        assertTrue(all.contains("12행: 광고비 금액이 숫자가 아닙니다"), all);
        assertTrue(all.contains("브랜드 금액이 숫자가 아닙니다"), all);
    }

    @Test void alertTypes_noteText() {
        assertEquals("금액 유지, 팀 칸 비율로 배분", HlAdExpenseService.ALERTS.get("A")[1]);
        assertEquals("팀 미배분", HlAdExpenseService.ALERTS.get("B")[1]);
        assertEquals("세부 합으로 저장", HlAdExpenseService.ALERTS.get("C")[1]);
        assertEquals("묶음 이름으로 저장", HlAdExpenseService.ALERTS.get("F")[1]);
    }
}
