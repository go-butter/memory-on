# 누구예요 (Memory_on)

경도 치매 어르신을 위한 Android 앱으로, 카메라를 사람에게 비추면 등록된 가족을 기기 안에서 알아보고 "딸 이지은"처럼 관계와 이름을 알려 줌. 그 사람과의 메모와 일정도 같이 보여 줌. 얼굴 사진과 얼굴 특징값(embedding)은 기기 밖으로 나가지 않음.


## 주요 기능

- **누구예요?**: 카메라로 찍거나 사진에서 골라 등록된 가족인지 확인함. 결과 화면에 관계와 이름, 나이, 유사도, 가장 가까운 일정, 최근 메모(긴 메모는 AI 요약)를 보이고 소리로 읽어 줌. 얼굴이 없거나 여러 명이거나 확신이 없으면 이름을 말하지 않고 안내만 함. 확신이 없을 때는 처음부터 "새로 등록하기" 버튼을 같이 보이고, 연속 3번이면 안내가 "등록되지 않은 분일 수 있어요"로 바뀜 (촬영 화면이 열려 있는 동안만 셈).
- **가족 등록**: 사진 4~10장(얼굴이 정면으로 나온 사진을 권함), 이름, 관계, 나이(선택)로 등록함. 얼굴이 하나이고 눈/코/입 5점이 다 보이는 사진만 받아들임.
- **기억 노트**: 사람마다 메모를 남김. AI가 읽는 메모와 기기 안에만 두는 비밀 메모를 나눔.
- **일정**: 달력과 일정 추가. 메모를 저장할 때 날짜/시간/사람/장소를 기기 안 규칙으로 찾아 일정으로 권함.
- **AI 비서**: 메모와 일정을 바탕으로 질문에 답함 (중계 서버 + Gemini). 음성 입력과 소리 읽기를 지원함.
- **최근 알아본 사람**: 홈에 마지막으로 알아본 사람을 보이고 전체 목록을 볼 수 있음.
- **보호자 연결**: 어르신 폰에서 QR 또는 6자리 코드로 보호자 폰을 연결함. 보호자는 어르신의 메모와 일정을 보고 고칠 수 있음.
- **큰글씨 모드**: 홈에서 켜면 어르신 화면의 글자를 1.5배로 키움 (시스템 글자 크기가 더 크면 그대로).
- **첫 실행 사용법**: 처음 한 번 사용법을 보여 주고 내 정보에서 다시 볼 수 있음. 계정 없이 시작하기도 됨 (보호자 연결만 안 됨).

## 구조

```mermaid
flowchart LR
    subgraph device["기기 안"]
        cam["CameraX / 갤러리 사진"] --> mlkit["ML Kit 얼굴 감지<br/>landmark 5점"]
        mlkit --> align["5점 정렬 112x112"]
        align --> embed["MobileFaceNet TFLite<br/>192-dim embedding"]
        embed --> match["사람별 centroid와 cosine<br/>threshold 0.69"]
        crypto["Keystore AES-GCM 암호화"] <--> people[("people.db")]
        people --> match
        memo[("memos.db")]
        sched[("schedules.db")]
    end
    subgraph outside["기기 밖"]
        relay["relay 서버<br/>Node + Express"] --> gemini["Gemini"]
        relay --> fs[("Firestore<br/>보호자 연결")]
    end
    memo -. "AI 메모만, 이름은 [호칭]으로 바꿈" .-> relay
    sched -. "일정만, 이름은 [호칭]으로 바꿈" .-> relay
```

인식 순서: 사진 → EXIF 회전 → ML Kit 얼굴 감지(얼굴 1개 + landmark 5개일 때만) → 5점 정렬 112x112 → MobileFaceNet 192-dim → L2 정규화 → 사람별 centroid와 cosine → 1등 점수가 0.69 이상이면 이름, 아니면 "다시 비춰 주세요". 모두 기기 안, main thread 밖에서 돎.

## 기능별 흐름

### 얼굴 인식 (누구예요?)

**화면 흐름**

```mermaid
flowchart TD
    home["홈: 누구인지 확인하기"] --> scan["촬영 화면<br/>조명 / 촬영하기 / 촬영 안내 / 사진에서 찾기"]
    scan --> wait["확인하고 있어요…"]
    wait -->|"얼굴 없음"| w0["다시 촬영해 주세요!<br/>얼굴이 보이지 않아요 :("]
    wait -->|"여러 명"| w2["다시 촬영해 주세요!<br/>한 명만 나오게 해 주세요 :("]
    wait -->|"등록된 분 없음"| wn["먼저 가족을 등록해 주세요<br/>[새로 등록하기]"]
    wait -->|"등록 정보를 못 읽음"| wr["등록 정보를 읽을 수 없어요<br/>[기억 노트 열기]"]
    wait -->|"모르겠음 1~2번째"| wu["다시 촬영해 주세요!<br/>누구인지 잘 모르겠어요 :(<br/>[새로 등록하기]"]
    wait -->|"모르겠음 3번째"| w3["등록되지 않은 분일 수 있어요<br/>새로 등록해 보시겠어요?<br/>[새로 등록하기]"]
    wait -->|"알아봄"| ok["딸 이지은<br/>35세 · 유사도 67%<br/>일정 카드, 메모 카드<br/>[스피커] [메모 남기기] [다시 촬영하기]"]
```

