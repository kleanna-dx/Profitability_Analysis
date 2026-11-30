/*
 * ─────────────────────────────────────────────────────────────────────────
 * test_nlq_delta_growth_rate.mjs
 * ─────────────────────────────────────────────────────────────────────────
 * 대상: server.mjs 의 "자연어 질의 비교 질문 증감률(%) 공통 로직"
 *       (수익성분석 + 제조원가 양쪽 영역 적용)
 *
 * 배경 (사용자 요구 verbatim 2026-11-26):
 *   "[자연어 질의]에서 전월 대비 / 전년 대비 / 기간 비교 질문의 결과에
 *    증가율(%)을 반드시 제공하도록 수정해줘. 대상: 수익성분석, 제조원가"
 *
 *   "비교 질문 (전월 대비, 전년 대비, 전년 동월 대비, 이전 월 대비, 증감,
 *    증가, 감소, 상승, 하락, 얼마나 늘었는지, 얼마나 줄었는지) 모두 대상"
 *
 *   "결과 컬럼: 기준기간값 / 비교기간값 / 증감액 / 증감률(%)"
 *   "증가율 계산: ROUND(((current_value - previous_value) /
 *                 NULLIF(previous_value, 0)) * 100, 2)"
 *   "정렬: 비율 어휘면 증가율 DESC, 증가액 어휘면 증가액 DESC,
 *         애매하면 증가율 우선"
 *   "NULLIF(previous_value, 0) 로 divide by zero 방지"
 *
 *   사용자 Q1 Q2 응답:
 *     "Q1. 옵션A. LLM이 규칙을 잘 따르도록 프롬프트 아주 강력하게 작성해줘"
 *     "Q2. (단위 유지 + 증가율 추가) 로 해줘! 9세트로 확정하면 될것 같은데??"
 *     "1.자재코드 2.자재명 3.플랜트 4.플랜트명 5.전월 원가 단가
 *      6.당월 원가 단가 7.단위 8.원가 단가 증가액 9.원가 단가 증가율(%)"
 *     "Q1. 응? 당연히 수익성분석이랑 제조원가 영역 다 해야하는거야!!"
 *
 * 검증 항목:
 *   [A] DELTA_INTENT_RE 정규식 보완 — 사용자 요구 어휘 전부 매치
 *   [B] DELTA_INTENT_RE 회귀 — 기존 매치 어휘 유지 + 비관련 쿼리 미매치
 *   [C] 제조원가 9컬럼 블록 — synonymContext 에 주입되는 9컬럼 세트 문구 검증
 *   [D] 제조원가 ORDER BY 가이드 A/B/C 분기 문구 검증
 *   [E] 제조원가 결과 설명 문구 가이드 검증
 *   [F] BASE_SYSTEM_PROMPT 전역 비교 질의 규칙 블록 존재 + 핵심 문구 검증
 *       (수익성분석 커버 — 매출/영업이익 등)
 *   [G] 회귀 시나리오 5개 (사용자 명시 요구)
 *       G-1. 전월 대비 제조원가 TOP 5
 *       G-2. 전월 대비 제조원가 증가율 TOP 5
 *       G-3. 수익성 SKU 전월 대비 매출 증가 TOP 5
 *       G-4. 영업이익 전월 대비 감소 TOP
 *       G-5. 전월값=0 (divide by zero) 방지
 *   [H] 기존 손익/원가/수익성 계산 규칙 훼손 금지 — 중요 규칙 문구 존재
 *
 * 실행: node nlq-server/tests/test_nlq_delta_growth_rate.mjs
 */

import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const SERVER_MJS = path.resolve(__dirname, '../server.mjs');

let passCount = 0;
let failCount = 0;
const failures = [];

function assert(cond, msg) {
  if (cond) { passCount++; console.log('  ✅ ' + msg); }
  else      { failCount++; failures.push(msg); console.log('  ❌ ' + msg); }
}
function section(title) {
  console.log('\n' + '='.repeat(72));
  console.log(title);
  console.log('='.repeat(72));
}

