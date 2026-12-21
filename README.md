# 🪽 WingTap Android

시온의 갤럭시 폰에서 **0원으로 쓰는 안드로이드 AI 비서 앱**입니다.
말하거나 글씨로 시키면 화면을 보고 대신 터치·스와이프·입력까지 해 주고, 알림을 모아 요약하고, 예약 알림과 메모, AI 대화도 도와줘요.

**v2.0**부터는 PC용 WingTap v2.0과 같은 **Skydive 스타일 다크 글래스 UI**, **마스코트 캐릭터 6종 + 성향(persona)**, **짧은 한국어 한 줄 오류 카드**, **수동 엔진 선택 · Gemini 모델 직접 입력**을 지원해요.

## 📥 다운로드 (APK)

- **Releases**: <https://github.com/dot1217/wingtap-android/releases>
- 최신 Release의 **`WingTap-Android.apk`** 파일을 폰에서 내려받아 설치하세요.
- GitHub **Actions** 탭의 빌드 Artifact(`WingTap-Android-apk`)에서도 받을 수 있어요.
- 소스 푸시할 때마다 GitHub Actions가 자동으로 디버그 APK를 빌드해 Release에 올립니다.

## ✨ 기능

| 기능 | 설명 | API 키 |
|---|---|---|
| 🌌 다크 글래스 UI | PC v2.0과 같은 Skydive 스타일(어두운 반투명 카드 · 얇은 테두리 · 상태 오브: 대기 하늘/듣는중·완료 초록/일하는중 노랑/오류 장밋빛) | 필요 없음 |
| 🎭 마스코트 캐릭터 6종 + 성향 | 치즈 `ㅊ` · 솔 `ㅇ` · 당 `ㄱ` · 민트 `ㄴ` · 라브 `ㅎ` · 키 `ㅋ`. 메인 화면·플로팅 오버레이에 작은 캐릭터가 떠서 상태별 표정·말풍선이 바뀌고, 설정에서 고르면 색·얼굴·말투가 즉시 바뀌며 영구 저장. 숨기기/보이기 토글, 오버레이 드래그 이동 · 탭 말풍선 · 두 번 탭 숨기기. AI 마우스 커서는 PC 전용이라 모바일에는 없음 | 필요 없음 |
| 💌 한 줄 오류 카드 | 401/403(키) · 429(한도) · 402(크레딧) · 404(모델) · 네트워크 · 키 없음 · 6단계 초과 · 모르는 명령 · 권한 등을 짧은 한국어 한 줄 다크 글래스 카드로 표시. 상세 원인은 `wingtap.log`에만 기록 | 필요 없음 |
| ⚡ 기본 명령 모드 | "유튜브 켜", "크롬 켜", "카톡 켜", "설정 켜", "뒤로 가", "홈으로", "위로 올려", "아래로 내려", "화면 꺼", "입력 안녕", "탭 500 300" | 필요 없음 (0원) |
| 🤖 AI 화면 조종 모드 | 현재 화면 스크린샷을 AI Vision API로 보내 좌표(0~1000)와 동작을 받아 실제로 터치·스와이프·뒤로가기·텍스트 입력. 설정에서 연결 방식(자동 감지 / Gemini / Groq / OpenRouter / OpenAI)을 직접 고를 수 있고 Gemini 모델은 직접 입력 + `3.8 flash`·`3.6 flash`·`3.5 lite` 프리셋, 구모델은 `gemini-3.8-flash`로 자동 마이그레이션 (Gemini 기본 `gemini-3.8-flash` → `gemini-3.6-flash` → `gemini-3.5-flash-lite` 자동 폴백 · Groq `gsk_…` 비전 `qwen/qwen3.8-27b`·텍스트 `openai/gpt-oss-120b` · OpenRouter `sk-or-…` `google/gemini-2.5-flash` → 무료 `qwen/qwen3-vl-8b-instruct:free` 폴백 · OpenAI `sk-…` `gpt-4o-mini`) | Gemini(`AIza…`/`AQ.…`) · Groq(`gsk_…`) · OpenRouter(`sk-or-…`) · OpenAI(`sk-…`) 키 |
| 🎯 터치 주석 | 터치 직전 화면 위에 다크 글래스 동그라미와 말풍선 주석 표시(빈 라벨은 캐릭터 성향 문구로) | 필요 없음 |
| 🎤 음성 명령 | Android 내장 무료 `SpeechRecognizer` (ko-KR) | 필요 없음 |
| 🔔 알림 모으기·요약 | `NotificationListenerService`로 최근 50개 알림을 모아 앱별/중요도별로 한국어 요약. 키가 없으면 앱별 오프라인 정리 | 키 있으면 Gemini/Groq, 없으면 오프라인 |
| ⏰ 예약 알림 | "10분 뒤에 물 마시라고 알려줘", "오후 7시에 게임하라고 알려줘", "내일 아침 8시에 …" → `AlarmManager`로 그 시각에 알림 | 필요 없음 |
| 💬 AI 비서 채팅 | 메인 화면 채팅창에서 질문·메모·알림 요약·리마인더 등록. 키가 있으면 Gemini/Groq와 대화, 없으면 내장 오프라인 응답. 선택한 캐릭터의 성향(말투·존댓말/반말)이 반영됨 | 키 있으면 Gemini/Groq, 없으면 오프라인 |
| 📝 메모 | "메모해줘: 수학 숙제 12쪽", "메모 보여줘", "메모 지워" | 필요 없음 |

