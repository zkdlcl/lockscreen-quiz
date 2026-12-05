# 문제 은행 스키마와 Android 기능 대응

iOS 앱은 Android 자산 파일을 복사하지 않고, XcodeGen이 아래 경로를 앱·위젯 번들 리소스로 그대로 참조한다.

- `app/src/main/assets/questions.json`
- `app/src/main/assets/ihl_years_facts.json`

Swift 모델은 `ios/Shared/QuizModels.swift`이다. 키 이름은 JSON·Kotlin과 같다.

## questions.json

루트는 객체 배열이다. 현재 은행은 87문항, `id`는 1부터 97까지 중 중복 없이 일부 번호가 비어 있다. 보기는 모두 4개다.

| 필드 | JSON 타입 | Kotlin (`Question`) | Swift | 설명 |
| --- | --- | --- | --- | --- |
| `id` | number | `Int` | `Int` | 문항 식별자. 딥링크 `lockscreenquiz://question/<id>`와 오답 키에 쓴다. |
| `question` | string | `String` | `String` | 지문. 앞에 `[과목]`이 붙는 경우가 많다. |
| `options` | string 배열 | `List<String>` | `[String]` | 객관식 보기. 화면 번호는 1부터, 저장 인덱스는 0부터. |
| `answer` | number | `Int` | `Int` | 정답 보기 인덱스. **0부터**. 예: `0`이면 첫 번째 보기. |
| `explanation` | string | `String` | `String` | 선택 직후 보여주는 해설. |
| `subject` | string 또는 생략 | `String?` | `String?` | 과목. 현재 값: `국제인도법`, `규약`, `정관`, `직원운영규정`. |
| `source` | string 또는 생략 | `String?` | `String?` | 출처(교재 장절, 조문). 위젯 힌트로 쓴다. 정답을 노출하지 않는다. |
| `core` | bool, 없으면 false | `Boolean = false` | `Bool` | 핵심 빈출. 출제 가중치의 기본값이 1이 아니라 2다. |

예:

```json
{
  "id": 1,
  "question": "[국제인도법] … 연도는?",
  "options": ["1762년", "1789년", "1864년", "1862년"],
  "answer": 0,
  "explanation": "제1장 5) 제목이 '장자크 루소(1762년)'이다.",
  "subject": "국제인도법",
  "source": "국제인도법 질문과 답변 제1장 5)",
  "core": false
}
```

## ihl_years_facts.json

루트는 객체다. `QuizRepository.loadYearFacts()`가 `YearFactsData`로 읽는다.

```json
{ "facts": [ ... ], "notInQuiz": [ ... ] }
```

### facts[] → `YearFact`

| 필드 | JSON 타입 | Kotlin | Swift | 설명 |
| --- | --- | --- | --- | --- |
| `id` | number | `Int` | `Int` | 팩트 식별자. 퀴즈 `id`와 같은 번호인 항목은 Android와 같이 같은 오답 횟수를 본다. |
| `yearText` | string | `String` | `String` | 화면에 크게 보여주는 연도·기간 문자열. |
| `subject` | string | `String` | `String` | 과목. |
| `event` | string | `String` | `String` | 암기할 사건. 퀴즈 지문에서 대괄호 과목을 뺀 문장과 같은 경우가 많다. |
| `explanation` | string | `String` | `String` | 해설. |
| `source` | string | `String` | `String` | 출처. |
| `core` | bool, 없으면 false | `Boolean = false` | `Bool` | 핵심 빈출. |
| `inRepo` | bool, 없으면 true | `Boolean = true` | `Bool` | 저장소 범위 안 팩트인지. |

현재 `facts` 82개, `notInQuiz` 13개.

### notInQuiz[] → `NotInQuizFact`

퀴즈에는 넣지 않은 보충 연표다. `id`가 없다.

| 필드 | JSON 타입 | Kotlin | Swift | 설명 |
| --- | --- | --- | --- | --- |
| `yearText` | string | `String` | `String` | 연도. |
| `event` | string | `String` | `String` | 사건. |
| `source` | string | `String` | `String` | 출처. |
| `note` | string | `String` | `String` | 퀴즈에서 뺀 이유. |

## 출제 가중치

`QuizRepository.getNextQuestion()`와 iOS `QuizEngine.pickWeighted`가 같다.

- 기본 가중치: `core`이면 2, 아니면 1
- 오답 1회마다 +3 (`wrong_<id>`)
- 직전 문항과 같으면 최대 10번 다시 뽑는다
- 문항이 하나뿐이면 그 문항을 그대로 낸다