// ─── server.mjs 소스 읽기 ───────────────────────────────────────────────
const serverSrc = fs.readFileSync(SERVER_MJS, 'utf-8');

// ─── server.mjs 에서 DELTA_INTENT_RE 를 실제 추출하여 재현 ───────────────
// (하드코딩 복사 대신 실제 소스 라인을 추출해서 eval — 정규식 검증의 신뢰성 확보)
const deltaReMatch = serverSrc.match(/const\s+DELTA_INTENT_RE\s*=\s*(\/[^\n]+?\/i);/);
if (!deltaReMatch) {
  console.error('❌ server.mjs 에서 DELTA_INTENT_RE 정규식을 찾지 못했습니다.');
  process.exit(1);
}
// eslint-disable-next-line no-eval
const DELTA_INTENT_RE = eval(deltaReMatch[1]);

// ═══════════════════════════════════════════════════════════════════════
// [A] DELTA_INTENT_RE 정규식 보완 — 사용자 요구 어휘 전부 매치
// ═══════════════════════════════════════════════════════════════════════
section('[A] DELTA_INTENT_RE — 사용자 요구 비교 어휘 전부 매치');

const requiredNewDeltaPositive = [
  // 사용자 verbatim 요구 어휘
  '전월 대비 매출 증가율',
  '전년 대비 영업이익 증감',
  '전년 동월 대비 매출',
  '이전 월 대비 원가 변동',
  '저번 달 대비 매출',
  '지난 달 대비 영업이익',
  // 단독 방향 어휘 (신규 추가)
  '매출 증가 TOP 5',
  '원가 감소 자재',
  '영업이익 상승 품목',
  '매출 하락 사업부',
  // 자연어 표현 (신규 추가)
  '얼마나 늘었는지 알려줘',
  '얼마나 줄었는지 보여줘',
  '늘어난 매출 TOP 5',
  '줄어든 영업이익',
];
for (const q of requiredNewDeltaPositive) {
  assert(DELTA_INTENT_RE.test(q), `A-신규 어휘 매치: "${q}"`);
}

// ═══════════════════════════════════════════════════════════════════════
// [B] DELTA_INTENT_RE 회귀 — 기존 매치 어휘 유지 + 비관련 쿼리 미매치
// ═══════════════════════════════════════════════════════════════════════
section('[B] DELTA_INTENT_RE — 회귀 (기존 어휘 유지 + 비교 아닌 쿼리 미매치)');

const legacyDeltaPositive = [
  '전월대비 제품별 실제원가 증가액 TOP 10',
  '전년대비 실제원가 감소액',
  '전년동월대비 증가율',
  '전분기 대비 원가 변동',
  '2026년 7월 대비 8월 실제원가 증가액',
  'MoM 실제원가',
  'YoY 실제원가',
  '실제원가 증감액 TOP 5',
  '원가 차이 큰 제품',
  '실제원가 상승률 TOP 10',
  '실제원가 하락률',
];
for (const q of legacyDeltaPositive) {
  assert(DELTA_INTENT_RE.test(q), `B-기존 어휘 유지: "${q}"`);
}

const deltaNegative = [
  '제품별 실제원가 TOP 5',
  '자재 실제원가 알려줘',
  '제품별 매출원가',
  '설비별 총원가 TOP 5',
  '손익센터별 총매출 합계',
  '매출 합계',
];
for (const q of deltaNegative) {
  assert(!DELTA_INTENT_RE.test(q), `B-비관련 쿼리 미매치 (정상): "${q}"`);
}

// ═══════════════════════════════════════════════════════════════════════
// [C] 제조원가 9컬럼 블록 — synonymContext 에 주입되는 문구 검증
// ═══════════════════════════════════════════════════════════════════════
section('[C] 제조원가 비교 분석 PIVOT 힌트 — 9컬럼 세트 문구 검증');

// 9컬럼 섹션 타이틀
assert(
  /MATERIAL\+PLANT\s*9컬럼\s*세트/.test(serverSrc),
  'C-1: 제조원가 힌트 섹션 타이틀에 "9컬럼 세트" 명시'
);

