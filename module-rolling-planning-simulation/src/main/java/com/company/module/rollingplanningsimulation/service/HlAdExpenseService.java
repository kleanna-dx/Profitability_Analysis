package com.company.module.rollingplanningsimulation.service;

import com.company.module.rollingplanningsimulation.entity.HlAdExpense;
import com.company.module.rollingplanningsimulation.entity.HlAdExpenseUpload;
import com.company.module.rollingplanningsimulation.entity.HlSalesClose;
import com.company.module.rollingplanningsimulation.repository.HlAdExpenseRepository;
import com.company.module.rollingplanningsimulation.repository.HlAdExpenseUploadRepository;
import com.company.module.rollingplanningsimulation.support.AuditSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * HL 장려금·마케팅비 — 광고판촉비 파일('종합_거래처별')을 그대로 올림.
 * <p>화면이 머리글·행 이름으로 고른 년월 열만 읽어 보내고(셀 주소 안 씀), 서버가 검사·원 환산·팀 배분 후 그 달만 교체 저장.</p>
 *
 * <pre>
 * 금액      = 파일 값(백만원) × 1,000,000 → 원
 * 팀 배분   = 리테일1·2팀 공동 운영 거래처: 리테일1 비율 = 리테일1 ÷ (리테일1 + 리테일2), 금액 × 비율
 * 브랜드    = 사업부 '브랜드' 줄 — 거래처 없는 사업부 공통 1줄 (STEP5 마케팅비에 합침)
 * 세부 없음 = 거래처에 장려금+/비용+ 합계 줄만 있으면 "(세부 없음 — … 합계)" 1줄
 *
 * 확인 알림 (있으면 저장 전에 보여주고, [이대로 저장]을 눌러야 저장)
 *   A 팀 칸 합 ≠ 금액        → 금액 유지, 팀 칸 비율로 배분
 *   B 팀 칸 비어 있음        → 팀 미배분
 *   C 세부 합 ≠ 합계 줄      → 세부 합으로 저장
 *   F 거래처 칸 ≠ 묶음 이름  → 묶음 이름으로 저장
 * </pre>
 */
@Service
@RequiredArgsConstructor
public class HlAdExpenseService {

    private final HlAdExpenseRepository repo;
    private final HlAdExpenseUploadRepository uploadRepo;
    private final HlSalesService sales;
    private final AuditSupport auditSupport;

