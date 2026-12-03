<!-- translated-from: README.md @ 2e95b6d01668 -->
<div align="center">

<img src="../media/logo.png" alt="Mika" width="88" />

# Mika

**휴대폰 속 AI 비서: 한마디만 하면 앱과 웹을 대신 조작해서 일을 끝내 줍니다.**

보이지 않는 백그라운드 화면에서 일하기 때문에, 그동안에도 휴대폰은 평소처럼 쓰면 됩니다.

<a href="https://github.com/wangzan101/Mika/releases/latest"><img src="https://img.shields.io/badge/APK%20%EB%8B%A4%EC%9A%B4%EB%A1%9C%EB%93%9C-Android%2011%2B-2ea043?style=for-the-badge&logo=android&logoColor=white" alt="APK 다운로드" /></a>

<a href="https://github.com/wangzan101/Mika/stargazers"><img src="https://img.shields.io/github/stars/wangzan101/Mika?style=flat&logo=github&label=Star&color=1f6feb" alt="stars" /></a>
<a href="https://github.com/wangzan101/Mika/releases"><img src="https://img.shields.io/github/downloads/wangzan101/Mika/total?label=%EB%8B%A4%EC%9A%B4%EB%A1%9C%EB%93%9C&color=2ea043" alt="downloads" /></a>
<a href="https://github.com/wangzan101/Mika/releases/latest"><img src="https://img.shields.io/github/v/release/wangzan101/Mika?include_prereleases&label=%EB%B2%84%EC%A0%84" alt="version" /></a>
<a href="../../LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-lightgrey" alt="license" /></a>

<br/>

<a href="https://trendshift.io/repositories/326940#achievements"><img src="https://trendshift.io/api/badge/trendshift/repositories/326940/daily?language=Kotlin" alt="#1 Kotlin Repository of the Day" width="250" height="55" /></a>
<a href="https://trendshift.io/repositories/326940#achievements"><img src="https://trendshift.io/api/badge/trendshift/repositories/326940/weekly?language=Kotlin" alt="#1 Kotlin Repository of the Week" width="250" height="55" /></a>
<a href="https://trendshift.io/repositories/326940#achievements"><img src="https://trendshift.io/api/badge/trendshift/repositories/326940/daily" alt="#5 Repository of the Day" width="250" height="55" /></a>

<br/>

[English](../../README.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-Hant.md) · [日本語](README.ja.md) · 한국어 · [Español](README.es.md)

<sub>이 한국어판은 중국어(간체) 원문을 번역한 것입니다. 어색한 표현이나 원문과 다른 부분이 보이면 PR로 고쳐 주세요.</sub>

<br/>

<img src="../media/wechat-send-side.gif" alt="한마디에 Mika가 백그라운드 화면에서 WeChat을 열고, 상대를 찾아 메시지를 보내는 모습" width="640" />

<sub>"파일 전송 도우미에게 메시지 보내 줘" 한마디: 왼쪽은 Mika와의 대화, 오른쪽은 백그라운드 화면에서 진행한 모든 단계(4배속, 채팅 목록은 모자이크 처리)</sub>

</div>

## 필독

v0.2.48: 사이드바 헤더를 「Mika Fork-北宇智控」으로 업데이트하고 공간 앱 생성 스튜디오를 개편했습니다. 애플 공식 스타일을 포함한 7종 오프라인 웹 스타일, 자유 맞춤, 몰입형 전체 화면 웹 컨테이너 및 실시간 테마 전환을 지원합니다.

v0.2.47: 채팅에서 로컬 공간을 만들고 사이드바에 고정하거나 숨길 수 있습니다. 파일 보관함에서도 열 수 있습니다. 일일 브리핑과 주문 초안 예제를 추가했습니다. 클라우드 호스팅은 없으며 W25 실기기 검증은 아직 하지 않았습니다.

v0.2.46에서는 사이드바에 지식 그래프와 공간 만들기를 추가했습니다. 그래프와 메모리 관리로 바로 이동할 수 있고, 최근 미니 앱을 열거나 새 공간을 만들 수 있습니다. 새 공간은 대화 초안만 채웁니다. 서명 빌드는 GitHub Actions를 참고하세요. 삼성 W25 실기기 검증은 아직 하지 않았습니다.

2026-11-25 19:19（UTC+8）: v0.2.25를 배포했고 v0.2.24 위에 설치할 수 있습니다. 같은 화면의 연속 동작은 순서대로 진행되고, 화면 변화·실패·취소·확인에서는 멈춥니다. 업데이트 기록은 중국어입니다. 삼성 실기 결과는 없습니다.

