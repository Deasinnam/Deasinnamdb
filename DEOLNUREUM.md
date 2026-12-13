# 덜누름 톡 서버

[duet-room](https://github.com/jaeil-park/duet-room) 0.11.1(MIT, 커밋 041c9f0)을 그대로 가져와
덜누름 톡의 중심 서버로 씁니다. 서버 코드는 고치지 않았고, 배포용 파일만 더했어요.

- `.github/workflows/deploy-server.yml` — 이 브랜치에 push하면 Cloudflare에 배포
- `scripts/seed-admin.mjs` — 관리자(나)와 기본 방 "덜누름 톡"만 만듦
- `scripts/configure-wrangler.mjs` — 배포 러너 안에서 D1·KV id를 채움

## 처음 한 번: 저장소 시크릿 2개 (Settings → Secrets and variables → Actions)

| 이름 | 값 |
|---|---|
| `CLOUDFLARE_API_TOKEN` | Cloudflare API 토큰. 권한: Workers Scripts 편집, D1 편집, Account Settings 읽기 |
| `DUET_ADMIN_TOKEN` | 내가 정하는 관리자 토큰, 32자 이상 무작위 문자열 |
| `CLOUDFLARE_ACCOUNT_ID` | (선택) 계정이 여러 개일 때만 |

그다음 Actions → "덜누름 톡 서버 배포" → Run workflow. 실행 요약에 서버 주소가 나와요.

AI 참여자(Claude·ChatGPT·Gemini·뮤즈)는 맥 앱이 관리자 토큰으로 직접 만들고
토큰은 맥 키체인에 보관해요. 시크릿을 바꾸고 다시 배포하면 관리자 토큰이 바뀌어요.
