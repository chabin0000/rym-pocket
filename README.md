# RYM Pocket

Rate Your Music 모바일 웹을 앱에서 여는 비공식 Android 앱입니다. 한국어와 영어 홈 화면, 검색과 차트·장르·새 음악·리스트 바로가기, 웹 글자 크기 조절과 링크 밑줄을 제공합니다.

## 설치

[Releases](../../releases/latest)에서 APK를 받으세요. Android 8.0 이상이 필요합니다. RYM 접속 확인이 오래 걸리면 앱의 **브라우저에서 열기**로 같은 페이지를 열 수 있습니다.

## 빌드

Windows PowerShell, JDK 21, Android SDK Platform 36 및 Build Tools 36.0.0이 필요합니다.

```powershell
.\build.ps1 -Sdk 'C:\Android\Sdk' -Jdk 'C:\Java\jdk-21' -BuildDir '.\build' -Apk "$PWD\build\RYM-Pocket.apk"
```

로컬 빌드는 별도의 키로 서명됩니다. GitHub 릴리스 APK와 서명이 다른 빌드는 기존 앱 위에 설치할 수 없습니다.
