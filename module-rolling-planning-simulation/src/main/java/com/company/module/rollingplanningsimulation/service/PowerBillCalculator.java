package com.company.module.rollingplanningsimulation.service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.*;

/**
 * 전력비 — 「전력비 이동계획」 엑셀 05.이동계획 시트 수식 그대로 (순수 계산 엔진, DB·Spring 의존 없음).
 *
 * <pre>
 * 1. 호기 전력사용량 = 가동시간 × 가동 kW + 운휴시간 × 운휴 kW            (운휴시간 = 월 일수 × 24 − 가동시간)
 *    총 전력사용량(AI) = Σ 호기 + 라미네이팅
 * 2. 부하별 시간: 경부하 = 10×평일 + 10×토요일 + 24×휴일 / 중부하 = 8×평일 + 14×토요일 / 최대부하 = 6×평일
 * 3. ESS (SOC 90%): 충전(경부하) = 충전보증량 × (평일+토요일) × 0.9 / 방전 중부하 = 방전보증량 × 토요일 × 0.9 / 방전 최대부하 = 방전보증량 × 평일 × 0.9
 * 4. 모고객 사용량 = 총 전력사용량 − ESS 충전량 → 부하별 비율(부하 시간 × 부하 시간당 사용량)로 나눔
 * 5. 한전 요금 (엑셀 ROUNDDOWN 그대로)
 *    모고객: 기본요금 (최대수요전력 − 4) × 기본단가 / 부하별 kWh × (단가 + 인상) / 기후환경 / 연료비조정 / 지상역률 / 감액 / 전력기금 2.7%(10원 미만 버림)
 *    ESS: 경부하 충전 kWh × (경부하 단가 + 인상) / 기후환경 / 연료비조정 / 전력기금 2.7%
 *    ① + ② = 한전 고지서 기준
 * 6. SPC 지급금 = ESS 절감금액 × 96% (직접 입력하면 그 값)
 * 7. 회계비용 = ① + ② + ③SPC − ④DR정산금 − ⑤복합보일러 차감비 − ⑥삼성보상금(기타)
 * 8. 호기 전력사용 비율 = 호기 사용량 ÷ 총 전력사용량 → 호기 요금(한전 / SPC 포함 / 회계) = 공장 요금 × 비율
 * 9. 전력원단위 = 호기 사용량 ÷ 생산량 (kWh/ton, kWh/EA) / 전력비 원단위 = 전력원단위 × 회계 단가(회계비용 ÷ 총 kWh) (천원/ton, 원/EA)
 * </pre>
 * 미등록 값은 0으로 계산하고 missing 에 항목을 남김 (가짜 값 없음). 0으로 나누는 곳은 엑셀 IFERROR 처럼 0.
 */
public final class PowerBillCalculator {
    private PowerBillCalculator() {}

