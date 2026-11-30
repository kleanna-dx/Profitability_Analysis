package com.company.module.rollingplanningsimulation.service;

import com.company.module.rollingplanningsimulation.entity.DailyOperation;
import com.company.module.rollingplanningsimulation.entity.PwLineKw;
import com.company.module.rollingplanningsimulation.entity.PwMonthBasis;
import com.company.module.rollingplanningsimulation.repository.DailyOperationRepository;
import com.company.module.rollingplanningsimulation.repository.PwLineKwRepository;
import com.company.module.rollingplanningsimulation.repository.PwMonthBasisRepository;
import com.company.module.rollingplanningsimulation.repository.UnitRepository;
import com.company.module.rollingplanningsimulation.service.PowerBillCalculator.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.*;

/**
 * 공장 통합 전력비 (엑셀 방식) — 한전 고지서가 공장 하나로 나오므로 PS·HL 호기를 합쳐 계산하고 호기별로 나눔.
 *
 * <ul>
 *   <li>호기: 그 달 [기준정보 › 호기별 전력 kW]에 등록된 호기 (PS·HL)</li>
 *   <li>가동시간: [기준정보 › 일별 가동시간] 합계 — 에너지비와 같은 규칙 (등록된 날 = 등록 시간, 운휴 = 0, 등록 안 된 날 = 24시간)</li>
 *   <li>생산량: 에너지비와 같은 규칙 ({@link PowerSimService#divisionQty}) — 원단위 계산에만 사용 (생산량을 바꿔도 전력비 총액은 그대로)</li>
 *   <li>월 기준정보: [기준정보 › 월 전력 기준정보] (공장 공통)</li>
 *   <li>생산계획이 확정되지 않았으면 미확정(provisional) 표시를 붙여 계산</li>
 * </ul>
 * 계산 = {@link PowerBillCalculator}. 저장하지 않음.
 */
@Service
@RequiredArgsConstructor
public class PlantPowerService {

    static final BigDecimal H24 = BigDecimal.valueOf(24);
    /** 라미네이팅 전력비를 붙이는 사업부 (제지 공정) */
    public static final String LAMINATING_DIVISION = "PS";

    private final PowerSimService powerSim;
    private final PwMonthBasisRepository basisRepo;
    private final PwLineKwRepository kwRepo;
    private final DailyOperationRepository dailyRepo;
    private final UnitRepository unitRepo;

