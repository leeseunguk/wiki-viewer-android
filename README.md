# Wiki Viewer (Android)

Gitea 저장소에 있는 옵시디언 위키를 폰에서 **읽기 전용**으로 보는 안드로이드 앱이다.
Git 클론 없이 Gitea REST API로 파일 목록과 내용을 받아 온다. 편집, 저장, push 기능은 없다.

설계와 결정 목록은 [docs/design.md](docs/design.md)에 있다.

## 기능

- 설정: 서버 주소, 저장소(`owner/repo`), 브랜치, 개인 액세스 토큰(PAT). 왼쪽 위 뒤로가기는 저장하지 않고 이전 화면으로 돌아간다.
- 파일 탐색기: 폴더 단위로 이동한다. 마크다운 파일은 굵은 글씨와 강조색으로 표시한다.
- 폴더 트리: 파일 탐색기의 **폴더 트리** 버튼이나 노트 오른쪽 위 트리 아이콘으로 연다. 폴더를 눌러 가지를 접고 펼치며, 마크다운 문서를 누르면 바로 열린다. 마지막으로 읽은 문서의 상위 폴더는 처음에 펼쳐지고 현재 문서는 강조된다.
- 노트 보기: 옵시디언 문법을 렌더링한다.
  - `![[경로|600]]`, `![[경로|600x400]]` 이미지 임베드(저장소의 `Assets/` 등에서 API로 받음)
  - `[[노트]]`, `[[노트|별칭]]`, `[[노트#제목]]` 위키링크. 탭하면 해당 노트로 이동한다.
  - YAML 프런트매터(`---` 블록)는 숨긴다.
  - 콜아웃(`> [!note] 제목`, `> [!warning]-` 등)
  - LaTeX 수식: `$...$`, `$$...$$`, `\(...\)`, `\[...\]`. 분수, 위·아래첨자, 그리스 문자, 적분과 행렬을 앱 안에서 렌더링한다. 오프라인에서도 동작하며 코드 블록과 인라인 코드는 원문을 유지한다. 긴 독립 수식은 가로로 스크롤한다.
  - 제목, 목록, 체크박스, 인용, 코드 블록, 표, 굵게, 기울임, 취소선, `==강조==`, 링크
  - 표는 머리글과 셀 테두리를 표시하고 열 정렬을 적용한다. 화면보다 넓으면 좌우로 스크롤할 수 있다.
- 검색: 파일 이름 부분 일치 검색(대소문자 무시, 한글 정규화)
- 최근 변경 문서: 파일 탐색기의 **최근 변경 문서**에서 최근 100개 커밋에 추가되거나 수정된 마크다운을 최신순으로 최대 30개 표시한다. 문서마다 마지막 변경과 날짜(UTC)를 표시하며, 삭제된 문서와 병합 커밋은 제외한다. 새로고침과 오프라인 캐시를 지원한다.
- 본문 확대: 노트 상단의 **A- / A+**로 글자 크기를 80~200%까지 10%씩 바꾸고, **초기화**로 100%로 되돌린다. 제목, 목록, 코드와 표에도 적용되며 상단 조작 버튼의 크기는 유지된다.
- 이미지 확대: 노트의 이미지를 누르면 전체 화면으로 열린다. 두 손가락 확대·축소와 드래그를 지원하며, **- / + / 초기화** 버튼으로도 1~5배 범위에서 조절할 수 있다. **X** 또는 뒤로 가기로 닫는다.
- 오프라인: 받은 파일은 앱 캐시에 저장한다. 네트워크가 없어도 마지막으로 본 노트와 이미 받은 노트를 연다.
- 새로고침: 탐색기·트리·최근 문서·노트 상단의 새로고침 버튼을 사용한다. 목록과 열린 본문, 변경된 이미지를 갱신한다. 갱신 중에도 기존 본문을 유지하고, 완료·오류·오프라인 캐시 사용 여부를 표시한다.

## 빌드

필요한 것은 다음과 같다.

- JDK 17 이상(21 권장)
- Android SDK(`platforms;android-37.0`, `platform-tools`). Android Studio를 쓰면 자동으로 설치된다.

명령줄 빌드는 다음과 같다.

```bash
cd ~/projects/wiki-viewer-android
# SDK 위치를 local.properties에 적는다(Android Studio는 자동으로 만든다)
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew testDebugUnitTest   # 파서 단위 테스트
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

Android Studio에서는 **Open**으로 이 폴더를 열면 된다. Gradle Wrapper가 포함되어 있다.
라이브러리와 플러그인 버전은 `gradle/libs.versions.toml`에 모여 있다.
확인한 조합은 AGP 9.5.3, Kotlin 2.4.21, Gradle 9.9.3, Compose BOM 2026.09.00, JDK 21이다.
Compose BOM 2026.11.01은 compileSdk 37.1을 요구해서 쓰지 않았다(이 프로젝트는 compileSdk 37).

## 실행

- 실제 기기: USB 디버깅을 켜고 `./gradlew installDebug` 또는 `adb install app/build/outputs/apk/debug/app-debug.apk`
- 에뮬레이터: Android Studio의 Device Manager에서 API 26 이상 이미지를 만들고 실행한다.

## 설정 방법

1. Gitea 웹에서 **설정 → 애플리케이션 → 액세스 토큰 생성**으로 토큰을 만든다. 권한은 저장소 읽기(`read:repository`)면 충분하다.
2. 앱을 처음 열면 설정 화면이 나온다. 기본값은 다음과 같다.
   - 서버: `https://gitea.sumj.synology.me`
   - 저장소: `lsu1080/my-wiki`
   - 브랜치: `main`