## 📲 설치 & 권한 켜는 순서 (갤럭시)

1. 위 **Releases** 페이지에서 `WingTap-Android.apk`를 내려받아 엽니다.
   - "출처를 알 수 없는 앱 설치" 안내가 나오면 **설정 → 허용**을 눌러 설치합니다.
2. WingTap 앱을 열고 위에서부터 차례로 권한을 켭니다.
   1. **접근성 권한 설정 열기** → 설치된 서비스/다운로드한 서비스 → **WingTap 화면 조작** 켜기
   2. **다른 앱 위에 표시 권한 열기** → **허용** (플로팅 바 표시)
   3. **알림 접근 권한 설정 열기** → **WingTap 알림 모으기** 켜기 (알림 요약용)
   4. **마이크 · 알림 권한 허용하기** → 허용 (음성 명령·예약 알림)
3. **▶ 플로팅 바 켜기**를 누르면 다른 앱 위에 다크 글래스 조종 바와 작은 캐릭터 마스코트가 떠요. 캐릭터는 드래그로 옮기고, 한 번 탭하면 말풍선, 두 번 탭하면 숨기기(앱 설정에서 다시 보이기).
4. (선택) AI 키를 넣고 싶으면 아래 중 하나를 발급받아 앱 **⚙️ 설정 → 🔑 AI API 키** 칸에 붙여넣고 저장하세요. 아래 **연결 방식** 칩으로 자동 감지 대신 엔진을 직접 고를 수도 있어요.
   - **Gemini**: <https://aistudio.google.com/apikey> — 키가 `AIza…` 또는 `AQ.…` 로 시작 (`gemini-3.8-flash` → `gemini-3.6-flash` → `gemini-3.5-flash-lite` 자동 폴백 · 모델 직접 입력·프리셋 · 구모델 `gemini-2.5-flash` 등은 `gemini-3.8-flash`로 자동 마이그레이션)
   - **Groq**: <https://console.groq.com> — API Keys → Create API Key, 키가 `gsk_…` 로 시작 (비전 `qwen/qwen3.8-27b` · 텍스트 `openai/gpt-oss-120b`)
   - **OpenRouter**: <https://openrouter.ai/keys> — Create Key, 키가 `sk-or-…` 로 시작 (`google/gemini-2.5-flash` → 무료 `qwen/qwen3-vl-8b-instruct:free` → `openai/gpt-4o-mini` 폴백)
   - **OpenAI**: <https://platform.openai.com/api-keys> — Create new secret key, 키가 `sk-…` 로 시작 (`gpt-4o-mini`, 폴백 `gpt-4.1-mini`)
   - 키 접두사로 자동 연결돼요: `gsk_…` → Groq, `sk-or-…` → OpenRouter, `sk-…` (음 `sk-ant-…` 제외) → OpenAI(`Authorization: Bearer`), 그 외(`AIza…`/`AQ.…`) → Gemini(`x-goog-api-key`). 설정의 **연결 방식**(자동 감지/Gemini/Groq/OpenRouter/OpenAI)을 직접 고르면 키 앞글자와 달라도 그 엔진으로 연결돼요.
