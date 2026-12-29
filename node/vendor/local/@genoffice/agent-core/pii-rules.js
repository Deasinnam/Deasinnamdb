"use strict";
var __defProp = Object.defineProperty;
var __getOwnPropDesc = Object.getOwnPropertyDescriptor;
var __getOwnPropNames = Object.getOwnPropertyNames;
var __hasOwnProp = Object.prototype.hasOwnProperty;
var __export = (target, all) => {
  for (var name in all)
    __defProp(target, name, { get: all[name], enumerable: true });
};
var __copyProps = (to, from, except, desc) => {
  if (from && typeof from === "object" || typeof from === "function") {
    for (let key of __getOwnPropNames(from))
      if (!__hasOwnProp.call(to, key) && key !== except)
        __defProp(to, key, { get: () => from[key], enumerable: !(desc = __getOwnPropDesc(from, key)) || desc.enumerable });
  }
  return to;
};
var __toCommonJS = (mod) => __copyProps(__defProp({}, "__esModule", { value: true }), mod);

// ../ieum4/packages/agent-core/src/pseudonym/pii-rules.ts
var pii_rules_exports = {};
__export(pii_rules_exports, {
  detectKoreanPii: () => detectKoreanPii,
  isValidKoreanBizNo: () => isValidKoreanBizNo,
  isValidKoreanRrn: () => isValidKoreanRrn,
  isValidLuhn: () => isValidLuhn
});
module.exports = __toCommonJS(pii_rules_exports);