**기술 흐름**

```mermaid
flowchart TD
    src["ImageCapture → getCacheDir()/scan_*.jpg<br/>또는 PickVisualMedia Uri (복사 안 함)"] --> ex["single-thread executor"]
    ex --> up["BitmapUtils.loadUpright<br/>EXIF 회전, 1280px 이하"]
    up --> cen["PeopleRepository.loadCentroids<br/>person_faces 복호화 (KeystoreCrypto)<br/>버전 다름 / 못 풂 → 비교에서 뺌"]
    cen --> det["FaceCropper.detectAndCrop<br/>ML Kit, 얼굴 수, landmark 5개"]
    det -->|"0개 / 2개 이상"| fail["NO_FACE / MULTIPLE_FACES"]
    det -->|"비교할 사람 없음"| none["NOBODY_REGISTERED / UNREADABLE"]
    det -->|"landmark 없음"| uns["UNSURE"]
    det -->|"1개 + landmark 5개"| al["FaceAligner.warp 112x112<br/>FaceEmbedder: (x-128)/128 → 192-dim"]
    al --> fm["FaceMatcher.match<br/>L2 정규화 → centroid와 dot product<br/>bestScore >= 0.69"]
    fm -->|"MATCH"| log["recordScan → scan_log (최근 10줄)<br/>UnsureStreak.onMatch"]
    fm -->|"아래"| uns
    uns --> st["UnsureStreak.onUnsure<br/>3번째면 UNREGISTERED, 0으로"]
    log --> res["ScanResult → ScanResultActivity (Intent)"]
    st --> res
    fail --> res
    none --> res
    res --> cards["worker thread: 일정/메모 카드<br/>ScheduleRepository, MemoRepository"]
    cards -->|"메모 24자 초과"| sum["SummaryCache (fingerprint)<br/>없으면 POST /api/summary"]
```

<details>
<summary>기술 설명</summary>

- 점수는 L2 정규화한 embedding과 사람별 centroid(그 사람 사진들의 정규화한 embedding 평균을 다시 정규화한 것)의 cosine임. 1등 점수가 0.69 이상이면 그 사람, 아니면 "모르겠음"임. 1등과 2등의 차이(margin) 규칙은 없음.
- "모르겠음" 연속 횟수: landmark가 없는 경우도 "모르겠음"으로 셈. 이름을 말하면 0으로 돌아가고, 얼굴 없음/여러 명/등록 없음/못 읽음은 세지도 지우지도 않음. 3번째에 안내만 바뀌고 횟수는 0으로 돌아감. 촬영 화면이 열려 있는 동안만 셈. 3은 정한 값이고 측정하지 않음.
- 등록 정보를 못 읽는 사람(key 분실, 정렬/모델 버전이 다름)은 비교에서 빠짐. 비교할 사람이 한 명도 없을 때만 "등록 정보를 읽을 수 없어요"가 뜨고, 일부만 못 읽으면 안내 없이 그 사람만 빠짐. 자동으로 지우지 않음.
- 유사도는 cosine x 100(반올림)이고 확률이 아님. 나이는 태어난 해를 입력했을 때만 보임.
- 일정 카드: 그 사람과 이어진 가장 가까운 앞으로의 일정, 없으면 14일 안의 지난 일정.
- 메모 카드: 가장 최근 AI 메모. 24자 이하 한 줄이면 그대로 보이고, 길면 `/api/summary`로 요약을 받아(서버가 45자 이내로 쓰라고 지시) `summary_<사람 id>.txt`에 저장함. 같은 메모면 저장한 요약을 다시 씀. 요약이 실패하거나 100자를 넘거나 `[`/`]`가 들어 있으면 조용히 원래 메모를 보임. 카드는 최대 2줄. 24자/100자/14일은 정한 값이고 측정 안 함.
- 스피커 버튼은 누를 때만 읽음. 주 버튼은 "메모 남기기"임.
- 임시 사진: 촬영한 사진은 앱 cache에만 쓰고 갤러리/공유 저장소에는 쓰지 않음. 이름을 말하는 결과일 때만 결과 화면에 경로를 넘기고 화면이 닫히면 지움. 나머지 결과와 오류는 분석이 끝나면 바로 지움. 1시간 넘게 남은 파일은 촬영 화면이 열릴 때 지움. 갤러리 사진은 Uri로 읽기만 하고 복사하지 않음.
- 밝기와 얼굴 크기 검사는 없음. 시간은 test group에서 감지 + 정렬 + embedding 평균 121.8 ms, p95 180.5 ms (에뮬레이터 x86_64 CPU, 처음 5장 제외). 실제 폰에서는 측정 안 함.