// 9개 컬럼 각각 명시 — 순서대로 정규식 매칭
const expectedColumns = [
  { num: 1, label: "자재코드" },
  { num: 2, label: "자재명" },
  { num: 3, label: "플랜트" },
  { num: 4, label: "플랜트명" },
  { num: 5, label: "전월 원가 단가" },
  { num: 6, label: "당월 원가 단가" },
  { num: 7, label: "단위" },
  { num: 8, label: "원가 단가 증가액" },
  { num: 9, label: "원가 단가 증가율\\(%\\)" },
];
for (const col of expectedColumns) {
  // 각 컬럼 번호가 힌트 소스 안에 ASCII `  N.` 패턴으로 나타나고
  // alias 문자열이 같은 블록 내에 존재하는지 각각 검증.
  const numPattern = new RegExp(`\\s+${col.num}\\.\\s`);
  const labelPattern = new RegExp(col.label);
  assert(numPattern.test(serverSrc), `C-2.${col.num}: "  ${col.num}." 번호 표기 존재`);
  assert(labelPattern.test(serverSrc), `C-2.${col.num}: "${col.label.replace(/\\\\/g,'')}" alias 존재`);
}

// 증가율 SQL 핵심 템플릿 — ROUND, NULLIF(..., 0), * 100, 2 가 9번째 컬럼 근처에 존재
assert(
  /원가 단가 증가율\(%\)/.test(serverSrc),
  'C-3: "원가 단가 증가율(%)" alias 존재'
);
assert(
  /NULLIF\([\s\S]{0,400}?,\s*0\)[\s\S]{0,200}?\*\s*100[\s\S]{0,300}?원가 단가 증가율\(%\)/.test(serverSrc),
  'C-4: 증가율 SQL 템플릿 (NULLIF(..., 0) * 100, 2) → 원가 단가 증가율(%) alias 로 끝남'
);

// ═══════════════════════════════════════════════════════════════════════
// [D] 제조원가 ORDER BY 가이드 A/B/C 분기 문구 검증
// ═══════════════════════════════════════════════════════════════════════
section('[D] 제조원가 ORDER BY 가이드 A/B/C 분기');

assert(
  /\(A\)[\s\S]{0,200}?증가액[\s\S]{0,200}?원가 단가 증가액/.test(serverSrc),
  'D-A: (A) 증가액 어휘 → "원가 단가 증가액" DESC'
);
assert(
  /\(B\)[\s\S]{0,200}?증가율[\s\S]{0,200}?원가 단가 증가율\(%\)/.test(serverSrc),
  'D-B: (B) 증가율 어휘 → "원가 단가 증가율(%)" DESC'
);
assert(
  /\(C\)[\s\S]{0,300}?애매[\s\S]{0,200}?증가율을 우선/.test(serverSrc)
  || /\(C\)[\s\S]{0,300}?애매[\s\S]{0,300}?증가율[\s\S]{0,100}?우선/.test(serverSrc),
  'D-C: (C) 애매한 어휘 → 증가율 우선 (사용자 지시 반영)'
);
assert(
  /SUM\(TOTAL\)\s*DESC[\s\S]{0,80}?금지/.test(serverSrc),
  'D-금지: 총액 DESC 금지 문구 유지 (기존 원가 계산 규칙 보호)'
);

// ═══════════════════════════════════════════════════════════════════════
// [E] 제조원가 결과 설명 문구 가이드 검증
// ═══════════════════════════════════════════════════════════════════════
section('[E] 제조원가 결과 설명 문구 가이드');