위젯의 출제 범위(전체 / 오답 집중 / 과목 지정)는 이 가중 추첨의 **모집단만** 좁힌다. 오답 또는 과목 모집단이 비면 전체 문항으로 돌아간다.

## 학습 기록 키

Android 퀴즈 통계는 `quiz_stats` SharedPreferences다. iOS는 앱과 위젯이 함께 쓰는 App Group `UserDefaults(suiteName: "group.com.zkdlcl.lockscreenquiz")`다. 오답·풀이 키 이름은 Android와 같다.

| 키 | 타입 | Android | iOS |
| --- | --- | --- | --- |
| `wrong_<id>` | Int | 오답 횟수. 맞히면 1 감소(0 미만은 안 감) | 동일 |
| `solved_<id>` | Int | 풀이 횟수. 정오답 모두 +1 | 동일 |
| `bookmarked_ids` | Int 배열 | 없음 | 북마크 문항 id |
| `current_question_id` | Int | 메모리의 `lastQuestionId`만 사용 | 앱·위젯이 공유하는 현재 문항 |
| `widget_last_advanced_at` | Double (Unix time) | 없음 | 위젯이 마지막으로 문항을 고른 시각 |
| `widget_question_source` | `all` / `wrong` / `category` | 없음. 잠금화면은 항상 가중 랜덤 | 위젯 출제 범위 |
| `widget_category` | String (`subject` 값) | 암기장 필터는 화면 안에서만 | 위젯 「과목 지정」 |
| `widget_refresh_minutes` | Int (15 이상) | 없음. 화면이 켜질 때마다 출제 | 위젯 타임라인 간격 |

서비스 on/off(`lockscreen_service` / `enabled`)는 오버레이 포그라운드 서비스 전용이라 iOS에는 없다.

## 기능 대응

| Android | 동작 | iOS |
| --- | --- | --- |
| `MainActivity` | 문제 수·핵심·오답 수, 오답 기록 초기화, 퀴즈·암기장 진입 | 설정 화면의 현황·초기화, 탭으로 퀴즈·오답·북마크·설정 |
| `QuizActivity` / `QuizScreen` | 객관식, 고르는 즉시 정오답·해설·출처, 다음 문제 | `QuizPlayView`. 위젯이 연 문항에서 이어서 푼다 |
| 오답 가중 출제 | `getNextQuestion()` | 퀴즈 탭의 「다음 문제」와 위젯 갱신 |
| `YearFactsScreen` | 전체·핵심·오답·과목·보충 필터 | 설정의 연도·법령 암기장 |
| `LockScreenService` + `ScreenReceiver` | 화면을 켤 때 잠금화면 위에 퀴즈 액티비티 | 불가. `accessoryRectangular`·`accessoryInline`(+ 원형·systemSmall) 위젯이 지문·과목·출처 힌트를 보여주고 `widgetURL`로 앱을 연다 |
| `BootReceiver` | 재부팅 후 서비스 재시작 | 위젯은 시스템이 유지한다. 앱 그룹에 복사해 둔 JSON과 UserDefaults를 위젯이 읽는다 |
| 다른 앱 위에 표시, 배터리 최적화 제외 | 오버레이를 유지하려는 권한 | iOS에 해당 API가 없다 |

iOS만 있는 기능: 북마크, 위젯 출제 범위, 새로고침 간격, `lockscreenquiz://question/<id>` 딥링크, iOS 17+ 위젯 안의 「다음 문제」`AppIntent`.

## 번들과 App Group

`QuizDataLoader`는 다음 순서로 읽는다.

1. 앱 또는 위젯이 처음 뜰 때, 번들의 JSON을 App Group 컨테이너 `QuizBank/`로 복사한다. 이미 있고 내용이 같으면 다시 쓰지 않는다. 앱 업데이트로 은행이 바뀌면 바이트가 다를 때 덮어쓴다.
2. 읽을 때는 컨테이너 파일을 우선하고, 없으면 번들로 폴백한다.

위젯 타깃도 같은 JSON을 번들에 넣으므로, 본 앱보다 위젯이 먼저 떠도 은행을 찾을 수 있다. App Group 컨테이너는 서명에 `group.com.zkdlcl.lockscreenquiz`가 들어가 있을 때만 생긴다. 없으면 각 프로세스 번들로 폴백한다.