</details>

### 가족 등록

**화면 흐름**

```mermaid
flowchart TD
    open["가족 등록 화면"] --> pickbtn["사진 등록하기"]
    pickbtn --> guide["이런 사진을 골라 주세요<br/>정면, 밝은 곳, 한 사람, 4장 이상"]
    guide --> pick["사진 고르기 (최대 10장)"]
    pick --> list["사진 목록: 사진마다 받아들임 / 거절 이유<br/>[사진 더 넣기] [완료]"]
    list --> form["이름, 관계 (목록 / 직접 입력 / 음성 입력)<br/>나이 (선택), AI 메모 / 비밀 메모 (선택)"]
    form --> save["저장"]
    save -->|"사진 4장 미만 / 이름 없음 / 관계 없음 / 같은 호칭"| msg["안내 문구"]
    msg --> form
    save -->|"통과"| done["등록되고 화면이 닫힘"]
```

**기술 흐름**

```mermaid
flowchart TD
    pick["PickMultipleVisualMedia (권한 없음)"] --> vm["RegisterViewModel<br/>single-thread executor"]
    vm --> load["BitmapUtils.loadUpright"]
    load --> crop["FaceCropper<br/>ML Kit + landmark 5개"]
    crop -->|"얼굴 0개 / 2개 이상 / landmark 없음 / 오류"| rej["거절 (reasonRes)"]
    crop -->|"얼굴 1개 + landmark 5개"| emb["FaceAligner 112x112<br/>FaceEmbedder 192-dim"]
    emb --> acc["받아들인 사진 (10장 넘으면 거절)"]
    acc --> chk["PersonRules<br/>4장 이상, 같은 호칭 없음"]
    chk --> enc["KeystoreCrypto AES-GCM<br/>AAD 사람 id:birth / thumb / face"]
    enc --> db[("people.db: people 1행 + person_faces 사진마다 1행<br/>한 transaction, 5pt / 모델 버전 저장")]
    chk -->|"AI/비밀 메모가 있으면"| note[("memos.db 통합 메모<br/>비밀 메모는 SecretBox 암호화")]
```

<details>
<summary>기술 설명</summary>

- 키: Android Keystore의 AES-256 키. 앱 밖으로 꺼낼 수 없고 처음 암호화할 때 만들어짐. 복호화할 때 키가 없으면 새로 만들지 않고 실패함.
- 방식: AES-GCM, 기록마다 Keystore가 만든 새 IV. AAD는 `사람 id:용도`(`birth`, `thumb`, `face:<사진 id>`)라서 다른 사람이나 다른 칸의 데이터와 바꿔 붙이면 복호화가 실패함.
- 암호화함: 얼굴 특징값(embedding), 대표 사진(정렬한 112x112 얼굴 썸네일), 태어난 해.
- 암호화 안 함: 이름, 관계(호칭). 중복 확인과 목록 표시에 필요해서임. 그래서 `people.db`를 꺼내면 이름과 관계는 읽힘.
- 복호화: embedding은 알아볼 때 백그라운드 thread에서만 풀고 기준 벡터를 만든 뒤 따로 보관하지 않음.
- 키를 잃거나 데이터가 안 풀리면 앱이 멈추지 않고 그 사람은 비교에서 빠짐. 자동으로 지우지 않음.
- 백업: `allowBackup`이지만 `file`/`database` 영역을 cloud backup, device transfer, 옛 backup 규칙에서 모두 제외함.
- 필수 입력: 이름, 관계(딸, 아들 등 목록에서 고르거나 직접/음성 입력). 나이는 선택이고 `올해 - 나이`로 태어난 해를 저장함.
- 사람 구분은 id(UUID)로만 함. 이름이 같아도 되고(안내만 보임), 같은 관계는 막음 (공백과 대소문자를 무시하고 비교).
- 사람 행과 얼굴 행은 한 transaction으로 저장하고 정렬 버전(`5pt`)과 모델 버전도 같이 저장함. 버전이 다르면 비교하지 않음.
- 원본 사진은 저장하지 않음. 최소 4장, 최대 10장은 정한 값이고 측정으로 고르지 않음. 5장을 넘는 등록의 정확도와 10장 처리 시간은 측정 안 함.

</details>

### 메모 → 일정

**화면 흐름**

```mermaid
flowchart TD
    w["메모 쓰기<br/>AI 메모 / 비밀 메모, 캘린더에 추가 스위치"] --> s["저장하기"]
    s -->|"스위치 꺼짐 / 지난 일"| p1["이대로 저장할까요?<br/>캘린더에는 추가되지 않아요"]
    s -->|"날짜나 시간을 못 찾음"| p2["메모에서 일정을 찾지 못했어요<br/>[메모만 저장] [일정 직접 추가]"]
    s -->|"앞으로의 일"| p3["메모에서 찾은 일정<br/>날짜, 시간, 사람, 장소 (빈 칸은 고르기)<br/>[이대로 저장] [고치기] [일정 없이 메모만 저장]"]
    p2 -->|"일정 직접 추가"| add["일정 추가 화면"]
    p3 -->|"고치기"| add
```

