#!/usr/bin/env node
/**
 * Actions 배포용: wrangler.jsonc 의 자리표시자를 실제 값으로 바꿉니다.
 *   node scripts/configure-wrangler.mjs <d1-database-id> <kv-namespace-id>
 * 바뀐 파일은 커밋하지 않습니다(배포 러너 안에서만 씀).
 */
import { readFileSync, writeFileSync } from "node:fs";

const [d1Id, kvId] = process.argv.slice(2);
if (!d1Id || !kvId) {
  console.error("usage: configure-wrangler.mjs <d1-id> <kv-id>");
  process.exit(1);
}

const config = {
  $schema: "node_modules/wrangler/config-schema.json",
  name: "deolnureum-talk",
  main: "src/index.ts",
  compatibility_date: "2026-12-01",
  compatibility_flags: ["nodejs_compat"],
  vars: {
    // 텔레그램 멘션 알림은 쓰지 않음(빈 값이면 꺼짐)
    MENTION_NOTIFY_PARTICIPANT_IDS: "",
    // 사회자 흐름에서 AI끼리 주고받는 횟수를 넉넉히 둠(기본 6)
    AGENT_MESSAGE_STREAK_LIMIT: "12",
    MESSAGE_RATE_LIMIT_PER_MINUTE: "30",
  },
  triggers: { crons: ["17 * * * *"] },
  d1_databases: [{ binding: "DB", database_name: "deolnureum-talk", database_id: d1Id }],
  kv_namespaces: [{ binding: "FILES", id: kvId }],
  observability: { enabled: true },
};

writeFileSync("wrangler.jsonc", JSON.stringify(config, null, 2) + "\n");
console.log("wrangler.jsonc 설정 완료");
