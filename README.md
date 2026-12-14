# 덜누름 윈도우

안드로이드(arm64, 안드로이드 8 이상)에서 윈도우(x86/x64) 프로그램을 실행하는 덜누름 앱입니다.

- **Wine**이 윈도우 API를 리눅스 쪽으로 옮기고, **Box64**가 x86 코드를 ARM에서 돌리며, DXVK·VKD3D·Turnip 등이 그래픽을 맡습니다.
- 패키지 `com.dnwindow` · 브랜치 `deolnureum-windows` · 릴리스 `windows-latest`, `windows-v<버전>`
- 사이트: https://deolnureum.com

## 덜누름에서 바꾼 것
- 앱 이름·아이콘·패키지 변경, 화면 한국어 번역(`res/values-ko`)
- 한국어 윈도우 환경: `ko_KR.UTF-8` 로케일, 나눔고딕 글꼴(OFL) 내장, Tahoma 등 기본 글꼴에 한글 연결(FontLink)
- 내장 리눅스 파일의 `/data/data/com.winlator` 경로를 같은 길이의 `/data/data/com.dnwindow`로 바꿈 (`tools/patch_assets.py`)

## 원작과 라이선스
이 앱은 brunodev85의 **Winlator** (https://github.com/brunodev85/winlator, LGPL 2.1) 소스를 바탕으로 합니다. 바탕이 된 원작 커밋은 `UPSTREAM_COMMIT.txt`에 있습니다.
라이선스는 원작과 같은 LGPL 2.1(`LICENSE`)이며, 함께 쓰인 Wine·Box64·Mesa·DXVK·VKD3D·CNC DDraw·GLIBC 패치의 저작권은 각 제작자에게 있습니다.
나눔고딕은 SIL Open Font License(`opt/wine/share/wine/fonts/NanumGothic-OFL.txt`)를 따릅니다.