**기술 흐름**

```mermaid
flowchart TD
    a["MemoWriteActivity 저장"] --> b{"수정 모드?"}
    b -->|"예"| b1["메모만 고침, 일정은 다시 찾지 않음"]
    b -->|"아니오"| c{"캘린더에 추가 ON + AI 메모 있음?"}
    c -->|"아니오"| m
    c -->|"예"| d["executor: MemoScheduleExtractor.extract<br/>AI 메모만 읽음, AI / network 없음"]
    d --> e{"ScheduleDraft 상태"}
    e -->|"PAST"| m[("MemoRepository.insert → memos.db<br/>비밀 메모는 SecretBox 암호화")]
    e -->|"NOTHING"| m
    e -->|"FOUND"| f["ScheduleSuggestDialog"]
    f -->|"이대로 저장"| g[("memos.db + ScheduleRepository.insert<br/>schedules.db v3, person_id")]
    f -->|"고치기"| h["memos.db 저장 → AddScheduleActivity"]
```

<details>
<summary>기술 설명</summary>

- 날짜: 오늘, 내일, 모레, 글피, 내일모레, 이번 주/다음 주 X요일, 이번 주말, `M월 N일`, `N일`을 읽음. 시간: 오전/오후/아침/점심/저녁/밤 + `N시`(`반`, `N분`). 오전/오후를 모르는 시각과 정해지지 않은 날짜는 짐작하지 않고 사용자가 고르게 둠.
- 과거 말투나 "어제", "지난주" 같은 말이 있으면 지난 일로 보고 일정을 권하지 않음.
- 사람: "X랑/X하고/X와/X한테"의 X가 등록된 관계나 이름과 글자 그대로 같고 한 명만 맞을 때만 `person_id`로 이어짐. 성을 뺀 이름은 맞추지 않음. 이어지지 않으면 글 그대로이고 끝의 "이"를 뗀 모양으로 저장함.
- 일정은 `schedules.db` v3(`person_id`, `created_at`, `updated_at`, `deleted` 칸)에 저장함.
- 한국어만 읽음. 규칙의 정확도는 측정 안 함.

</details>

### AI 비서

**화면 흐름**

```mermaid
flowchart TD
    h["홈: AI비서에게 물어보기"] --> c["AI 채팅<br/>예시 질문 3개"]
    c -->|"글로 쓰기 / 마이크"| q["질문 보내기"]
    q --> w["답을 기다리는 중"]
    w -->|"답"| a["답 말풍선<br/>[스피커]로 읽기"]
    w -->|"관련 메모와 일정이 없음"| n["등록된 내용에는 없어요."]
    w -->|"주소 없음 / 시간 초과 / 오류"| e["안내 문구"]
```

**기술 흐름**

```mermaid
flowchart TD
    q["AiChatActivity 질문 (300자 이하)"] --> r["RelayChatReplier<br/>background thread"]
    r --> pick["MemoRetriever<br/>AI 메모 + 통합 메모 최대 20개<br/>일정 최대 20개 (-14일 ~ +90일)<br/>비밀 메모 칸은 읽지 않음"]
    pick --> sub["NameSubstituter<br/>등록된 이름 → [호칭], 어르신 성함 → [어르신]<br/>겹치는 조각 → [가족]"]
    sub -->|"POST /api/ask<br/>x-app-token"| chk{"서버 검증<br/>토큰, 질문 300자, 항목 20개, 날짜, 50KB"}
    chk -->|"실패"| err["401 / 400 / 413"]
    chk -->|"메모와 일정 둘 다 없음"| na["등록된 내용에는 없어요."]
    chk -->|"통과"| g1["Gemini (GEMINI_MODEL)<br/>thinkingLevel MINIMAL"]
    g1 -->|"429 / 503 / 504"| g2["같은 모델 1번 더 (1초 뒤)"]
    g1 -->|"404 / 응답 없음"| g3["예비 모델 (GEMINI_FALLBACK_MODEL)"]
    g2 -->|"또 실패"| g3
    g1 -->|"성공"| ans["답 (2문장 이내로 쓰라고 지시)"]
    g2 -->|"성공"| ans
    g3 -->|"성공"| ans
    g3 -->|"실패 / 빈 답"| e502["502"]
```

<details>
<summary>기술 설명</summary>