3. 토큰을 붙여 넣고 저장한 뒤 **연결 확인**을 누른다. 성공하면 파일 수가 표시된다.
4. 토큰 입력란을 비워 두고 저장하면 기존 토큰을 그대로 쓴다.

### 토큰 보관

- 토큰은 Android Keystore 기반 `EncryptedSharedPreferences`(AES-256)에만 저장한다.
- 소스 코드, 로그, 화면, 테스트 어디에도 토큰을 쓰거나 출력하지 않는다. HTTP 로깅 인터셉터도 넣지 않았다.
- 요청에는 `Authorization: token <PAT>` 헤더로만 붙는다.

## 마크다운 렌더러 선택 이유

외부 Compose Markdown 라이브러리를 쓰지 않고 **작은 자체 파서와 Compose 렌더러**를 만들었다.

- 옵시디언 전용 문법(`![[...|600]]`, `[[...|별칭]]`, `#제목`, 콜아웃, 프런트매터)을 파서 단계에서 직접 다뤄야 한다. 범용 라이브러리는 위키링크와 임베드를 확장하는 지점이 제한적이다.
- 파서(`markdown/` 패키지)는 Android에 의존하지 않는 순수 Kotlin이다. 그래서 JVM 단위 테스트로 문법을 빠르게 검증할 수 있다.
- 의존성과 버전 충돌 위험이 줄어든다. 이미지도 이미 디스크 캐시에 있으므로 이미지 라이브러리 없이 `BitmapFactory` 다운샘플링으로 그린다.

수식은 `ru.noties:jlatexmath-android:0.2.0`을 사용해 네이티브 Canvas와 인라인 텍스트로 그린다. WebView나 외부 CDN을 사용하지 않는다. 라이브러리는 수정하지 않았으며 GPL v2 및 독립 모듈 연결 예외 고지와 라이선스 원문을 APK의 `assets/licenses/jlatexmath/`에 포함한다. 원본 소스는 https://github.com/noties/jlatexmath-android 에 있다.

대신 CommonMark 전체를 지원하지는 않는다(아래 한계 참고).

## 구조

```
app/src/main/java/me/sumj/wikiviewer/
  data/      SettingsStore(암호화 저장소), GiteaApi(Retrofit), FileCache, WikiRepository
  markdown/  MarkdownModel, ObsidianParser(블록), InlineParser(인라인), LinkResolver(링크 해석)
  ui/        설정, 파일 탐색기, 노트 보기, 마크다운 렌더러, 검색, ViewModel
app/src/test/java/me/sumj/wikiviewer/markdown/   파서와 링크 해석 단위 테스트
```

## 알려진 한계

- Mermaid, Dataview 같은 플러그인 문법은 원문 그대로 보인다.
- 전체 LaTeX 문서나 임의의 사용자 패키지를 실행하지 않는다. 렌더러가 지원하지 않는 수식은 원문과 오류 표시를 남긴다.
- `![[다른노트]]` 노트 임베드는 본문을 끼워 넣지 않고 링크로 보여 준다.
- `[[노트#제목]]`은 해당 노트로 이동하지만 제목 위치로 스크롤하지는 않는다.
- 표는 고정 너비 열을 사용하고 셀 안의 인라인 수식·서식·링크를 지원한다. 자동 열 너비와 셀 병합은 지원하지 않는다.
- 최근 변경 목록은 현재 브랜치의 최근 100개 커밋 범위다. 아직 Gitea에 올라가지 않은 변경은 표시하지 않는다.
- 이미지는 메모리 사용을 제한하기 위해 디코딩 시 가로·세로 최대 2048픽셀로 줄일 수 있다. 확대해도 원본에 없는 세부 정보가 생기지는 않는다.
- 본문 전문 검색은 없다. 파일 이름 검색만 지원한다.
- 들여쓴 코드 블록(4칸 들여쓰기)과 setext 제목(`===` 밑줄) 같은 일부 CommonMark 문법은 지원하지 않는다.
- 캐시는 앱 캐시 디렉터리에 있으므로 시스템이 저장 공간이 부족할 때 지울 수 있다.
- `androidx.security:security-crypto`의 `EncryptedSharedPreferences`는 구글이 지원 중단(deprecated)을 표시했다. 요청 조건이라 사용했다.
