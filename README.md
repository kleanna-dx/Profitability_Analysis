```txt
npm install
npm run dev
```

```txt
npm run deploy
```

[For generating/synchronizing types based on your Worker configuration run](https://developers.cloudflare.com/workers/wrangler/commands/#types):

```txt
npm run cf-typegen
```

Pass the `CloudflareBindings` as generics when instantiation `Hono`:

```ts
// src/index.ts
const app = new Hono<{ Bindings: CloudflareBindings }>()
```

## 전력비 — 「전력비 이동계획」 엑셀 방식 (2026-11-30)
- 계산: PS·HL 호기 사용량(가동h × 가동kW + 운휴h × 운휴kW) + 라미네이팅 → 한전 부하별 요금(모고객 + ESS) → ① + ② + ③ SPC − ④ DR − ⑤ 복합보일러 − ⑥ 기타 = 회계비용 → 호기 사용비율로 배분 → 원단위(천원/ton · 원/EA)
- API: `POST /rolling-planning-simulation-api/plant-power/calculate`, `GET/POST/DELETE /rolling-planning-simulation-api/pw-month-basis`
- 기준정보: 월 전력 기준정보(공장 공통, 항목 × 12개월 표, 05.이동계획 시트 가져오기) · 호기별 전력 kW(+생산량 단위 TON/EA) · 일별 가동시간(호기 × 1~31일 표)
- 생산량을 바꿔도 전력비 총액은 그대로이고 원단위만 바뀝니다. 미등록 항목은 0으로 계산하고 경고를 띄웁니다.
- 예전 방식(전력 기준정보(호기) 버전 · 월 평균 전력단가 · 전력 가산·차감) 화면은 내렸습니다.
- DB: `sql/module-rolling-planning-simulation/40_power_month_basis.sql` 수동 실행 필요

## STEP 5 결과 확인 — 돈의 흐름 · 전월(계획) 대비 (2026-12-02)
- 흐름: 매출액 − 장려금 − 마케팅비 = 차감 후 매출 − 원재료 − 부재료 − 전력 − 에너지 = 한계이익
- 전월 대비: 전월 한계이익 → 판매량 → 판매단가 → 장려금·마케팅 → 원·부재료 → 전력 → 에너지 → 이번 달 한계이익
- 전월 = 전월 **계획**으로 같은 계산을 다시 한 값 (실적 아님, 저장 안 함)
- 매출: PS = 판매계획 판매량(톤) × 판매단가 / HL = BOX 수량 × BOX 단가. HL 원·부재료비는 연결 전(0 + 경고). 고정비(인건비·감가상각·물류비)는 연결 전
- API: `GET /rolling-planning-simulation-api/result-flow?ym=&division=`, `GET/POST/DELETE /rolling-planning-simulation-api/sales-prices`, `POST /sales-prices/bulk`
- 화면: STEP 2 › 판매계획 › 판매단가 탭(PS), STEP 5 (PS·HL 모두)
- DB: `sql/module-rolling-planning-simulation/41_sales_price.sql` 수동 실행 필요