2026-11-25 16:26（UTC+8）: v0.2.24를 배포했고 v0.2.23 위에 설치할 수 있습니다. 대상이 정해지면 먼저 로컬에서 열고 새 화면을 읽은 뒤 조작합니다. PR 103은 병합되었고 서명 배포도 성공했습니다. 두 APK의 요약, 버전, 인증서를 이 환경에서 확인했습니다. 삼성 실기 결과는 없습니다.

최근 버전별 변경 사항은 [업데이트 기록(중국어)](../../README.md#近期版本更新说明)을 참고하세요.


2026-11-25의 공개 시스템 설정 바로 가기는 첫 페이지의 필독에 적혀 있습니다. v0.2.23이 게시되었고 인증서는 v0.2.22와 같습니다. 덮어 설치할 수 있습니다. JVM 통과는 삼성 실기기 확인이 아닙니다. 개발자 옵션에서 「목표 페이지 바로 열기」를 끄면 원래대로입니다.

### 2026-11-21 09:02

- **날짜**：2026-11-21 09:02（UTC+8）
- **업데이트한 사람**：Cursor Agent
- **테스트 결과**：코드는 수정했다. CI run 44840865653 은 실패했고, 수정 커밋은 아직 push 하지 않아 CI 통과로 쓸 수 없다. 에뮬레이터 미검증. 실기기 미검증.
- **출처**：사용자가 2026-11-21 08:53（UTC+8）에 PR 95 에서 이어서 하라고 확인. 네 단락 상태는 저장소 첫머리.
- **상태**：병합하지 않고 배포하지 않는다. 화면 지도는 그대로 적용된 부분만 넣었고 작업 루프에는 연결하지 않았다.

### 2026-11-13

- **날짜**：2026-11-13（UTC+8）
- **업데이트한 사람**：Grok Build via Cursor cloud agent
- **테스트 결과**：`python3 tools/i18n/translations.py check` 통과. `./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug :app:compileDebugAndroidTestKotlin --stacktrace` 통과（5344 tests, 0 failures, 2 skipped. debug APK와 androidTest 컴파일 성공）.
- **출처**：老板 2026-11-13 design previews
- **상태**：코드는 작성 완료, 실기기 미검증

### 2026-11-13 · 0.1.43

- **날짜**：2026-11-13（UTC+8）
- **업데이트한 사람**：Grok Build via Cursor cloud agent
- **테스트 결과**：`python3 tools/i18n/translations.py check` 통과. `./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug :app:compileDebugAndroidTestKotlin` 통과（5352 tests, 0 failures, 2 skipped. debug APK와 androidTest 컴파일 성공）.
- **출처**：老板 2026-11-13 06:39, 06:41, 06:43, 06:49, 06:50, 06:55, 06:56, 06:58, 06:59 실기기 피드백
- **상태**：코드는 작성 완료, 실기기 미검증
- **설명**：수신 설정은 항목마다 자기 편집만 연다. 오디오 채널은 한 줄. 낯선 번호만 AI가 받는 스위치는 기본 꺼짐이고, 연락처는 사람이 받는다. 연락처를 읽을 수 없으면 스위치를 켜지 않으며 연락처를 낯선 번호로 보지 않는다. 10초 벨 후 AI 전환도 기본 꺼짐. 본인 수신과 알아본 연락처는 사람이 먼저 받고, 허용 목록 제외는 시간 초과로 깨지지 않는다. AI 음성은 실시간 음성 모델 설정으로 옮기고 저장된 값은 유지한다. 통화 작업, 공통 응답, 예약 작업 입력은 홈과 같은 하단 입력줄이다. 「기본 지시」는 「공통 응답」으로 바꾸고 저장 내용은 남긴다. 홈에 돌아오면 입력칸에 초점이 가고 키보드가 뜬다. 빈 대화에서는 입력칸 위 왼쪽에 캡슐 세 개. 회색 힌트는 입구마다 바뀌고, 초점 또는 입력이 시작되면 멈춘다. 고정 예시 네 줄은 없앴다. 이 기기의 사용 기록으로 최대 4개를 만들고, 누르면 입력칸에 넣으며 바로 보내지 않는다. 기록이 없으면 카드를 숨긴다. 집계는 기기에만 둔다. 홈 오른쪽 위 첨부·새 대화 버튼은 사이드바와 겹쳐 제거했다. 저장하지 않은 초안은 사이드바의 새 대화가 유지한다.

## 한마디로 일 하나를 끝내기

<table>
<tr>
<td align="center" width="33%"><img src="../media/wechat-group.gif" width="230" alt="WeChat 단톡방을 끝까지 읽고 오늘 나온 이야기를 요약" /><br/><b>"단톡방에서 오늘 무슨 얘기 했는지 정리해 줘"</b><br/><sub>백그라운드에서 대화 기록을 다 읽고 요약</sub></td>
<td align="center" width="33%"><img src="../media/amazon-cart.gif" width="230" alt="쇼핑 사이트에서 충전기를 골라 장바구니에 담기" /><br/><b>"30달러 이하, 별점 4.5 이상인 충전기"</b><br/><sub>골라서 장바구니에 담고 결제 직전에 멈춤</sub></td>
<td align="center" width="33%"><img src="../media/xhs-summary.gif" width="230" alt="한 크리에이터의 최근 게시물을 요약" /><br/><b>"이 크리에이터가 요즘 뭘 올렸는지 정리해 줘"</b><br/><sub>앱을 열어 하나씩 본 뒤 정리</sub></td>
</tr>
</table>

<details>
<summary>데모 더 보기</summary>

<table>
<tr>
<td align="center" width="33%"><img src="../media/boss-greet.gif" width="230" alt="채용 사이트에서 공고 3개에 인사 보내기" /><br/>채용 사이트에서 공고 3개에 인사 보내기</td>
<td align="center" width="33%"><img src="../media/google-flights.gif" width="230" alt="가장 싼 직항편 찾기" /><br/>샌프란시스코발 뉴욕행 최저가 직항 찾기</td>
<td align="center" width="33%"><img src="../media/hacker-news.gif" width="230" alt="상위 5개 기사와 점수를 읽어 주기" /><br/>뉴스 사이트 첫 페이지 상위 5개 읽어 주기</td>
</tr>
<tr>
<td align="center"><img src="../media/job-greet.jpg" width="230" alt="채용 공고를 찾아 인사 보내기" /><br/>채용 공고를 찾아 인사 보내기</td>
<td align="center"><img src="../media/music-vip.jpg" width="230" alt="광고를 보고 음악 앱 혜택 받기" /><br/>광고를 보고 음악 앱 혜택 받기</td>
<td align="center"><img src="../media/food-order.jpg" width="230" alt="할인 조건을 맞춰 배달 주문, 결제 전에 확인" /><br/>할인 조건을 맞춰 배달 주문, 결제 전에 확인</td>
</tr>
</table>

</details>

<sub>데모에 나오는 WeChat은 메신저 앱이고, 샤오훙수(RED)는 라이프스타일 SNS입니다. Mika는 특정 앱 전용이 아니라 휴대폰에 있는 어떤 앱이나 사이트에서도 동작합니다.</sub>

## 왜 Mika인가

| | |
|---|---|
| 📱 **내 화면을 차지하지 않음** | 별도의 백그라운드 화면에서 앱을 열고, 탭하고, 입력하고, 스크롤합니다. 그동안 휴대폰은 평소처럼 쓰고, 보고 싶을 때만 작은 미리보기를 누르면 됩니다 |
| 🧩 **어떤 앱이든 OK** | 사람처럼 화면을 보고 버튼을 찾기 때문에 앱의 API도, 앱별 사전 연동도 필요 없습니다 |
| 🌐 **웹페이지에서 바로 부르기** | 내장 브라우저에서 보고 있는 페이지에 한마디 하면 그 페이지에서 바로 일합니다. 페이지를 건드리면 즉시 멈춥니다 |
| 🧠 **쓸수록 똑똑해짐** | 알려 준 취향을 기억하고, 끝낸 일은 자동으로 스킬로 정리해 다음번엔 더 빠르고 안정적으로 해냅니다 |
| 🔒 **데이터는 내 휴대폰에만** | Mika 서버는 없습니다. 내 모델 API 키를 쓰거나 ChatGPT, xAI, OpenRouter 계정으로 로그인하세요 |
| 🆓 **오픈 소스, 무료** | Apache-2.0, 코드 전부 공개 |

## 3단계로 시작하기

1. **설치**: [Releases](https://github.com/wangzan101/Mika/releases/latest)에서 APK를 내려받습니다.
2. **모델 연결**: 설정 › 모델에서 제공업체를 골라 API 키를 입력하거나, 계정으로 바로 로그인합니다([모델과 로그인](../models.en.md)).
3. **휴대폰 앱을 조작하게 하려면**: 설정의 "Set up phone control" 마법사를 따라 휴대폰에서 무선 디버깅을 한 번 페어링합니다([설정 가이드](../setup-guide.en.md)). 채팅, 웹, 파일 작업만 할 거라면 이 단계는 건너뛰어도 됩니다.

이제 말을 걸어 보세요: "내일 아침 9시 40분이랑 10시에 알람 맞춰 줘", "매일 아침 8시에 날씨 보고 비 올 때만 알려 줘".

> 💡 컴퓨터가 옆에 있나요? 이 문장을 컴퓨터의 AI 에이전트에게 보내면 대신 설치해 줍니다:<br/>
> `https://github.com/wangzan101/Mika/blob/main/docs/install-with-agent.en.md 의 단계에 따라, USB로 연결된 Android 휴대폰에 Mika를 설치해 줘.`

## 할 수 있는 일

| | |
|---|---|
| **앱 조작** | 긴 목록과 대화 기록 읽기, 탭과 입력, 앱으로 텍스트 공유. 로그인, 인증 코드, 결제는 사용자에게 넘깁니다 |
| **웹 사용** | 로그인 상태가 유지되는 PC 버전 내장 브라우저로 페이지를 읽고, 다운로드와 업로드도 합니다. 페이지는 적당한 속도로 넘기고, 차단 페이지가 나오면 사용자에게 넘깁니다 |
| **지금 보고 있는 화면** | 플로팅 캡슐을 두 번 탭하면 보고 있는 화면을 Mika에게 보냅니다: "이거 뭐라고 답하지?", "이거 기록해 둬" |
| **예약과 조건** | "내일 아침 9시에 알려 줘", "매주 금요일에 이거 해 줘". 시간이 되면 원래 대화에서 실행합니다 |
| **언제든 끼어들고, 언제든 멈추기** | 작업 중에도 계속 말해서 요구 사항을 더할 수 있고, 아직 반영되지 않은 말은 길게 눌러 취소하거나 수정할 수 있습니다. 멈추면 어디까지 했는지 알려 주고, "계속"이라고 하면 이어서 합니다 |
| **눌러서 말하기** | 입력창을 누른 채 말하면 글자가 들어가고, 고친 뒤 보낼 수 있습니다. 플로팅 캡슐은 길게 눌러 말하고 손을 떼면 바로 보냅니다. 휴대폰의 음성 인식을 쓰고, 없으면 제공자의 음성 모델을 고를 수 있습니다 |
| **파일과 계산** | 대화마다 Linux 샌드박스가 있어 Python, Node, 셸로 보내 준 파일을 처리합니다(arm64) |
| **컴퓨터에서도 사용** | 컴퓨터의 AI 도구가 CLI + Skill 또는 MCP로 Mika에게 일을 맡길 수 있습니다([컴퓨터에서 Mika 쓰기](../computer.en.md)) |

기본값은 **확인 모드**입니다. 돈이 드는 일(주문, 결제)만 먼저 물어보고 나머지는 끝까지 해냅니다. **자율 모드**로 바꿀 수도 있습니다. 자세한 내용은 [확인 모드와 자율 모드](../modes.en.md)를 보세요.

각 기능의 사용법과 세부 사항은 [기능 자세히 보기](../features.en.md)에 있습니다.

<details>
<summary>사용 지식이 준비된 앱과 사이트(목록에 없어도 그냥 쓸 수 있습니다)</summary>

전체 목록은 영어판 README의 [What it can do](../../README.md#what-it-can-do)에 있으며, 내장 지식에 맞춰 자동으로 갱신됩니다.

</details>

<details>
<summary>지원하는 모델 제공업체</summary>

내장된 제공업체 프리셋과 "Custom"으로 연결할 수 있는 API 종류는 영어판 README의 [What it can do](../../README.md#what-it-can-do)에 목록이 있으며, 코드에 맞춰 자동으로 갱신됩니다.

API 키 없이 ChatGPT(Plus / Pro), xAI / Grok, OpenRouter 계정으로 로그인할 수도 있습니다. 모델을 추가하는 방법과 서비스별 로그인 시 주의할 점은 [모델과 로그인](../models.en.md)에 정리해 두었습니다.

</details>

## 지원하는 휴대폰

| | 요구 사항 |
|---|---|
| 채팅, 웹, 파일 | Android 11 이상 |
| 휴대폰 앱 조작 | Android 12 이상. **Android 14 이상 권장**(백그라운드 화면이 자체 포커스를 가져서 메인 화면에서 타이핑하는 데 방해가 되지 않습니다) |
| Linux 샌드박스 | arm64 기기 |

내 휴대폰에서 될지 모르겠다면 설정 › 복구 및 수리 › **호환성 자가 점검**를 실행해 보세요. 1분 정도면 12개 항목을 확인하고, 결과를 한 번에 [저희에게 보낼 수 있습니다](https://github.com/wangzan101/Mika/issues/new?template=device-report.yml).

## 개인정보와 안전

- **Mika 서버는 없습니다**: 내가 한 말과 화면 내용은 직접 설정한 모델 제공업체에만 전송됩니다.
- API 키와 기억은 암호화되어 휴대폰에 저장되고, 대화와 실행 기록은 기기에만 남습니다. 업데이트 확인은 GitHub에만 접속합니다.
- 다른 회사의 앱이나 사이트를 자동으로 조작하면 이용 약관에 어긋날 수 있으니 스스로 판단하세요. 중요한 일은 확인 모드로 하고 결과를 확인하세요. 자세한 내용은 [면책 조항](../disclaimer.en.md)을 보세요.

<details>
<summary><b>자주 묻는 질문</b></summary>

**무선 디버깅이 저절로 꺼져요?** Android는 Wi-Fi를 바꾸거나 재부팅하면 무선 디버깅을 끕니다. 허용해 두면 Mika가 알아서 다시 켭니다. 그래도 연결되지 않으면 "Set up phone control"로 돌아가 다시 페어링하세요.

**무선 디버깅 메뉴가 안 보여요?** 이 항목이 아예 없는 휴대폰도 있습니다. 그럴 땐 컴퓨터에서 USB로 휴대폰 도우미를 실행할 수 있습니다. [설정 가이드](../setup-guide.en.md)를 보세요.

**읽지 못하거나 캡처되지 않는 화면이 있어요?** 결제나 비밀번호 입력 같은 화면은 스크린샷이 막혀 있어서, Mika가 직접 처리해 달라고 요청합니다.

**내 컴퓨터에서 돌리는 모델도 쓸 수 있나요?** 네. 제공업체로 "Custom"을 고르고 로컬 네트워크 주소를 입력하면 됩니다.

**앱이 한국어를 지원하나요?** 네. 앱 화면은 한국어와 영어, 아랍어, 중국어 간체, 중국어 번체, 일본어, 스페인어, 포르투갈어, 러시아어, 인도네시아어로 제공되며 시스템 언어를 따라갑니다(설정 › 언어에서도 바꿀 수 있습니다). Mika에게는 한국어로 말하면 됩니다. 내장된 앱·사이트 지식은 중국어로 쓰여 있지만 모델이 문제없이 읽습니다.

**업데이트는 어디서 받나요?** 이 저장소의 [Releases](https://github.com/wangzan101/Mika/releases)에서만 배포합니다. 앱의 Mika 정보 › 업데이트 확인에서도 바로 업데이트할 수 있습니다.

더 많은 질문과 답은 [FAQ](../faq.en.md)에 있습니다.

</details>

## 커뮤니티와 기여

- **문서**: 모든 문서와 추천 읽기 순서는 [문서 목록](../README.en.md)에 있습니다
- **커뮤니티**: [X 그룹 채팅](https://x.com/i/chat/group_join/g2116926829198246025/48B52j5svL)에 참여하세요. WeChat으로 작성자에게 연락하려면 앱의 Mika 정보 › 개발자에게 연락에 있는 QR 코드를 스캔하세요(친구 신청에 "Mika"라고 적어 주세요)
- **작성자 팔로우**: X [@wangzan101](https://x.com/wangzan101)
- **문제 신고**: [Issue 열기](https://github.com/wangzan101/Mika/issues/new/choose). 앱의 Mika 정보 › 의견 보내기에서 진단 정보를 첨부할 수 있습니다
- **기여하기**: 앱이나 사이트의 사용 지식을 보태 주세요(일반 텍스트라 코드를 몰라도 됩니다). 코드 기여도 환영합니다. [기여 가이드](../../.github/CONTRIBUTING.md)를 보세요

## Star History

<a href="https://star-history.com/#wangzan101/Mika&Date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=wangzan101/Mika&type=Date&theme=dark&v=20261110-2017" />
    <img alt="Star History Chart" src="https://api.star-history.com/svg?repos=wangzan101/Mika&type=Date&v=20261110-2017" width="600" />
  </picture>
</a>

## 기여자

Mika에 함께해 주신 모든 분께 감사드립니다:

<a href="https://github.com/wangzan101/Mika/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=wangzan101/Mika&max=100&columns=12" alt="Contributors" />
</a>

## 라이선스

[Apache-2.0](../../LICENSE) · [NOTICE](../../NOTICE) · [서드파티 구성 요소](../../licenses/THIRD_PARTY_NOTICES.md)

### 개인 기억

수집, 클라우드 동의, 백그라운드 관리와 검증에 관한 설명입니다. [Mika Personal Memory 2.0](../personal-memory-2.md).
