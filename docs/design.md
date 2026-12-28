# Wiki Viewer (Android) 설계

Gitea 저장소에 있는 옵시디언 위키를 폰에서 **읽기 전용**으로 보는 앱이다.
Git 클론 없이 Gitea REST API만 사용한다. 위키 편집과 서버 저장·push 기능은 없다. 이미지 원본을 휴대폰에 저장하는 기능은 제공한다.

## 1. 범위

| 포함 | 제외 |
|---|---|
| 설정(서버, owner/repo, 브랜치, PAT) | 편집, 커밋, push |
| 폴더 트리 탐색, 마크다운 강조 | 본문 전문 검색(선택 항목, 1차 제외) |
| 노트 렌더링, 이미지 임베드, 위키링크 이동 | 그래프 뷰, 백링크 |
| 파일 이름 검색 | 수식(LaTeX) 렌더링, Dataview 등 플러그인 문법 |
| 오프라인에서 마지막으로 본 노트 열기 | 백그라운드 전체 동기화 |

## 2. 기술 결정 (확정)

| # | 결정 | 이유 |
|---|---|---|
| D1 | Kotlin + Jetpack Compose(Material 3), minSdk 26, compileSdk/targetSdk 37 | 요청 조건. 37은 설치 가능한 최신 안정 플랫폼(android-37.0)이다 |
| D2 | AGP 9.5.x 내장 Kotlin, Gradle Wrapper 포함 | Android Studio에서 바로 열 수 있다 |
| D3 | 네트워크는 Retrofit + OkHttp, JSON은 kotlinx.serialization | Retrofit은 `@Streaming` 응답으로 큰 파일을 디스크에 바로 흘려 쓸 수 있다. kotlinx.serialization은 리플렉션이 없다 |
| D4 | 마크다운 렌더러는 **자체 구현**(파서와 Compose 렌더러) | 옵시디언 문법(`![[...|600]]`, `[[...]]`, 콜아웃)을 파서 단계에서 정확히 다뤄야 하고, 단위 테스트를 순수 Kotlin(JVM)으로 돌리려면 파서가 Android에 의존하지 않아야 한다. 외부 Compose Markdown 라이브러리는 위키링크와 임베드를 확장하기 어렵고 버전 호환 위험이 있다 |
| D5 | 이미지 표시는 Coil 3.6.2가 로컬 캐시 파일만 디코딩한다. GIF는 API 28+ `AnimatedImageDecoder`, 그 이하는 `GifDecoder`, SVG는 `SvgDecoder`. Coil 디스크 캐시와 네트워크 fetcher는 쓰지 않고, 메모리 캐시 키에 저장소 식별·절대 경로·리비전·길이·수정 시각을 넣는다. 저장은 `CreateDocument`로 원본 바이트를 복사한다 | 캐시 파일 경로는 내용이 바뀌어도 같다. 경로만 키로 쓰면 이전 디코드가 남고, 다른 저장소의 같은 상대 경로가 섞일 수 있다. GIF/SVG를 다시 인코딩하면 애니메이션과 벡터가 깨진다 |
| D6 | PAT는 `EncryptedSharedPreferences`(Android Keystore의 AES256 MasterKey)에 저장 | 요청 조건. 토큰은 로그, 예외 메시지, UI에 절대 출력하지 않는다. 설정 화면 입력란은 마스킹하고 "저장됨" 여부만 보여 준다 |
| D7 | 인증은 OkHttp Interceptor로 `Authorization: token <PAT>` 헤더를 붙인다. HTTP 로깅 인터셉터는 넣지 않는다 | 헤더 유출을 막는다 |
| D8 | 화면 이동은 navigation-compose 사용, 경로 인자는 URL 인코딩 | 한글 경로가 깨지지 않는다 |
| D9 | 캐시는 `context.cacheDir/wiki/` 아래 둔다. 트리는 JSON 파일 1개, 파일 본문은 저장소 경로를 그대로 따라 저장하고 blob SHA를 사이드카(`.sha`)로 기록 | 오프라인에서 마지막으로 본 노트를 열 수 있다. 트리의 SHA와 캐시의 SHA가 같으면 다시 받지 않는다 |

## 3. API 사용

기준 URL은 `{server}/api/v1/repos/{owner}/{repo}`이다.

1. 트리: `GET /git/trees/{branch}?recursive=true&page=N&per_page=1000`
   응답의 `truncated`가 `true`면 `page`를 올려 계속 받는다. 저장소 파일은 약 618개라 보통 1~2쪽이다.
   항목 `{path, type: blob|tree, size, sha}`만 쓴다.
