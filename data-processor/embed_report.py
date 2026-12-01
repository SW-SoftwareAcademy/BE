"""Dry-run-first ingestion of the reviewed 11 report paragraphs into MySQL."""
import argparse
import json
import math
import os
from pathlib import Path
import re
import urllib.error
import urllib.parse
import urllib.request

DEFAULT_MODEL = "text-embedding-3-small"
DEFAULT_DIMENSIONS = 1536
BUNDLED = Path(__file__).resolve().parents[1] / "src/main/resources/jogakbichaek/report_corpus.jsonl"
COLUMNS = ("id", "text_body", "country_codes_json", "source_title", "source_url", "source_file",
           "page_label", "pdf_page", "source_sha256", "corpus_version", "embedding_model",
           "dimensions", "approved", "vector_json")


def validate_rows(rows):
    ids = set()
    version = None
    for row in rows:
        if row.get("approved") is not True or not re.fullmatch(r"[A-Za-z0-9_-]{1,100}", row.get("id", "")) or row["id"] in ids:
            raise ValueError("Unreviewed or duplicate paragraph")
        ids.add(row["id"])
        if not 80 <= len(row.get("text", "")) <= 1200 or not re.search(r"[가-힣]", row["text"]):
            raise ValueError("Invalid paragraph text")
        codes = row.get("countryCodes")
        if not isinstance(codes, list) or not codes or not set(codes) <= {"GLOBAL", "JP", "US", "PH"}:
            raise ValueError("Invalid country scope")
        url = urllib.parse.urlsplit(row.get("sourceUrl", ""))
        if url.scheme != "https" or url.hostname != "www.archivecenter.net" or url.username or url.password:
            raise ValueError("Invalid source URL")
        if not row.get("sourceTitle") or not row.get("sourceFile") or not re.fullmatch(r"[0-9]{1,4}(-[0-9]{1,4})?", str(row.get("page", ""))) or not isinstance(row.get("pdfPage"), int) or row["pdfPage"] < 1:
            raise ValueError("Invalid provenance")
        if not re.fullmatch(r"[a-f0-9]{64}", row.get("sourceSha256", "")):
            raise ValueError("Invalid source checksum")
        if not re.fullmatch(r"[A-Za-z0-9_-]{1,100}", row.get("corpusVersion", "")):
            raise ValueError("Invalid corpus version")
        version = version or row["corpusVersion"]
        if row["corpusVersion"] != version:
            raise ValueError("Mixed corpus versions")
    if not ids:
        raise ValueError("Empty corpus")
    return version


def read_rows(path):
    return [json.loads(line) for line in path.read_text(encoding="utf-8-sig").splitlines() if line.strip()]


def checked_vector(values, dimensions):
    if not isinstance(values, list) or len(values) != dimensions or any(
            isinstance(n, bool) or not isinstance(n, (int, float)) or not math.isfinite(n) for n in values) or not any(values):
        raise ValueError("Invalid embedding vector")
    return values


