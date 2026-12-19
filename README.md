# RYM Pocket

시작하면 Rate Your Music 모바일 웹이 바로 열리는 비공식 Android 앱입니다. 웹페이지는 앱 도구 모음 없이 표시됩니다. 내장 웹뷰는 알려진 광고 네트워크의 요청을 차단하며, Android의 뒤로가기와 페이지 확대를 지원합니다.

## 설치

[Releases](../../releases/latest)에서 APK를 받으세요. Android 8.0 이상이 필요합니다. RYM 접속 확인이 오래 걸리면 앱의 **브라우저에서 열기**로 같은 페이지를 열 수 있습니다.

## 빌드

Windows PowerShell, JDK 21, Android SDK Platform 36 및 Build Tools 36.0.0이 필요합니다.

```powershell
.\build.ps1 -Sdk 'C:\Android\Sdk' -Jdk 'C:\Java\jdk-21' -BuildDir '.\build' -Apk "$PWD\build\RYM-Pocket.apk"
```

로컬 빌드는 별도의 키로 서명됩니다. GitHub 릴리스 APK와 서명이 다른 빌드는 기존 앱 위에 설치할 수 없습니다.