2. 텍스트(.md): `GET /contents/{path}?ref={branch}`. JSON의 `content`(base64)를 디코딩해 UTF-8로 읽는다.
3. 이미지 등 바이너리: `GET /raw/{path}?ref={branch}`를 `@Streaming`으로 받아 디스크에 바로 쓴다.
   base64 JSON 전체를 메모리에 올리지 않기 위해서다. raw 응답이 실패(404/405)하면 contents API로 폴백한다.
4. 경로 세그먼트는 각각 URL 인코딩한다(한글, 공백, `#` 대응). `/`는 구분자로 남긴다.
5. 오류 매핑: 401/403은 "토큰을 확인하세요", 404는 "파일이 없습니다", 네트워크 오류는 캐시 폴백.

## 4. 데이터 흐름

```
SettingsStore(Encrypted prefs) ─┐
                                ├─> GiteaApi(Retrofit) ─> WikiRepository ─> ViewModel ─> Compose UI
FileCache(cacheDir/wiki) <──────┘           (트리, 노트, 이미지, 캐시 폴백)
```

- `WikiRepository.loadTree(forceRefresh)`: 네트워크 성공 시 캐시 갱신, 실패 시 캐시된 트리 반환(오프라인 표시).
- `WikiRepository.loadNote(path)`: 트리 SHA와 캐시 SHA가 같으면 캐시를 쓰고, 아니면 받는다. 네트워크 실패 시 캐시.
- `WikiRepository.imageFile(path)`: 위와 같되 결과가 `File`이다.
- 마지막으로 본 노트 경로는 일반 SharedPreferences에 저장한다(비밀 정보 아님). 앱 시작 시 "마지막 노트 열기" 버튼을 둔다.

## 5. 옵시디언 문법 처리 (`ObsidianParser`, 순수 Kotlin)

처리 순서는 다음과 같다.

