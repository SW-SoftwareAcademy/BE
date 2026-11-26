"""Extract explicitly selected prose regions; PDFs and generated corpora stay outside Git.

usage: python extract_report.py source.pdf regions.json output.jsonl
The manifest owns page/country provenance. Extraction never guesses a country or OCRs tables.
Review every output paragraph before setting approved=true for embed_report.py.
"""
import argparse
import hashlib
import json
import re
from pathlib import Path


def chunks(text, limit=900):
    text = re.sub(r"\s+", " ", text).strip()
    sentences = re.split(r"(?<=[.!?。])\s+", text)
    result, current = [], ""
    for sentence in sentences:
        if len(sentence) > limit:
            raise ValueError("Oversized sentence: review region boundaries instead of cutting prose")
        if current and len(current) + len(sentence) + 1 > limit:
            result.append(current)
            current = ""
        current = (current + " " + sentence).strip()
    if current:
        result.append(current)
    return result


def extract(pdf, manifest):
    from pypdf import PdfReader, mult
    reader = PdfReader(pdf)
    sha = hashlib.sha256(Path(pdf).read_bytes()).hexdigest()
    rows, groups = [], {}
    for index, region in enumerate(manifest["regions"]):
        page_number = region["pdfPage"]
        if page_number < 1 or page_number > len(reader.pages):
            raise ValueError("Invalid PDF page")
        x0, y0, x1, y1 = region["rect"]
        parts = []
        def visit(text, cm, tm, font, size):
            position = mult(tm, cm)
            if x0 <= position[4] < x1 and y0 <= position[5] < y1:
                parts.append(text)
        reader.pages[page_number - 1].extract_text(visitor_text=visit)
        key = (page_number, region.get("group", str(index)))
        group = groups.setdefault(key, {"parts": [], "pages": [], "countryCodes": region["countryCodes"]})
        if group["countryCodes"] != region["countryCodes"]:
            raise ValueError("A prose group cannot mix country scopes")
        group["parts"].append("".join(parts))
        group["pages"].append(str(region["page"]))
    for (page_number, _), group in groups.items():
        text = " ".join(group["parts"])
        hangul = len(re.findall(r"[가-힣]", text))
        letters = len(re.findall(r"[^\W\d_]", text))
        if hangul < 40 or hangul / max(letters, 1) < .35:
            raise ValueError(f"Page {page_number}: no readable Korean prose; OCR/review required")
        for text in chunks(text):
            if len(text) < 80:
                continue
            row = {"sourceTitle": manifest["sourceTitle"], "sourceUrl": manifest["sourceUrl"],
                   "sourceSha256": sha, "sourceFile": Path(pdf).name, "pdfPage": page_number,
                   "page": "-".join(dict.fromkeys(group["pages"])), "countryCodes": group["countryCodes"],
                   "corpusVersion": manifest["corpusVersion"], "text": text, "approved": False}
            row["id"] = "hallyu-" + hashlib.sha256((sha + str(page_number) + row["page"] + text).encode()).hexdigest()[:24]
            rows.append(row)
    return rows


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("pdf", type=Path)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    rows = extract(args.pdf, json.loads(args.manifest.read_text(encoding="utf-8-sig")))
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with args.output.open("w", encoding="utf-8", newline="\n") as out:
        for row in rows:
            out.write(json.dumps(row, ensure_ascii=False) + "\n")
    print(f"Extracted {len(rows)} unapproved paragraphs; review before embedding")


if __name__ == "__main__":
    main()