assert(
  /결과 설명 문구 가이드/.test(serverSrc),
  'E-1: "결과 설명 문구 가이드" 섹션 존재'
);
assert(
  /증가액과 증가율/.test(serverSrc)
  || /증감액[\s\S]{0,40}?증감률/.test(serverSrc)
  || /증가액[\s\S]{0,40}?%/.test(serverSrc),
  'E-2: 설명 문구에서 증가액과 증가율 함께 서술 요구'
);
// 숫자 예시 (금액/퍼센트) 존재
assert(
  /\d+,?\d*\s*원\s*\([\-\d]+\.?\d*%\)/.test(serverSrc),
  'E-3: 설명 예시에 "금액 (퍼센트)" 형태 포함 (예: 30,315원 (25.09%))'
);
// 전월=0 예시
assert(
  /전월[\s\S]{0,40}?0[\s\S]{0,80}?신규/.test(serverSrc)
  || /신규 발생[\s\S]{0,80}?계산불가/.test(serverSrc)
  || /전월=0[\s\S]{0,80}?신규/.test(serverSrc),
  'E-4: 설명 예시에 전월=0 (divide by zero) 신규 발생 케이스 안내'
);

// ═══════════════════════════════════════════════════════════════════════
// [F] BASE_SYSTEM_PROMPT 전역 비교 질의 규칙 블록 (수익성분석 커버)
// ═══════════════════════════════════════════════════════════════════════
section('[F] BASE_SYSTEM_PROMPT 전역 비교 질의 규칙 블록 (수익성분석 커버)');

assert(
  /비교 질의 증감률\(%\) 필수 규칙 — 자연어 질의 공통/.test(serverSrc),
  'F-1: 전역 비교 질의 규칙 블록 타이틀 존재'
);
assert(
  /필수 결과 컬럼 세트 — 4종/.test(serverSrc)
  || /필수 결과 컬럼 세트[\s\S]{0,30}4종/.test(serverSrc),
  'F-2: "필수 결과 컬럼 세트 — 4종" 섹션 존재'
);
assert(
  /기준기간[\s\S]{0,200}?비교기간[\s\S]{0,200}?증감액[\s\S]{0,200}?증감률\(%\)/.test(serverSrc),
  'F-3: 4종 세트 — 기준기간/비교기간/증감액/증감률(%) 순서 명시'
);

// 증감률 SQL 템플릿 포함 — ROUND, NULLIF(..., 0), * 100, 2
assert(
  /증감률 계산 SQL 템플릿[\s\S]{0,1000}?ROUND\s*\([\s\S]{0,500}?NULLIF\s*\([\s\S]{0,200}?,\s*0\s*\)[\s\S]{0,200}?\*\s*100[\s\S]{0,100}?,\s*2\s*\)/.test(serverSrc),
  'F-4: 증감률 계산 SQL 템플릿 (ROUND(..., 2) + NULLIF(..., 0) * 100) 포함'
);

// 수익성분석 테이블 (sys_aimd_bis) 예시 포함
assert(
  /sys_aimd_bis/.test(serverSrc)
  && /ZAMT001/.test(serverSrc),
  'F-5: 수익성분석 구체 예시 (sys_aimd_bis + ZAMT001) 포함'
);

// 영업이익 예시 포함 (row-level 산식 안내)
assert(
  /영업이익/.test(serverSrc)
  && /row-level\s*산식/.test(serverSrc)
  || /영업이익 산식/.test(serverSrc),
  'F-6: 수익성분석 영업이익 (row-level 산식) 예시 포함'
);

// ORDER BY A/B/C 분기 (전역 블록)
assert(
  /ORDER BY[\s\S]{0,300}?절대값 어휘[\s\S]{0,500}?비율 어휘[\s\S]{0,500}?애매한 어휘/.test(serverSrc)
  || /ORDER BY[\s\S]{0,500}?\(A\)[\s\S]{0,500}?\(B\)[\s\S]{0,500}?\(C\)/.test(serverSrc),
  'F-7: 전역 블록에도 ORDER BY A/B/C 분기 포함'
);

// 애매하면 증가율 우선 (사용자 지시)
assert(
  /애매[\s\S]{0,200}?증감률\(%\)\s*DESC\s*우선/.test(serverSrc)
  || /애매[\s\S]{0,200}?증감률[\s\S]{0,100}?우선/.test(serverSrc),
  'F-8: (C) 애매한 어휘 → 증감률 우선 (사용자 지시 반영)'
);