1. **프런트매터**: 파일이 `---` 줄로 시작하고 뒤에 `---` 또는 `...` 줄이 있으면 그 블록을 제거한다. 본문 중간의 `---`(수평선)는 건드리지 않는다. 닫는 줄이 없으면 프런트매터로 보지 않는다. BOM과 CRLF도 허용한다.
2. **블록 파싱**: 제목(`#`~`######`), 문단, 순서/비순서 목록, 체크박스(`- [ ]`, 읽기 전용 표시), 펜스 코드(``` ``` ```, `~~~`), 인용, **콜아웃**(`> [!type] 제목`, `> [!type]-` 접힘 표기 허용), 수평선, 표(고정폭 텍스트로 표시), 단독 줄 이미지 임베드.
3. **인라인 파싱**: `![[target|600]]`, `![[target]]`, `[[target]]`, `[[target|별칭]]`, `[[target#제목]]`, `[[target#^block]]`, `![alt](url)`, `[text](url)`, `**굵게**`, `*기울임*`, `` `코드` ``, `~~취소~~`, `==강조==`. 코드 스팬 안의 `[[...]]`은 링크로 바꾸지 않는다.
4. 임베드 크기 표기: `|600`은 폭, `|600x400`은 폭x높이. 숫자가 아니면 별칭(alt)으로 본다.
5. 마크다운 파일 임베드(`![[다른노트]]`)는 본문을 끼워 넣지 않고 링크 카드로 표시한다(한계).

결과는 `List<Block>`(sealed class)이며 각 인라인은 `List<Inline>`이다.

## 6. 링크 해석 (`LinkResolver`, 순수 Kotlin)

옵시디언의 "가장 짧은 경로" 규칙을 따른다.

1. `#` 뒤(제목, 블록 참조)는 떼어 낸다.
2. 대상에 확장자가 없으면 `.md`를 붙인다.
3. 대상이 저장소 루트 기준 전체 경로와 정확히 같으면 그 파일.
4. 현재 노트 폴더 기준 상대 경로가 있으면 그 파일.
5. 아니면 파일 이름(경로 끝부분)이 같은 파일들을 찾는다. 대소문자는 무시한다. 여러 개면 현재 노트와 공통 경로가 가장 긴 것, 그다음 경로가 가장 짧은 것. 이미지는 `Assets/`가 포함된 경로를 우선한다.
6. 못 찾으면 "없는 노트"로 표시하고 탭해도 이동하지 않는다(스낵바 안내).
7. 유니코드 정규화(NFC)를 적용해 비교한다. macOS에서 커밋된 한글 파일명(NFD)도 맞춘다.

## 7. 화면

1. **설정**: 서버 주소(기본 `https://gitea.sumj.synology.me`), 저장소 `owner/repo`(기본 `lsu1080/my-wiki`), 브랜치(기본 `main`), PAT(마스킹, 비워 두면 기존 값 유지). "연결 확인" 버튼은 트리 1쪽을 요청해 결과(성공, 파일 수, HTTP 코드)만 보여 준다. 캐시 비우기 버튼.
2. **파일 탐색기**: 폴더 단위 목록(폴더 먼저, 이름순). 마크다운은 굵게, 강조색과 문서 아이콘으로 표시하고, 다른 파일은 흐리게 표시한다. 상단에 경로 표시, 새로고침, 검색, 설정 버튼. 오프라인이면 배너.
3. **노트 보기**: 제목은 파일 이름. 렌더링한 본문, 이미지(로딩 중 자리 표시, 실패 시 다시 시도). GIF는 화면에 보일 때만 재생하고, 확대·직접 열기 화면에서는 일시정지할 수 있다. 이미지가 가리거나 앱이 배경으로 가면 재생을 멈춘다. 위키링크를 탭하면 노트 또는 이미지 화면으로 이동하고, 뒤로 가기는 스택으로 돌아간다. 외부 링크는 브라우저로 연다. 이미지 화면의 저장은 시스템 저장 창으로 원본 파일을 복사하며 위키에는 쓰지 않는다.
4. **검색**: 파일 이름 부분 일치(대소문자 무시, NFC). 마크다운 결과를 먼저 보여 준다. 최대 200건.

## 8. 메모리와 대용량 파일

- 트리는 메타데이터 618개 정도라 메모리에 두어도 된다. 파일 본문은 열 때만 받는다.
- 이미지는 스트리밍으로 디스크에 쓰고, Coil이 로컬 파일을 최대 2048픽셀로 디코딩한다. 네트워크 이미지 요청은 추가하지 않는다.
- 마크다운이 1MB를 넘으면 앞부분 1MB만 렌더링하고 안내 문구를 보인다(한계).
- 노트 목록은 `LazyColumn`, 본문 블록도 `LazyColumn`으로 그린다.

## 9. 파일 구성 (각 200~400줄 안팎)

```
app/src/main/java/me/sumj/wikiviewer/
  MainActivity.kt, WikiApp.kt (내비게이션)
  data/  SettingsStore.kt, GiteaApi.kt, ApiModels.kt, FileCache.kt, WikiRepository.kt
  markdown/  MarkdownModel.kt, ObsidianParser.kt, InlineParser.kt, LinkResolver.kt
  ui/  SettingsScreen.kt, BrowserScreen.kt, NoteScreen.kt, ImageScreen.kt, MarkdownView.kt, SearchScreen.kt, WikiViewModel.kt
app/src/test/.../markdown/  ObsidianParserTest.kt, InlineParserTest.kt, LinkResolverTest.kt
```

## 10. 검증 계획

- 단위 테스트(JVM): 프런트매터(있음, 없음, 닫힘 없음, CRLF, 본문 수평선), 임베드(`|600`, `|600x400`, 별칭, 공백과 한글 경로), 위키링크(별칭, `#제목`, 코드 스팬 안 무시), 콜아웃, 링크 해석(정확 경로, 상대 경로, 이름 중복 시 우선순위, NFD 한글, Assets 우선).
- `./gradlew testDebugUnitTest assembleDebug`.
- 에뮬레이터: 이 WSL 환경에는 `/dev/kvm`이 없어 x86_64 에뮬레이터 실행이 사실상 불가능하다. 실행하지 못하면 그 사실을 그대로 보고한다.
- 실제 Gitea 접속은 토큰 없이 확인할 수 있는 것(무인증 403)만 실행 결과로 보고하고, 토큰이 필요한 흐름은 추측하지 않는다.

## 11. 알려진 한계

- 수식, Mermaid, Dataview, 임베드 노트 본문 끼워 넣기, 제목 앵커로 스크롤은 지원하지 않는다.
- 표는 고정폭 텍스트로만 보여 준다.
- `EncryptedSharedPreferences`(androidx.security-crypto)는 구글이 지원 중단(deprecated)을 표시했지만 요청 조건이라 사용한다. 대체 수단은 Keystore 직접 사용이다.