5. (선택) 예약 알림을 정확한 시각에 받으려면 **⏱ 정확한 알람 권한 허용하기**를 눌러 허용하세요.
6. (선택) 설정 맨 아래 **🎭 캐릭터 · 성향**에서 캐릭터를 바꿔 보세요. 색·얼굴·말투가 바로 바뀌고 저장돼요.

## 🎭 캐릭터 6종

| 캐릭터 | 글자/색 | 성향 |
|---|---|---|
| **치즈** (기본) | `ㅊ` `#FF8FB8` | 밝고 당차고 능동적 · 반말 · 가끔 농담 |
| **솔** | `ㅇ` `#7DD3FC` | 차분하고 조용 · 정중한 존댓말 · 짧게 |
| **당** | `ㄱ` `#FDE68A` | 엉뚱하고 장난기 많음 · 반말 · 갸우뚱 |
| **민트** | `ㄴ` `#A3E635` | 느긋하고 다정함 · 반말 · 천천히 다독임 |
| **라브** | `ㅎ` `#C4B5FD` | 감성적이고 낭만적 · 다정한 반말 · 시 같은 표현 |
| **키** | `ㅋ` `#FDBA74` | 폼 잡는 츤데레 · 반말 · 투덜대면서도 잘해 줌 |

캐릭터 정의는 PC 버전과 같은 `app/src/main/assets/characters/characters.json`(+ PNG)에 있어요. 여기에 항목을 추가하고 PNG를 같은 폴더에 넣으면 코드를 고치지 않아도 캐릭터가 늘어나요.

## 🗣️ 명령 예시

- 기본 모드: `유튜브 켜` · `크롬 켜` · `카톡 켜` · `설정 켜` · `뒤로 가` · `홈으로` · `위로 올려` · `아래로 내려` · `화면 꺼` · `입력 안녕` · `탭 500 300`
- 알림: `알림 요약해줘` · `알림 보여줘`
- 예약 알림: `10분 뒤에 물 마시라고 알려줘` · `오후 7시에 게임하라고 알려줘` · `내일 아침 8시에 가방 챙기기`
- 메모: `메모해줘: 수학 숙제 12쪽` · `메모 보여줘` · `메모 지워`
- AI 모드(🤖 토글): `유튜브에서 고양이 영상 틀어줘` 처럼 화면을 봐야 하는 명령

## 🛠️ 기술 구성

