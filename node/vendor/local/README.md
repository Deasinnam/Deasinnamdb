# vendor/local

- `@genoffice/agent-core/*.js`: IeumOffice v0.14.4 `packages/agent-core/src`의 exports 전부(1.0.22부터 루트 `.` = index.js 포함, `pii-rules` · `pseudonym-vault` 추가 — v0.14.4 워드 메인 코드가 루트를 불러옴:
  `redact-core`, `redact-range`, `skill-mcp-refs`, `user-skill-names`, `skill-editors`, `mind-map`, `doubled-escapes`,
  `user-mcp/names`, `user-mcp/result`)를 esbuild로 CommonJS 변환한 것(Apache-2.0).
  ★ IeumOffice 버전을 올릴 때 원본 `packages/agent-core/package.json`의 exports가 늘었는지 꼭 확인하고 같이 다시 만들 것
  (v0.13.0에서 `./skill-editors`가 빠져 문서 · 프레젠테이션 메인 코드가 "ERR_PACKAGE_PATH_NOT_EXPORTED"로 안 열렸음).
  다시 만들기: `npx esbuild <원본>/packages/agent-core/src/<이름>.ts --bundle --platform=node --format=cjs --target=node20 --outfile=@genoffice/agent-core/<이름>.js`
- `electron-updater/`: 안드로이드판에는 자동 업데이트가 없어 모양만 맞춘 빈 구현.

## @genoffice/doc2docx.js (1.0.16)

예전 워드(.doc · .dot, Word 97-2003)를 .docx 로 바꾸는 변환기. 이음오피스 v0.14.4 `packages/doc2docx`(Apache-2.0, 1.0.22에서 다시 묶음)를
의존 패키지(`@genoffice/compound-file` · `@genoffice/docx-engine` · cfb · jszip · fast-xml-parser · utif2)와 함께
esbuild 로 한 파일(CommonJS)로 묶은 것. host.js 가 워드 편집기 세션을 열 때 .doc 를 바꿔 `docs:consume-copy` 로 넘김.

다시 만들기: 빈 폴더에서 `npm i cfb@1.2.2 jszip@3.10.1 fast-xml-parser utif2 esbuild@0.24.0`, `node_modules/@genoffice/<이름>` 에
이음오피스 소스의 `packages/<이름>` 을 심볼릭 링크로 걸고(v0.14.2부터 doc2docx · compound-file · docx-engine 에 더해
`agent-core` · `pptx-engine` · `zip-gate` 도 필요)
`export { convertLegacyDocToDocx, isLegacyDocError } from '@genoffice/doc2docx'` 한 줄 파일을
`npx esbuild entry.ts --bundle --platform=node --format=cjs --target=node20 --preserve-symlinks` 로 묶음.