// ../ieum4/packages/agent-core/src/pseudonym/detectors-ko.ts
var PLACEHOLDER_VALUE_RE = /^[○◯〇□■Xx*_\-\s]+$|^\(예시|예시\)|홍길동|OOO|YYYY/;
function digitsOnly(raw) {
  return raw.replace(/[０-９]/g, (ch) => String.fromCharCode(ch.charCodeAt(0) - 65296 + 48)).replace(/[^0-9]/g, "");
}
function isValidKoreanRrn(raw) {
  const d = digitsOnly(raw);
  if (d.length !== 13) return { valid: false };
  const yy = Number(d.slice(0, 2));
  const mm = Number(d.slice(2, 4));
  const dd = Number(d.slice(4, 6));
  const genderDigit = Number(d[6]);
  if (mm < 1 || mm > 12 || dd < 1 || dd > 31) return { valid: false };
  if (genderDigit < 1 || genderDigit > 8) return { valid: false };
  const century = genderDigit === 1 || genderDigit === 2 || genderDigit === 5 || genderDigit === 6 ? 1900 : 2e3;
  const year = century + yy;
  const probe = new Date(Date.UTC(year, mm - 1, dd));
  if (probe.getUTCFullYear() !== year || probe.getUTCMonth() !== mm - 1 || probe.getUTCDate() !== dd) {
    return { valid: false };
  }
  const weights = [2, 3, 4, 5, 6, 7, 8, 9, 2, 3, 4, 5];
  let sum = 0;
  for (let i = 0; i < 12; i++) sum += Number(d[i]) * (weights[i] ?? 0);
  const check = Number(d[12]);
  const isForeigner = genderDigit >= 5 && genderDigit <= 8;
  const expected = isForeigner ? (13 - sum % 11) % 10 : (11 - sum % 11) % 10;
  const checksumOk = check === expected || year >= 2020 && (genderDigit === 3 || genderDigit === 4 || genderDigit === 7 || genderDigit === 8);
  if (!checksumOk) return { valid: false };
  const decade = Math.floor(year / 10) * 10;
  const sex = genderDigit % 2 === 1 ? "\uB0A8" : "\uC5EC";
  return { valid: true, hint: `${decade}\uB144\uB300\xB7${sex}` };
}
function isValidKoreanBizNo(raw) {
  const d = digitsOnly(raw);
  if (d.length !== 10) return false;
  const weights = [1, 3, 7, 1, 3, 7, 1, 3, 5];
  let sum = 0;
  for (let i = 0; i < 9; i++) sum += Number(d[i]) * (weights[i] ?? 0);
  sum += Math.floor(Number(d[8]) * 5 / 10);
  const expected = (10 - sum % 10) % 10;
  return Number(d[9]) === expected;
}
function isValidLuhn(raw) {
  const d = digitsOnly(raw);
  if (d.length < 13 || d.length > 19) return false;
  if (/^(\d)\1+$/.test(d)) return false;
  let sum = 0;
  let alt = false;
  for (let i = d.length - 1; i >= 0; i--) {
    let n = Number(d[i]);
    if (alt) {
      n *= 2;
      if (n > 9) n -= 9;
    }
    sum += n;
    alt = !alt;
  }
  return sum % 10 === 0;
}
var LOOKALIKE_CONTEXT_RE = /(?:ISBN|ISSN|EAN|바코드|법인등록번호|법인번호|제품번호|품목코드|문서번호)\s*[:：]?\s*$/i;
var RRN_RE = /(?<!\d)([0-9０-９]{6})\s*[-–—]\s*([1-8１-８][0-9０-９]{6})(?!\d)/g;
var CARD_RE = /(?<!\d)(?:\d{4}[-\s]\d{4}[-\s]\d{4}[-\s]\d{3,4})(?!\d)/g;
var BIZNO_RE = /(?<!\d)\d{3}-\d{2}-\d{5}(?!\d)/g;
var PHONE_RE = /(?<!\d)(?:01[016789]|02|0[3-6][1-5]|070)\s*[-.)]\s*\d{3,4}\s*[-.]\s*\d{4}(?!\d)/g;
var EMAIL_RE = /\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b/g;
var ACCOUNT_NUMBER = String.raw`(\d{2,6}-\d{2,6}-\d{2,9}(?:-\d{1,6})?)(?!-?\d)`;
var ACCOUNT_GAP = String.raw`[\s:：|/,·()[\]]*`;
var BANK_WORDS = "\uAD6D\uBBFC|\uC2E0\uD55C|\uC6B0\uB9AC|\uD558\uB098|\uAE30\uC5C5";
var BANK_NAME = String.raw`[가-힣]{0,10}(?:은행|뱅크|금고|농협|수협|신협|우체국)|(?<![가-힣])(?:${BANK_WORDS})`;
var LABELLED_ACCOUNT_RE = new RegExp(
  String.raw`계\s*좌(?:\s*번\s*호)?${ACCOUNT_GAP}(?:(?:[A-Za-z]{2,4}\s?)?(?:${BANK_NAME})${ACCOUNT_GAP})?${ACCOUNT_NUMBER}`,
  "g"
);
var BANK_NUMBER_RE = new RegExp(`(${BANK_NAME})${ACCOUNT_GAP}${ACCOUNT_NUMBER}`, "g");
var KNOWN_BANK_RE = new RegExp(
  `^(?:${BANK_WORDS})$|(?:\uB18D\uD611|\uC218\uD611|\uC2E0\uD611|\uAE08\uACE0|\uC6B0\uCCB4\uAD6D)$|(?:\uAD6D\uBBFC|\uC2E0\uD55C|\uC6B0\uB9AC|\uD558\uB098|\uAE30\uC5C5|\uB18D\uD611|\uC218\uD611|\uC0B0\uC5C5|\uC81C\uC77C|\uC528\uD2F0|\uC544\uC774\uC5E0|\uB300\uAD6C|\uBD80\uC0B0|\uACBD\uB0A8|\uAD11\uC8FC|\uC804\uBD81|\uC81C\uC8FC)\uC740\uD589$|(?:\uCE74\uCE74\uC624|\uD1A0\uC2A4|\uCF00\uC774)\uBC45\uD06C$`
);
var NUMBER_LABEL_RE = /(?:문서|접수|관리|계약|주문|승인|사건|고객|제품|등록|일련|법인)\s*번\s*호\s*[:：|]?\s*$/;
var DATE_RE = /^(?:19|20)?\d{2}-(?:0?[1-9]|1[0-2])-(?:0?[1-9]|[12]\d|3[01])$/;
var PHONE_LIKE_RE = /^0(?:2|[1-7]\d|80|50\d)-\d{3,4}-\d{4}$/;
function readBankNumber(before, bank, number) {
  if (NUMBER_LABEL_RE.test(before) || LOOKALIKE_CONTEXT_RE.test(before)) return null;
  if (PHONE_LIKE_RE.test(number)) return null;
  const digits = digitsOnly(number).length;
  const looksNumberedByYear = /^(?:19|20)\d{2}-/.test(number);
  const looksLikeBizNo = /^\d{3}-\d{2}-\d{5}$/.test(number);
  return KNOWN_BANK_RE.test(bank) && digits >= 10 && digits <= 16 && !looksNumberedByYear && !looksLikeBizNo ? "sure" : "doubtful";
}
var NAME_LABEL_RE = /(?:성\s*명|이\s*름|신\s*청\s*인|대\s*표\s*자|대\s*리\s*인|담\s*당\s*자|작\s*성\s*자|예\s*금\s*주)\s*(?:[:：|]|\t+)\s*([가-힣]{2,4})(?=[\s,|()[\].]|$)/g;
var ADDRESS_LABEL_RE = /(?:주\s*소|거\s*주\s*지|소\s*재\s*지|거\s*소)\s*(?:[:：|]|\t+)\s*([^\n|]{6,80}?)(?=\s*\||$|\n)/gm;
var STRICT_ID_LABEL_RE = /(?:학\s*번|사\s*번|군\s*번|수\s*험\s*번\s*호|환\s*자\s*번\s*호|사\s*건\s*번\s*호|민\s*원\s*번\s*호|자\s*격\s*번\s*호)\s*(?:[:：|]|\t+)\s*([A-Za-z0-9가-힣-]{4,24})/g;
function isLookalikeContext(text, start) {
  const before = text.slice(Math.max(0, start - 24), start);
  return LOOKALIKE_CONTEXT_RE.test(before);
}
function addNonOverlapping(spans, candidate) {
  const trimmed = candidate.value.trim();
  if (!trimmed || PLACEHOLDER_VALUE_RE.test(trimmed)) return;
  for (const existing of spans) {
    if (candidate.start < existing.end && candidate.end > existing.start) return;
  }
  spans.push(candidate);
}
function detectKoreanPii(text, options = {}) {
  if (!text) return [];
  const level = options.level ?? "standard";
  const spans = [];
  for (const m of text.matchAll(RRN_RE)) {
    const start = m.index ?? 0;
    if (isLookalikeContext(text, start)) continue;
    const check = isValidKoreanRrn(m[0]);
    if (!check.valid) continue;
    addNonOverlapping(spans, {
      kind: "rrn",
      start,
      end: start + m[0].length,
      value: m[0],
      ...check.hint ? { hint: check.hint } : {}
    });
  }
  for (const m of text.matchAll(CARD_RE)) {
    const start = m.index ?? 0;
    if (isLookalikeContext(text, start)) continue;
    if (!isValidLuhn(m[0])) continue;
    addNonOverlapping(spans, {
      kind: "card",
      start,
      end: start + m[0].length,
      value: m[0]
    });
  }
  for (const m of text.matchAll(BIZNO_RE)) {
    const start = m.index ?? 0;
    if (isLookalikeContext(text, start)) continue;
    if (!isValidKoreanBizNo(m[0])) continue;
    addNonOverlapping(spans, {
      kind: "bizno",
      start,
      end: start + m[0].length,
      value: m[0]
    });
  }
  for (const m of text.matchAll(EMAIL_RE)) {
    const start = m.index ?? 0;
    addNonOverlapping(spans, {
      kind: "email",
      start,
      end: start + m[0].length,
      value: m[0]
    });
  }
  for (const m of text.matchAll(PHONE_RE)) {
    const start = m.index ?? 0;
    if (isLookalikeContext(text, start)) continue;
    addNonOverlapping(spans, {
      kind: "phone",
      start,
      end: start + m[0].length,
      value: m[0]
    });
  }
  for (const m of text.matchAll(LABELLED_ACCOUNT_RE)) {
    const num = m[1];
    if (!num || DATE_RE.test(num)) continue;
    const end = (m.index ?? 0) + m[0].length;
    addNonOverlapping(spans, { kind: "account", start: end - num.length, end, value: num });
  }
  for (const m of text.matchAll(BANK_NUMBER_RE)) {
    const [whole, bank, num] = m;
    if (!bank || !num || DATE_RE.test(num)) continue;
    const from = m.index ?? 0;
    const reading = readBankNumber(text.slice(Math.max(0, from - 24), from), bank, num);
    if (!reading) continue;
    const end = from + whole.length;
    addNonOverlapping(spans, {
      kind: "account",
      start: end - num.length,
      end,
      value: num,
      ...reading === "doubtful" ? { doubtful: true } : {}
    });
  }
  for (const m of text.matchAll(NAME_LABEL_RE)) {
    const val = m[1];
    if (!val) continue;
    const start = (m.index ?? 0) + m[0].lastIndexOf(val);
    addNonOverlapping(spans, {
      kind: "name",
      start,
      end: start + val.length,
      value: val
    });
  }
  for (const m of text.matchAll(ADDRESS_LABEL_RE)) {
    const val = m[1]?.trim();
    if (!val || !/[시도군구읍면동로길]/.test(val)) continue;
    const start = (m.index ?? 0) + m[0].indexOf(val);
    addNonOverlapping(spans, {
      kind: "address",
      start,
      end: start + val.length,
      value: val
    });
  }
  if (level === "strict") {
    for (const m of text.matchAll(STRICT_ID_LABEL_RE)) {
      const val = m[1];
      if (!val) continue;
      const start = (m.index ?? 0) + m[0].lastIndexOf(val);
      addNonOverlapping(spans, {
        kind: "other_id",
        start,
        end: start + val.length,
        value: val
      });
    }
  }
  for (const term of options.customTerms ?? []) {
    const clean = term.trim();
    if (clean.length < 2) continue;
    let idx = text.indexOf(clean);
    while (idx !== -1) {
      addNonOverlapping(spans, {
        kind: "custom",
        start: idx,
        end: idx + clean.length,
        value: clean
      });
      idx = text.indexOf(clean, idx + clean.length);
    }
  }
  spans.sort((a, b) => a.start - b.start);
  return spans;
}
// Annotate the CommonJS export names for ESM import in node:
0 && (module.exports = {
  detectKoreanPii,
  isValidKoreanBizNo,
  isValidKoreanRrn,
  isValidLuhn
});
