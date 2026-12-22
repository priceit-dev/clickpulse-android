# ClickPulse for Android

An Android 12+ app for one user-initiated task at a time. The interface is in Korean.
No remote controller or hosted task runner is required. This is an independent project.

## 사용하기

1. [개인정보처리방침](PRIVACY.md)과 앱 설정의 이용약관을 확인합니다. 앱 열기, 검색, 그대로 입력, 읽기와 계산은 로그인 없이 이용할 수 있습니다.
2. **화면 조작 켜기**에서 안내를 읽고 동의합니다. 휴대폰 접근성 설정에서 ClickPulse를 켜고 돌아옵니다.
3. **사용할 앱 선택**에서 원하는 앱 하나를 허용합니다. 초기 허용 앱은 없습니다. 목록에는 이 버전에서 지원하는 설치 앱만 나옵니다.
4. 예시를 고르거나 글을 입력합니다. 기기 내 한국어 음성 인식을 지원하면 **말로 입력**을 사용할 수 있습니다. 인식 결과와 앱을 확인하고 **시키기**를 누릅니다.
5. 메시지 앱에서 답장 초안을 처음 만들 때 **Continue with ChatGPT**를 선택하고 브라우저에서 구독 사용에 동의합니다. 앱으로 돌아와 다시 지시하고 보낼 내용을 확인합니다. ‘답장 써 줘’를 시키면 그 앞에 적은 말만 OpenAI로 보냅니다. 화면 글자와 사진, 앱 목록은 보내지 않습니다. 고객 이름이나 전화번호, 주소는 적지 마세요.
6. 떠 있는 **중단**을 누르면 후속 조작이 취소됩니다. 이미 입력된 글은 해당 앱에서 직접 확인합니다. **내 업무**에서 다시 불러온 지시도 사용자가 실행해야 합니다.

| 예시 | 실행 및 확인 범위 |
| --- | --- |
| 열어 줘 | 선택한 앱의 창이 실제로 열렸는지 확인 |
| 현재 시간 읽어 줘 | 시계 화면에서 숫자가 있는 시간 항목이 하나일 때 해당 글자 표시 |
| 날짜 읽어 줘 | 현재 화면에 보이는 날짜 한 건 확인 |
| 사과 검색해 줘 | 빈 검색칸을 찾거나 검색 버튼으로 열고 검색어 입력 확인. 결과 자동 제출 없음 |
| 안녕하세요 입력해 줘 | 앱이 열린 뒤 사용자가 연 빈 메시지나 메모 칸에 입력하고 같은 칸의 내용 확인. 칸이 안 보이면 40초까지 기다림 |
| 오늘 출고된다고 답장 써 줘 | 초안을 만든 뒤 메시지 앱을 엽니다. 열려 있던 대화나 그때 누른 대화의 빈 본문 칸에만 넣고 멈춤. 보내기 전에 내용과 수신자를 확인하세요 |
| 38 더하기 17 계산해 줘 | 지원 계산기의 앞선 숫자를 초기화하고 정수 두 개의 덧셈·뺄셈·곱셈을 실행하고 결과 대조 |

앱 버전과 화면 상태에 따라 지원되지 않는 화면이 있습니다. 계정 인증, 결제, 등록, 전송, 삭제는 직접 처리합니다. 지시를 여러 개 이어서 수행하거나 다른 앱으로 넘어가지 않습니다. 화면에 없는 정보는 답하지 않습니다.

## Data and control boundaries

- The user selects an installed, supported package and a specific task. Local rules parse the command and define the entire sequence. Only drafting uses AI. The model may return a short reply but cannot select an action or recipient, tap, or send. The user reviews the draft and sends it manually.
- Sign-in uses the system browser, OAuth with PKCE, a per-installation host ID and a loopback callback. For a draft the OpenAI Responses API receives the model, drafting instructions and only the user's confirmed note. Never include customer details. Screen text, screenshots, recordings and app lists are not sent to the model. The target app can itself sync drafts and searches.
- Android Keystore protects the encryption keys for credentials and up to eight successful tasks. Android backup is disabled. Revoke consent, remove saved tasks, or sign out in Settings. Clear application data to erase remaining registration metadata. An optional personal OpenAI API key uses separate API billing and is never selected automatically.
- See [Sign in with ChatGPT](https://developers.openai.com/siwc/token-sharing-open-source), [usage settings](https://chatgpt.com/settings/usage) and [Google Play accessibility guidance](https://support.google.com/googleplay/android-developer/answer/10964491). The app does not declare itself a disability support tool.

## Build and verify

Use JDK 17, Bash, zip, unzip, OpenSSL, Android SDK platform 36, Android Build Tools 37 and [bundletool](https://github.com/google/bundletool/releases). Set `ANDROID_HOME`, `BUNDLETOOL_JAR` and optionally `BUILD_TOOLS`. Keep the signing directory outside the checkout. Use a fresh private key directory for local builds. The script creates a new key only when both signing files are absent.

```sh
export KEY_DIR="$(mktemp -d)"  # for a disposable local build only
./build_release.sh
```

Outputs in `dist` include a signed APK and a validated signed AAB. This command does not upload either artifact.

For JVM tests, set `JSON_JAR` to the [Android JSON 0.0.20131108.vaadin1](https://repo.maven.apache.org/maven2/com/vaadin/external/google/android-json/0.0.20131108.vaadin1/android-json-0.0.20131108.vaadin1.jar) with SHA-256 pinned in `test.sh`. Run `./test.sh`. The test provider is a loopback fixture with ephemeral signing keys. No user account, API key or subscription is required. Timings are for the fixture only. Production credentials and endpoints cannot be configured by the fixture.

Licensed under Apache-2.0. See [NOTICE](NOTICE).