    static String low(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT); }

    static Basis toBasis(PwMonthBasis b) {
        if (b == null) return new Basis(null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, false, null, null, null, null, null);
        return new Basis(b.getSaturdays(), b.getHolidays(), b.getBaseRate(), b.getLightRate(), b.getMidRate(), b.getPeakRate(),
                b.getClimateRate(), b.getFuelAdjRate(), b.getRateIncrease(), b.getPeakDemandKw(), b.getDiffRate(), b.getPowerFactor(),
                b.getLightHourlyKwh(), b.getMidHourlyKwh(), b.getPeakHourlyKwh(), b.getEssChargeKwh(), b.getEssDischargeKwh(),
                "Y".equalsIgnoreCase(b.getEssPeakReductionYn()), b.getLaminatingKwh(),
                b.getSpcManualKrw(), b.getDrKrw(), b.getBoilerDeductKrw(), b.getOtherCompKrw());
    }

    /**
     * 일별 가동시간 → 월 가동시간. 등록된 날 = 등록 시간(운휴·0 이하 = 0, 24 초과 = 24), 등록 안 된 날 = 24시간.
     * 한 번도 등록하지 않은 호기 = 전 일자 24시간 (registered = false → 경고).
     */
    static BigDecimal monthRunHours(int days, Map<Integer, BigDecimal> dayHours) {
        BigDecimal sum = BigDecimal.ZERO;
        for (int d = 1; d <= days; d++) {
            BigDecimal h = dayHours == null ? null : dayHours.get(d);
            sum = sum.add(h == null ? H24 : h);
        }
        return sum;
    }

    /**
     * body: {ym, division(보고 있는 사업부 — P/L 입력 생산량을 쓸 사업부), machine(ALL/호기), products:[{product, plan, sim}]}
     * 응답: base(생산계획 기준) / sim(P/L 입력 반영) 결과 — 전력비 총액은 같고 원단위만 다름, 사업부 합계, P/L 금액, 경고
     */
    public Map<String, Object> calculate(Map<String, Object> body) {
        String ym = PowerSimService.ym(body.get("ym"));
        String viewDiv = PowerSimService.str(body.get("division")) == null ? null : PowerSimService.division(body.get("division"));
        String machine = PowerSimService.str(body.get("machine"));
        List<PowerSimService.ProductSim> products = new ArrayList<>();
        if (body.get("products") instanceof List<?> l)
            for (Object o : l) if (o instanceof Map<?, ?> m) {
                BigDecimal sim = PowerSimService.num(m.get("sim"), "지종 시뮬 생산량");
                if (sim != null && sim.signum() < 0) throw new IllegalArgumentException("시뮬 생산량은 0 이상이어야 합니다: " + m.get("product"));
                products.add(new PowerSimService.ProductSim(PowerSimService.str(m.get("product")), PowerSimService.num(m.get("plan"), "지종 생산계획"), sim));
            }
        int y = Integer.parseInt(ym.substring(0, 4)), mo = Integer.parseInt(ym.substring(4));
        int days = YearMonth.of(y, mo).lengthOfMonth();
        String ymTxt = y + "." + ym.substring(4);
        List<String> warnings = new ArrayList<>(), notes = new ArrayList<>();

        PwMonthBasis pb = basisRepo.findFirstByYm(ym).orElse(null);
        if (pb == null) warnings.add(ymTxt + " 월 전력 기준정보가 없습니다 — [기준정보 › 월 전력 기준정보]에 요금 단가·최대수요전력·ESS·정산금을 등록하세요 (미등록 항목은 0으로 계산)");
        Basis basis = toBasis(pb);

        List<Machine> baseMs = new ArrayList<>(), simMs = new ArrayList<>();
        Map<String, Object> sources = new LinkedHashMap<>();
        boolean provisional = false;
        for (String div : PurchasePlanService.DIVISIONS) {
            boolean me = div.equals(viewDiv);
            PowerSimService.DivQty q = powerSim.divisionQty(div, ym, me ? products : List.of(), me ? machine : null);
            sources.put(div, q.source());
            if (!"LOCKED".equals(q.source().get("code"))) provisional = true;
            for (String w : q.warnings()) if (!w.contains("1EA 중량")) warnings.add(w);   // 1EA 중량 경고는 에너지비(톤 환산)용

            Map<String, String> names = new HashMap<>();
            unitRepo.findByDivisionAndDeletedYnOrderByUnitCode(div, "N").forEach(u -> names.put(low(u.getUnitCode()), u.getUnitName()));
            Map<String, Map<Integer, BigDecimal>> hours = new HashMap<>();
            for (DailyOperation op : dailyRepo.findByYearAndMonthAndDivision(y, mo, div)) {
                if (op.getDay() == null || op.getDay() < 1 || op.getDay() > days) continue;
                BigDecimal h = Boolean.TRUE.equals(op.getIsShutdown()) || op.getOperationHours() == null || op.getOperationHours().signum() <= 0
                        ? BigDecimal.ZERO : op.getOperationHours().min(H24);
                hours.computeIfAbsent(low(op.getMachineCode()), k -> new HashMap<>()).put(op.getDay(), h);
            }
            Map<String, BigDecimal> baseTon = PlantEnergyService.lowerMap(q.base()), simTon = PlantEnergyService.lowerMap(q.sim());
            Map<String, BigDecimal> baseEa = PlantEnergyService.lowerMap(q.baseEa()), simEa = PlantEnergyService.lowerMap(q.simEa());
            List<String> noHours = new ArrayList<>(), inferred = new ArrayList<>();
            Set<String> withKw = new HashSet<>();
            for (PwLineKw k : kwRepo.findByYearAndMonthAndDivisionOrderByMachineCodeAsc(y, mo, div)) {
                String key = low(k.getMachineCode());
                withKw.add(key);
                String unit = PowerBillCalculator.normUnit(k.getProdUnit());
                if (unit == null) { unit = baseEa.containsKey(key) ? PowerBillCalculator.EA : PowerBillCalculator.TON; inferred.add(k.getMachineCode() + "=" + unit); }
                Map<Integer, BigDecimal> dh = hours.get(key);
                if (dh == null) noHours.add(k.getMachineCode());
                BigDecimal run = monthRunHours(days, dh);
                boolean ea = PowerBillCalculator.EA.equals(unit);
                BigDecimal bq = ea ? baseEa.get(key) : baseTon.get(key), sq = ea ? simEa.get(key) : simTon.get(key);
                String nm = names.getOrDefault(key, k.getMachineCode());
                baseMs.add(new Machine(div, k.getMachineCode(), nm, run, k.getRunKw(), k.getIdleKw(), unit, bq));
                simMs.add(new Machine(div, k.getMachineCode(), nm, run, k.getRunKw(), k.getIdleKw(), unit, sq == null ? bq : sq));
            }
            if (!noHours.isEmpty())
                warnings.add(div + " " + ymTxt + " 일별 가동시간이 없는 호기는 전 일자 24시간 가동으로 계산했습니다 (에너지비와 같은 규칙): " + String.join(", ", noHours)
                        + " — [기준정보 › 일별 가동시간]에 운휴일을 등록하세요");
            if (!inferred.isEmpty())
                notes.add(div + " 생산량 단위가 비어 있는 호기는 생산계획 단위로 판단했습니다: " + String.join(", ", inferred) + " — [기준정보 › 호기별 전력 kW]에 TON/EA를 지정하세요");
            TreeSet<String> noKw = new TreeSet<>();
            for (Map<String, BigDecimal> mp : List.of(baseTon, baseEa))
                mp.forEach((k, v) -> { if (v != null && v.signum() > 0 && !withKw.contains(k)) noKw.add(k.toUpperCase(Locale.ROOT)); });
            if (!noKw.isEmpty())
                warnings.add(div + " " + ymTxt + " 생산계획은 있지만 호기별 전력 kW가 없는 호기 — 전력비 계산에서 빠졌습니다: " + String.join(", ", noKw)
                        + " — [기준정보 › 호기별 전력 kW]에 그 달 가동·운휴 kW를 등록하세요");
        }
        if (provisional) warnings.add(0, ymTxt + " 생산계획이 확정되지 않은 사업부가 있습니다 — 미확정 생산량으로 원단위를 계산했습니다 (전력비 총액은 가동시간·kW 기준)");

        Result base = PowerBillCalculator.calculate(new Input(y, mo, basis, baseMs));
        Result sim = PowerBillCalculator.calculate(new Input(y, mo, basis, simMs));
        warnings.addAll(sim.warnings());
        if (!sim.missing().isEmpty()) warnings.add("미등록 항목은 0으로 계산했습니다: " + String.join(", ", sim.missing()));

        Map<String, Object> divTotals = new LinkedHashMap<>();
        for (String div : PurchasePlanService.DIVISIONS) divTotals.put(div, divisionTotal(sim, div));

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("ym", ym);
        res.put("division", viewDiv);
        res.put("provisional", provisional);
        res.put("hasBasis", pb != null);
        res.put("sources", sources);
        res.put("base", base);
        res.put("sim", sim);
        res.put("divisions", divTotals);
        res.put("pl", viewDiv == null ? null : plAmount(base, sim, viewDiv, machine));
        res.put("laminatingDivision", LAMINATING_DIVISION);
        res.put("warnings", warnings);
        res.put("notes", notes);
        res.put("notice", "전력비 = 「전력비 이동계획」 엑셀 방식 — 호기 전력사용량(가동시간 × 가동 kW + 운휴시간 × 운휴 kW)으로 한전 요금을 계산하고 사용비율로 호기에 나눕니다. "
                + "생산량은 원단위(천원/ton, 원/EA)에만 쓰여 생산량을 바꿔도 전력비 총액은 바뀌지 않습니다. PS·HL 호기를 합쳐 계산하므로 한 사업부 가동시간을 바꾸면 다른 사업부 전력비도 바뀝니다.");
        return res;
    }

    /** 사업부 합계 (호기 합 + PS 는 라미네이팅) */
    static Map<String, Object> divisionTotal(Result r, String div) {
        BigDecimal kwh = BigDecimal.ZERO, kepco = BigDecimal.ZERO, spc = BigDecimal.ZERO, acct = BigDecimal.ZERO;
        int n = 0;
        for (MachineResult m : r.machines()) if (div.equals(m.division())) {
            kwh = kwh.add(m.kwh()); kepco = kepco.add(m.kepcoCost()); spc = spc.add(m.spcCost()); acct = acct.add(m.accountingCost()); n++;
        }
        boolean lam = LAMINATING_DIVISION.equals(div);
        if (lam) {
            kwh = kwh.add(r.laminating().kwh()); kepco = kepco.add(r.laminating().kepcoCost());
            spc = spc.add(r.laminating().spcCost()); acct = acct.add(r.laminating().accountingCost());
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("machines", n); m.put("includesLaminating", lam);
        m.put("kwh", kwh); m.put("kepco", kepco); m.put("withSpc", spc); m.put("accounting", acct);
        return m;
    }

    /** P/L 전력비 (원) — 회계비용 기준. 호기 하나 선택 = 그 호기, 전체 = 사업부 합계. 기준·시뮬 총액은 같음 (엑셀 방식) */
    static Map<String, Object> plAmount(Result base, Result sim, String div, String machine) {
        boolean one = machine != null && !"ALL".equalsIgnoreCase(machine);
        BigDecimal b = null, s = null;
        if (one) {
            for (MachineResult m : base.machines()) if (div.equals(m.division()) && m.code().equalsIgnoreCase(machine)) b = m.accountingCost();
            for (MachineResult m : sim.machines()) if (div.equals(m.division()) && m.code().equalsIgnoreCase(machine)) s = m.accountingCost();
        } else {
            b = (BigDecimal) divisionTotal(base, div).get("accounting");
            s = (BigDecimal) divisionTotal(sim, div).get("accounting");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("base", b); m.put("sim", s); m.put("complete", sim.complete()); m.put("found", b != null);
        return m;
    }
}
