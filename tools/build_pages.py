#!/usr/bin/env python3
"""덜누름 사이트 빌드: src/index.html(원본, 시안과 같은 파일) → 실제 사이트의 화면별 페이지.

원본은 한 파일에 모든 화면이 들어 있고 # 주소(#app-speed 등)로 화면을 바꾼다.
검색엔진은 # 뒤를 보지 않으므로, 화면마다 진짜 주소의 페이지를 만들어 준다.
  /            홈            /apps/     앱센터       /about/    소개      /feedback/  의견 보내기
  /amp/  /speedometer/  /work/  /desktop/  /browser/  /game/    앱별 소개
페이지마다: 제목·설명·대표 주소(canonical)·공유 이미지·구조화 데이터를 넣고, 그 화면이 처음부터 보이게 한다.
sitemap.xml 과 robots.txt 도 함께 만든다.

쓰는 법(저장소 맨 위에서):  python3 tools/build_pages.py
원본을 고친 뒤에는 반드시 다시 실행하고, 만들어진 파일까지 함께 올린다.
"""
import json, re, pathlib, datetime

ROOT = pathlib.Path(__file__).resolve().parent.parent
SITE = "https://deolnureum.com"
SUFFIX = " | 덜누름"
# 검색엔진 소유 확인 값(구글 서치 콘솔, 네이버 서치어드바이저). 비어 있으면 넣지 않는다.
VERIFY = {"google-site-verification": "", "naver-site-verification": "9f2c851a8d4460e1556866ff6c53cbc59e349186"}

