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

// ../../../../../../pblsketch/ieum-v0.13.9/packages/agent-core/src/hiding-memo.ts
var hiding_memo_exports = {};
__export(hiding_memo_exports, {
  HIDING_MEMO_PREFIXES: () => HIDING_MEMO_PREFIXES,
  buildHidingMemoText: () => buildHidingMemoText,
  hidingMemoPrefix: () => hidingMemoPrefix,
  isHidingMemoText: () => isHidingMemoText,
  readHidingMemoLabel: () => readHidingMemoLabel,
  relabelHidingMemoText: () => relabelHidingMemoText
});
module.exports = __toCommonJS(hiding_memo_exports);

// ../../../../../../pblsketch/ieum-v0.13.9/packages/agent-core/src/hiding-langs.ts
var HIDING_LANGS = [
  "zh",
  "en",
  "ja",
  "ko",
  "fr",
  "de",
  "es",
  "th",
  "id",
  "ru",
  "ar",
  "pt",
  "it",
  "pl",
  "cs",
  "nl",
  "ms",
  "he",
  "hi",
  "zh-TW",
  "vi",
  "tr"
];
function hidingLangOf(lang) {
  return HIDING_LANGS.includes(lang) ? lang : "en";
}
var SENSITIVE_INFO_WORD = {
  zh: "\u654F\u611F\u4FE1\u606F",
  en: "Sensitive info",
  ja: "\u6A5F\u5BC6\u60C5\u5831",
  ko: "\uBBFC\uAC10\uC815\uBCF4",
  fr: "Informations sensibles",
  de: "Sensible Daten",
  es: "Informaci\xF3n sensible",
  th: "\u0E02\u0E49\u0E2D\u0E21\u0E39\u0E25\u0E2D\u0E48\u0E2D\u0E19\u0E44\u0E2B\u0E27",
  id: "Informasi sensitif",
  ru: "\u041A\u043E\u043D\u0444\u0438\u0434\u0435\u043D\u0446\u0438\u0430\u043B\u044C\u043D\u044B\u0435 \u0434\u0430\u043D\u043D\u044B\u0435",
  ar: "\u0645\u0639\u0644\u0648\u0645\u0627\u062A \u062D\u0633\u0627\u0633\u0629",
  pt: "Informa\xE7\xF5es sens\xEDveis",
  it: "Informazioni sensibili",
  pl: "Dane wra\u017Cliwe",
  cs: "Citliv\xE9 \xFAdaje",
  nl: "Gevoelige gegevens",
  ms: "Maklumat sensitif",
  he: "\u05DE\u05D9\u05D3\u05E2 \u05E8\u05D2\u05D9\u05E9",
  hi: "\u0938\u0902\u0935\u0947\u0926\u0928\u0936\u0940\u0932 \u091C\u093E\u0928\u0915\u093E\u0930\u0940",
  "zh-TW": "\u654F\u611F\u8CC7\u8A0A",
  vi: "Th\xF4ng tin nh\u1EA1y c\u1EA3m",
  tr: "Hassas bilgi"
};

