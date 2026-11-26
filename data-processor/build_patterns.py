"""문양 세분류 70종(pattern_subcategories.json)을 만든다.

입력은 공공데이터포털에서 받은 원본 CSV 두 개(CP949)다.
- 전통문화 상징사전(국가유산진흥원, data.go.kr 15143561)
- 디자인문양(한국문화정보원 문화포털, data.go.kr 15069701)

정제: 값 앞뒤·중간 공백 정리, 상징 의미 "미기입"은 빈 값, 완전 중복 행(연번 237·238) 제거, 같은 문양 번호(did) 중복 제거.
결합: (세분류, 유물명)이 같으면 같은 문양으로 보고 디자인문양 링크를 붙인다.
요약: 세분류마다 대표 행 하나(뜻이 있고 링크가 있는 행 우선)와 디자인문양 링크 최대 3개.

usage: python -I build_patterns.py <상징사전.csv> <디자인문양.csv> <resources_dir> [work_dir]
  resources_dir: pattern_subcategories.json을 쓸 곳(src/main/resources/jogakbichaek)
  work_dir: 확인용 patterns_merged.csv와 _build_stats.json을 쓸 곳(기본 out/, 커밋하지 않음)
"""
import collections, csv, io, json, os, re, sys

sym_path, des_path, res_dir = sys.argv[1:4]
work_dir = sys.argv[4] if len(sys.argv) > 4 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "out")
os.makedirs(res_dir, exist_ok=True)
os.makedirs(work_dir, exist_ok=True)
norm = lambda s: re.sub(r"\s+", "", s or "").strip()
clean = lambda s: re.sub(r"\s+", " ", s or "").strip()


def read_text(path):
    raw = open(path, "rb").read()
    for enc in ("utf-8-sig", "cp949"):  # 원본은 CP949, UTF-8 사본도 받는다
        try:
            return raw.decode(enc)
        except UnicodeDecodeError:
            continue
    raise SystemExit(f"인코딩을 알 수 없음: {path}")


sym = list(csv.DictReader(io.StringIO(read_text(sym_path))))
des_rows = list(csv.reader(io.StringIO(read_text(des_path))))[1:]
did_by_key = collections.defaultdict(list)   # (세분류, 유물명) -> [(did, url)]
did_by_sub = collections.defaultdict(list)   # 세분류 -> [(did, 유물명, url)]
seen = set()
for r in des_rows:
    m = re.search(r"did=(\d+)", r[8])
    if not m:
        continue
    did = m.group(1)
    if did in seen:
        continue
    seen.add(did)
    sub, art, url = norm(r[2]), clean(r[3]), r[8].strip()
    did_by_key[(sub, norm(art))].append((did, url))
    did_by_sub[sub].append((did, art, url))

merged, dup_seen = [], set()
for s in sym:
    sub = clean(s["문양형태 세분류"]); big = clean(s["문양형태 대분류"])
    meaning = clean(s["문양의 상징적 의미"])
    if meaning in ("", "미기입"):
        meaning = None
    key = (norm(sub), norm(s["원천유물명"]), meaning)
    if key in dup_seen:
        continue  # 완전 중복 행(연번 237/238) 제거
    dup_seen.add(key)
    links = did_by_key.get((norm(sub), norm(s["원천유물명"])), [])
    merged.append({"seq": int(s["연번"]), "category": big, "subcategory": sub,
                   "artifact": clean(s["원천유물명"]), "description": clean(s["유물과 문양에 대한 설명"]),
                   "meaning": meaning, "material": clean(s["재질"]) or None,
                   "designDid": links[0][0] if links else None,
                   "designUrl": links[0][1] if links else None})

with open(os.path.join(work_dir, "patterns_merged.csv"), "w", encoding="utf-8-sig", newline="") as f:
    w = csv.DictWriter(f, fieldnames=list(merged[0].keys()))
    w.writeheader(); w.writerows(merged)

by_sub = collections.OrderedDict()
for m in sorted(merged, key=lambda x: (x["category"], x["subcategory"], x["seq"])):
    by_sub.setdefault((m["category"], m["subcategory"]), []).append(m)
subs = []
for i, ((big, sub), items) in enumerate(by_sub.items(), 1):
    valid = [x for x in items if x["meaning"]]
    rep = next((x for x in valid if x["designDid"]), valid[0] if valid else items[0])
    designs = [{"did": d, "artifact": a, "url": u} for d, a, u in did_by_sub.get(norm(sub), [])[:3]]
    subs.append({"id": f"P{i:02d}", "category": big, "subcategory": sub, "rowCount": len(items),
                 "representativeSeq": rep["seq"], "representativeArtifact": rep["artifact"],
                 "meaning": rep["meaning"], "designs": designs})
json.dump({"source": {
              "symbolDictionary": {"title": "전통문화 상징사전", "org": "국가유산진흥원", "version": "2025-06-02",
                                   "url": "https://www.data.go.kr/data/15143561/fileData.do", "license": "공공누리 제1유형(출처표시)"},
              "designPattern": {"title": "디자인문양", "org": "한국문화정보원(문화포털)", "version": "2026-09-21",
                                "url": "https://www.data.go.kr/data/15069701/fileData.do", "license": "공공누리 제1유형(출처표시), 제3자 권리 포함 저작권 표시"}},
           "subcategories": subs},
          open(os.path.join(res_dir, "pattern_subcategories.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=2)

stats = {
    "merged_rows": len(merged), "with_meaning": sum(1 for m in merged if m["meaning"]),
    "with_design_did": sum(1 for m in merged if m["designDid"]), "subcategories": len(subs),
    "subs_without_design": [s["subcategory"] for s in subs if not s["designs"]],
}
json.dump(stats, open(os.path.join(work_dir, "_build_stats.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=2)
print(f"pattern_subcategories.json: 세분류 {stats['subcategories']}개, 결합 행 {stats['merged_rows']}, 링크 있는 행 {stats['with_design_did']}")