APPS = [
    # (원본의 # 주소, 실제 주소, 섹션 id, 제목, 설명, 앱 이름, 앱 분류, 대표 그림)
    ("#app-speed", "/speedometer/", "대신남 스피드미터 — 차 안에서 이륙하는 GPS 조종석 계기판",
     "차가 달리면 조종석 계기판이 움직입니다. GPS 속도·고도, 주야간 비행 화면, 디지털 라디오와 이퀄라이저, 대시캠, T맵 화면 나누기, 물리 버튼까지. 갤럭시 Z 폴드에 최적화했습니다.",
     "대신남 스피드미터", "NavigationApplication", "/media/speedometer-poster.jpg"),
    ("#app-amp", "/amp/", "Daesinnam Amp(대신남 앰프) — 레트로 스킨 MP3 플레이어",
     "펼쳐도, 접어도 듣기 좋은 음악 플레이어. LED 스펙트럼, 10밴드 EQ, 레트로 스킨, 차에 타면 이어서 재생. 갤럭시 Z 폴드의 바깥 화면에서도 그대로 씁니다.",
     "Daesinnam Amp", "MultimediaApplication", "/media/amp-open-poster.jpg"),
    ("#app-work", "/work/", "덜누름 워크 — 안드로이드를 일반 PC처럼",
     "오피스 작업과 그래픽 작업(사진·동영상 편집)을 한 앱에서. 갤럭시 Z 폴드의 넓은 화면에서 스마트폰 한 대로 끝냅니다.",
     "덜누름 워크", "BusinessApplication", "/media/app-work-poster.jpg"),
    ("#app-desktop", "/desktop/", "덜누름 데스크탑앱 — 펼친 폴드를 PC 바탕화면처럼",
     "시작 메뉴, 작업 표시줄, 바탕화면 아이콘과 위젯, 창으로 뜨는 앱. 갤럭시 Z 폴드를 PC처럼 쓰는 홈 화면 앱입니다.",
     "덜누름 데스크탑앱", "UtilitiesApplication", "/media/app-desk-poster.jpg"),
    ("#app-browser", "/browser/", "덜누름 브라우저 — 창으로 여는 PC형 브라우저",
     "바탕화면 위에 창으로 열고, 한 번에 전체 화면으로. 넓은 폴드 화면에서 PC 화면 그대로 웹을 보는 브라우저입니다. 탭 · 보던 탭 이어 보기 · 찾기 · 방문 기록 지원.",
     "덜누름 브라우저", "BrowserApplication", "/media/app-browser-poster.jpg"),
    ("#app-starprotector", "/starprotector/", "STAR PROTECTOR — 갤럭시 DeX 실시간 전략 게임",
     "세 진영으로 즐기는 3D 전략 게임. 캠페인 임무 7개, 전장 14개, 같은 Wi-Fi 대전과 관전 모드. 안드로이드 APK 무료 내려받기.",
     "STAR PROTECTOR", "GameApplication", "/media/starp-base.jpg"),
    ("#app-game", "/game/", "덜누름 게임 — 폴드를 휴대용 게임기처럼",
     "게임과 게임 앱(스팀 · 배틀넷 PC 게임, PC 스트리밍 등)을 휴대용 게임기 같은 화면 하나에. 게임패드 조작, 키 매핑, 게임 녹화, 기기 맞춤 최적화. 지금 내려받을 수 있습니다.",
     "덜누름 게임", "GameApplication", "/media/app-game-poster.jpg"),
    ("#app-pad", "/pad/", "덜누름 패드 — DeX 쓰는 동안 휴대폰을 앱 버튼 판으로",
     "삼성 DeX로 큰 화면에 연결하면 손에 든 휴대폰이 앱 버튼 판이 됩니다. 버튼을 누르면 앱이 큰 화면에서 열리고, 볼륨 다이얼로 소리를 조절합니다. 개발 중.",
     "덜누름 패드", "UtilitiesApplication", "/media/app-pad.jpg"),
    ("#app-tv", "/tv/", "덜누름 TV — DeX로 연결한 모니터를 스마트 TV 홈처럼",
     "휴대폰을 DeX로 모니터 · TV에 연결하면 넷플릭스 · 웨이브 · 티빙 · 유튜브 · 스포티파이를 큰 타일에서 골라 전체 화면으로. 떠 있는 홈 단추로 돌아오기. 개발 중.",
     "덜누름 TV", "EntertainmentApplication", "/media/app-tv.jpg"),
    ("#app-sseum", "/dulsseum/", "덜씀 — 다 써 보고 만든 맥 최적화 앱",
     "메모리 · 저장공간 · 배터리를 덜 쓰게 만드는 맥 전용 최적화 앱. 안 쓰는 앱과 캐시 메모리 정리, 타임머신 스냅샷 · 캐시 · 휴지통 정리, 배터리 저전력, 구형 맥 가볍게.",
     "덜씀", "UtilitiesApplication", "/media/dulsseum-mac.webp", "macOS"),
    ("#app-localai", "/localai/", "덜누름 로컬 AI — 인터넷 없이 돌아가는 AI, 에이서 프레데터 아틀라스 8 최적화",
     "대화 · 코딩(gpt-oss-20b), 사진 이해(Gemma 4 E4B), 그림 생성(FLUX.2 Klein 4B)을 인터넷 없이 기기 안에서. 사용료 0원, 데이터는 밖으로 나가지 않습니다. 에이서 프레데터 아틀라스 8에 맞춘 윈도우 설치 파일과 설치 방법 · 주의사항.",
     "덜누름 로컬 AI", "UtilitiesApplication", "/media/app-localai.svg", "Windows"),
    ("#app-table", "/table/", "덜누름 테이블 — 관리비 0원, 태블릿만 있으면 바로 쓰는 중소상인 키오스크",
     "월 관리비 · 이용료 · 기기 임대료 · 주문 수수료 0원. 태블릿만 있으면 바로 쓰는 중소상인을 위한 덜누름 키오스크. 안 쓰는 태블릿은 테이블 주문기로, 폴드는 주문 받는 카운터로. 메뉴판 주문 · 직원 호출, 주문용 · 관리자용 · 계산대 전용 · 주방 화면 나눠 쓰기, ChatGPT · Gemini로 AI 메뉴 사진, 결제는 카운터에서. 서버 · 가입 · 월 이용료 없음. 안드로이드 7 이상 무료.",
     "덜누름 테이블", "BusinessApplication", "/media/app-table-menu.jpg"),
    ("#app-exe", "/exe/", "덜누름 EXE — EXE 파일을 안드로이드에서 실행",
     "PC에서 쓰던 EXE 파일(윈도우 프로그램)을 휴대폰 · 폴드 · 태블릿에서 실행. Wine + Box64로 x86 · x64 프로그램, DirectX 게임은 DXVK · VKD3D, 한국어 화면과 한글 글꼴(나눔고딕) 기본 탑재. 안드로이드 8 이상 64비트, 무료. 개발 중.",
     "덜누름 EXE", "UtilitiesApplication", "/media/app-exe-cover.jpg"),
    ("#app-aod", "/aod/", "덜누름 AOD — 충전하는 동안 켜지는 시계 · 달력",
     "폴드를 충전기에 꽂아 두면 화면 보호기로 켜지는 시계 · 달력. 펼치면 왼쪽 시계 · 날씨, 오른쪽 달력. 휴대폰 캘린더 일정, 지역 날씨, 스킨 6종(액정 LCD · 형광관 VFD · 모니터 CRT · 흑백 클래식 · 그림판), 픽셀 배경화면, AOD 미리보기. 안드로이드 8 이상 무료.",
     "덜누름 AOD", "UtilitiesApplication", "/media/app-aod-cal.jpg"),
    ("#app-mypc", "/mypc/", "덜누름 내 컴퓨터 — 안드로이드 파일을 윈도우 내 컴퓨터처럼",
     "다운로드한 파일, 사진, 하위 폴더 속 파일까지 윈도우의 내 컴퓨터처럼 한 화면에서. 폴더 · 드라이브 · 최근 파일, 하위 폴더까지 이름 찾기, 새 폴더 · 복사 · 옮기기 · 이름 바꾸기 · 공유 · 삭제. 휴대폰 · 폴드 · 태블릿, 안드로이드 8 이상 무료.",
     "덜누름 내 컴퓨터", "UtilitiesApplication", "/media/app-mypc-home.jpg"),
    ("#app-pclauncher", "/pclauncher/", "덜누름 PC 런처 — 안드로이드 태블릿을 윈도우 11 노트북처럼",
     "데스크톱 모드가 없는 안드로이드 태블릿을 윈도우 11처럼. 가운데 시작 메뉴와 작업 표시줄, 창으로 뜨는 앱과 창 막대, 화면 분할 최대 3개, 키보드 단축키, 파일 탐색기. 스마트 TV 무선 디스플레이 미러링과 송출 해상도(720p~4K) 선택. 태블릿용(스마트폰보다 태블릿 권장), 안드로이드 10 이상, 하드웨어 최소 사양 안내. 무료.",
     "덜누름 PC 런처", "UtilitiesApplication", "/media/app-pclauncher-start.jpg"),
]
APP_NAMES = ", ".join(a[4] for a in APPS)
PAGES = [
    # (원본의 # 주소, 실제 주소, 화면 이름, 제목(전체), 설명)
    ("#top", "/", "home", "덜누름 Software — 덜 누르고, 더 편하게",
     "덜누름은 누를 일을 줄이는 앱을 개발합니다. " + APP_NAMES + " 앱을 만들고 있습니다."),
    ("#app-center", "/apps/", "apps", "앱센터 — 덜누름이 개발 중인 앱" + SUFFIX,
     "덜누름이 개발 중인 앱을 한곳에서 둘러보세요. " + APP_NAMES + "의 실제 화면을 볼 수 있습니다."),
    ("#hardware", "/hardware/", "hardware", "덜누름 최적화 디바이스 — 갤럭시 Z 폴드7 · Z 폴드8 울트라" + SUFFIX,
     "덜누름 앱을 맞춰 만든 기기 갤럭시 Z 폴드7 · Z 폴드8 울트라와 스피드미터용 몬스타덱 · 다이얼 패드 · 차량 거치대 · 모니터 · 노트북 독 · 키보드 · 케이블 · 허브 · 후방 카메라를 한눈에. 판매처로 바로 연결됩니다."),
    ("#about", "/about/", "about", "덜누름 소개 — 누를 일을 줄이는 앱을 개발합니다" + SUFFIX,
     "덜누름의 이름과 세 가지 원칙, 로고 내려받기. 덜 누르고, 더 편하게."),
    ("#feedback", "/feedback/", "feedback", "의견 보내기 · 공개 알림 신청" + SUFFIX,
     "개발 중인 덜누름 앱에 바라는 기능과 불편한 점을 알려 주세요. 이메일을 남기면 앱이 공개되는 날 알려 드립니다."),
    ("#updates", "/updates/", "updates", "의견 반영 — 업데이트와 해결 방법" + SUFFIX,
     "보내 주신 의견이 어떻게 반영됐는지 모아 둡니다. 덜누름 워크 1.0.3에서 새 엑셀 문서 저장과 사진 · 동영상 편집 한국어 화면 문제를 고쳤고, 덜누름 브라우저 2.4에 탭 · 보던 탭 이어 보기 · 찾기 · 방문 기록을 넣었고, 덜누름 데스크탑앱 1.5.2에서 루틴 위젯 아이콘 문제를 개선했고, 덜누름 브라우저 2.3에서 ◀를 여러 번 누르면 홈으로 가던 문제를 고쳤고, 갤럭시에서 덜누름 앱이 설치되지 않을 때 One UI 버전별 해결 방법을 안내합니다."),
    ("#releases", "/releases/", "releases", "업데이트 내역 — 앱별 최신 버전과 바뀐 내용" + SUFFIX,
     "덜누름 앱마다 지금 최신 버전이 무엇인지, 무엇이 고쳐졌는지 한곳에서 확인하세요. 새 기능 · 버그 수정 · 개선 · 보안 업데이트를 날짜순으로 모았습니다."),
] + [(h, p, "app", t + SUFFIX, d) for h, p, t, d, *_ in APPS]

