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
import java.util.*;

/**
 * HL 장려금·마케팅비 — 업로드 양식(한 줄 = 저장되는 한 줄) + 화면 편집(한 줄 추가·수정·삭제).
 *
 * <pre>
 * 양식 칸   = 년월 · 팀 · 채널 · 거래처 · 구분 · 중분류 · 소분류 · 세부항목 · 금액(백만원)
 * 금액      = 백만원 × 1,000,000 → 원. 0·빈칸 줄은 저장 안 함
 * 구분      = 장려금 / 비용 / 브랜드 (브랜드 = 사업부 공통: 팀·채널·거래처 비움, STEP5 마케팅비에 합침)
 * 거래처    = 비우면 (채널 공통)
 * 중복      = 년월 + 팀 + 채널 + 거래처 + 구분 + 세부항목
 * 공동 운영 거래처 = 팀별로 두 줄
 * 업로드    = 그 년월 통째 교체 / 화면 편집 = 한 줄씩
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
    /** 거래처 칸이 빈 줄의 거래처 이름 */
    static final String CHANNEL_COMMON = "(채널 공통)";
    static final String NO_DETAIL_PREFIX = "(세부 없음";
    static final String FORM = "양식";

    public record Checked(List<HlAdExpense> rows, List<String> errors) {
        public boolean ok() { return errors.isEmpty(); }
    }

    // ================================================================ 검사 (순수 함수 — 테스트 대상)

    /** 한 줄 검사 → 행 (금액 0·빈칸이면 null). at = "5행: " 같은 앞말 */
    static HlAdExpense toRow(String ym, Map<String, Object> r, String at, List<String> errors) {
        String rowYm = HlSalesService.str(r.get("ym"));
        if (rowYm != null) {
            String n = PurchasePlanService.normYm(rowYm);
            if (n == null) { errors.add(at + "년월 형식이 올바르지 않습니다 (YYYYMM): " + rowYm); return null; }
            if (!n.equals(ym)) { errors.add(at + "년월 " + n + " ≠ 고른 년월 " + ym); return null; }
        }
        String cat = HlSalesService.str(r.get("category"));
        String team = HlSalesService.str(r.get("team"));
        String channel = HlSalesService.str(r.get("channel"));
        String cust = HlSalesService.str(r.get("customer"));
        String item = HlSalesService.str(r.get("item"));
        BigDecimal amt;
        try { amt = HlSalesService.num(r.get("amount")); }
        catch (NumberFormatException e) { errors.add(at + "금액이 숫자가 아닙니다: " + r.get("amount")); return null; }

        int before = errors.size();
        if (cat == null) errors.add(at + "구분이 비어 있습니다 (장려금 / 비용 / 브랜드)");
        else if (!HlAdExpense.INCENTIVE.equals(cat) && !HlAdExpense.COST.equals(cat) && !HlAdExpense.BRAND.equals(cat))
            errors.add(at + "구분은 장려금 / 비용 / 브랜드 중 하나여야 합니다: " + cat);
        if (item == null) errors.add(at + "세부항목이 비어 있습니다");
        if (HlAdExpense.BRAND.equals(cat)) {
            if (team != null || channel != null || cust != null) errors.add(at + "브랜드(사업부 공통)는 팀·채널·거래처를 비워야 합니다");
        } else if (cat != null && channel == null) errors.add(at + "채널이 비어 있습니다");
        if (errors.size() > before) return null;
        if (amt == null || amt.signum() == 0) return null;

        boolean brand = HlAdExpense.BRAND.equals(cat);
        return HlAdExpense.builder().ym(ym).salesTeam(team).channel(channel)
                .customer(brand ? null : (cust == null ? CHANNEL_COMMON : cust)).category(cat)
                .midClass(HlSalesService.str(r.get("mid"))).smallClass(HlSalesService.str(r.get("small")))
                .itemName(item).amount(amt.multiply(MILLION)).noDetail(item.startsWith(NO_DETAIL_PREFIX)).build();
    }

    static String key(HlAdExpense e) {
        return String.join("|", Objects.toString(e.getSalesTeam(), ""), Objects.toString(e.getChannel(), ""),
                Objects.toString(e.getCustomer(), ""), e.getCategory(), e.getItemName());
    }

    static String label(HlAdExpense e) {
        if (HlAdExpense.BRAND.equals(e.getCategory())) return "브랜드 · " + e.getItemName();
        return Objects.toString(e.getSalesTeam(), "(팀 없음)") + " · " + e.getChannel() + " · " + e.getCustomer()
                + " · " + e.getCategory() + " · " + e.getItemName();
    }

    /** 양식 업로드 검사 — rows = [{rowNo, ym, team, channel, customer, category, mid, small, item, amount(백만원)}] */
    static Checked check(String ym, List<Map<String, Object>> rows) {
        List<String> errors = new ArrayList<>();
        List<HlAdExpense> out = new ArrayList<>();
        Map<String, Integer> seen = new HashMap<>();
        if (rows == null) rows = List.of();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> r = rows.get(i);
            Integer rowNo = intOf(r.get("rowNo"));
            int no = rowNo != null ? rowNo : i + 2;
            String at = no + "행: ";
            HlAdExpense e = toRow(ym, r, at, errors);
            if (e == null) continue;
            Integer first = seen.putIfAbsent(key(e), no);
            if (first != null) { errors.add(at + label(e) + " — " + first + "행과 중복"); continue; }
            e = HlAdExpense.builder().ym(ym).rowNo(no).salesTeam(e.getSalesTeam()).channel(e.getChannel()).customer(e.getCustomer())
                    .category(e.getCategory()).midClass(e.getMidClass()).smallClass(e.getSmallClass()).itemName(e.getItemName())
                    .amount(e.getAmount()).noDetail("Y".equals(e.getNoDetail())).build();
            out.add(e);
        }
        return new Checked(out, errors);
    }

    // ================================================================ 조회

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

    /** 드롭다운 목록 — 저장된 값 + HL 판매계획 영업팀 (고정 목록 없음, 새 값은 그냥 입력) */
    public Map<String, Object> masters() {
        TreeSet<String> teams = new TreeSet<>(repo.findTeams());
        teams.addAll(sales.teams());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("teams", new ArrayList<>(teams));
        m.put("channels", repo.findChannels());
        m.put("categories", List.of(HlAdExpense.INCENTIVE, HlAdExpense.COST, HlAdExpense.BRAND));
        return m;
    }

    /** 합계 + 팀별 (예전 원본 파일 업로드 데이터의 리테일1·2 배분 반영) */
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

    // ================================================================ 저장

    private void assertOpen(String ym) {
        if (sales.isClosed(ym, HlSalesClose.ALL_TEAMS, HlSalesClose.EXPENSE))
            throw new IllegalStateException(ym.substring(0, 4) + "." + ym.substring(4) + " 장려금·마케팅비는 마감되었습니다 — 마감 해제 후 고치세요");
    }

    /** 양식 업로드 — 오류가 하나라도 있으면 저장 안 함. 저장 = 그 년월 통째 교체 + 업로드 이력 */
    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String, Object> upload(Map<String, Object> body) {
        String ym = HlSalesService.requireYm(body.get("ym"));
        assertOpen(ym);
        Checked c = check(ym, (List<Map<String, Object>>) body.get("rows"));
        Map<String, Object> res = new LinkedHashMap<>();
        if (!c.ok()) { res.put("ok", false); res.put("errors", c.errors()); return res; }
        if (c.rows().isEmpty()) { res.put("ok", false); res.put("errors", List.of("올릴 금액이 없습니다 — 금액 칸이 비어 있는지 확인하세요")); return res; }
        int removed = 0;
        for (HlAdExpense old : repo.findByYmOrderByRowNoAscExpenseIdAsc(ym)) { auditSupport.softDelete(repo, old.getExpenseId()); removed++; }
        repo.saveAll(c.rows());
        Map<String, Object> t = totals(c.rows());
        uploadRepo.save(HlAdExpenseUpload.builder().ym(ym).fileName(HlSalesService.str(body.get("fileName")))
                .valueKind(FORM).rowCount(c.rows().size())
                .incentiveAmt((BigDecimal) t.get("incentiveAmt")).costAmt((BigDecimal) t.get("costAmt")).brandAmt((BigDecimal) t.get("brandAmt"))
                .alertCount(0).alerts(null).build());
        res.put("ok", true);
        res.put("saved", c.rows().size());
        res.put("removed", removed);
        res.putAll(t);
        return res;
    }

    /** 화면에서 한 줄 추가(id = null)·수정. 금액 = 백만원 */
    @Transactional
    public HlAdExpense save(Long id, Map<String, Object> body) {
        HlAdExpense old = null;
        String ym;
        if (id != null) {
            old = repo.findById(id).orElseThrow(() -> new IllegalArgumentException("데이터를 찾을 수 없습니다: " + id));
            ym = old.getYm();
        } else ym = HlSalesService.requireYm(body.get("ym"));
        assertOpen(ym);
        Map<String, Object> b = new HashMap<>(body);
        b.remove("ym");
        List<String> errors = new ArrayList<>();
        HlAdExpense e = toRow(ym, b, "", errors);
        if (!errors.isEmpty()) throw new IllegalArgumentException(String.join(" / ", errors));
        if (e == null) throw new IllegalArgumentException("금액을 입력하세요 (0은 저장 안 함 — 지우려면 [삭제])");
        List<HlAdExpense> rows = repo.findByYmOrderByRowNoAscExpenseIdAsc(ym);
        String k = key(e);
        for (HlAdExpense x : rows)
            if (!Objects.equals(x.getExpenseId(), id) && key(x).equals(k))
                throw new IllegalStateException("같은 줄이 이미 있습니다: " + label(e) + " — 그 줄을 고치세요");
        if (old != null) { old.edit(e); return repo.save(old); }
        int next = rows.stream().map(HlAdExpense::getRowNo).filter(Objects::nonNull).max(Integer::compare).orElse(1) + 1;
        HlAdExpense n = HlAdExpense.builder().ym(ym).rowNo(next).salesTeam(e.getSalesTeam()).channel(e.getChannel()).customer(e.getCustomer())
                .category(e.getCategory()).midClass(e.getMidClass()).smallClass(e.getSmallClass()).itemName(e.getItemName())
                .amount(e.getAmount()).noDetail("Y".equals(e.getNoDetail())).build();
        return repo.save(n);
    }

    @Transactional
    public void delete(Long id) {
        HlAdExpense e = repo.findById(id).orElseThrow(() -> new IllegalArgumentException("데이터를 찾을 수 없습니다: " + id));
        assertOpen(e.getYm());
        auditSupport.softDelete(repo, id);
    }

    // ================================================================ 공통

    private static Integer intOf(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.intValue();
        try { return Integer.valueOf(o.toString().trim()); } catch (NumberFormatException e) { return null; }
    }
}