- 보내는 것: 질문, 메모 최대 20개(작성일, 호칭, 글 500자), 일정 최대 20개(날짜, 시간, 제목, 장소, 일정의 AI 메모). 일정의 사람 칸은 등록한 사람과 이어진 것만 보냄. 메모는 원래 글로 고른 뒤에 이름을 바꿈.
- 안 보내는 것: 얼굴 사진, embedding, 비밀 메모(메모, 통합 메모, 일정 모두), 이전 대화.
- 모델: 기본 모델과 예비 모델 이름은 서버 `.env`의 `GEMINI_MODEL`, `GEMINI_FALLBACK_MODEL`에 적음 (repo에는 값이 없음).
- 재시도와 시간: 429/503/504는 1초 뒤 같은 모델로 한 번 더, 404와 응답 없음은 바로 예비 모델, 그 밖의 오류는 바로 실패함. 요청 전체 20초, 한 번 시도 10초, 3초 미만 남으면 새로 시도하지 않음. 이 숫자는 정한 값이고 측정하지 않음.
- 질문 하나에 Gemini 호출은 보통 1번이고 최악은 모델 2개 x 2번 = 4번(20초 안에서만)임. 앱은 다시 시도하지 않음. 답을 기다리는 중 화면을 돌리면 같은 질문이 한 번 더 나감.
- 빈 답이 오면 "없다"고 답하지 않고 502로 처리함. 근거가 없으면 "등록된 내용에는 없어요."라고 답하도록 프롬프트에 적음.
- 이름 바꾸기는 낱말 경계를 안 봐서 흔한 낱말 이름이면 그 낱말도 바뀌고 조사는 고치지 않음. 등록되지 않은 사람의 이름은 못 바꿈.
- 인증은 `APP_TOKEN` 하나이고 APK 안 값은 꺼낼 수 있어서 진짜 인증이 아님. `/api/ask`에는 rate limit과 HTTPS가 없음. release 빌드는 주소가 비어 있어 AI 요청이 안 나감.

</details>

### 보호자 연결과 동기화

**화면 흐름**

```mermaid
flowchart TD
    subgraph elder["어르신 폰"]
        e1["내 정보 → 보호자 연결하기"] -->|"계정 없음"| e0["가입 안내 창"]
        e1 -->|"계정 있음"| e2["QR + 6자리 번호<br/>보호자에게 보내기 (공유)<br/>연결된 보호자 목록, 연결 끊기"]
        e3["앱을 열면 보호자의 고침이 반영됨"]
    end
    subgraph guardian["보호자 폰"]
        g0["누가 쓰시나요? → 보호자예요"] --> g1["어르신과 연결하기<br/>QR 찍기 / QR 사진 / 번호 입력"]
        g1 --> g2["연결됐어요!<br/>보호자 홈: 연결된 어르신 목록"]
        g2 --> g3["어르신 선택 → 사람, 메모, 일정 보기<br/>메모/일정 추가, 고치기, 지우기<br/>사람 이름/호칭 고치기, 지우기"]
    end
    e2 -.->|"QR 또는 번호 전달"| g1
    g3 -.-> e3
```

**기술 흐름**

```mermaid
flowchart TD
    subgraph server["relay 서버 + Firestore"]
        link["/api/link/redeem<br/>코드 확인 → links 문서 만들고 코드 지움<br/>users.linkedOnce = true"]
        copy[("elders/{uid}/people, memos, schedules<br/>+ elderName")]
        inbox[("elders/{uid}/inbox")]
    end
    subgraph elder["어르신 폰"]
        inv["GuardianInviteActivity"] -->|"POST /api/link/code"| code["6자리 코드, 24시간"]
        sync["SyncManager<br/>앱 시작, 저장/삭제 직후"] -->|"GET /api/inbox"| apply["InboxApplier<br/>폰 DB에 반영, 비밀 메모 칸은 안 건드림"]
        apply -->|"POST /api/snapshot<br/>ack + SyncPayload 전체"| copy
    end
    subgraph guardian["보호자 폰 (익명 로그인)"]
        get["GuardianLinkActivity / QrScanActivity<br/>ZXing, memoryon:link:"] -->|"시도 제한 확인"| link
        view["GuardianElderActivity 등"] -->|"GET /api/links/:id/copy"| copy
        change["고치기 요청"] -->|"POST /api/links/:id/changes"| inbox
    end
    code -.-> get
    inbox -->|"사본에도 바로 반영"| copy
    inbox -.->|"다음 동기화 때"| sync
```

<details>
<summary>기술 설명</summary>