ORG = {"@type": "Organization", "@id": SITE + "/#org", "name": "덜누름", "alternateName": ["덜누름 Software", "deolnureum"],
       "url": SITE + "/", "logo": SITE + "/brand/deolnureum-logo-black.png", "slogan": "덜 누르고, 더 편하게"}


def sub1(pattern, repl, text, flags=0):
    out, n = re.subn(pattern, repl, text, count=1, flags=flags)
    assert n == 1, "원본에서 찾지 못함: " + pattern
    return out


def jsonld(h, path, title, desc):
    url = SITE + path
    graph = [ORG]
    if h == "#top":
        graph.append({"@type": "WebSite", "@id": SITE + "/#site", "url": SITE + "/", "name": "덜누름 Software", "inLanguage": "ko", "publisher": {"@id": SITE + "/#org"}})
    crumbs = [("홈", SITE + "/")]
    app = next((a for a in APPS if a[0] == h), None)
    if app:
        crumbs += [("앱센터", SITE + "/apps/"), (app[4], url)]
        graph.append({"@type": "SoftwareApplication", "name": app[4], "url": url, "description": desc, "operatingSystem": (app[7] if len(app) > 7 else "Android"),
                      "applicationCategory": app[5], "image": SITE + app[6], "inLanguage": "ko", "publisher": {"@id": SITE + "/#org"}})
    elif h != "#top":
        crumbs.append((title.split(" — ")[0].split(" · ")[0], url))
    if len(crumbs) > 1:
        graph.append({"@type": "BreadcrumbList", "itemListElement": [{"@type": "ListItem", "position": i + 1, "name": n, "item": u} for i, (n, u) in enumerate(crumbs)]})
    return json.dumps({"@context": "https://schema.org", "@graph": graph}, ensure_ascii=False)