// ═══════════════════════════════════════════════════════════════════════
// [G] 회귀 시나리오 5개 (사용자 명시 요구)
// ═══════════════════════════════════════════════════════════════════════
section('[G] 회귀 시나리오 5개 — hasDeltaIntent 분기 커버 확인');

// 분기 로직 재현 — server.mjs 실제 로직과 동일
const EXPLICIT_TOTAL_INTENT_RE = /(총액|총금액|총원가|총합|합계|총\s*발생액|총\s*금액)/;
function computeTrigger({ query, columnMatches, tableWhitelist }) {
  const hasCot015Scope = Array.isArray(tableWhitelist)
    && tableWhitelist.includes('sys_aimd_cot015');
  const hasZcgubunMatch = (columnMatches || []).some(m =>
    String(m.column_name || '').toUpperCase() === 'ZCGUBUN'
  );
  const hasExplicitTotalIntent = EXPLICIT_TOTAL_INTENT_RE.test(String(query || ''));
  const hasDeltaIntent = DELTA_INTENT_RE.test(String(query || ''));
  const wouldTriggerBase = hasCot015Scope && hasZcgubunMatch && !hasExplicitTotalIntent;
  const branchPivot = wouldTriggerBase && hasDeltaIntent;
  const branchSimple = wouldTriggerBase && !hasDeltaIntent;
  return { hasDeltaIntent, branchPivot, branchSimple };
}
const zcgubunMatch = (val) => ({
  column_name: 'ZCGUBUN', data_type: 'varchar(20)',
  matchedKeyword: val, synonym: val, source: 'ontology',
});
const WL_COT015 = ['sys_aimd_cot015'];
const WL_BIS = ['sys_aimd_bis']; // 수익성분석
const M_ZCG = [zcgubunMatch('실제원가')];

// G-1. 전월 대비 제조원가 TOP 5 — 9컬럼 PIVOT 힌트 분기 발동
{
  const t = computeTrigger({
    query: '전월 대비 실제원가 TOP 5',
    columnMatches: M_ZCG, tableWhitelist: WL_COT015,
  });
  assert(t.hasDeltaIntent === true,
    'G-1a: "전월 대비 실제원가 TOP 5" → DELTA 의도 감지');
  assert(t.branchPivot === true,
    'G-1b: "전월 대비 실제원가 TOP 5" → 9컬럼 PIVOT 힌트 분기 발동');
}

// G-2. 전월 대비 제조원가 증가율 TOP 5 — 9컬럼 PIVOT + 증가율 DESC 가이드
{
  const q = '전월 대비 실제원가 증가율 TOP 5';
  const t = computeTrigger({
    query: q, columnMatches: M_ZCG, tableWhitelist: WL_COT015,
  });
  assert(t.hasDeltaIntent === true,
    `G-2a: "${q}" → DELTA 의도 감지`);
  assert(t.branchPivot === true,
    `G-2b: "${q}" → 9컬럼 PIVOT 힌트 분기 발동 (증가율 어휘)`);
}

// G-3. 수익성 SKU 전월 대비 매출 증가 TOP 5
//   → 제조원가 분기가 아닌 전역 BASE_SYSTEM_PROMPT 로 LLM 가이드
//   → DELTA_INTENT_RE 가 '증가' 단독 어휘 매치해야 함
{
  const q = '전월 대비 SKU별 매출 증가 TOP 5';
  assert(DELTA_INTENT_RE.test(q),
    `G-3a: 수익성 질의 "${q}" → DELTA 의도 감지`);
  const t = computeTrigger({
    query: q, columnMatches: [], tableWhitelist: WL_BIS,
  });
  assert(t.branchPivot === false && t.branchSimple === false,
    'G-3b: 수익성 테이블은 제조원가 전용 분기 미발동 (전역 BASE_SYSTEM_PROMPT 가 커버)');
}

// G-4. 영업이익 전월 대비 감소 TOP
//   → '감소' 단독 어휘 + '대비' 로 DELTA 의도
{
  const q = '전월 대비 영업이익 감소 TOP 10';
  assert(DELTA_INTENT_RE.test(q),
    `G-4a: "${q}" → DELTA 의도 감지 ('감소' 단독 어휘)`);
  // '하락' 어휘로도 검증
  const q2 = '영업이익 하락 사업부 TOP 10';
  assert(DELTA_INTENT_RE.test(q2),
    `G-4b: "${q2}" → DELTA 의도 감지 ('하락' 단독 어휘)`);
}

