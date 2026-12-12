# 검증 규칙

토큰과 시간을 아끼기 위해, 사용자가 화면 확인을 명시하지 않으면 스크린샷·에뮬레이터 UI 캡처·Playwright/브라우저 렌더는 하지 않는다.

## 확인 방법

- Android: `./gradlew testDebugUnitTest assembleDebug`. 출력은 실패 요약만 본다.
- Scriptable: `node scriptable/test/smoke.js`
- 푸시 후 CI는 `gh run watch <id> --exit-status` 로 상태만 확인한다. 로그 전체를 읽지 않는다.
- 큰 JSON·생성 HTML·APK 바이너리는 통째로 읽지 않는다.

## 저장소 규칙

- 변경은 `main`에 직접 커밋하고 푸시한다. PR을 만들지 않는다.
- 앱에 보이는 문구는 한국어로 쓴다.
- Android 앱은 `app/`. 문제 은행 원본은 `app/src/main/assets/questions.json` 하나다. iOS는 이 파일을 참조만 한다.
- 사용자가 추가한 문제는 `filesDir/user-questions.json`에 두고, 오답 기록(`wrong_<id>`, `solved_<id>`)과 섞지 않는다.