    public static final MathContext MC = MathContext.DECIMAL128;
    public static final String TON = "TON", EA = "EA";
    static final BigDecimal SOC = new BigDecimal("0.9");
    static final BigDecimal FUND = new BigDecimal("0.027");
    static final BigDecimal ESS_TAX = new BigDecimal("0.032");
    static final BigDecimal SPC_SHARE = new BigDecimal("0.96");
    static final BigDecimal REDUCTION_WEIGHT = new BigDecimal("1.05");
    static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);
    static final BigDecimal H24 = BigDecimal.valueOf(24);

    // ================================================================ 입력

    /** 월 전력 기준정보 (공장 공통) — null = 미등록 */
    public record Basis(Integer saturdays, Integer holidays,
                        BigDecimal baseRate, BigDecimal lightRate, BigDecimal midRate, BigDecimal peakRate,
                        BigDecimal climateRate, BigDecimal fuelAdjRate, BigDecimal rateIncrease,
                        BigDecimal peakDemandKw, BigDecimal diffRate, BigDecimal powerFactor,
                        BigDecimal lightHourlyKwh, BigDecimal midHourlyKwh, BigDecimal peakHourlyKwh,
                        BigDecimal essChargeKwh, BigDecimal essDischargeKwh, boolean essPeakReduction,
                        BigDecimal laminatingKwh,
                        BigDecimal spcManual, BigDecimal drAmount, BigDecimal boilerDeduct, BigDecimal otherComp) {}

    /** 호기 1개 — prodUnit: TON / EA, prodQty 는 그 단위 (null = 생산량 없음 → 원단위 계산 안 함) */
    public record Machine(String division, String code, String name, BigDecimal runHours, BigDecimal runKw, BigDecimal idleKw,
                          String prodUnit, BigDecimal prodQty) {}

    public record Input(int year, int month, Basis basis, List<Machine> machines) {}

    // ================================================================ 결과

    public record Calendar(int days, int weekdays, int saturdays, int holidays, BigDecimal monthHours) {}
    public record Loads(BigDecimal lightHours, BigDecimal midHours, BigDecimal peakHours,
                        BigDecimal lightRatio, BigDecimal midRatio, BigDecimal peakRatio,
                        BigDecimal lightKwh, BigDecimal midKwh, BigDecimal peakKwh) {}
    public record Ess(BigDecimal chargeLightKwh, BigDecimal dischargeMidKwh, BigDecimal dischargePeakKwh, BigDecimal efficiency,
                      BigDecimal peakReductionKw, BigDecimal savingKrw, BigDecimal companyShareKrw, BigDecimal spcCalcKrw) {}
    /** 모고객 요금 항목 */
    public record MainBill(BigDecimal base, BigDecimal mid, BigDecimal peak, BigDecimal light, BigDecimal climate, BigDecimal fuelAdj,
                           BigDecimal powerFactor, BigDecimal reduction, BigDecimal fund, BigDecimal total) {}
    /** ESS 요금 항목 */
    public record EssBill(BigDecimal light, BigDecimal climate, BigDecimal fuelAdj, BigDecimal fund, BigDecimal total) {}
    /** 공장 합계 — kepco = ①+② / withSpc = ①+②+③ / accounting = ①+②+③−④−⑤−⑥ */
    public record Totals(BigDecimal totalKwh, BigDecimal mainKwh, BigDecimal essKwh,
                         BigDecimal mainBill, BigDecimal essBill, BigDecimal spc, boolean spcManual, BigDecimal dr, BigDecimal boilerDeduct, BigDecimal otherComp,
                         BigDecimal kepco, BigDecimal withSpc, BigDecimal accounting,
                         BigDecimal kepcoUnitPrice, BigDecimal spcUnitPrice, BigDecimal accountingUnitPrice) {}
    public record MachineResult(String division, String code, String name, BigDecimal runHours, BigDecimal idleHours,
                                BigDecimal runKw, BigDecimal idleKw, BigDecimal kwh, BigDecimal ratio,
                                BigDecimal kepcoCost, BigDecimal spcCost, BigDecimal accountingCost,
                                String prodUnit, BigDecimal prodQty, BigDecimal kwhPerUnit, BigDecimal costPerUnit, String costUnitLabel,
                                List<String> warnings) {}
    public record Laminating(BigDecimal kwh, BigDecimal ratio, BigDecimal kepcoCost, BigDecimal spcCost, BigDecimal accountingCost) {}
    public record Result(int year, int month, Calendar calendar, Loads loads, Ess ess, MainBill mainBill, EssBill essBill, Totals totals,
                         List<MachineResult> machines, Laminating laminating, boolean complete, List<String> missing, List<String> warnings) {}

    // ================================================================ 공통

    static BigDecimal rd(BigDecimal v) { return v.setScale(0, RoundingMode.DOWN); }
    /** 엑셀 ROUNDDOWN(x, -1) — 10원 미만 버림 */
    static BigDecimal rd10(BigDecimal v) { return v.setScale(-1, RoundingMode.DOWN).setScale(0); }
    static BigDecimal div(BigDecimal a, BigDecimal b) { return b == null || b.signum() == 0 ? BigDecimal.ZERO : a.divide(b, MC); }
    static BigDecimal mul(BigDecimal... vs) { BigDecimal r = BigDecimal.ONE; for (BigDecimal v : vs) r = r.multiply(v, MC); return r; }

    /** 미등록 → 0 + missing 기록 */
    static BigDecimal req(BigDecimal v, String label, List<String> missing) { if (v == null) { missing.add(label); return BigDecimal.ZERO; } return v; }

    /**
     * 지상역률 가산·감액 비율 — 엑셀 수식 그대로
     * 0.95 이상 0.006 / 0.94 이상 0.004 / 0.93 이상 0.002 / 0.92 이상 0 / 0.91 이상 −0.002 / 그 미만 0
     */
    static BigDecimal pfRate(BigDecimal pf) {
        if (pf.compareTo(new BigDecimal("0.95")) >= 0) return new BigDecimal("0.006");
        if (pf.compareTo(new BigDecimal("0.94")) >= 0) return new BigDecimal("0.004");
        if (pf.compareTo(new BigDecimal("0.93")) >= 0) return new BigDecimal("0.002");
        if (pf.compareTo(new BigDecimal("0.92")) >= 0) return BigDecimal.ZERO;
        if (pf.compareTo(new BigDecimal("0.91")) >= 0) return new BigDecimal("-0.002");
        return BigDecimal.ZERO;
    }

    public static String normUnit(String u) {
        if (u == null) return null;
        String s = u.trim().toUpperCase(Locale.ROOT);
        if (s.equals("TON") || s.equals("T") || s.equals("톤")) return TON;
        if (s.equals("EA") || s.equals("개")) return EA;
        return null;
    }

    // ================================================================ 계산

    public static Result calculate(Input in) {
        List<String> missing = new ArrayList<>(), warnings = new ArrayList<>();
        Basis b = in.basis();
        int days = YearMonth.of(in.year(), in.month()).lengthOfMonth();
        BigDecimal monthHours = BigDecimal.valueOf(days).multiply(H24);

        // ── 달력
        int sat = b.saturdays() == null ? 0 : b.saturdays(), hol = b.holidays() == null ? 0 : b.holidays();
        if (b.saturdays() == null) missing.add("토요일 일수");
        if (b.holidays() == null) missing.add("휴일 일수");
        int wk = days - sat - hol;
        if (wk < 0) { warnings.add("토요일 + 휴일 일수(" + (sat + hol) + "일)가 월 일수(" + days + "일)보다 많습니다 — 평일 0일로 계산했습니다"); wk = 0; }
        BigDecimal W = BigDecimal.valueOf(wk), S = BigDecimal.valueOf(sat), Hd = BigDecimal.valueOf(hol);
        Calendar cal = new Calendar(days, wk, sat, hol, monthHours);

        // ── 기준정보 값
        BigDecimal IA = req(b.baseRate(), "기본요금 단가", missing), IB = req(b.lightRate(), "경부하 단가", missing),
                IC = req(b.midRate(), "중부하 단가", missing), ID = req(b.peakRate(), "최대부하 단가", missing),
                IE = req(b.climateRate(), "기후환경 단가", missing), IF = req(b.fuelAdjRate(), "연료비조정 단가", missing),
                IG = b.rateIncrease() == null ? BigDecimal.ZERO : b.rateIncrease();
        BigDecimal IH = req(b.peakDemandKw(), "최대수요전력", missing), IJ = req(b.diffRate(), "차등적용률", missing),
                IK = req(b.powerFactor(), "지상역률", missing);
        BigDecimal GI = req(b.lightHourlyKwh(), "경부하 시간당 사용량", missing), GJ = req(b.midHourlyKwh(), "중부하 시간당 사용량", missing),
                GK = req(b.peakHourlyKwh(), "최대부하 시간당 사용량", missing);
        BigDecimal HT = req(b.essChargeKwh(), "ESS 충전 보증량", missing), HU = req(b.essDischargeKwh(), "ESS 방전 보증량", missing);
        BigDecimal LA = req(b.laminatingKwh(), "라미네이팅 전력사용량", missing);
        BigDecimal DR = req(b.drAmount(), "DR정산금", missing), BD = req(b.boilerDeduct(), "복합보일러 차감비", missing),
                OC = req(b.otherComp(), "삼성보상금(기타)", missing);

        // ── 1. 호기 사용량
        List<BigDecimal> kwhs = new ArrayList<>();
        List<BigDecimal[]> hours = new ArrayList<>();
        BigDecimal machineKwh = BigDecimal.ZERO;
        List<Machine> ms = in.machines() == null ? List.of() : in.machines();
        for (Machine m : ms) {
            String lbl = (m.name() == null ? m.code() : m.name());
            BigDecimal run = m.runHours();
            if (run == null) { missing.add(lbl + " 가동시간"); run = BigDecimal.ZERO; }
            if (run.signum() < 0) { warnings.add(lbl + " 가동시간이 음수입니다 — 0으로 계산했습니다"); run = BigDecimal.ZERO; }
            if (run.compareTo(monthHours) > 0) { warnings.add(lbl + " 가동시간 " + run.stripTrailingZeros().toPlainString() + "h가 월 전체시간 " + monthHours + "h를 넘습니다 — 월 전체시간으로 계산했습니다"); run = monthHours; }
            BigDecimal idle = monthHours.subtract(run);
            BigDecimal rk = m.runKw(), ik = m.idleKw();
            if (rk == null) { missing.add(lbl + " 가동 kW"); rk = BigDecimal.ZERO; }
            if (ik == null) { missing.add(lbl + " 운휴 kW"); ik = BigDecimal.ZERO; }
            BigDecimal k = run.multiply(rk, MC).add(idle.multiply(ik, MC), MC);
            kwhs.add(k); hours.add(new BigDecimal[]{run, idle, rk, ik});
            machineKwh = machineKwh.add(k, MC);
        }
        if (ms.isEmpty()) warnings.add("전력 kW가 등록된 호기가 없습니다 — [기준정보 › 호기별 전력 kW]에 그 달 호기를 등록하세요");
        BigDecimal AI = machineKwh.add(LA, MC);

        // ── 2. 부하별 시간
        BigDecimal lightH = BigDecimal.TEN.multiply(W).add(BigDecimal.TEN.multiply(S)).add(H24.multiply(Hd));
        BigDecimal midH = BigDecimal.valueOf(8).multiply(W).add(BigDecimal.valueOf(14).multiply(S));
        BigDecimal peakH = BigDecimal.valueOf(6).multiply(W);

        // ── 3. ESS
        BigDecimal HR = mul(HT, W.add(S), SOC);          // 경부하 충전
        BigDecimal HL = mul(HU, S, SOC);                 // 중부하 방전 (토요일)
        BigDecimal HM = mul(HU, W, SOC);                 // 최대부하 방전 (평일)
        BigDecimal HP = BigDecimal.ZERO, HQ = BigDecimal.ZERO, HN = BigDecimal.ZERO;
        BigDecimal essEff = div(HU, HT);
        BigDecimal II = BigDecimal.ZERO;                 // 최대수요전력 감축량
        if (b.essPeakReduction() && wk > 0)
            II = HM.subtract(HQ).divide(BigDecimal.valueOf(wk * 3L), MC).setScale(0, RoundingMode.HALF_UP).multiply(REDUCTION_WEIGHT);

        // ── 4. 모고객 부하별 사용량
        BigDecimal C = AI.subtract(HR, MC);              // 모고객 = 총 − ESS 충전
        if (C.signum() < 0) warnings.add("모고객 사용량이 음수입니다 (총 전력사용량 < ESS 충전량) — 호기 사용량·ESS 보증량을 확인하세요");
        BigDecimal wMid = midH.multiply(GJ, MC), wLight = lightH.multiply(GI, MC), wPeak = peakH.multiply(GK, MC);
        BigDecimal den = wMid.add(wLight).add(wPeak);
        BigDecimal FT = div(wMid, den), FU = div(wPeak, den), FV = div(wLight, den);
        BigDecimal FH = FT.multiply(C, MC), FI = FU.multiply(C, MC), FJ = FV.multiply(C, MC);
        Loads loads = new Loads(lightH, midH, peakH, FV, FT, FU, FJ, FH, FI);

        // ── 5. 한전 요금 — 모고객
        BigDecimal GL = rd(IH.subtract(BigDecimal.valueOf(4)).multiply(IA, MC));
        BigDecimal GM = rd(FH.multiply(IC.add(IG), MC));
        BigDecimal GN = rd(FI.multiply(ID.add(IG), MC));
        BigDecimal GO = rd(FJ.multiply(IB.add(IG), MC));
        BigDecimal GP = rd(FH.multiply(IE, MC).add(FI.multiply(IE, MC)).add(FJ.multiply(IE, MC)));
        BigDecimal GQ = rd(FH.multiply(IF, MC).add(FI.multiply(IF, MC)).add(FJ.multiply(IF, MC)));
        BigDecimal GR = rd(GL.negate().multiply(pfRate(IK), MC));
        BigDecimal GT = rd(mul(IA, BigDecimal.ONE, IJ, II)).negate();
        BigDecimal GX = rd10(GL.add(GM).add(GN).add(GO).add(GP).add(GQ).add(GR).add(GT).multiply(FUND, MC));
        BigDecimal GY = GL.add(GM).add(GN).add(GO).add(GP).add(GQ).add(GR).add(GT).add(GX);
        MainBill main = new MainBill(GL, GM, GN, GO, GP, GQ, GR, GT, GX, GY);

        // ── 5. 한전 요금 — ESS
        BigDecimal essK = HP.add(HQ).add(HR);
        BigDecimal GZ = rd(HP.multiply(IC.add(IG), MC)), HA = rd(HQ.multiply(ID.add(IG), MC)), HB = rd(HR.multiply(IB.add(IG), MC));
        BigDecimal HC = rd(HP.multiply(IE, MC).add(HQ.multiply(IE, MC)).add(HR.multiply(IE, MC)));
        BigDecimal HD = rd(HP.multiply(IF, MC).add(HQ.multiply(IF, MC)).add(HR.multiply(IF, MC)));
        BigDecimal HG = rd10(GZ.add(HA).add(HB).add(HC).add(HD).multiply(FUND, MC));
        BigDecimal HH = GZ.add(HA).add(HB).add(HC).add(HD).add(HG);
        EssBill essBill = new EssBill(HB.add(GZ).add(HA), HC, HD, HG, HH);

        // ── 6. SPC 지급금 (ESS 절감금액 × 96%)
        BigDecimal x1 = rd(HL.subtract(HP).multiply(IC.add(IE).add(IF).add(IG), MC)
                .add(HM.subtract(HQ).multiply(ID.add(IE).add(IF).add(IG), MC))
                .add(HN.subtract(HR).multiply(IB.add(IE).add(IF).add(IG), MC)));
        BigDecimal x2 = rd(mul(IA, BigDecimal.ONE, II, IJ));
        BigDecimal HK = x1.add(x2).add(rd(x1.add(x2).multiply(ESS_TAX, MC)));
        BigDecimal spcCalc = HK.multiply(SPC_SHARE, MC);
        boolean spcManual = b.spcManual() != null;
        BigDecimal SPC = spcManual ? b.spcManual() : spcCalc;
        Ess ess = new Ess(HR, HL, HM, essEff, II, HK, HK.subtract(spcCalc), spcCalc);

        // ── 7. 합계
        BigDecimal L = GY.add(HH), M = L.add(SPC), N = M.subtract(DR).subtract(BD).subtract(OC);
        BigDecimal O = div(L, AI), P = div(M, AI), Q = div(N, AI);
        Totals totals = new Totals(AI, C, essK, GY, HH, SPC, spcManual, DR, BD, OC, L, M, N, O, P, Q);

        // ── 8·9. 호기 배분·원단위
        List<MachineResult> mrs = new ArrayList<>();
        for (int i = 0; i < ms.size(); i++) {
            Machine m = ms.get(i);
            BigDecimal k = kwhs.get(i), r = div(k, AI);
            BigDecimal[] h = hours.get(i);
            List<String> mw = new ArrayList<>();
            String unit = normUnit(m.prodUnit());
            BigDecimal perUnit = null, costPer = null;
            String label = null;
            if (unit == null) mw.add("생산량 단위(TON/EA) 미지정 — 원단위 계산 안 함");
            else if (m.prodQty() == null || m.prodQty().signum() <= 0) { if (k.signum() > 0) mw.add("생산량 없음 — 원단위 계산 안 함"); }
            else {
                perUnit = k.divide(m.prodQty(), MC);
                if (TON.equals(unit)) { costPer = perUnit.multiply(Q, MC).divide(THOUSAND, MC); label = "천원/ton"; }
                else { costPer = perUnit.multiply(Q, MC); label = "원/EA"; }
            }
            mrs.add(new MachineResult(m.division(), m.code(), m.name(), h[0], h[1], h[2], h[3], k, r,
                    L.multiply(r, MC), M.multiply(r, MC), N.multiply(r, MC), unit, m.prodQty(), perUnit, costPer,
                    label == null ? (TON.equals(unit) ? "천원/ton" : EA.equals(unit) ? "원/EA" : null) : label, List.copyOf(mw)));
        }
        BigDecimal lr = div(LA, AI);
        Laminating lam = new Laminating(LA, lr, L.multiply(lr, MC), M.multiply(lr, MC), N.multiply(lr, MC));
        if (AI.signum() == 0) warnings.add("총 전력사용량이 0입니다 — 호기 가동시간·kW를 확인하세요 (호기 배분 비율 0)");

        return new Result(in.year(), in.month(), cal, loads, ess, main, essBill, totals, List.copyOf(mrs), lam,
                missing.isEmpty(), List.copyOf(missing), List.copyOf(warnings));
    }
}