def request(base, body, key):
    data = json.dumps(body, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(base.rstrip("/") + "/embeddings", method="POST", data=data,
                                 headers={"Content-Type": "application/json", "Authorization": "Bearer " + key})
    try:
        with urllib.request.urlopen(req, timeout=15) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        raise RuntimeError(f"Embedding provider HTTP {error.code}; response omitted") from None
    except (OSError, ValueError):
        raise RuntimeError("Embedding provider connection/response error; details omitted") from None


def values(row, model, dimensions, vector=None):
    return (row["id"], row["text"], json.dumps(row["countryCodes"], ensure_ascii=False, separators=(",", ":")),
            row["sourceTitle"], row["sourceUrl"], row["sourceFile"], row["page"], row["pdfPage"],
            row["sourceSha256"], row["corpusVersion"], model, dimensions, 1,
            None if vector is None else json.dumps(vector, separators=(",", ":")))


def upload(rows, connection, openai_base, openai_key, model, dimensions, budget):
    version = validate_rows(rows)
    if model != DEFAULT_MODEL or dimensions != DEFAULT_DIMENSIONS or budget is None or not 0 < budget <= .04:
        raise ValueError("Unsupported model/dimensions/budget (maximum $0.04)")
    cursor = connection.cursor()
    try:
        cursor.execute("select " + ", ".join(COLUMNS) + " from report_paragraphs where id in ("
                       + ",".join(["%s"] * len(rows)) + ")", [row["id"] for row in rows])
        existing = {record[0]: record for record in cursor.fetchall()}
        for row in rows:
            if row["id"] in existing:
                record = existing[row["id"]]
                if tuple(record[:13]) != values(row, model, dimensions)[:13]:
                    raise ValueError("Existing paragraph differs; no overwrite allowed")
                checked_vector(json.loads(record[13]), dimensions)
        missing = [row for row in rows if row["id"] not in existing]
        reserve = sum(len(row["text"].encode("utf-8")) + 100 for row in missing) * .02 / 1_000_000
        if reserve > budget:
            raise ValueError("Embedding budget exceeded")
        vectors = {}
        tokens = 0
        for start in range(0, len(missing), 16):
            batch = missing[start:start + 16]
            response = request(openai_base, {"model": model, "input": [r["text"] for r in batch],
                        "dimensions": dimensions, "encoding_format": "float"}, openai_key)
            data = response.get("data", [])
            if len(data) != len(batch) or sorted(item.get("index", -1) for item in data) != list(range(len(batch))):
                raise ValueError("Embedding count/index mismatch")
            tokens += response.get("usage", {}).get("total_tokens", 0)
            for item in data:
                vectors[batch[item["index"]]["id"]] = checked_vector(item["embedding"], dimensions)
        sql = "insert into report_paragraphs (" + ", ".join(COLUMNS) + ") values (" + ",".join(["%s"] * len(COLUMNS)) + ")"
        for row in missing:
            cursor.execute(sql, values(row, model, dimensions, vectors[row["id"]]))
        connection.commit()
        return {"paragraphs": len(rows), "inserted": len(missing), "alreadyPresent": len(existing),
                "model": model, "dimensions": dimensions, "corpusVersion": version,
                "inputTokens": tokens, "estimatedUsd": round(tokens * .02 / 1_000_000, 8), "reservedUsd": reserve}
    except Exception:
        connection.rollback()
        raise
    finally:
        cursor.close()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("corpus", type=Path)
    parser.add_argument("--apply", action="store_true")
    parser.add_argument("--dimensions", type=int, default=int(os.environ.get("OPENAI_EMBEDDING_DIMENSIONS", "1536")))
    parser.add_argument("--budget-usd", type=float)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    rows = read_rows(args.corpus)
    version = validate_rows(rows)
    result = {"paragraphs": len(rows), "corpusVersion": version, "apply": args.apply}
    if args.apply:
        if rows != read_rows(BUNDLED) or len(rows) != 11:
            parser.error("Only the bundled reviewed 11 paragraphs may be applied")
        key = os.environ.get("OPENAI_API_KEY", "")
        if not key:
            parser.error("OPENAI_API_KEY required")
        try:
            import mysql.connector
        except ImportError:
            parser.error("Install data-processor/requirements.txt for MySQL ingestion")
        connection = mysql.connector.connect(host=os.environ.get("DB_HOST", "127.0.0.1"),
                    port=int(os.environ.get("DB_PORT", "3306")), database=os.environ.get("DB_NAME", "jogakbo"),
                    user=os.environ.get("DB_USERNAME", ""), password=os.environ.get("DB_PASSWORD", ""))
        try:
            result = upload(rows, connection, os.environ.get("OPENAI_BASE_URL", "https://api.openai.com/v1"),
                            key, os.environ.get("OPENAI_EMBEDDING_MODEL", DEFAULT_MODEL),
                            args.dimensions, args.budget_usd)
        finally:
            connection.close()
    if args.output:
        args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(result, ensure_ascii=False))


if __name__ == "__main__":
    main()
