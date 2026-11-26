"""조각비책 참조 데이터 세 개를 한 번에 만든다.

결과는 Spring이 읽는 src/main/resources/jogakbichaek/에 바로 쓴다.
  - segments.json          나라·나이대·성별 지표 (값은 build_segments.py 안에 있음)
  - genre_segments.json    장르 경험률·좋아하는/꺼리는 이유 (값은 build_genre_segments.py 안에 있음)
  - pattern_subcategories.json  문양 70종 (raw/의 원본 CSV 두 개가 필요)

usage: python -I build_all.py [--resources <dir>] [--raw <dir>]
"""
import argparse, glob, os, subprocess, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ap = argparse.ArgumentParser()
ap.add_argument("--resources", default=os.path.normpath(os.path.join(HERE, "..", "src", "main", "resources", "jogakbichaek")))
ap.add_argument("--raw", default=os.path.join(HERE, "raw"))
args = ap.parse_args()
os.makedirs(args.resources, exist_ok=True)


def run(*cmd):
    print(">", os.path.basename(cmd[1]), flush=True)
    subprocess.run([sys.executable, "-I", "-X", "utf8", *cmd[1:]], check=True)  # 한글 출력이 콘솔 인코딩에 깨지지 않게


def one(pattern):
    found = sorted(glob.glob(os.path.join(args.raw, pattern)))
    if not found:
        raise SystemExit(f"raw/에 {pattern} 파일이 없습니다. README의 받는 곳에서 내려받으세요.")
    return found[0]


run(sys.executable, os.path.join(HERE, "build_segments.py"), os.path.join(args.resources, "segments.json"))
run(sys.executable, os.path.join(HERE, "build_genre_segments.py"), os.path.join(args.resources, "genre_segments.json"))
run(sys.executable, os.path.join(HERE, "build_patterns.py"), one("*상징사전*.csv"), one("*디자인문양*.csv"),
    args.resources, os.path.join(HERE, "out"))
print("완료:", args.resources)