// ../../../../../../pblsketch/ieum-v0.13.9/packages/agent-core/src/redact-core.ts
var MAX_LABEL_LENGTH = 40;
var LABEL_STRIP = /[{}<>="']/g;
var LABEL_STRIP_COMMENT = /[{}<>="'*/]/g;
function sanitizeLabel(raw, options = {}) {
  return cutLabel(
    raw.replace(options.forComment ? LABEL_STRIP_COMMENT : LABEL_STRIP, "").replace(/\s+/g, " ").trim(),
    MAX_LABEL_LENGTH
  ).trim();
}
function cutLabel(text, max) {
  if (text.length <= max) return text;
  let end = max;
  const last = text.charCodeAt(end - 1);
  if (last >= 55296 && last <= 56319) end -= 1;
  return text.slice(0, end);
}

// ../../../../../../pblsketch/ieum-v0.13.9/packages/agent-core/src/hiding-memo.ts
var HIDING_MEMO_PREFIXES = {
  zh: ["\u9690\u85CF\u654F\u611F\u4FE1\u606F"],
  en: ["Hide sensitive info"],
  ja: ["\u6A5F\u5BC6\u60C5\u5831\u3092\u96A0\u3059"],
  ko: ["\uBBFC\uAC10\uC815\uBCF4 \uAC00\uB9AC\uAE30"],
  fr: ["Masquer les informations sensibles"],
  de: ["Sensible Daten ausblenden"],
  es: ["Ocultar informaci\xF3n sensible"],
  th: ["\u0E0B\u0E48\u0E2D\u0E19\u0E02\u0E49\u0E2D\u0E21\u0E39\u0E25\u0E2D\u0E48\u0E2D\u0E19\u0E44\u0E2B\u0E27"],
  id: ["Sembunyikan informasi sensitif"],
  ru: ["\u0421\u043A\u0440\u044B\u0442\u044C \u043A\u043E\u043D\u0444\u0438\u0434\u0435\u043D\u0446\u0438\u0430\u043B\u044C\u043D\u044B\u0435 \u0434\u0430\u043D\u043D\u044B\u0435"],
  ar: ["\u0625\u062E\u0641\u0627\u0621 \u0627\u0644\u0645\u0639\u0644\u0648\u0645\u0627\u062A \u0627\u0644\u062D\u0633\u0627\u0633\u0629"],
  pt: ["Ocultar informa\xE7\xF5es sens\xEDveis"],
  it: ["Nascondi informazioni sensibili"],
  pl: ["Ukryj dane wra\u017Cliwe"],
  cs: ["Skr\xFDt citliv\xE9 \xFAdaje"],
  nl: ["Gevoelige gegevens verbergen"],
  ms: ["Sembunyikan maklumat sensitif"],
  he: ["\u05D4\u05E1\u05EA\u05E8\u05EA \u05DE\u05D9\u05D3\u05E2 \u05E8\u05D2\u05D9\u05E9"],
  hi: ["\u0938\u0902\u0935\u0947\u0926\u0928\u0936\u0940\u0932 \u091C\u093E\u0928\u0915\u093E\u0930\u0940 \u091B\u093F\u092A\u093E\u090F\u0901"],
  "zh-TW": ["\u96B1\u85CF\u654F\u611F\u8CC7\u8A0A"],
  vi: ["\u1EA8n th\xF4ng tin nh\u1EA1y c\u1EA3m"],
  tr: ["Hassas bilgileri gizle"]
};
var READ_DEFAULT_LABEL = "private";
function foldPrefix(text) {
  return text.normalize("NFKC").toLowerCase().replace(/̇/g, "").replace(/ı/g, "i").replace(/\s+/g, "");
}
var KNOWN_PREFIXES = new Set(
  HIDING_LANGS.flatMap((lang) => HIDING_MEMO_PREFIXES[lang].map(foldPrefix))
);
function hidingMemoPrefix(lang) {
  const list = HIDING_MEMO_PREFIXES[hidingLangOf(lang)];
  const last = list[list.length - 1];
  if (last === void 0) throw new Error(`no hiding memo prefix for ${lang}`);
  return last;
}
function labelToStore(label, lang) {
  return sanitizeLabel(label) || SENSITIVE_INFO_WORD[hidingLangOf(lang)];
}
function buildHidingMemoText(label, lang) {
  return `[${hidingMemoPrefix(lang)}] ${labelToStore(label, lang)}`;
}
function parseMemo(text) {
  const t = text.normalize("NFC").trim();
  if (!t.startsWith("[")) return null;
  const close = t.indexOf("]");
  if (close < 0) return null;
  if (!KNOWN_PREFIXES.has(foldPrefix(t.slice(1, close)))) return null;
  return { head: t.slice(0, close + 1), rest: t.slice(close + 1) };
}
function isHidingMemoText(text) {
  return parseMemo(text) !== null;
}
function readHidingMemoLabel(text) {
  const parsed = parseMemo(text);
  if (!parsed) return null;
  return sanitizeLabel(parsed.rest) || READ_DEFAULT_LABEL;
}
function relabelHidingMemoText(text, label, lang) {
  const parsed = parseMemo(text);
  if (!parsed) return null;
  return `${parsed.head} ${labelToStore(label, lang)}`;
}
// Annotate the CommonJS export names for ESM import in node:
0 && (module.exports = {
  HIDING_MEMO_PREFIXES,
  buildHidingMemoText,
  hidingMemoPrefix,
  isHidingMemoText,
  readHidingMemoLabel,
  relabelHidingMemoText
});