def esc(s):
    return s.replace("&", "&amp;").replace('"', "&quot;").replace("<", "&lt;")


def build():
    src = (ROOT / "src" / "index.html").read_text(encoding="utf-8")
    meta = {h: {"t": t, "d": d, "u": SITE + p} for h, p, _, t, d in PAGES}
    # 모든 페이지 공통: 진짜 주소 방식 켜기, 파일 주소를 맨 위 기준으로, # 링크를 진짜 주소로
    base = sub1(r'<html lang="ko">', '<html lang="ko" data-paths>', src)
    base = re.sub(r'\b(src|href|poster)="(media|brand|amp|vendor)/', r'\1="/\2/', base)
    base = base.replace('href="favicon.svg"', 'href="/favicon.svg"')
    for h, p, _, _, _ in PAGES:
        base = base.replace('href="%s"' % h, 'href="%s"' % p)
    written = []
    for h, path, view, title, desc in PAGES:
        url = SITE + path
        out = sub1(r"<title>.*?</title>", "<title>%s</title>" % esc(title), base)
        out = sub1(r'<meta name="description" content="[^"]*">', '<meta name="description" content="%s">' % esc(desc), out)
        out = sub1(r'<meta property="og:title" content="[^"]*">', '<meta property="og:title" content="%s">' % esc(title), out)
        out = sub1(r'<meta property="og:description" content="[^"]*">', '<meta property="og:description" content="%s">' % esc(desc), out)
        head = ['<link rel="canonical" href="%s">' % url,
                '<meta property="og:url" content="%s">' % url,
                '<meta property="og:site_name" content="덜누름 Software">',
                '<meta property="og:image" content="%s/brand/og.jpg">' % SITE,
                '<meta property="og:image:width" content="1200">', '<meta property="og:image:height" content="630">',
                '<meta name="twitter:card" content="summary_large_image">',
                '<meta name="robots" content="index,follow,max-image-preview:large">',
                '<link rel="alternate" type="application/rss+xml" title="덜누름 Software" href="%s/rss.xml">' % SITE]
        head += ['<meta name="%s" content="%s">' % (k, v) for k, v in VERIFY.items() if v]
        head += ['<script type="application/ld+json">%s</script>' % jsonld(h, path, title, desc),
                 "<script>window.__PAGES=%s;</script>" % json.dumps(meta, ensure_ascii=False)]
        out = sub1(r"</head>", "\n".join(head) + "\n</head>", out)
        # 스크립트가 돌기 전에도(스크립트를 안 돌리는 검색 로봇에게도) 그 화면이 보이게
        out = sub1(r"<body>", '<body data-view="%s">' % view, out)
        if view != "home":
            out = sub1(r'<div class="view" id="view-home">', '<div class="view" id="view-home" hidden>', out)
            vid = {"apps": "view-apps", "app": "view-app", "about": "view-about", "feedback": "view-feedback", "hardware": "view-hardware", "updates": "view-updates", "releases": "view-releases"}[view]
            out = sub1(r'(<div class="view[^"]*" id="%s") hidden>' % vid, r"\1>", out)
            if view == "app":
                out = sub1(r'(<section class="amp-stage ap" id="%s"[^>]*?) hidden>' % h[1:], r"\1>", out)
        target = ROOT / path.strip("/") / "index.html" if path != "/" else ROOT / "index.html"
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(out, encoding="utf-8")
        written.append(str(target.relative_to(ROOT)))
    today = datetime.date.today().isoformat()
    urls = "".join("  <url><loc>%s%s</loc><lastmod>%s</lastmod><priority>%s</priority></url>\n" % (SITE, p, today, "1.0" if p == "/" else "0.8") for _, p, _, _, _ in PAGES)
    (ROOT / "sitemap.xml").write_text('<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n%s</urlset>\n' % urls, encoding="utf-8")
    rules = "Allow: /\nDisallow: /src/\nDisallow: /tools/\n"
    (ROOT / "robots.txt").write_text("User-agent: Yeti\n" + rules + "\nUser-agent: Googlebot\n" + rules + "\nUser-agent: *\n" + rules +
                                     "\nSitemap: %s/sitemap.xml\nSitemap: %s/rss.xml\n" % (SITE, SITE), encoding="utf-8")
    # 네이버 서치어드바이저에 따로 낼 수 있는 RSS (페이지마다 한 항목)
    now = datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=9))).strftime("%a, %d %b %Y %H:%M:%S +0900")
    items = "".join("  <item><title>%s</title><link>%s%s</link><guid>%s%s</guid><description>%s</description><pubDate>%s</pubDate></item>\n"
                    % (esc(t), SITE, pth, SITE, pth, esc(d), now) for _, pth, _, t, d in PAGES)
    (ROOT / "rss.xml").write_text('<?xml version="1.0" encoding="UTF-8"?>\n<rss version="2.0">\n<channel>\n  <title>덜누름 Software</title>\n  <link>%s/</link>\n'
                                  '  <description>덜누름은 누를 일을 줄이는 앱을 개발합니다.</description>\n  <language>ko</language>\n  <lastBuildDate>%s</lastBuildDate>\n%s</channel>\n</rss>\n'
                                  % (SITE, now, items), encoding="utf-8")
    write_versions()
    print("만든 파일:", ", ".join(written), "+ sitemap.xml, robots.txt, rss.xml, versions.json")