- 어르신 계정은 아이디(영어 소문자와 숫자 4~20자, 앞뒤 공백을 지우고 소문자로 바꿈)와 비밀번호(8자 이상)임. 아이디는 `<아이디>@nuguyeyo.invalid` 모양의 가짜 주소로 바꿔 Firebase 이메일/비밀번호 로그인에 씀. 메일을 보내지 않아서 비밀번호를 잊으면 되찾을 수 없고 새 계정과 재연결이 필요함. 보호자는 익명 로그인임.
- 연결 코드는 6자리 숫자이고 24시간, 한 번만 쓸 수 있음. QR에는 `memoryon:link:` 뒤에 같은 6자리가 들어감. 보호자가 코드를 내면 바로 연결되고 어르신 폰에서 승인하는 단계는 없음.
- 시도 제한: 보호자 한 명당 10분에 5번, IP당 10분에 20번, 서버 전체에서 틀린 시도가 한 시간에 200번을 넘으면 잠시 막음. 정한 값이고 측정 안 함.
- 동기화 순서: (1) `GET /api/inbox`로 보호자 요청을 받고 (2) `InboxApplier`로 폰 DB에 반영하고 (3) `POST /api/snapshot`으로 ack와 전체 목록을 올려 서버 사본을 통째로 바꿈. 받지 않은 요청은 새 사본 위에 다시 반영됨. 인터넷이 없으면 조용히 끝나고 다음에 전체를 다시 올림.
- 어르신 폰이 기준이고 서버는 사본임. 보호자의 추가/고치기/지우기는 "요청"이라 서버 사본에 바로 반영되고 어르신 폰에는 어르신이 앱을 열어 동기화할 때 닿음. 사람은 추가할 수 없고(얼굴 사진이 폰을 안 떠남) 이름/호칭 고치기와 지우기만 됨. 호칭이 겹치면 그 요청은 건너뜀.
- 한 번도 연결된 적 없는 어르신 폰은 서버가 409로 답해서 아무것도 올리지 않음. 한 번 연결되면 보호자가 0명이 되어도 계속 올림.
- 올라가는 것: 어르신 성함, 사람의 이름/관계와 통합 메모(AI 부분), 메모의 AI 메모, 일정의 제목/장소/날짜/시간/AI 메모/사람. 안 올라가는 것: 비밀 메모(암호문 포함), 얼굴 데이터, 사진, 태어난 해, 알아본 기록.
- 연결을 끊으면 연결 기록만 지워지고 서버 사본은 남음. 어르신 계정 삭제 기능은 아직 없어서 사본을 지우는 길이 없음.
- 한도: 사람 50, 메모 300, 일정 300, snapshot 1MB, inbox 500. 정한 값이고 측정 안 함.

</details>

### 처음 시작, 사용법, 계정 없이 시작

```mermaid
flowchart TD
    start["앱 시작"] --> role{"이 폰에 저장한 역할"}
    role -->|"없음"| onb["누가 쓰시나요?"]
    onb -->|"보호자예요"| ganon["익명 로그인 → 어르신과 연결하기"]
    onb -->|"어르신이 쓸게요"| sign["가입 (아이디 + 비밀번호)<br/>또는 로그인 없이 시작하기"]
    sign --> start
    role -->|"보호자"| ghome["보호자 홈"]
    role -->|"어르신, 계정 로그인이 풀림"| login["로그인 화면"]
    role -->|"어르신"| hasName{"이 폰에 성함 있음?"}
    hasName -->|"없음"| en["성함 입력 (글 또는 음성)"]
    en --> start
    hasName -->|"있음"| tut{"사용법 봤음?"}
    tut -->|"아니오"| t["사용법 10장<br/>끝나면 봤음 저장"]
    t --> start
    tut -->|"예"| tabs["탭 화면 (홈, 캘린더, 메모, 내 정보)<br/>+ 서버 사본 동기화 요청"]
```

- "로그인 없이 시작하기"는 어르신 역할만 이 폰에 저장하고 Firebase 계정과 서버 호출을 만들지 않음. 기기 안 기능과 AI 비서는 되고 보호자 연결만 안 됨. 나중에 가입해도 기기 안 자료는 그대로임.
- 성함은 1~20자(앞뒤 공백 제거, 제어 문자 없음)이고 이 폰의 `elder_profile.xml`에 평문으로 저장함. 음성으로 말한 글은 칸에 채우기만 하고 "다음"을 눌러야 저장함.
- 사용법은 `tutorial` SharedPreferences의 "봤음" 한 칸만 저장하고, 내 정보의 "사용법 다시 보기"로 다시 볼 수 있음. 예시 이름/일정/메모는 실제 저장소와 무관함.

### 큰글씨 모드

```mermaid
flowchart LR
    pill["홈의 큰글씨 모드<br/>켜짐 / 꺼짐"] --> pref[("SharedPreferences<br/>large_text")]
    pref --> wrap{"LargeTextMode.wrap<br/>시스템 배율이 1.5보다 작음?"}
    wrap -->|"켜짐 + 예"| big["글자 배율 1.5"]
    wrap -->|"꺼짐 또는 아니오"| sys["시스템 배율 그대로"]
```

- 어르신 화면 12개(탭 화면, 촬영, 결과, 가족 등록, AI 비서, 최근 알아본 사람, 메모 보기/쓰기, 전체 요약, 일정 추가, 성함 입력, 사용법)에만 적용됨. 보호자 화면, 로그인/가입/역할 고르기, 보호자 연결하기 화면에는 적용 안 됨.
- 기기 안 설정 한 칸이고 서버로 나가지 않음.

## 기술 스택

