# 덜누름 워크 인수인계

문서·사진·동영상 편집을 한 앱에 담은 안드로이드 앱 "덜누름 워크"(옛 이름: 대신남 워크)의 현재 상태와 이어서 작업하는 방법입니다. (2026-11-11 작성, 2026-11-17 1.0.3 반영)

## 한눈에

| 항목 | 내용 |
|---|---|
| 앱 이름 | 덜누름 워크 |
| 패키지 | `com.daesinnam.work` (이름을 바꿔도 패키지는 그대로 — 덮어 설치 유지) |
| 현재 버전 | **1.0.3** (versionCode 4) · 이전 버전은 Releases `work-v<버전>`에 남김 |
| 내려받기 | 저장소 Releases `work-latest` → `DeolnureumWork.apk` (187MB, 휴대폰용 arm64). 버전별: `work-v1.0.3` → `DeolnureumWork-1.0.3.apk`, `work-v1.0.2` → `DeolnureumWork-1.0.2.apk` |
| 저장소 · 브랜치 | `Deasinnam/Deasinnamdb` · `daesinnam-work` |
| 최소 안드로이드 | 8.0 (minSdk 26), targetSdk 35, 64비트 ARM 전용 |
| 사용 기기 | 갤럭시 Z 폴드7 (SM-F966N, 안드로이드 17). **DeX에 연결해 키보드·마우스로** 씀 |

`work-latest`에는 같은 파일이 `DaesinnamWork.apk` 이름으로도 올라갑니다. 덜누름 사이트(deolnureum.com)의 예전 내려받기 주소가 끊기지 않게 하려는 것입니다.

## 요청 이력

1. 이음오피스(IeumOffice)를 안드로이드로 이식 → 단독 앱(브랜치 `ieumoffice-android`, 지금은 이 앱에 흡수)
2. ArtCraft의 동영상 편집기(FilmCraft) 안드로이드판 → 단독 앱(브랜치 `filmcraft-android`)
3. 사진(PhotoCraft)·동영상·문서를 한 앱으로 합치고 이름을 바꿔 달라는 요청 → "대신남 워크"
4. 이름을 **덜누름 워크**로 변경, 편집 화면에서 첫 화면으로 돌아가는 **홈 버튼** 추가
5. 키캡 모양 아이콘·흑백 첫 화면으로 바꿨다가 **취소** ("전에 것이 좋다") → 지금 디자인은 보라 바탕에 흰 "덜" 아이콘, 색 카드 첫 화면
6. "워드·엑셀·파워포인트·마인드맵이 대부분 작동을 안 해" (DeX) → 1.0.1에 문제 진단 추가 → 진단 결과로 원인 확정 → **1.0.2에서 수정**
7. "엑셀을 새 파일로 만들면 PDF·CSV 내보내기는 되는데 저장·다른 이름으로 저장이 안 됨", "사진·동영상 편집에서 언어 변경이 안 먹힘" → **1.0.3에서 수정** (아래 "1.0.3에서 고친 것")

## 법적 원칙 (지켜야 할 것)

사용자 요청은 "법적 분쟁을 피할 수 있는 한에서 기능은 똑같이"입니다.

- 세 편집기 모두 공개 라이선스(IeumOffice: Apache-2.0, PhotoCraft·FilmCraft: MIT 또는 Apache-2.0)라 코드를 쓸 수 있습니다. 대신:
  - 원작의 저작권 표시·라이선스 전문·NOTICE를 앱의 **정보 · 오픈소스 라이선스** 화면(`assets/work/about.html`, `work/licenses/`)에 그대로 넣습니다.
  - 원작에서 **바꾼 내용을 밝힙니다** (Apache-2.0 제4조, 같은 화면).
  - 원작의 **이름·로고는 제품 이름으로 쓰지 않습니다.** 출처 표시에만 씁니다. 편집기 안의 제품 이름은 빌드 때 "덜누름 워크"로 바꿉니다(`tools/build_web.py`의 `rebrand()`, `tools/work_assets.py`).
- 이 때문에 PhotoCraft·FilmCraft·이음오피스 단독판은 덜누름 사이트에 싣지 않기로 했습니다.

## 구조

```
HomeActivity     첫 화면 (assets/work/) — 문서·사진·동영상 고르기, 파일 열기 → 형식별 편집기
OfficeActivity   문서 편집 — IeumOffice 화면 + 앱 안 Node.js 문서 엔진
PhotoActivity    사진 편집 — 별도 프로세스(:photo), assets/photo/ + photo-bridge.js
FilmActivity     동영상 편집 — 별도 프로세스(:film), assets/film/ + film-bridge.js
CraftActivity    사진·동영상 공통: WebView, 저장 가로채기 → 안드로이드 파일 만들기, 열기·공유 넣기
HomeButton       편집 화면에 떠 있는 "홈" 단추 (끌어 옮길 수 있고 자리를 기억)
NodeRuntime      문서 엔진(Node) 실행·감시·진단
DocStore         문서 번호·복사·원래 위치로 옮겨 쓰기
WorkApp          프로세스별 WebView 데이터 폴더 분리
```

- 첫 화면과 편집기들은 각자 다른 작업(task)입니다(`singleTask` + 서로 다른 `taskAffinity`). DeX에서는 창이 따로 뜹니다.
- 문서 첫 화면에서 뒤로 → 워크 첫 화면. 사진·동영상에서 뒤로 → "닫기 / 홈으로(열어 두기) / 계속 작업".

```
web/shim/electron-shim.js   화면 쪽 가짜 electron (원작 preload를 그대로 쓰게 함) + 화면 상태 알림·연결 감시
web/home/                   문서 첫 화면: 파일 열기, 새 문서, 최근 문서, 문제 진단, 자동 점검
node/host.js                문서 엔진: 데스크톱 메인 코드를 문서마다 불러 돌리는 Node 호스트
node/fake-electron.js       메인 쪽 가짜 electron (ipcMain·app·BrowserWindow·dialog·protocol·Menu …)
node/codec.js               IPC 값(바이트 배열·Map 등)을 JSON으로 오가게 하는 규칙
node/vendor/                메인 코드가 바깥에서 찾는 패키지
tools/                      빌드·점검 스크립트 (아래)
```

원본 AppImage와 생성물(`assets/www`, `assets/photo`, `assets/film`, `node.zip`, `jniLibs`)은 저장소에 두지 않고 빌드 때 만듭니다.

## 문서 편집 (가장 복잡한 부분)

### 편집기 두 종류

| 종류 | 편집기 | 동작 |
|---|---|---|
| 화면만으로 | PDF(보기), 한글, 마크다운, HTML | 화면 코드가 파일을 직접 다룸 |
| **문서 엔진** | 워드, 엑셀, 파워포인트, EPUB, 마인드맵, 다이어그램 | 데스크톱 메인 코드(`modules/<m>/main`)를 앱 안 Node에서 그대로 실행 |

"워드·엑셀·파워포인트·마인드맵만 안 된다"면 문서 엔진 쪽 문제입니다.

### 흐름