    static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);
    /** 비교 허용 오차 (백만원) = 1,000원 */
    static final BigDecimal TOL = new BigDecimal("0.001");
    static final String BRAND_ITEM = "브랜드 (사업부 공통)";
    /** 채널 묶음(거래처 칸 빈 총매출+ 줄) 아래 세부항목의 거래처 이름 */
    static final String CHANNEL_COMMON = "(채널 공통)";

    /** 알림 코드 → {제목, 이대로 저장하면} */
    public static final Map<String, String[]> ALERTS = new LinkedHashMap<>();
    static {
        ALERTS.put("A", new String[]{"팀 칸 합 ≠ 금액", "금액 유지, 팀 칸 비율로 배분"});
        ALERTS.put("B", new String[]{"팀 칸 비어 있음", "팀 미배분"});
        ALERTS.put("C", new String[]{"세부 합 ≠ 합계 줄", "세부 합으로 저장"});
        ALERTS.put("F", new String[]{"거래처 칸 ≠ 묶음 이름", "묶음 이름으로 저장"});
    }

    public record Alert(String code, int row, String text) {}

    public record Checked(List<HlAdExpense> rows, List<String> errors, List<Alert> alerts) {
        public boolean ok() { return errors.isEmpty(); }
    }

    // ================================================================ 검사 (순수 함수 — 테스트 대상)

    /**
     * body = { brandAmt, brandRow, blocks:[{row,customer,incentiveSum,costSum}], rows:[{rowNo,blockRow,team,channel,customer,
     *          rowCustomer,category,mid,small,item,amount,r1,r2,noDetail}] } — 금액은 모두 백만원
     */
    @SuppressWarnings("unchecked")
    static Checked check(String ym, Map<String, Object> body) {
        List<String> errors = new ArrayList<>();
        List<Alert> alerts = new ArrayList<>();
        List<HlAdExpense> out = new ArrayList<>();
        List<Map<String, Object>> rows = (List<Map<String, Object>>) body.getOrDefault("rows", List.of());
        List<Map<String, Object>> blocks = (List<Map<String, Object>>) body.getOrDefault("blocks", List.of());
        if (rows == null) rows = List.of();
        if (blocks == null) blocks = List.of();

        Map<Integer, BigDecimal[]> detail = new HashMap<>();       // 묶음 행 → {장려금, 비용} 세부 합
        Map<Integer, boolean[]> hasDetail = new HashMap<>();
        Map<String, List<Integer>> nameDiff = new LinkedHashMap<>(); // "거래처 칸|묶음 이름" → 행들

        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> r = rows.get(i);
            Integer rowNo = intOf(r.get("rowNo"));
            String at = (rowNo != null ? rowNo + "행" : (i + 1) + "번째 줄") + ": ";
            String cat = HlSalesService.str(r.get("category"));
            String item = HlSalesService.str(r.get("item"));
            String cust = HlSalesService.str(r.get("customer"));
            String team = HlSalesService.str(r.get("team"));
            if (!HlAdExpense.INCENTIVE.equals(cat) && !HlAdExpense.COST.equals(cat)) { errors.add(at + "구분은 장려금 또는 비용이어야 합니다: " + cat); continue; }
            if (item == null) { errors.add(at + "세부항목이 비어 있습니다"); continue; }
            BigDecimal amt;
            try { amt = HlSalesService.num(r.get("amount")); }
            catch (NumberFormatException e) { errors.add(at + item + " 금액이 숫자가 아닙니다: " + r.get("amount")); continue; }
            if (amt == null || amt.signum() == 0) continue;
            BigDecimal r1 = optNum(r.get("r1")), r2 = optNum(r.get("r2"));
            boolean noDetail = Boolean.TRUE.equals(r.get("noDetail"));
            String label = (cust == null ? "" : cust + " ") + item;

            // 리테일1·2팀 공동 운영 → 팀 칸 비율로 배분
            boolean twoTeams = (team != null && team.contains("1,2")) || (pos(r1) && pos(r2));
            BigDecimal ratio = null; String split = null;
            if (twoTeams) {
                BigDecimal s = nz(r1).add(nz(r2));
                if (s.signum() > 0) {
                    ratio = nz(r1).divide(s, 10, RoundingMode.HALF_UP);
                    split = HlAdExpense.SPLIT;
                    if (s.subtract(amt).abs().compareTo(TOL) >= 0)
                        alerts.add(new Alert("A", rowNo == null ? 0 : rowNo, at + label + "  리테일1 " + m1(r1) + " + 리테일2 " + m1(r2) + " = " + m1(s) + " / 금액 " + m1(amt)));
                } else {
                    split = HlAdExpense.UNASSIGNED;
                    alerts.add(new Alert("B", rowNo == null ? 0 : rowNo, at + label + "  금액 " + m1(amt)));
                }
            }

            // 거래처 칸 이름이 묶음 이름과 다름
            String rowCust = HlSalesService.str(r.get("rowCustomer"));
            if (!noDetail && rowCust != null && cust != null && !CHANNEL_COMMON.equals(cust) && !rowCust.equals(cust))
                nameDiff.computeIfAbsent(rowCust + "|" + cust, k -> new ArrayList<>()).add(rowNo == null ? 0 : rowNo);

            Integer blockRow = intOf(r.get("blockRow"));
            if (!noDetail && blockRow != null) {
                BigDecimal[] d = detail.computeIfAbsent(blockRow, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
                boolean[] h = hasDetail.computeIfAbsent(blockRow, k -> new boolean[2]);
                int k = HlAdExpense.INCENTIVE.equals(cat) ? 0 : 1;
                d[k] = d[k].add(amt); h[k] = true;
            }
            out.add(HlAdExpense.builder().ym(ym).rowNo(rowNo).salesTeam(team).channel(HlSalesService.str(r.get("channel")))
                    .customer(cust).category(cat).midClass(HlSalesService.str(r.get("mid"))).smallClass(HlSalesService.str(r.get("small")))
                    .itemName(item).amount(amt.multiply(MILLION)).retail1Ratio(ratio).teamSplit(split).noDetail(noDetail).build());
        }

        // C — 세부 합 ≠ 거래처 합계 줄 (세부가 있는 거래처만)
        for (Map<String, Object> b : blocks) {
            Integer row = intOf(b.get("row"));
            if (row == null || !hasDetail.containsKey(row)) continue;
            String cust = HlSalesService.str(b.get("customer"));
            for (int k = 0; k < 2; k++) {
                if (!hasDetail.get(row)[k]) continue;
                BigDecimal file = nz(optNum(b.get(k == 0 ? "incentiveSum" : "costSum")));
                BigDecimal mine = detail.get(row)[k];
                if (mine.subtract(file).abs().compareTo(TOL) >= 0)
                    alerts.add(new Alert("C", row, row + "행: " + cust + " " + (k == 0 ? "장려금" : "비용") + "  세부 합 " + m1(mine) + " / 합계 줄 " + m1(file)));
            }
        }
        // F — 같은 이름 쌍은 한 줄로
        nameDiff.forEach((k, rs) -> {
            String[] p = k.split("\\|", 2);
            alerts.add(new Alert("F", rs.get(0), rs.stream().map(String::valueOf).reduce((a, b) -> a + "·" + b).orElse("") + "행: 거래처 칸 '" + p[0] + "' / 묶음 이름 '" + p[1] + "'"));
        });

        // 브랜드 — 사업부 공통 (거래처 없음)
        BigDecimal brand;
        try { brand = HlSalesService.num(body.get("brandAmt")); }
        catch (NumberFormatException e) { errors.add("브랜드 금액이 숫자가 아닙니다: " + body.get("brandAmt")); brand = null; }
        if (brand != null && brand.signum() != 0)
            out.add(HlAdExpense.builder().ym(ym).rowNo(intOf(body.get("brandRow"))).category(HlAdExpense.BRAND)
                    .itemName(BRAND_ITEM).amount(brand.multiply(MILLION)).noDetail(false).build());

        alerts.sort(Comparator.comparing(Alert::code).thenComparingInt(Alert::row));
        return new Checked(out, errors, alerts);
    }

    // ================================================================ 조회·업로드

    public Map<String, Object> view(Object ymRaw) {
        String ym = HlSalesService.requireYm(ymRaw);
        List<HlAdExpense> rows = repo.findByYmOrderByRowNoAscExpenseIdAsc(ym);
        Map<String, Object> res = totals(rows);
        res.put("ym", ym);
        res.put("rows", rows);
        res.put("upload", uploadRepo.findFirstByYmOrderByUploadIdDesc(ym).orElse(null));
        res.put("closed", sales.isClosed(ym, HlSalesClose.ALL_TEAMS, HlSalesClose.EXPENSE));
        return res;
    }

    /** 합계 + 팀별 (리테일1·2 배분 반영, 미배분은 따로) */
    static Map<String, Object> totals(List<HlAdExpense> rows) {
        BigDecimal inc = BigDecimal.ZERO, cost = BigDecimal.ZERO, brand = BigDecimal.ZERO;
        Map<String, BigDecimal[]> byTeam = new LinkedHashMap<>();
        for (HlAdExpense e : rows) {
            int k;
            if (HlAdExpense.INCENTIVE.equals(e.getCategory())) { inc = inc.add(e.getAmount()); k = 0; }
            else if (HlAdExpense.COST.equals(e.getCategory())) { cost = cost.add(e.getAmount()); k = 1; }
            else { brand = brand.add(e.getAmount()); k = 2; }
            if (HlAdExpense.SPLIT.equals(e.getTeamSplit())) {
                addTeam(byTeam, "리테일1팀", k, e.getRetail1Amt());
                addTeam(byTeam, "리테일2팀", k, e.getRetail2Amt());
            } else if (HlAdExpense.UNASSIGNED.equals(e.getTeamSplit())) {
                addTeam(byTeam, "팀 미배분 (" + e.getSalesTeam() + ")", k, e.getAmount());
            } else {
                addTeam(byTeam, k == 2 ? "사업부 공통" : (e.getSalesTeam() == null ? "(팀 없음)" : e.getSalesTeam()), k, e.getAmount());
            }
        }
        List<Map<String, Object>> teams = new ArrayList<>();
        byTeam.forEach((t, v) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("team", t); m.put("incentiveAmt", v[0]); m.put("costAmt", v[1]); m.put("brandAmt", v[2]);
            teams.add(m);
        });
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("incentiveAmt", inc);
        r.put("costAmt", cost);
        r.put("brandAmt", brand);
        r.put("marketingAmt", cost.add(brand));   // STEP5 마케팅비 = 비용 + 브랜드
        r.put("teams", teams);
        return r;
    }

    private static void addTeam(Map<String, BigDecimal[]> m, String team, int k, BigDecimal v) {
        if (v == null) return;
        BigDecimal[] a = m.computeIfAbsent(team, x -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
        a[k] = a[k].add(v);
    }

    /**
     * 업로드 — 확인 알림이 있고 confirm 이 아니면 저장하지 않고 알림만 돌려줌.
     * 저장 = 그 년월만 교체 (이전 행 소프트 삭제 후 새로 등록) + 업로드 이력
     */
    @Transactional
    public Map<String, Object> upload(Map<String, Object> body) {
        String ym = HlSalesService.requireYm(body.get("ym"));
        if (sales.isClosed(ym, HlSalesClose.ALL_TEAMS, HlSalesClose.EXPENSE))
            throw new IllegalStateException(ym.substring(0, 4) + "." + ym.substring(4) + " 장려금·마케팅비는 마감되었습니다 — 마감 해제 후 올리세요");
        Checked c = check(ym, body);
        Map<String, Object> res = new LinkedHashMap<>();
        if (!c.ok()) { res.put("ok", false); res.put("errors", c.errors()); return res; }
        if (c.rows().isEmpty()) { res.put("ok", false); res.put("errors", List.of("올릴 금액이 없습니다 — 고른 년월 열이 비어 있는지 확인하세요")); return res; }
        Map<String, Object> t = totals(c.rows());
        if (!c.alerts().isEmpty() && !Boolean.TRUE.equals(body.get("confirm"))) {
            res.put("ok", false);
            res.put("needConfirm", true);
            res.put("alerts", c.alerts());
            res.put("alertTypes", ALERTS);
            res.put("preview", t);
            res.put("rowCount", c.rows().size());
            return res;
        }
        int removed = 0;
        for (HlAdExpense old : repo.findByYmOrderByRowNoAscExpenseIdAsc(ym)) { auditSupport.softDelete(repo, old.getExpenseId()); removed++; }
        repo.saveAll(c.rows());
        StringBuilder log = new StringBuilder();
        for (Alert a : c.alerts()) log.append('[').append(a.code()).append("] ").append(a.text()).append(" → ").append(ALERTS.get(a.code())[1]).append('\n');
        uploadRepo.save(HlAdExpenseUpload.builder().ym(ym).fileName(HlSalesService.str(body.get("fileName")))
                .valueKind(HlSalesService.str(body.get("valueKind"))).rowCount(c.rows().size())
                .incentiveAmt((BigDecimal) t.get("incentiveAmt")).costAmt((BigDecimal) t.get("costAmt")).brandAmt((BigDecimal) t.get("brandAmt"))
                .alertCount(c.alerts().size()).alerts(log.length() == 0 ? null : log.toString()).build());
        res.put("ok", true);
        res.put("saved", c.rows().size());
        res.put("removed", removed);
        res.put("alertCount", c.alerts().size());
        res.putAll(t);
        return res;
    }

    // ================================================================ 공통

    private static BigDecimal optNum(Object o) {
        try { return HlSalesService.num(o); } catch (NumberFormatException e) { return null; }
    }
    private static boolean pos(BigDecimal v) { return v != null && v.signum() > 0; }
    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
    private static Integer intOf(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.intValue();
        try { return Integer.valueOf(o.toString().trim()); } catch (NumberFormatException e) { return null; }
    }
    /** 백만원 소수 1자리 (0.1 미만은 3자리 — 0.03 이 0.0 으로 보이지 않게) */
    static String m1(BigDecimal v) {
        BigDecimal x = nz(v);
        return String.format(x.signum() != 0 && x.abs().compareTo(new BigDecimal("0.1")) < 0 ? "%,.3f" : "%,.1f", x);
    }
}