- **앱**: Java 11, Android SDK (minSdk 24, target/compileSdk 37), CameraX, ML Kit Face Detection, LiteRT(TFLite, MobileFaceNet), SQLite, Android Keystore(AES-GCM), Firebase Authentication, ZXing(QR), TextToSpeech / SpeechRecognizer(기기 안 인식기), AndroidX ViewModel
- **중계 서버** (`relay-server/`): Node.js 20.6+, Express 5, `@google/genai`(Gemini), `firebase-admin`(Firestore)

## 빌드하기

보안 때문에 아래 파일은 repo에 없음. 직접 만들어야 함 (`.gitignore`에 들어 있음).

| 파일 | 내용 | 없으면 |
| --- | --- | --- |
| `app/google-services.json` | Firebase 프로젝트의 Android 앱 설정 | Firebase Gradle plugin이 이 파일을 읽음 (파일 없이 빌드해 보지는 않음) |
| `local.properties` | `sdk.dir`, `RELAY_URL`(중계 서버 주소), `RELAY_APP_TOKEN` | 주소가 없으면 AI 비서와 보호자 연결은 "설정되지 않았어요" 안내만 보이고, 결과 화면 메모 요약은 원래 메모를 그대로 보임 |
| `relay-server/.env` | `GEMINI_API_KEY`, `APP_TOKEN`, `GEMINI_MODEL`, `GEMINI_FALLBACK_MODEL`, `GOOGLE_APPLICATION_CREDENTIALS` 등 (`.env.example` 참고) | 모델 이름이나 `GEMINI_API_KEY`가 없으면 시작하지 않음. `APP_TOKEN`이 없으면 모든 AI 요청이 401 |
| `relay-server/service-account.json` | Firebase 서비스 계정 키 | 로그인/보호자 연결 API만 503, AI 채팅은 됨 |

### 앱

1. `JAVA_HOME`을 Android Studio의 jbr(예: `C:\Program Files\Android\Android Studio\jbr`)로 지정함.
2. `.\gradlew.bat assembleDebug` (Git Bash는 `./gradlew`), 설치는 `.\gradlew.bat installDebug`.
3. unit test: `.\gradlew.bat testDebugUnitTest`.

debug 빌드만 `local.properties`의 주소와 토큰을 넣고, 평문 HTTP는 에뮬레이터에서 PC를 가리키는 `10.0.2.2`만 허용함. API 37 에뮬레이터에서는 처음 설치한 뒤 `adb shell pm grant com.example.memory_on android.permission.ACCESS_LOCAL_NETWORK`를 한 번 실행해야 서버에 붙음. release 빌드에는 주소가 없어서 AI 기능과 보호자 연결이 꺼져 있음.

### Firebase

1. Firebase 콘솔에서 프로젝트를 만들고 Authentication에서 **이메일/비밀번호**와 **익명** 로그인을 켬 (어르신 아이디는 `<아이디>@nuguyeyo.invalid` 모양의 가짜 주소로 바꿔 씀, 메일은 보내지 않음).
2. Firestore Database를 production 모드로 만듦. 앱은 Firestore를 직접 쓰지 않고 relay만 씀. 저장소의 `firestore.rules`(클라이언트 접근 모두 거부)를 콘솔 규칙에 직접 올려야 함.
3. Android 앱(패키지 `com.example.memory_on`)을 등록하고 `google-services.json`을 `app/`에 둠.
4. 서비스 계정 키를 만들어 `relay-server/service-account.json`으로 둠.

### 중계 서버 (로컬)

1. `cd relay-server`, `npm install`.
2. `.env.example`을 `.env`로 복사하고 값을 채움.
3. `npm start` (기본 port 8080). 서버 test는 `npm test`.
4. 앱의 `local.properties`에 `RELAY_URL=http://10.0.2.2:<PORT>`와 `RELAY_APP_TOKEN`(서버 `APP_TOKEN`과 같은 값)을 적음.

### 에뮬레이터에서 음성 기능 테스트하기

- **음성 입력(STT):** 에뮬레이터 설정 → 음성 → 온디바이스 인식에서 한국어를 추가함. 시스템이 모델을 내려받으므로 network가 필요함. 추가하지 않으면 앱에 "한국어 음성 데이터가 아직 없어요" 안내가 뜸.
- **마이크:** Extended controls(⋮ 또는 ⋯) → Microphone → "Virtual microphone uses host audio input"를 켜고, Windows에서 마이크 권한을 허용함.
- **권한:** 앱에서 마이크를 처음 누르면 `RECORD_AUDIO` 권한을 허용함.
- **음성 출력(TTS):** 기본 Google TTS의 한국어 음성을 씀.
- **한글 입력:** Gboard에 한국어(두벌식)를 추가하거나, PC에서 복사해 에뮬레이터 입력창에 붙여넣음.
- 메뉴 이름은 에뮬레이터/기기 버전에 따라 다를 수 있음.

## 인식 결과와 한계

threshold 0.69는 앱과 같은 pipeline으로 AI Hub "한국인 안면 이미지"의 dev group(서로 관계없는 20-50대)에서 고른 값임 (정면 사진 5장 등록). 그 뒤 따로 떼어 둔 **test group**을 에뮬레이터에서 **한 번만** 돌렸고 미리 정한 기준을 통과함 (2026-11-29):

