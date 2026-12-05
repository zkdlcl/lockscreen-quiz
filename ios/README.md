# LockscreenQuiz (iOS)

승진고시 잠금화면 퀴즈의 iOS 앱이다. Android가 잠금화면 위에 퀴즈 화면을 띄우는 것과 달리, iOS는 잠금화면 전체를 바꾸지 못한다. 이 앱은 **WidgetKit 잠금화면 위젯**으로 문제를 보여주고, 위젯을 누르면 **SwiftUI 앱**에서 그 문제를 이어서 푼다.

Android 소스(`app/`)는 수정하지 않는다. 문제 JSON은 Android 자산 파일을 그대로 참조한다.

## 구조

```
ios/
  project.yml                 XcodeGen 스펙. .xcodeproj는 생성만 하고 커밋하지 않는다.
  docs/SCHEMA.md              JSON 필드와 Android 기능 대응
  Shared/                     앱·위젯이 같이 컴파일하는 모델, 로더, 학습 기록
  LockscreenQuiz/             SwiftUI 앱
  LockscreenQuizWidget/       WidgetKit 익스텐션
```

문제 은행의 원본은 저장소 루트의 다음 파일이다.

- `app/src/main/assets/questions.json`
- `app/src/main/assets/ihl_years_facts.json`

`project.yml`이 두 파일을 앱 번들과 위젯 번들 리소스로 넣는다. JSON을 `ios/`에 복사해 두지 않는다.

## 앱이 하는 일

- **퀴즈**: 보기를 고르면 바로 정오답과 해설·출처가 나온다. 「다음 문제」는 Android와 같은 가중치(핵심 빈출 기본 2, 오답 1회당 +3)로 다음 문항을 고른다.
- **오답노트**: 오답 횟수가 남은 문항만 다시 푼다. 맞히면 횟수가 1 줄고, 0이 되면 목록에서 빠진다.
- **북마크**: 퀴즈 오른쪽 위의 책갈피. Android에는 없는 iOS 추가 기능이다.
- **설정**: 위젯 출제 범위(전체 / 오답 집중 / 과목 지정), 새로고침 간격, 연도·법령 암기장, 기록 초기화.
- **딥링크**: `lockscreenquiz://question/<id>` 는 그 문항의 퀴즈 화면으로 연다. 위젯 `widgetURL`이 이 주소를 쓴다.

학습 기록은 App Group `group.com.zkdlcl.lockscreenquiz`의 `UserDefaults`에 둔다. 앱과 위젯이 `wrong_<id>`, `solved_<id>`, 북마크, 현재 문항, 위젯 설정을 같이 본다. 키 설명은 `docs/SCHEMA.md`에 있다.

첫 실행(앱 또는 위젯)에서 번들 JSON을 App Group의 `QuizBank/`로 복사한다. 위젯은 그 사본을 우선 읽고, 컨테이너가 없으면 자기 번들로 폴백한다. 앱 그룹 컨테이너는 서명에 해당 entitlement가 있을 때만 생긴다.

## 위젯

지원 family:

- `accessoryRectangular` — 과목, 지문 두 줄, iOS 17+ 「다음 문제」
- `accessoryInline` — 과목과 지문 한 줄
- `accessoryCircular` — 문항 번호와 과목
- `systemSmall` — 홈 화면용. 지문, 출처 힌트, iOS 17+ 「다음 문제」

「다음 문제」는 `AppIntent`다. 배포 타깃은 iOS 16이고, 버튼과 인텐트는 `#available(iOS 17, *)` 안에서만 쓴다. 타임라인의 다음 갱신 시각은 설정한 간격(최소 15분)을 따른다. iOS가 그 시각을 더 늦출 수 있다.

잠금화면에 추가하려면: 잠금화면을 길게 누름 → 사용자화 → 잠금화면 → 위젯 추가 → **승진고시 퀴즈**.

## 로컬에서 생성·빌드

Mac과 Xcode, [XcodeGen](https://github.com/yonaskolb/XcodeGen)이 필요하다. 생성된 `ios/LockscreenQuiz.xcodeproj`는 gitignore 대상이다.

```bash
cd ios
brew install xcodegen
xcodegen generate
xcodebuild build \
  -project LockscreenQuiz.xcodeproj \
  -scheme LockscreenQuiz \
  -sdk iphonesimulator \
  -destination 'generic/platform=iOS Simulator' \
  -configuration Release \
  CODE_SIGNING_ALLOWED=NO
```

기기용(서명 없음):

```bash
xcodebuild build \
  -project LockscreenQuiz.xcodeproj \
  -scheme LockscreenQuiz \
  -sdk iphoneos \
  -destination 'generic/platform=iOS' \
  -configuration Release \
  CODE_SIGNING_ALLOWED=NO
```

실기기에서 App Group을 쓰려면 개발자 팀으로 서명한 뒤, 앱과 위젯 모두 `group.com.zkdlcl.lockscreenquiz`를 켜야 한다. entitlement 파일은 `LockscreenQuiz/LockscreenQuiz.entitlements`와 `LockscreenQuizWidget/LockscreenQuizWidget.entitlements`다. Xcode에서 서명하려면 타깃의 `CODE_SIGNING_ALLOWED`를 YES로 바꾸고 Automatic 서명과 본인 팀을 지정하면 된다. 프로젝트 기본값은 CI와 같이 서명을 끈 상태다.

## CI 아티팩트

`.github/workflows/build-ios.yml`은 `ios/**` 또는 워크플로 파일이 바뀐 push·pull request, 그리고 수동 실행에서 돈다. Android `apk.yml`은 건드리지 않는다.

`macos-latest`에서 XcodeGen을 Homebrew로 설치하고 `xcodegen generate` 한 다음, `CODE_SIGNING_ALLOWED=NO`로 시뮬레이터 빌드와 generic iPhone 기기 빌드를 각각 한다. 작업 디렉터리는 `ios`다.

업로드되는 아티팩트 이름은 `lockscreenquiz-ios`이고, 안의 파일은 다음 두 개다.

| 파일 | 내용 |
| --- | --- |
| `LockscreenQuiz-simulator.zip` | 시뮬레이터용 `.app` (위젯 appex 포함) |
| `LockscreenQuiz-unsigned.ipa` | `Payload/LockscreenQuiz.app` 을 담은 서명 없는 IPA |

IPA는 스토어 제출용이 아니다. TrollStore는 서명 없는(또는 영구 서명) 설치에 쓸 수 있다. AltStore로 설치하려면 이 IPA를 받은 뒤 **본인 인증서로 다시 서명**해야 한다. 다시 서명할 때 위의 App Group entitlement를 앱과 `PlugIns/LockscreenQuizWidget.appex` 양쪽에 넣어야 앱과 위젯이 문제 은행·오답 기록을 공유한다. 서명이 없으면 각 프로세스가 자기 번들 JSON으로 폴백하므로 퀴즈 자체는 열리지만 기록은 공유되지 않는다.

## 제한

- iOS는 화면을 켤 때마다 잠금화면 위를 덮는 Android 오버레이를 만들 수 없다.
- 위젯 새로고침은 시스템이 최소 간격보다 더 늦출 수 있다.
- 이 저장소를 Linux에서 열면 `xcodebuild`를 실행할 수 없다. 컴파일 확인은 GitHub Actions의 `iOS 빌드` 워크플로가 한다.