```
화면(WebView) ──IeumAndroid 메시지──▶ 앱(Java) ──웹소켓(127.0.0.1, 비밀값)──▶ Node 호스트 ──▶ 데스크톱 메인 코드
화면이 읽는 자체 프로토콜 주소: https://appassets.androidplatform.net/proto/m/<모듈>/<프로토콜>/...
   └ 앱이 Node의 HTTP로 넘김 → 메인 코드의 protocol.handle 처리기가 응답
```

- 화면은 Node에 직접 붙지 않습니다(브라우저의 로컬 네트워크 차단 회피, 비밀값을 화면에 두지 않음).
- 문서를 열면 앱이 원본(content://)을 `files/docs/<번호>/<이름>`에 복사하고 그 경로로 세션을 엽니다. 메인 코드가 그 파일을 고쳐 쓰면 호스트가 앱에 "원래 위치로 옮겨 써라"(`android.syncFile`)를 보냅니다.
- 저장 대화상자는 안드로이드 "파일 만들기"로, 확인 창은 화면 안 모달로 바뀝니다. 데스크톱 메뉴 막대는 화면 오른쪽 아래 ⋯ → "메뉴 전체".
- 모듈마다 열린 문서는 하나입니다(같은 종류의 새 문서를 열면 이전 세션을 닫음).

### 문서 엔진 실행 (`NodeRuntime.java`)

- Node 실행 파일은 `lib/arm64-v8a/libnode.so`(Termux `nodejs-lts` 24.x). 안드로이드는 앱 설치 폴더의 파일만 실행을 허용하므로 라이브러리처럼 넣습니다(`useLegacyPackaging=true`, `extractNativeLibs=true`).
- Termux 라이브러리는 `libz_1.so`처럼 이름을 바꿔 넣고, 실행 때 원래 이름의 **심볼릭 링크**를 만듭니다(`assets/nodelibs.txt`). 링크 폴더는 `files/nodelib/<설치 위치별 이름>/`.
- `node.zip`은 첫 실행(또는 버전이 바뀐 뒤 첫 실행) 때 `files/node/app-<버전>`에 풉니다.
- 엔진은 **앱에 하나**입니다(싱글턴). 문서 화면이 열리면 `acquire`, 닫히면 `release` → 20초 뒤 종료.
- 시작 방법을 차례로 시도합니다: `direct`(링크 + 직접 실행) → `copy`(라이브러리 복사) → `linker`(시스템 로더로 실행). 통한 방법을 기억합니다. 시작 뒤 `/health`에 실제로 붙어 본 다음에 "준비됨"으로 칩니다.
- 끌 때는 **강제 종료(SIGKILL)** 를 씁니다. 편집기 코드가 SIGTERM을 가로채 `app.quit()`만 부르기 때문에 보통의 종료로는 꺼지지 않습니다. `host.js`도 SIGTERM을 받으면 바로 끝내고, 앱이 사라지면(입력 통로가 닫히면) 스스로 끝납니다(`IEUM_PARENT_WATCH`).
- 엔진과의 연결은 프록시를 거치지 않습니다. 연결에 실패하면 엔진을 다시 시작해 한 번 더 붙습니다.

### 안 열릴 때 (1.0.1부터)

- 열지 못하면 이유와 **다시 시도 · 문제 진단** 단추가 화면에 남습니다.
- 문서 첫 화면 아래 **문제 진단**: 기기·웹뷰·창 상태, 엔진 파일, 엔진 시작·연결, 워드·엑셀·파워포인트·마인드맵의 새 문서·견본 문서 열기, 엔진 기록과 출력. **결과 복사 / 보내기**. 문서 내용과 파일 이름은 담지 않습니다.
- 편집기가 엔진에 붙지 못하면(12초) 빈 화면 대신 안내가 뜨고, 엔진이 다시 시작돼 세션이 사라지면 "편집기 연결이 끝났습니다" 안내가 뜹니다.
- 편집 화면은 상태를 앱 기록에 남깁니다(`pageReport`: state / settled / stuck / session-lost / error) → 진단 결과의 "기록"에 나옵니다.

### 원본 코드에 손대는 곳 (빌드 때 자동, `tools/build_web.py`)

- 화면 코드가 직접 만드는 자체 프로토콜 주소 → `/proto/m/<모듈>/...`, CSP 안의 자체 프로토콜 출처 → 앱 출처
- 다이어그램의 draw.io 메시지 출처 확인, 슬라이드의 메타파일 주소 판별, EPUB 본문 iframe의 CSP
- 제품 이름 바꾸기(`rebrand()`)
- 원본이 바뀌어 고칠 곳을 못 찾으면 빌드가 멈추며 알려 줍니다. **IeumOffice 버전을 올릴 때 가장 먼저 깨지는 곳**입니다(지금은 `v0.13.0` 고정, 워크플로의 `IEUM_VERSION`).

## 사진·동영상 편집

- **사진**: PhotoCraft 공식 웹 빌드(지금 v0.22.0)를 그대로 넣고 로딩 문구만 바꿉니다. 빌드 때마다 최신 릴리스를 받습니다.
- **동영상**: FilmCraft 최신 릴리스(지금 v0.19.0) 소스를 받아 직접 빌드합니다(`cargo xtask web`, wasm-bindgen, wasm-opt). 공식 웹 빌드는 H.264 내보내기가 실패해서(웹에서 스레드 풀을 못 만듦) `tools/filmcraft_patch.py`로 고칩니다.
- 둘 다 `CraftActivity`가 내려받기를 가로채 안드로이드 "파일 만들기"로 저장하고, 다른 앱에서 연 파일·공유받은 파일을 편집기에 넣어 줍니다.
- 각자 별도 프로세스라 한쪽이 메모리 문제로 꺼져도 다른 쪽은 살아 있습니다.
- 두 원작 모두 "최신"을 받으므로 **원작이 바뀌면 빌드가 달라질 수 있습니다.**

## 빌드·점검·배포

`daesinnam-work` 브랜치에 올리면 GitHub Actions가 돕니다(**약 28분**). 문서만 고칠 때는 커밋 메시지에 `[skip ci]`.

1. 앱 코드 컴파일 확인 (오래 걸리는 준비 전에 먼저)
2. IeumOffice AppImage·소스 받기 → 화면·엔진 묶기 → 안드로이드용 Node 받기 → 엑셀 엔진(Rust `xlsx-sidecar`) 컴파일
3. PhotoCraft 받기, FilmCraft 소스 빌드 → `tools/work_assets.py`(에셋·이름·라이선스·정보 화면·`build.txt`)
4. 크롬에서 동영상 편집 점검(`tools/web_selftest.mjs`: 시작·가져오기·열기·MP4 내보내기·저장)
5. **에뮬레이터 안드로이드 14** (통과해야 배포): 첫 화면, 견본 문서 6종, 첫 화면을 거쳐 새 워드·엑셀·파워포인트·마인드맵, 문서 화면 닫으면 엔진 꺼짐, 닫았다 다시 열기, 문제 진단, 엔진이 하나만 떠 있는지, **덮어 설치 뒤 열기**, 사진, 동영상
6. **에뮬레이터 안드로이드 16** (문서 편집만, 실패해도 배포는 진행 — 결과는 `work-ci` 설명에 표시)
7. 서명한 arm64 APK를 `work-latest`에 올림. 점검 화면·기록은 `work-ci`

- 서명: 저장소 비밀값 `AMP_KEYSTORE_*`. 키 파일은 저장소에 없습니다.
- 에뮬레이터용 시험 빌드는 x86_64도 넣습니다(`-PworkAbis=arm64-v8a,x86_64`). 배포용은 arm64만.
- 에뮬레이터는 GPU 텍스처 한계(4096) 때문에 동영상 편집기를 끝까지 못 띄웁니다. 그래서 동영상의 실제 편집 동작은 크롬 점검이, 에뮬레이터는 앱 연결만 확인합니다.
- 시험용 빌드에서만 `am start … OfficeActivity --es ieum.flow docs|sheets|slides|mindmap|diag|none`으로 사람이 누르는 길을 따라 열 수 있습니다.

### arm64 엔진 따로 확인하기 (`arm64-check` 브랜치)

실기기가 없어서 만든 임시 브랜치입니다. arm64 러너에서 `termux-docker`(안드로이드 bionic)로 **배포된 APK의** Node 엔진을 돌립니다: Termux 라이브러리를 숨긴 채(휴대폰과 같은 조건) 시작, 6개 모듈 열기, 부모가 사라지면 종료, SIGTERM 종료. 1.0.1 기준 모두 통과. 브랜치에 올리면 2~3분 만에 돕니다. 더 필요 없으면 지워도 됩니다.

## 사고 기록: 문서가 열리지 않던 문제 (1.0.2에서 수정)

- **증상**: DeX에서 워드·엑셀·파워포인트·마인드맵이 열리지 않음. 한글·마크다운 등은 열림.
- **원인**: 앱을 **덮어 설치(업데이트)** 하면 설치 위치가 바뀌어 라이브러리 심볼릭 링크가 끊어집니다. `File.exists()`는 끊어진 링크를 "없다"고 답해서 링크를 지우지 못했고, 폴더가 비워지지 않아 "라이브러리 폴더를 만들 수 없습니다"로 엔진 시작이 멈췄습니다. DeX·안드로이드 버전과는 무관했습니다.
- **왜 못 잡았나**: 자동 점검이 늘 새로 설치한 상태에서만 돌았습니다.
- **고친 것**: 링크 자체를 보고 지움(`NOFOLLOW_LINKS`), 설치 위치별로 링크 폴더를 따로 둠, 못 만들면 임시 폴더로. 점검에 "덮어 설치 뒤 열기" 추가.
- **교훈**: 실기기에서만 나는 문제는 추측보다 **앱 안 진단 결과를 받는 것**이 빨랐습니다. 사용자가 보낸 진단 한 번으로 원인이 확정됐습니다.

## 1.0.3에서 고친 것 (2026-11-17)

| 문제 | 원인 | 고친 곳 |
|---|---|---|
| 새 엑셀 문서에서 저장·다른 이름으로 저장이 안 됨 (PDF·CSV 내보내기는 됨) | 독립 실행용 엑셀 메인 코드는 파일 없이 열면 **저장할 수 없는 보기용 시트**만 띄움(저장 → "저장할 수 없음"). 데스크톱판에서는 껍데기 앱이 빈 통합 문서를 만들어 넘기는데 그 부분이 없었음 | `tools/build_node.py`가 엑셀 메인 코드 끝에 `__ieumSheetsNewBlank`(빈 .xlsx를 "저장 안 한 새 문서"로 등록)를 붙이고, `node/host.js`가 새 엑셀 문서를 그 파일로 엶 → 첫 저장 때 안드로이드 "파일 만들기"로 위치를 물음 |
| 워드·엑셀의 "다른 이름으로 저장"이 아무 반응 없음 | ⋯ 메뉴가 데스크톱 메뉴에서 `Ctrl+Shift+S` 항목을 정규식으로 찾는데, 워드·엑셀은 `Shift+CmdOrCtrl+S`로 적혀 있어 못 찾음 | `web/shim/electron-shim.js`: 단축키를 순서와 상관없이 비교 |
| 동영상 편집: 한국어로 바꾸면 "no Korean font is installed…"로 거부 | FilmCraft는 시스템 한글 글꼴을 찾는데 웹(wasm)에서는 찾지 않고 바로 "없음"(`cjk.rs`) | `tools/filmcraft_patch.py`: 웹에서는 함께 넣은 한글 글꼴(`tools/fonts/korean`, OFL) 사용 |
| 동영상 편집: 다시 열면 언어가 돌아감 | 웹판은 환경설정을 저장하지 않음 | `film-bridge.js`: 고른 화면 언어를 기억했다가 다시 적용 |
| 사진 편집: 한국어로 바꿔도 글자가 안 나옴 | 웹판에는 한글 글꼴이 없음. 웹판은 사이트의 `fonts/manifest.txt` 글꼴(스크립트 `Kore`)을 한국어 화면 글꼴로 씀 | `tools/work_assets.py`: `assets/photo/fonts/`에 한글 글꼴과 manifest를 넣음 |

- 점검 추가: 크롬 점검에 "동영상 편집 한국어 화면", 에뮬레이터 점검에 "새 엑셀 문서 파일 준비".
- 배포: 빌드가 `work-latest`와 함께 `work-v<버전>` 릴리스를 만들고, `work-latest`를 바꾸기 전에 이전 버전이 `work-v<이전 버전>`에 없으면 옮겨 둡니다(사이트에서 버전을 골라 받게).
- 서명은 그대로 저장소 비밀값 `AMP_KEYSTORE_*` → 기존 앱 위에 덮어 설치됩니다.

## 1.0.22에서 바꾼 것 (2026-12-29) — 이음오피스 v0.14.4 · ChatGPT 연결 실패 원인 고침

**ChatGPT 연결:** 사용자 화면 녹화(분할 화면, 앱이 앞에 있음)에서 브라우저 "연결됨" 직후 카드가 `chatgptLoginDeniedNote`("OpenAI가 이 연결을 받아 주지 않았거나 … PC의 날짜와 시각")로 바뀜 → 실패 이유 `denied`(토큰 교환 400/401/403 = `token-refused`, 또는 ID 토큰 확인 실패). 앱이 뒤로 가서 생긴 문제가 아니었음(1.0.21의 판단은 틀림, 붙잡기 연장은 그대로 둠).
- 이음오피스 `aiFetch`는 AI 서버 앞 보안 관문(Cloudflare)이 Node의 접속을 봇으로 보고 403 차단 페이지를 주면 **Electron `net.fetch`(크롬 통신)로 다시 보냄**(`setRescueFetch`). 덜누름 워크의 가짜 Electron은 `net.fetch`도 Node fetch라 같이 막혔음.
- `node/fake-electron.js` `makeAndroidFetch`: `net.fetch` · `session.fetch`를 화면 → 앱(`httpFetch`, `NetRescue.java`, OkHttp · 안드로이드 TLS)으로 보냄. 안 되면 Node fetch. **`auth.openai.com`은 처음부터 안드로이드 통신**(전역 `fetch` 감쌈). `NetRescue`는 https의 AI 서비스 주소만 받음.
- 이음오피스 0.14.4가 같은 단계의 `invalid_grant`(OpenAI가 발급한 연결 번호를 거절) 때 새 연결 번호로 한 번 더 시도하도록 고침 — 함께 들어옴.

- **vendor/local 다시 만듦**: v0.14.4 워드 메인 코드가 `@genoffice/agent-core` **루트**를 불러와 `ERR_PACKAGE_PATH_NOT_EXPORTED`로 워드가 안 열림(에뮬레이터 점검에서 잡힘) → exports 전부(루트 `index.js` 포함 15개, 새 `pii-rules` · `pseudonym-vault`)를 v0.14.4 소스로 변환, `main`도 넣음. doc2docx도 v0.14.4로 다시 묶음(9-docs.doc → 7,434바이트).

**이음오피스 v0.14.4**(0.14.3 포함): AI 창 작업 과정 한 줄 요약 · @ 메뉴 여러 문서 첨부, HTML 인포그래픽 12종, 인쇄 범위 "현재 쪽", 한글 고수 3.9.0 · 한컴 쪽 나눔 · Shift+Tab · I자 커서, 워드 그림 크기, PPT 설치 글꼴 겹침, 엑셀 확장자 없는 저장, 엑셀 수식 다시 계산 저장, PDF 영역 마스킹 글자 남던 문제. 새 **이미지 편집기** 모듈은 덜누름 워크의 사진 편집과 겹쳐 넣지 않음(MODULES 그대로).

## 1.0.21에서 고친 것 (2026-12-23) — ChatGPT 연결이 앱에 남지 않음

신고(갤럭시 S25 울트라): 브라우저에는 "연결됨"(이음오피스 Node가 127.0.0.1 콜백에서 보여 주는 페이지)이 뜨는데 앱에 돌아오면 연결 안 됨.
"연결됨" 페이지는 코드를 받은 순간 나오고, 그 뒤에 Node가 OpenAI와 토큰을 교환해 저장한다 → 그 마지막 단계가 앱이 뒤에 있는 동안 막힌 것으로 판단.

| 고친 곳 | 내용 |
|---|---|
| `SignInKeepAlive.java` · 매니페스트 | shortService(최대 3분) → `dataSync` 포그라운드 서비스, 10분 30초까지(로그인 대기 10분에 맞춤). 비밀번호 · 이메일 인증 코드까지 넣으면 3분을 넘겨 서비스가 먼저 풀리던 문제. 돌아온 뒤 60초 더 유지 |
| `NodeRuntime.java` | 로그인 붙잡기 중에는 화면이 닫혀도 문서 엔진(Node)을 멈추지 않음 |
| `web/shim/electron-shim.js` | 앱으로 돌아올 때마다 `ai:subscription-recheck`(chatgpt)로 상태를 다시 받아 `ai:subscription-changed`로 화면에 반영. 연결되면 "ChatGPT에 연결되었습니다", 실패하면 단계(`loginFailure.step`) · HTTP 상태를 한국어로 토스트 |

- 실기기 확인 못 함. 다음 신고에 토스트의 [단계] 글자를 받으면 원인을 바로 특정할 수 있음.

## 1.0.20에서 고친 것 (2026-12-22) — 사용자 의견

| 문제 | 원인 | 고친 곳 |
|---|---|---|
| 갤럭시 S22 울트라에서 녹음 편집(SoundCraft)이 시작되지 않음(S22 기본 모델은 정상) | egui 기본 장치 요청이 텍스처 최대 8192를 고정으로 요청 → 이 기기는 4096까지만 허용(WebGPU 실패 → WebGL2 재시도도 같은 이유로 실패) | `tools/soundcraft_patch.py` `patch_device_limits`: `apps/soundcraft-web/src/web.rs`에서 장치 요청을 기기 한도(`adapter.limits()`) 안으로(사진 편집 `use_adapter_limits`와 같은 방식). 원본 자리가 바뀌면 빌드가 멈춤 |
| 같은 기기에서 사진 편집(PhotoCraft)이 `requestDevice` 오류로 시작되지 않음 | WebGPU 장치 만들기 거절(원본은 이미 기기 한도로 요청하지만 이 기기에서 실패) | `craft-common.js`: 모든 편집기의 `GPUAdapter.requestDevice`를 감싸 요청 한도 · 기능을 기기 값 안으로 줄이고, 거절되면 기본값으로 다시 요청. `photo-bridge.js`: 그래도 실패하면 `?webgl`(WebGL2)로 다시 시작, 그것도 실패하면 한국어 안내 |
| "클로드 연결이 잘 안 된다"(12/9), "AI 연결이 안 된다"(★4) | 이음오피스의 Claude · Codex · Antigravity 구독 연결은 PC에 설치한 CLI 프로그램(`claude` 등)으로 로그인 → 안드로이드엔 그 프로그램이 없어 눌러도 아무 일 없음. ChatGPT 로그인은 앱 안(Node)에서 됨 | `web/shim/electron-shim.js`: `ai:subscription-login/install/update`를 CLI 연결(`claude-code`·`codex`·`antigravity`)로 부르면 바로 안내 창(ChatGPT 로그인 또는 AI 설정 › API 키의 Claude에 Anthropic API 키)을 띄우고 `unsupported`로 답함 |

- 실제 S22 울트라 시험은 못 함(의견 보내신 분께 1.0.20 확인을 부탁). 에뮬레이터는 WebGPU 한도가 달라 재현되지 않음.
- 큰 사진(4096px 넘는 그림)은 편집기가 장치 한도를 읽어 나눠 그리거나 CPU로 그림(PhotoCraft 원본 동작).

## 1.0.19에서 바꾼 것 (2026-12-16) — 이음오피스 v0.14.2

요청: "이음오피스 14.2로 덜누름 워크도 업데이트, 덜누름 워크에 최적화된 기능은 그대로, 안드로이드 최적화 시스템 유지".

- `IEUM_VERSION` v0.13.9 → v0.14.2. 아트크래프트 고정 버전(PHOTO/FILM/LIGHT/SOUND_PIN)은 그대로.
- agent-core: v0.14.2 `package.json` exports가 v0.13.9와 같음(추가 없음) → 같은 12개 하위 경로를 v0.14.2 소스로 다시 변환(코드 내용 동일, 주석의 원본 경로만 바뀜).
- doc2docx: v0.14.2 의 docx-engine 이 바뀌어(inline-sdt-restore 등) 다시 묶음. 이제 `agent-core` · `pptx-engine` · `zip-gate` 링크도 필요(README). 점검 문서 `9-docs.doc` 변환 확인(.docx 7,433바이트, 예전 묶음과 같은 결과).
- vendor 패키지(ajv · zod · jszip · fast-xml-parser · pdf-lib · pngjs · utif2): v0.14.2 package-lock 과 버전이 같아 그대로.
- 덜누름 워크 쪽 코드(안드로이드 최적화 · 엑셀 보기 모드 · Ctrl+휠 · 버전 표시 · CSV/XLS/.doc 열기 · 1.0.18 파일 저장 권한 · 한국어 화면 · 무료 글꼴)는 그대로. build_web / build_node 의 원본 고치기가 v0.14.2 에도 맞는지는 빌드(고칠 곳을 못 찾으면 멈춤)와 에뮬레이터 자동 점검으로 확인.
- 원작 새 기능(0.14.0~0.14.2): 엑셀 글꼴 미리보기 · 사선 테두리, 선 도형 Shift 고정 · 찾아 바꾸기, PDF 인쇄 창 · 발표 단추 · 표지 따로 보기, 한글 표 안 Shift+↓, 마인드맵 · 화이트보드 그림 복사 · 붙여넣기, 문서 기본 배율 등. Solar Free 등 AI 관련 변경은 덜누름 워크에서 AI 도우미를 숨겨 두므로 해당 없음.

## 1.0.17에서 바꾼 것 (2026-12-10) — 이음오피스 v0.13.9

요청: "이음오피스 최신 버전 적용, 추가된 기능만 업데이트하고 안드로이드 최적화 · 버그 수정은 항상 유지".

- `IEUM_VERSION` v0.13.4 → v0.13.9. 아트크래프트 고정 버전(PHOTO/FILM/LIGHT/SOUND_PIN)은 그대로.
- vendor/local agent-core 를 v0.13.9 소스에서 다시 변환 + 새 하위 경로 `hiding-memo` · `hiding-name` · `hiding-values`(엑셀 메인 코드가 require). doc2docx 도 v0.13.9 소스로 다시 묶음.
- build_web / build_node 의 원본 고치기(이름 바꾸기 · 셈 · drawio.asar 풀기 · ui-fonts 등)는 v0.13.9에서도 그대로 맞음 — 코드 변경 없음.
- 로컬 확인(AppImage v0.13.9, 점검용 브랜치에서 받음): 점검 문서 9개(워드 · 엑셀 · 파워포인트 · EPUB · 마인드맵 · 다이어그램 · CSV · XLS · .doc) 모두 내용 표시 · 오류 문구 없음, 한글 · PDF · 화이트보드 열림, 엑셀 보기 모드(데이터 표시), Ctrl+휠(워드 100→105%), 워드 "분할"(창 나누기) 동작.
- 원작 새 기능 중 쓸 수 있는 것: 워드 · 한글 · 마크다운 창 나누기(한 문서를 두 칸), 워드 세로 눈금자, 엑셀 마지막 셀에서 다시 열기 · 슬라이서, PDF 직선 주석 · 그림/PDF를 끌어 페이지로, 마인드맵 ThinkWise 가져오기, 한글 메뉴 줄 정리 · 단 설정. 슬라이드 템플릿 갤러리는 데스크톱 껍데기(새 문서 화면) 쪽이라 앱 안에는 없음. "mobile"(원작 자체 안드로이드 앱) 관련 변경은 해당 없음.

## 1.0.16에서 고친 것 (2026-12-08) — 예전 워드(.doc) 열기

신고: ".DOC 파일을 열면 읽을 수 없다고 나옴". 원인: 데스크톱판은 껍데기 앱(shell)이 .doc · .dot 를 `packages/doc2docx`로 .docx 사본으로 바꿔 "제목 없는 사본"으로 워드 탭에 넘기는데, 덜누름 워크에는 그 껍데기가 없고 첫 화면도 .doc 를 몰랐음.

- `node/vendor/local/@genoffice/doc2docx.js`: 이음오피스 변환기를 한 파일로 묶어 넣음(README에 다시 만드는 법).
- `host.js`: 워드 세션을 .doc · .dot 로 열면 먼저 변환(암호 · 손상은 한국어 안내), 세션은 파일 없이 시작하고 `docs:consume-copy`(OPEN_HOOKS.docs)에서 `untitledCopy: true` 사본으로 넘김 → 원본 .doc 는 읽기만, 첫 저장은 저장 위치를 물음(이름 제안: 같은 이름.docx).
- `home.js` ROUTES에 doc · dot → docs. 점검 문서 `9-docs.doc` 추가(9개 모두 통과해야 함).
- 예전 파워포인트(.ppt)는 아직 못 엶: 슬라이드 편집기는 변환 사본을 내부 큐(queueSlidesSeedFor)로만 받아 앱 안에서 넘길 길이 없음 — 할 때는 slides 메인 코드에 큐를 여는 패치가 필요.

## 1.0.15에서 고친 것 (2026-12-07) — 엑셀 · CSV · XLS 열기 오류

신고: "하단에 오류 뜨면서 csv, xls 열리지 않아요" — 화면 아래 `Error invoking remote method: Workbook is not open in this view.`, 빈 시트.

- 원인: host.js 가 첫 화면에서 고른 엑셀 파일을 `workbook:select` → `workbook:reopen(경로)`로 돌려 열었는데, 이음오피스 0.13.4부터 `workbook:reopen`은 "그 화면에서 이미 연 통합 문서를 다시 여는 것(사이드카가 죽었을 때)"만 받고 다른 경로는 이 오류를 냄. 1.0.13부터 xlsx · csv · xls 모두 영향. 자동 점검은 글자 수(>40)만 봐서 오류 화면도 통과했음.
- 고침: `workbook:select`를 그대로 부르고(원래 열기 흐름: CSV · XLS 가져오기 변환 포함), 그 안의 파일 고르기 창(`dialog.showOpenDialog`)이 이 파일을 한 번 바로 돌려주게 함(`session.forcedOpenPath`, fake-electron).
- 재발 방지: 셈 자동 점검이 화면에 뜬 `Error invoking remote method` 문구를 실패로 셈. 점검 문서에 `7-sheets.csv` · `8-sheets.xls` 추가(8개 모두 통과해야 함).
- 로컬 확인: xlsx · csv · xls 모두 내용이 보이고 오류 문구 없음(보기 모드 포함). 로컬에서 엑셀을 열려면 `IEUM_SIDECAR=<AppImage>/resources/native/xlsx-sidecar`.

## 1.0.14에서 더한 것 (2026-12-03) — 엑셀 보기 모드 · 버전 표시 · Ctrl+휠 확대

요청(사용자 의견): 엑셀을 뷰어로 볼 때가 많은데 편집이 먼저라 불편 / 쓰는 버전을 앱에서 확인 / PC처럼 Ctrl+휠로 확대 · 축소

| 일 | 내용 |
|---|---|
| 엑셀 보기 모드 | `web/home/home.js`: 이미 있는 엑셀 파일(경로가 있는 열기)은 `&view=1`. 첫 화면 "설정"의 "엑셀은 편집 화면으로 바로 열기"(localStorage `dn.sheets.openEdit`)를 켜면 예전처럼. `electron-shim.js`: `view=1`이면 캡처 단계에서 글자 입력 · 지우기 · 붙여넣기 · 잘라내기 · 끌어 놓기 · 두 번 누르기 · 오른쪽 누르기 · 왼쪽 아래 시트 추가 단추를 막고, 입력 칸에 `inputmode=none`(화면 키보드 안 뜸), 리본 도구 · 빠른 실행 · AI 단추를 숨김. 방향키 · Tab · Ctrl+C/A/F · Ctrl+휠은 됨. 위쪽 가운데 "👁 보기 모드 [편집하기]" → 모두 풀고 원래 편집기. 파일은 바꾸지 않음 |
| 버전 표시 | 앱 첫 화면 제목 아래 "버전 1.0.x"(누르면 정보), 아래쪽 링크, 문서 첫 화면 제목 아래 "덜누름 워크 1.0.x · 이음오피스 v0.13.x" — `work_assets.py`가 `{{APP_VERSION}}` · `{{OFFICE_VER}}`를 채움 |
| Ctrl+휠 | 안드로이드 WebView는 Ctrl+휠을 페이지에 안 넘김 → `CtrlWheel.java`(OfficeActivity · CraftActivity)가 `ACTION_SCROLL`+`META_CTRL_ON`을 가로채 `window.__dnCtrlWheel(x, y, 밀도, 휠)` 호출 → 마우스 아래 요소(같은 출처 iframe 안 포함)에 ctrlKey 휠. 문서 편집기는 휠 한 칸 = deltaY 100(편집기 자체 확대 단계), 사진 · 동영상 등 egui는 25(한 칸 약 1.28배) |
| 점검 | 에뮬레이터 문서 점검의 엑셀을 보기 모드로 열고 `IEUM_PAGE: sheets view-mode on` 확인 |

## 1.0.13에서 바꾼 것 (2026-12-02) — 이음오피스 v0.13.4

요청: "이음오피스 최신 버전으로 업데이트해 반영하고 기존 덜누름 워크 최적화 · 업데이트 내용은 그대로 적용"

| 일 | 내용 |
|---|---|
| 원본 버전 | 워크플로 `IEUM_VERSION` v0.13.0 → v0.13.4. 아트크래프트 편집기는 1.0.12에서 고친 버전으로 고정(`PHOTO_PIN` · `FILM_PIN` · `LIGHT_PIN` · `SOUND_PIN`) — 최신 릴리스로 두니 동영상 패치(h264enc 위치)가 깨짐 |
| 이름 바꾸기 | 0.13.4 번들에서 `const PRODUCT_NAME = "IeumOffice"` · `ko: "이음오피스"` 모양이 바뀜 → `build_web.py` 정규식으로 넓히고, 못 찾으면 비슷한 곳을 출력 |
| 다이어그램 | draw.io 묶음이 `modules/diagram/drawio.asar` 한 파일로 옴(Electron fs 전용) → `build_node.py`가 `npx @electron/asar extract`로 풀어 `drawio/` 폴더로 넣음. 자동 점검은 iframe(draw.io) 글자까지 셈 |
| 화면 글꼴 | CSS가 `genoffice-app://ui-fonts/PretendardVariable.woff2`를 부름 → `www/ui-fonts/`로 복사하고 주소를 `/assets/www/ui-fonts/`로 |
| 한글(HWP) | 새 통로에 셈 답: 글꼴 이름(null) · 개요 스타일(localStorage) · 참고문헌/매크로 상태(빈 목록) · 제출용 저장("아직 지원 안 함") |
| 화이트보드(새 편집기) | `whiteboard` 모듈을 Node 편집기 목록에 추가. 메인 코드가 `require.main === module`일 때만 창을 열어서 host.js가 `start*Standalone`을 불러 줌. 창 없이 만든 `WebContentsView`의 `loadURL`도 화면으로 잇도록 fake-electron 수정. 첫 화면 타일 · `.whiteboard` · `.excalidraw` |
| vendor/local | agent-core 하위 경로 9개를 v0.13.4 소스에서 다시 변환(exports는 그대로) |
| Maven 429 | settings.gradle 에 구글 Maven Central 미러를 먼저 |

로컬 재현 방법(이번에 씀): 점검용 브랜치에서 AppImage를 릴리스로 올려 받기 → `build_web.py`/`build_node.py` → node.zip 을 풀어 `IEUM_PORT=8801 IEUM_TOKEN=tok node host.js` → 제어 웹소켓으로 `{t:"open",module}` → 크롬에서 `https://appassets.androidplatform.net/assets/www/modules/<모듈>/index.html?s=<세션>&p=8801&k=tok` (playwright route로 로컬 서버에 연결, bypass_csp, LocalNetworkAccessChecks 끔).

## 1.0.12에서 더한 것 (2026-11-28) — 사진 · 동영상 · 사진 정리 · 녹음 편집 한국어

요청: "덜누름 워크에서 사진·영상·오디오 작업도 한글화 해서 반영해"

| 편집기 | 한 일 |
|---|---|
| 사진(PhotoCraft) | 원작에 한국어 있음. 처음 열 때 환경설정(localStorage `photocraft.preferences`)에 언어가 없으면 `ko`로 적어 둠 (craft-common.js) |
| 동영상(FilmCraft) | 원작에 한국어 있음. film-bridge.js 가 기억한 언어가 없으면 `ko`로 시작 |
| 사진 정리(LightCraft) | 원작 i18n(영어 문구가 키인 JSON)에 `ko` 추가: `tools/i18n/light/ko.json`(2454) · `ko-formats.json`(328). `tools/lightcraft_patch.py <소스>` 가 locales 에 복사(자리 표시 검사) + `Locale::Ko` + 언어 메뉴 + wasm 글꼴에 NanumGothic. CI가 소스에서 `cargo xtask web`(CRAFT_FONTS_DIR=craft-fonts)로 빌드해 공식 웹 빌드 폴더 위에 덮어씀 |
| 녹음(SoundCraft) | 원작에 다국어 체계가 없음 → `tools/soundcraft_patch.py <소스>` 가 Cargo.toml 의 egui 포크 rev 를 `<소스>-egui` 옆 폴더에 받아 `egui::dn_tr`(사전 + format! 모양 맞추기, 캐시) 를 넣고 WidgetText/RichText 만들기 · Painter::text 에서 바꿈. egui 가족 전체를 path 로 바꿈(두 벌 방지). 사전: `tools/i18n/sound/ko.json`(1255) · `ko-patterns.json`(94, 모양 안 `{0}` 은 이름 없는 자리 순서). CI가 trunk 로 빌드 |

- 사전 갱신: 원작 새 버전에서 문구가 바뀌면 그 문구만 영어로 나옴(깨지지 않음). LightCraft 는 패치가 ja 에 없는 키를 버리므로 새 문구는 ja 키를 기준으로 추가.
- CI 시간이 늘어남(소스 빌드 3개). 디스크 부족 대비로 처음에 쓰지 않는 도구를 지움.

## 1.0.11에서 더한 것 (2026-11-27) — 사진 정리 · 녹음 편집, 휴대폰 화면 맞춤

요청: "아트크래프트에서 LightCraft · SoundCraft를 덜누름 워크에 추가, PhotoCraft · FilmCraft는 최신판, 안드로이드에서 문제 있던 부분은 모두 반영. 기본은 아트크래프트지만 안드로이드 최적화는 덜누름 워크가." (VectorCraft는 넣지 않기로 함. PDF 편집은 이음오피스와 겹쳐 PdfCraft는 넣지 않음)

| 무엇 | 어떻게 |
|---|---|
| 사진 정리 · 보정 (`LightActivity`, 프로세스 `:light`, `assets/light/`) | LightCraft 공식 웹 빌드(빌드 때 최신 릴리스). 중국어 전용 글꼴 `lightcraft_zh_hans.otf`(16MB)는 뺌 — 없어도 시작하고 한글은 내장 글꼴로 나옴(크롬으로 확인) |
| 녹음 · 음성 편집 (`SoundActivity`, 프로세스 `:sound`, `assets/sound/`) | SoundCraft 공식 웹 빌드. **웹판은 마이크를 못 씀**(cpal 0.18 webaudio의 `default_input_device`가 `None`, TODO) → 앱이 `AudioRecord`로 48kHz 16비트 모노 WAV를 녹음해 편집기에 끌어다 놓기로 넣음(새 트랙). 화면의 빨간 "● 녹음" 단추. 화면을 떠나면 녹음을 끝내고 넣음 |
| 두 편집기 연결 | `egui-bridge.js` 하나(주소로 light/sound 구분): 저장 가로채기, 열기 · 공유 · 녹음 파일 넣기(캔버스에 끌어다 놓기), 녹음 편집이 WebGPU로 못 뜨면 `?webgl`로 다시, 자동 점검 |
| **휴대폰 화면 맞춤** (사진 · 동영상 · 사진 정리 · 녹음 공통) | ArtCraft 편집기는 PC 폭(1000px 안팎) 기준이라 휴대폰 세로(약 400px)에서는 메뉴가 화면 밖으로 밀림. `craft-common.js`가 화면 폭이 900px보다 좁으면 viewport를 넓히고(최대 1/0.55배) 그만큼 줄여 보여 줌. `CraftActivity`에서 `setUseWideViewPort(true)`. DeX처럼 넓은 화면은 그대로 |
| 첫 화면 · 파일 열기 | 카드 2개 추가. 파일 열기: 소리 파일 · `.scraftz` → 녹음 편집, 카메라 RAW → 사진 정리 (동영상 편집도 소리를 받지만 소리만이면 녹음 편집) |
| 앱 크기 | 웹 빌드의 `.gz` · `.br`(서버용 미리 압축본)을 모든 편집기에서 뺌. 사진 정리 약 36MB, 녹음 약 19MB 늘어남 |
| 사진 · 동영상 | 빌드 때마다 최신 릴리스를 받음(1.0.11 당시 PhotoCraft v0.23.1, FilmCraft v0.20.1 — PhotoCraft 0.24는 아직 rc라 안 받음) |

- 크롬 점검(로컬): 두 편집기 휴대폰 크기 시작 · 저장 · 보관함 정보 · 한글 이름 소리 넣기(트랙 추가) 확인. 플레이라이트의 모바일 흉내에서는 egui가 누름을 받지 않아(원래 화면도 같음) 터치는 에뮬레이터 점검에 맡김.
- 에뮬레이터 점검에 사진 정리 · 녹음 편집 추가(시작 + 저장 경로 필수, 앱 녹음은 기록만 — 에뮬레이터는 `-noaudio`).
- 알아 둘 것: 사진 정리는 처음 열 때 환영 창이 떠 있으면 공유받은 사진을 넣지 못함(창을 닫고 다시 공유). 편집기 안 메뉴는 영어(두 원작에 한국어 화면 없음).

## 1.0.9에서 고친 것 (2026-11-26) — 문서 편집 글꼴

| 문제 | 원인 | 고친 곳 |
|---|---|---|
| 워드 · 엑셀 · 파워포인트 글꼴 목록이 적고(한글 12개), 골라도 모양이 안 바뀜 | 안드로이드 WebView는 PC처럼 설치 글꼴을 쓰거나 나열할 수 없음(queryLocalFonts 없음) → 목록은 윈도우 · 맥 이름뿐, 화면은 기본 고딕 | `tools/dnr_fonts.py` + `tools/fonts/dnr/`(모두 SIL OFL 1.1): `assets/www/fonts/dnr/`에 글꼴 74개 파일(약 37MB), 편집기 화면에 `dnr-fonts.css` · `dnr-alias.css` · `dnr-fonts.js`(쉬는 틈에 미리 불러오기), 글꼴 목록(한국어 묶음)에 30개 더함 + 한글 읽기(검색) |
| 워드 문서의 바탕 · 굴림 · 궁서 · Calibri · Arial 등이 모두 기본 고딕으로 보임 | 상용 글꼴이 기기에 없음 | `dnr-alias.css`: 같은 성격의 무료 글꼴로 화면에만 대신 그림(Calibri→Carlito 등 글자 폭 호환). 파일에는 원래 이름 그대로. 맑은 고딕은 기기 기본 고딕 그대로 |
| 한글(HWP) 문서의 바탕 · 굴림 · 궁서 · 맑은 고딕 · HY 글꼴이 대체 글꼴로 안 바뀜 | 이음오피스가 rhwp-studio의 `fonts/`(원작의 대체 글꼴)를 빼고 빌드 → 안드로이드에서는 파일이 없어 실패 | rhwp 원작의 OFL 글꼴만 바이트 그대로 넣고, `OfficeActivity.serveAsset`이 `www/modules/hwp/**/fonts/<파일>` 요청을 `www/fonts/dnr/<파일>`로 이어 줌. 기본 글꼴 목록에 9개 더함 |

- 상용 글꼴은 하나도 넣지 않음. 출처 · 커밋 · 대체 표: `tools/fonts/dnr/README.md`, 라이선스 전문: 정보 화면.
- 이음오피스 버전을 올릴 때 글꼴 목록 패치(`"Gowun Dodum","Gowun Batang"]`)나 한글 기본 글꼴 배열을 못 찾으면 빌드가 멈춤.
- 사진 · 동영상 편집의 글꼴은 이번에 건드리지 않음(사진 편집 글자 도구는 기존 한글 글꼴 1개).

## 1.0.8에서 고친 것 (2026-11-21)

| 문제 | 원인 | 고친 곳 |
|---|---|---|
| 1.0.7에서도 폴드7(안드로이드 17)에서 ChatGPT 로그인 뒤 `login-failed=network step=token-unreachable` | 로그인은 브라우저에서 끝나고 바로 앱 안 Node가 토큰을 받는데, 그때 앱은 뒤에 있어 최신 안드로이드가 앱의 인터넷을 막거나 멈춰 세움(에뮬레이터 점검은 앱이 앞에 있을 때라 통과) | `SignInKeepAlive.java`(shortService, 최대 3분): AI 로그인 주소를 브라우저로 열 때 켜고, 앱으로 돌아오면 20초 뒤 끔. 매니페스트에 FOREGROUND_SERVICE |

## 1.0.7에서 고친 것 (2026-11-21)

| 문제 | 원인 | 고친 곳 |
|---|---|---|
| PDF 파일이 열리지 않음 ("파일을 열지 못했습니다: Cannot destructure property 'data'…") | 이음오피스 v0.13.0부터 PDF 화면이 파일을 8MB씩 나눠 읽는 `pdf:read-file-chunk`를 씀(1.0.5부터 깨짐) | `web/shim/electron-shim.js`: `pdf:read-file-chunk` 추가(한 번 받아 잘라 줌). 헤드리스 크롬에서 1.0.6 그대로 재현 → 고친 뒤 2.3KB · 22MB PDF 열림 확인 |
| AI 도우미에서 ChatGPT · Claude 로그인 뒤 브라우저는 "연결됨"인데 앱은 "연결하지 못했습니다" | 앱 안 Node(Termux 빌드)가 `--openssl-use-def-ca-store`로 만들어져 인증서를 Termux 폴더에서 찾음 → 앱 안에서는 모든 HTTPS 실패(토큰 교환 실패) | `NodeRuntime.java`: `--use-bundled-ca`. 시험용 빌드는 엔진이 켜질 때 HTTPS를 한 번 확인(`IEUM_NETCHECK`), 에뮬레이터 점검에서 인증서 오류면 실패 |

## 1.0.5 · 1.0.6에서 고친 것 (2026-11-20, 이음오피스 v0.13.0 — 한글 저장 메뉴는 1.0.6)

| 문제 | 원인 | 고친 곳 |
|---|---|---|
| v0.13.0으로 올리자 워드 · 파워포인트가 열리지 않음(에뮬레이터 점검 실패) | v0.13.0 메인 코드가 `@genoffice/agent-core/skill-editors`를 불러오는데 `node/vendor/local`에는 v0.12.12 때의 하위 경로 4개만 있음 → `ERR_PACKAGE_PATH_NOT_EXPORTED` | `node/vendor/local/@genoffice/agent-core`: 원본 exports의 하위 경로 9개를 v0.13.0 소스에서 다시 변환(README에 방법) |
| 한글(HWP) 편집기 안 "파일 → 저장 · 다른 이름으로 저장"이 아무 반응 없음 | 편집기 메뉴가 `hwp:file-command`로 보내는데 안드로이드판에 받는 곳이 없었음(데스크톱은 메인이 받음) | `web/shim/electron-shim.js`: `hwp:file-command`를 저장 요청으로 돌려줌, `hwp:abort-save` 처리 |

- 1.0.1~1.0.4에서 고친 것(덮어 설치 뒤 엔진, 새 엑셀 저장, 다른 이름으로 저장 단축키, 사진 · 동영상 한국어, 열기에서 모든 파일 보이기)은 그대로 둠. 원본 패치 대상이 바뀌면 빌드가 멈추므로 빌드 통과 = 패치 적용 확인.
- ★ 이음오피스 버전을 올릴 때: `packages/agent-core/package.json`의 exports가 늘었는지 먼저 볼 것.

## 확인된 것과 안 된 것

| | 상태 |
|---|---|
| 에뮬레이터 안드로이드 14·16 자동 점검 | 1.0.2 통과 (덮어 설치 뒤 열기 포함) |
| arm64 엔진(휴대폰 유사 환경) | 1.0.1 기준 통과 |
| 실기기(폴드7·DeX)에서 1.0.2 | **사용자 확인을 아직 못 받음.** 1.0.1에서는 실패했고 그 진단으로 원인을 고침 |
| 사진·동영상 편집의 실기기 동작 | 직접 확인 못 함(불만 접수는 없었음) |

## 알아 둘 한계

- 편집 화면은 **데스크톱 화면 그대로**입니다. 휴대폰 세로 화면에서는 좁고, DeX·펼친 화면에 맞습니다.
- PDF 주석 저장, 인쇄·PDF로 내보내기(`webContents.printToPDF`)는 안 됩니다.
- 원작의 AI 도우미(구독 프로그램 실행·API 호출)는 데스크톱 전용이라 숨겨 둡니다.
- 64비트 ARM 기기만 지원합니다. APK가 187MB로 큽니다(Node·ICU·세 편집기).
- 앱 데이터를 지우면 문서 쪽 최근 목록뿐 아니라 **사진·동영상 편집기 안에 저장된 작업도 지워집니다.**
- 편집기 안의 일부 메뉴·안내 문구에는 원작 이름이 남아 있을 수 있습니다(정보 화면에 밝혀 둠).

## 이어서 할 만한 일

1. 1.0.2가 DeX에서 워드·엑셀·파워포인트·마인드맵을 여는지 사용자 확인 받기. 또 안 되면 **문제 진단 → 결과 복사**를 받아 보기
2. 덜누름 사이트의 앱 표기 갱신(이름 "덜누름 워크", 버전 1.0.2, 파일 `DeolnureumWork.apk`) — 사이트는 "덜누름 앱 개발팀" 프로젝트 담당
3. 휴대폰 화면용 툴바 정리(요청이 오면)
4. IeumOffice·PhotoCraft·FilmCraft 새 버전 따라가기(위 "원본 코드에 손대는 곳" 주의)
5. `arm64-check` 브랜치 정리

## PC에서 문서 편집 시험하기

```bash
./IeumOffice-0_12_12.AppImage --appimage-extract
python3 tools/build_web.py squashfs-root/resources
(cd node && npm ci) && (cd node/vendor && npm ci --ignore-scripts)
IEUM_PORT=8790 IEUM_TOKEN=tok IEUM_DATA=/tmp/ieum IEUM_RESOURCES=$PWD/squashfs-root/resources \
  IEUM_SIDECAR=$PWD/squashfs-root/resources/native/xlsx-sidecar node node/host.js
```

- Playwright로 `https://appassets.androidplatform.net/**`를 `app/src/main/assets/www`로, `/proto/`를 호스트로 가로채고 `window.IeumAndroid`를 흉내 내면(웹소켓 중계 포함) 안드로이드와 같은 길로 시험할 수 있습니다. 홈 화면 CSP 때문에 `bypass_csp`가 필요합니다.
- 배포된 APK를 풀어 `assets/www`와 `assets/node.zip`으로 같은 시험을 할 수도 있습니다(이번 원인 조사에서 그렇게 했습니다).
- 홈 화면에 `?selftest=0`을 붙이면 6개 편집기를 차례로 열어 결과를 보고합니다.
- **주의**: 호스트를 끌 때는 `kill -9`를 쓰거나 최신 `host.js`를 쓰세요. 예전 `host.js`는 편집기를 한 번 연 뒤에는 보통의 `kill`로 꺼지지 않아, 꺼진 줄 알고 예전 프로세스에 계속 붙어 시험하게 됩니다.

## 작업할 때의 약속

- 사용자와의 대화·화면 글귀·커밋 메시지는 한국어.
- 커밋 메시지 끝에 붙이는 줄:
  ```
  Co-Authored-By: Claude Fable 5.2 <noreply@anthropic.com>
  Claude-Session: <세션 주소>
  ```
- 고칠 때마다 `versionCode`/`versionName`(app/build.gradle)과 `tools/work_assets.py`의 기본 버전을 함께 올립니다.
- 문제를 고치면 자동 점검에 그 문제를 잡는 항목을 추가합니다.
- 배포 파일은 Releases에서 내려받아 `덜누름워크-<버전>.apk` 이름으로 사용자에게 전달했습니다. 같은 서명이라 기존 앱 위에 덮어 설치됩니다.

## 같은 저장소의 관련 앱 (참고)

| 앱 | 브랜치 | 배포 |
|---|---|---|
| 덜누름 데스크 (데스크톱 방식 런처) | `deolnureum-desk` | `desk-latest` · 1.2.1 |
| 덜누름 브라우저 (PC 모드 브라우저) | `deolnureum-browser` | `browser-latest` · 2.0 |
| 회의비서 | `meeting-assistant` | `meeting-latest` |
| FilmCraft 안드로이드 단독판 | `filmcraft-android` | `filmcraft-latest` |