| 등록 사진 | 정답 이름 | 틀린 이름 | 낯선 사람에게 이름 | 모르겠음 |
| --- | --- | --- | --- | --- |
| 5장 | 77.9% | 0 / 3948 | 0 / 1985 | 22.1% |
| 4장 | 77.6% | 0 / 3948 | 0 / 1985 | 22.4% |
| 1장 | 75.2% | 0 / 3948 | 0 / 1985 | 24.8% |

- 시간: test group에서 감지 + 정렬 + embedding 평균 121.8 ms, p95 180.5 ms (에뮬레이터 x86_64 CPU, 처음 5장 제외). 실제 폰에서는 측정 안 함.
- 데이터 한계: test도 서로 관계없는 20-50대 스튜디오 사진이고 에뮬레이터임. 가족, 어르신, 실제 폰 사진은 확인 안 함.
- 닮은 가족: 웹 사진 사례 연구(14명, 168장, 통계 아님)에서 닮은 형제자매 한 쌍이 0.683으로 threshold에 가까웠음. 닮은 형제자매가 등록되지 않았으면 등록된 형제자매의 이름으로 불릴 수 있음.
- 선글라스, 모자 + 안경, 찡그린 얼굴은 대부분 모르겠음 (정답: 선글라스 dev 24.2% / test 40.0%, 모자 + 안경 dev 30.0% / test 39.2%, 찡그림 dev 35.6% / test 30.6%). 틀린 이름은 모든 조건에서 0%.
- 밝기/얼굴 크기 검사, 1등과 2등의 점수 차 규칙은 없음.
- 유사도 %는 cosine x 100이고 확률이 아님.

## 개인정보

규칙은 "network 없음"이 아니라 "얼굴 이미지와 embedding을 기기 밖으로 보내지 않음"임.

| 구분 | 내용 | 비고 |
| --- | --- | --- |
| 기기 밖으로 나가지 않음 | 얼굴 사진, 정렬한 얼굴, embedding, 얼굴 썸네일, 태어난 해 | Keystore AES-GCM으로 암호화해 `people.db`에만 있음. 원본 사진은 저장 안 함. 백업에서 제외 |
| 기기 밖으로 나가지 않음 | 비밀 메모 (메모, 통합 메모, 일정) | 얼굴 key와 다른 Keystore key로 암호화해 저장함(`enc1:` + Base64). 화면에 보일 때만 풂. key를 잃으면 못 읽고 되살릴 수 없음. AI와 서버 사본에 안 들어감 |
| 기기 밖으로 나가지 않음 | 유사도 점수, 알아본 기록(`scan_log`) | 화면에만 넘기고 서버 사본에 안 들어감 |
| AI 질문 때 나감 | 질문, AI 메모와 통합 메모 최대 20개, 일정 최대 20개 | 등록된 사람 이름은 "[호칭]", 어르신 성함은 "[어르신]"으로 바꾼 글. 사용자가 질문할 때만 나감 |
| 알아볼 때 자동으로 나감 | 그 사람의 AI 메모(가장 최근 메모가 24자를 넘을 때만, 이름은 "[호칭]") | 요약용 `/api/summary`. 같은 메모면 저장한 요약을 써서 다시 안 보냄. release는 주소가 비어 있어 안 나감 |
| Firebase Authentication | 어르신의 아이디(가짜 이메일 주소 모양)와 비밀번호, 보호자의 익명 계정 | 비밀번호는 Firebase로만 감. 메일은 보내지 않음 |
| 서버(relay)에 저장됨 | 역할, 연결 기록(uid 둘과 연결한 시각), 연결 코드와 만료 시각, 시도 횟수 | Firestore는 relay만 읽고 씀. 로컬 실행 전용이고 HTTPS가 없음 |
| 서버에 저장됨 (처음 연결 뒤) | 어르신 성함, 사람의 이름/관계와 통합 메모(AI 부분), 메모의 AI 메모, 일정(비밀 칸 제외) | 평문. 연결을 끊어도 사본이 남고, 어르신 계정 삭제 기능이 없어서 지울 길이 없음 |
| 어르신 성함 | 1~20자 | 폰 안 `elder_profile.xml`(평문, 백업 제외). 보호자와 처음 연결되기 전에는 서버로 안 나감. AI로는 "[어르신]"으로 바꿔서만 나감 |
| 어르신이 직접 내보냄 | 보호자 연결 QR 이미지와 6자리 코드 | 공유 시트로 어르신이 고른 앱에 감. 앱 cache(`share_qr/`)에만 잠깐 쓰고 갤러리에는 안 씀. 공유가 끝나면 지움 |
| 기기 안에 평문으로 있음 | 이름, 관계, AI 메모, 요약 파일, 성함 | 앱의 파일과 DB, 역할/성함 설정은 백업과 기기 이전에서 제외함 |
