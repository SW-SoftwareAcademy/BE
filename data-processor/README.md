# data-processor

조각비책(작가 굿즈 기획 분석)이 쓰는 공공데이터를 **미리 한 번** 가공하는 Python 스크립트입니다. 서버(Spring)는 여기서 만든 JSON을 읽기만 합니다.

```
data-processor/
├─ build_all.py              세 JSON을 한 번에 만든다
├─ build_segments.py         나라·나이대·성별 지표 → segments.json
├─ build_genre_segments.py   장르 경험률·좋아하는/꺼리는 이유 → genre_segments.json
├─ build_patterns.py         문양 70종(상징사전 + 디자인문양) → pattern_subcategories.json
├─ raw/                      원본 파일 (커밋하지 않음)
├─ out/                      확인용 중간 결과 (커밋하지 않음)
└─ reference/                Java 구현과 비교하는 정답 코드(점검 규칙, 프롬프트 조립·검증)
```

결과 위치: `src/main/resources/jogakbichaek/`

## 실행

Python 3.10 이상, 표준 라이브러리만 씁니다.

1. 원본 CSV 두 개를 `raw/`에 넣습니다(아래 표).
2. 저장소 루트에서 실행합니다.

```
python -I data-processor/build_all.py
```

`segments.json`과 `genre_segments.json`의 값은 스크립트 안에 들어 있어 원본 없이도 만들어집니다. 해외한류실태조사 PDF는 글자 추출이 안 돼서 표 값을 페이지 이미지로 보고 옮겼고, 각 값에 원본 쪽 번호(인쇄 쪽, PDF 쪽 = 인쇄 쪽 + 5)를 남겼습니다. 두 스크립트는 남녀·나이대 가중평균이 전체 값과 맞는지 산술 검사를 합니다(`build_genre_segments.py`는 실행할 때, `build_segments.py`는 대조표에서).

## 원본

| 데이터 | 기관 | 받는 곳 | 형식 | 이용 조건 |
|---|---|---|---|---|
| 2026 해외한류실태조사(2025년 기준) 분석편 | 문화체육관광부·한국국제문화교류진흥원 | https://www.archivecenter.net/hallyuresearch/archive/srch/ArchiveNewSrchView.do?i_id=153488 | PDF (API 없음) | 출처 표기 |
| 전통문화 상징사전 | 국가유산진흥원 | https://www.data.go.kr/data/15143561/fileData.do | CSV 579행, CP949 | 공공누리 제1유형(출처표시) |
| 디자인문양 | 한국문화정보원(문화포털) | https://www.data.go.kr/data/15069701/fileData.do | CSV 1,800행, CP949 | 공공누리 제1유형(출처표시), 제3자 권리 포함 |

`raw/`에 둘 파일 이름은 `*상징사전*.csv`, `*디자인문양*.csv` 꼴이면 됩니다. 원본은 저장소에 올리지 않습니다(PDF 용량, 원본 보존).

결과 화면에는 위 기관명을 출처로 반드시 표시합니다. 공공누리 제1유형은 출처 표시가 이용 조건입니다.

## 가공 내용

- **segments.json**: 일본·미국·필리핀 × 지표 17개(캐릭터 경험률, 액세서리·의류 구매율과 의향, 구매 이유 8개, 낯선 브랜드 구매 의향, 전통문화 체험 의향, 한류 영향) × 집단 8개(전체, 남, 여, 10~50대), 나라별 1인당 GDP와 한국 패션·뷰티 월평균 지출.
- **genre_segments.json**: 일본·미국·필리핀 × 장르 10개 경험률 × 집단 8개, 장르 8개의 좋아하는 이유·꺼리는 이유 상위 3개(1+2순위).
- **pattern_subcategories.json**: 상징사전 578행(완전 중복 1쌍 제거)을 디자인문양과 (세분류, 유물명)으로 연결하고, 세분류 70종마다 대표 뜻과 문양 링크 최대 3개를 남깁니다.
- 두 지표 파일에는 정정 전에 옮긴 중국 값이 남아 있습니다. 대상 나라는 `targetCountries`(JP·US·PH)로만 정합니다.

## reference/

Java 구현이 같은 결과를 내는지 비교하는 정답 코드입니다. 서버에서 실행되지 않습니다.

| 파일 | 내용 |
|---|---|
| `check_rules.py` | 점검 규칙 R1~R17 |
| `build_prompt.py` | GPT에 넘길 항목 고르기, 사전 확인·본 생성 메시지와 JSON 스키마 조립, 출력 검증 |
| `run_tests.py`, `test_plans.json` | 시험 기획 26개를 규칙에 돌려 요약 |
| `prompt_fixtures/` | 검증기 시험용 가짜 GPT 출력(맞는 것·틀린 것) |

`data-processor/reference`에서 실행합니다. 데이터는 `src/main/resources/jogakbichaek/`에서 읽습니다(환경변수 `JOGAKBICHAEK_RESOURCES`로 바꿀 수 있음).

```
python -I build_prompt.py preview T21
python -I build_prompt.py validate T21 prompt_fixtures/T21_ok.json
python -I run_tests.py ../../src/main/resources/jogakbichaek/segments.json test_plans.json ../out/report.txt ../out/scoring_sheet.csv
```

## 아직 없는 것

- `embed_report.py`: 보고서 줄글 추출(OCR)·문단 나누기 → OpenAI 임베딩 → Qdrant 적재. Qdrant 컨테이너와 API 키가 준비되면 추가합니다. 추가할 때 `requirements.txt`에 의존성을 적습니다.