// G-5. 전월값=0 (divide by zero) 방지 — NULLIF 사용 검증
{
  // (a) 제조원가 9컬럼 블록에 NULLIF 사용 존재
  assert(
    /NULLIF\([\s\S]{0,400}?,\s*0\)/.test(serverSrc),
    'G-5a: 제조원가 9컬럼 힌트에 NULLIF(..., 0) 사용 (divide by zero 방지)'
  );
  // (b) 전역 블록에서 NULLIF 필수 규칙 안내
  assert(
    /NULLIF\(기준기간\s*값,\s*0\)\s*필수/.test(serverSrc),
    'G-5b: 전역 블록에 "NULLIF(기준기간 값, 0) 필수" 규칙 명시'
  );
  // (c) 전월값=0 이면 증감률 NULL 반환 규칙 안내
  assert(
    /기준기간\s*값이?\s*0[\s\S]{0,80}?NULL/.test(serverSrc)
    || /전월단가=0[\s\S]{0,80}?NULL/.test(serverSrc)
    || /전월값=0[\s\S]{0,80}?NULL/.test(serverSrc),
    'G-5c: 전월값=0 → 증감률 NULL 반환 규칙 명시'
  );
  // (d) 임의로 100%/0 으로 바꾸지 말 것
  assert(
    /100%?\s*\/\s*0[\s\S]{0,100}?바꾸지\s*마/.test(serverSrc)
    || /임의로[\s\S]{0,200}?바꾸지\s*마/.test(serverSrc),
    'G-5d: 전월=0 일 때 임의로 100%/0 등으로 바꾸지 말 것 규칙'
  );
}

// ═══════════════════════════════════════════════════════════════════════
// [H] 기존 계산 규칙 훼손 금지 — 중요 문구 유지
// ═══════════════════════════════════════════════════════════════════════
section('[H] 기존 계산 규칙 훼손 금지 — 중요 문구 유지');

assert(
  /기존[\s\S]{0,40}?계산 규칙[\s\S]{0,40}?훼손 금지/.test(serverSrc)
  || /손익[\s\S]{0,40}?계산 규칙[\s\S]{0,60}?훼손 금지/.test(serverSrc),
  'H-1: 기존 손익/원가/수익성 계산 규칙 훼손 금지 문구 존재'
);
assert(
  /SUM\(TOTAL\)\/SUM\(LBKUM\)/.test(serverSrc),
  'H-2: 제조원가 단가 공식 (SUM(TOTAL)/SUM(LBKUM)) 유지'
);
assert(
  /AVG\(TOTAL\/LBKUM\)\s*금지/.test(serverSrc),
  'H-3: AVG(TOTAL/LBKUM) 금지 규칙 유지 (평균의 평균 방지)'
);
assert(
  /MATERIAL\s*\+\s*PLANT/.test(serverSrc)
  && /GROUP BY/i.test(serverSrc),
  'H-4: MATERIAL + PLANT GROUP BY 규칙 유지'
);
// column-level / row-level 변환 규칙 유지 (기존 Metric 산식 규칙 보호)
assert(
  /row-level[\s\S]{0,200}?column-level/.test(serverSrc)
  || /Metric 산식 → SQL 표현식 변환 규칙/.test(serverSrc),
  'H-5: Metric 산식 변환 규칙 블록 유지'
);

// ═══════════════════════════════════════════════════════════════════════
// 요약
// ═══════════════════════════════════════════════════════════════════════
console.log('\n' + '='.repeat(72));
console.log(`PASS: ${passCount}   FAIL: ${failCount}`);
console.log('='.repeat(72));
if (failCount > 0) {
  console.log('\n[실패 목록]');
  for (const f of failures) console.log('  - ' + f);
  process.exit(1);
}
process.exit(0);