- Kotlin, `minSdk 30` (Android 11+) / `targetSdk 34`, AGP 8.5.2, Gradle 8.7, JDK 17, versionName `2.0`
- `WingTapAccessibilityService`: `takeScreenshot()` 캡처, `dispatchGesture()` 터치/스와이프, `GLOBAL_ACTION_BACK/HOME/RECENTS/LOCK_SCREEN/NOTIFICATIONS`, `ACTION_SET_TEXT` 입력, `TYPE_ACCESSIBILITY_OVERLAY` 터치 주석
- `OverlayService`: 포그라운드 서비스 + `SYSTEM_ALERT_WINDOW` 다크 글래스 플로팅 컨트롤 바(상태 오브·마이크·입력창·실행/중지·모드 토글·드래그), 드래그 이동하는 플로팅 마스코트 창, 다크 글래스 결과 카드, 한 줄 오류 카드
- `Characters.kt`: `assets/characters/characters.json` + PNG 6종 로드, 성향(`tone`·`style`·`greeting`·`listening`·`ack`·`thinking`·`working`·`done`·`error`·`bubbles`), `MascotBus` 상태 버스
- `MascotView.kt`: 자모 획(ㅊ·ㅇ·ㄱ·ㄴ·ㅎ·ㅋ) Canvas 벡터 몸통 + 상태별 표정(대기·듣는중·일하는중·완료·오류) + 반짝이
- `ErrorCards.kt`: `ErrorCards`(401/403·429·402·404·네트워크·파싱·빈 답·서버·키 없음·6단계 초과·모르는 명령·마이크·권한 → 짧은 한국어 한 줄) + `WingTapLog`(`files/wingtap.log`, 512KB 트림)
- `WingTapNotificationListener`: `NotificationListenerService`로 최근 50개 알림 저장(SharedPreferences)
- `ReminderReceiver` / `BootReceiver`: `AlarmManager` 예약 알림 + 재부팅 후 재등록
- `GeminiClient`: Gemini REST(`generativelanguage.googleapis.com`, `x-goog-api-key`, `gemini-3.8-flash` → `gemini-3.6-flash` → `gemini-3.5-flash-lite`, 모델 직접 입력·프리셋·구모델 마이그레이션) + OpenAI 호환 REST(`/chat/completions`, `Authorization: Bearer`) — Groq(`api.groq.com/openai/v1`, 비전 `qwen/qwen3.8-27b` · 텍스트 `openai/gpt-oss-120b`), OpenRouter(`openrouter.ai/api/v1`, `google/gemini-2.5-flash` → 무료 `qwen/qwen3-vl-8b-instruct:free` → `openai/gpt-4o-mini`), OpenAI(`api.openai.com/v1`, `gpt-4o-mini`), 수동 엔진 선택 `engineFor(apiKey, override)` (HttpURLConnection + org.json, 추가 의존성 없음)

## 📁 구조

```
app/src/main/assets/characters/  characters.json · cheese/sol/dang/mint/lav/ki.png (PC v2.0과 동일)
app/src/main/java/com/dot1217/wingtap/
  MainActivity.kt                  메인 화면(다크 글래스 · 마스코트 · 캐릭터/엔진/모델 설정 · 권한 · 채팅 · 알림 · 예약)
  MascotView.kt                    마스코트 캐릭터 벡터 뷰(상태별 표정·움직임)
  Characters.kt                    캐릭터 6종 로드 · 성향(persona) · MascotBus 상태 버스
  ErrorCards.kt                    한 줄 한국어 오류 카드 분류 + WingTapLog 상세 로그
  WingTapAccessibilityService.kt   화면 캡처·제스처·입력·터치 주석
  TouchIndicatorView.kt            터치 직전 동그라미·말풍선(다크 글래스)
  OverlayService.kt                플로팅 컨트롤 바·플로팅 마스코트·음성 인식·결과 카드·오류 카드
  CommandProcessor.kt              기본 명령 모드 + AI Vision 6단계 실행기
  GeminiClient.kt                  Gemini·Groq·OpenRouter·OpenAI REST 호출·응답 파싱·엔진/모델 선택
  NotificationCenter.kt            알림 저장소 + NotificationListenerService
  ReminderManager.kt               예약 알림 파서·저장소·AlarmManager·리시버
  ChatAssistant.kt                 채팅·메모·알림 요약·오프라인 응답(캐릭터 성향 반영)
  Prefs.kt                         SharedPreferences(키·모드·엔진·모델·캐릭터·마스코트 위치/표시)
.github/workflows/build-apk.yml    GitHub Actions 자동 APK 빌드·Release
```
