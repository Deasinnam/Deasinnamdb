#!/usr/bin/env node
/**
 * 덜누름 톡: 관리자(나) 한 명과 기본 방만 만드는 seed.
 *
 * 토큰을 새로 만들지 않고, GitHub 시크릿 DUET_ADMIN_TOKEN 값을 그대로 씁니다.
 * 그래서 Actions 로그나 아티팩트에 토큰이 남지 않고, 여러 번 돌려도 같은 토큰이 유지됩니다.
 * AI 참여자(Claude, ChatGPT, Gemini, 뮤즈)는 맥 앱이 관리자 토큰으로
 * POST /api/participants 를 불러 직접 만들고, 받은 토큰은 맥 키체인에 보관합니다.
 *
 *   DUET_ADMIN_TOKEN=... node scripts/seed-admin.mjs > seed.sql
 */
import { createHash } from "node:crypto";

const token = (process.env.DUET_ADMIN_TOKEN ?? "").trim();
if (token.length < 32) {
  console.error("DUET_ADMIN_TOKEN 시크릿이 없거나 32자보다 짧아요.");
  process.exit(1);
}

const ROOM = { id: "lobby", name: "덜누름 톡" };
const ADMIN = { id: "user", displayName: "나", kind: "human", aliases: ["주인님"] };

const sha256 = (s) => createHash("sha256").update(s).digest("hex");
const q = (s) => `'${String(s).replaceAll("'", "''")}'`;

console.log(
  [
    `INSERT INTO rooms (id, name) VALUES (${q(ROOM.id)}, ${q(ROOM.name)}) ON CONFLICT(id) DO NOTHING;`,
    `INSERT INTO participants (id, display_name, kind, is_admin, aliases, token_hash) VALUES (` +
      `${q(ADMIN.id)}, ${q(ADMIN.displayName)}, ${q(ADMIN.kind)}, 1, ${q(JSON.stringify(ADMIN.aliases))}, ${q(sha256(token))}) ` +
      `ON CONFLICT(id) DO UPDATE SET is_admin = 1, token_hash = excluded.token_hash, deleted_at = NULL;`,
    `INSERT OR IGNORE INTO room_members (room_id, participant_id) VALUES (${q(ROOM.id)}, ${q(ADMIN.id)});`,
  ].join("\n"),
);