def write_versions():
    """앱 안 "새 버전" 알림이 읽는 /versions.json — 원본의 내려받기 표(DL)에서 앱마다 맨 위 버전을 뽑는다.
    앱은 하루 한 번 이 파일을 읽어 자기 버전과 비교한다. 새 버전은 DL 표 versions 맨 위에 한 줄 추가하면 된다."""
    src = (ROOT / "src" / "index.html").read_text(encoding="utf-8")
    start = src.index("  var DL = {")
    block = src[start:src.index("\n  };", start)]
    paths = {h: p for h, p, *_ in APPS}
    out = {}
    for m in re.finditer(r'"(app-[a-z]+)":\s*\{(.*?)(?=\n    "app-|\Z)', block, re.S):
        key, body = m.group(1), m.group(2)
        if not re.search(r"open:\s*true", body):
            continue
        v = re.search(r'\{ v: "([^"]+)", date: "([^"]+)"[^\n]*?note: "([^"]*)"', body)
        if not v:
            continue
        out[key[4:]] = {"version": v.group(1), "date": v.group(2), "note": v.group(3),
                        "page": SITE + paths.get("#" + key, "/apps/"), "changes": SITE + "/releases/"}
    data = {"updated": datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=9))).isoformat(timespec="seconds"), "apps": out}
    (ROOT / "versions.json").write_text(json.dumps(data, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")


if __name__ == "__main__":
    build()
