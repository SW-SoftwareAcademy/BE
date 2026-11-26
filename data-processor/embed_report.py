"""Embed reviewed public report paragraphs and upsert an isolated, versioned Qdrant collection.

No deletion/overwrite of another corpus or incompatible model/dimensions. Reruns use deterministic UUIDs.
Network calls are opt-in via --apply; dry run is the default. Keys come only from environment variables.
"""
import argparse
import hashlib
import json
import math
import os
from pathlib import Path
import re
import urllib.error
import urllib.parse
import urllib.request
import uuid

DEFAULT_MODEL = "text-embedding-3-small"
DEFAULT_DIMENSIONS = 1536


def validate_rows(rows):
    ids = set()
    version = None
    for row in rows:
        if not row.get("approved") is True:
            raise ValueError("Unreviewed paragraph; approve only after source comparison")
        if not re.fullmatch(r"[A-Za-z0-9_-]{1,100}", row.get("id", "")) or row["id"] in ids:
            raise ValueError("Invalid/duplicate paragraph id")
        ids.add(row["id"])
        if not 80 <= len(row.get("text", "")) <= 1200 or not re.search(r"[가-힣]", row["text"]):
            raise ValueError("Invalid paragraph text")
        if not row.get("countryCodes") or not set(row["countryCodes"]) <= {"GLOBAL", "JP", "US", "PH"}:
            raise ValueError("Invalid country scope")
        url = urllib.parse.urlsplit(row.get("sourceUrl", ""))
        if url.scheme != "https" or url.hostname != "www.archivecenter.net" or url.username or url.password:
            raise ValueError("Invalid public source URL")
        if not row.get("sourceTitle") or not str(row.get("page", "")).strip() or not isinstance(row.get("pdfPage"), int) or row["pdfPage"] < 1:
            raise ValueError("Missing source/page provenance")
        if not re.fullmatch(r"[a-f0-9]{64}", row.get("sourceSha256", "")):
            raise ValueError("Missing source checksum")
        if not re.fullmatch(r"[A-Za-z0-9_-]{1,100}", row.get("corpusVersion", "")):
            raise ValueError("Invalid corpus version")
        version = version or row["corpusVersion"]
        if row["corpusVersion"] != version:
            raise ValueError("Mixed corpus versions")
    if not ids:
        raise ValueError("Empty corpus")
    return version


def request(base, path, method="GET", body=None, key="", bearer=False, missing_ok=False):
    data = None if body is None else json.dumps(body, ensure_ascii=False).encode("utf-8")
    headers = {"Content-Type": "application/json"}
    if key:
        headers["Authorization" if bearer else "api-key"] = "Bearer " + key if bearer else key
    req = urllib.request.Request(base.rstrip("/") + path, method=method, data=data, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=15) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        if missing_ok and error.code == 404:
            return None
        raise RuntimeError(f"Provider HTTP {error.code}; response body omitted") from None
    except (OSError, ValueError):
        raise RuntimeError("Provider connection/response error; details omitted") from None


def upload(rows, base, collection, key, openai_base, openai_key, model, dimensions, budget):
    version = validate_rows(rows)
    # Token count is bounded by UTF-8 bytes; ignore discounts and reserve all requests before sending.
    reserve = sum(len(row["text"].encode("utf-8")) + 100 for row in rows) * .02 / 1_000_000
    if model != DEFAULT_MODEL or not 0 < reserve <= budget <= .04:
        raise ValueError("Unsupported pricing or embedding budget exceeded (maximum $0.04)")
    prefix = "/collections/" + collection
    existing = request(base, prefix, key=key, missing_ok=True)
    if existing is not None:
        vectors = existing["result"]["config"]["params"]["vectors"]
        if vectors.get("size") != dimensions or vectors.get("distance") != "Cosine":
            raise ValueError("Existing collection has incompatible vector settings")
        expected = {row["id"]: row for row in rows}
        offset = None
        while True:
            query = {"limit": 128, "with_payload": True, "with_vector": False}
            if offset is not None:
                query["offset"] = offset
            existing_points = request(base, prefix + "/points/scroll", "POST", query, key)["result"]
            for point in existing_points["points"]:
                previous = point["payload"]
                replacement = expected.get(previous.get("id"))
                if (replacement is None or previous.get("embeddingModel") != model
                        or any(previous.get(k) != replacement[k] for k in
                               ("corpusVersion", "text", "countryCodes", "sourceSha256", "page", "pdfPage", "approved"))):
                    raise ValueError("Existing collection belongs to a different model/corpus; use a new collection/version")
            offset = existing_points.get("next_page_offset")
            if offset is None:
                break
    else:
        request(base, prefix, "PUT", {"vectors": {"size": dimensions, "distance": "Cosine"}}, key)
    for field in ("countryCodes", "embeddingModel", "corpusVersion"):
        request(base, prefix + "/index?wait=true", "PUT", {"field_name": field, "field_schema": "keyword"}, key)
    request(base, prefix + "/index?wait=true", "PUT", {"field_name": "approved", "field_schema": "bool"}, key)
    tokens = 0
    for start in range(0, len(rows), 16):
        batch = rows[start:start+16]
        response = request(openai_base, "/embeddings", "POST", {"model": model, "input": [row["text"] for row in batch], "dimensions": dimensions, "encoding_format": "float"}, openai_key, True)
        tokens += response.get("usage", {}).get("total_tokens", 0)
        data = response.get("data", [])
        if len(data) != len(batch) or sorted(item.get("index", -1) for item in data) != list(range(len(batch))):
            raise ValueError("Embedding count/index mismatch")
        points = []
        for item in sorted(data, key=lambda x: x["index"]):
            vector = item["embedding"]
            if len(vector) != dimensions or any(not isinstance(n, (int, float)) or not math.isfinite(n) for n in vector):
                raise ValueError("Invalid embedding vector")
            row = dict(batch[item["index"]], embeddingModel=model)
            points.append({"id": str(uuid.uuid5(uuid.NAMESPACE_URL, version + ":" + row["id"])), "vector": vector, "payload": row})
        request(base, prefix + "/points?wait=true", "PUT", {"points": points}, key)
    count = request(base, prefix + "/points/count", "POST", {"exact": True}, key)["result"]["count"]
    return {"paragraphs": len(rows), "storedPoints": count, "model": model, "dimensions": dimensions, "corpusVersion": version,
            "inputTokens": tokens, "estimatedUsd": round(tokens * .02 / 1_000_000, 8), "reservedUsd": reserve}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("corpus", type=Path)
    parser.add_argument("--apply", action="store_true")
    parser.add_argument("--collection", default=os.environ.get("GOODS_ANALYSIS_REPORT_COLLECTION", "jogakbichaek_reports_v1"))
    parser.add_argument("--dimensions", type=int, default=int(os.environ.get("OPENAI_EMBEDDING_DIMENSIONS", "1536")))
    parser.add_argument("--budget-usd", type=float, default=.01)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9_-]{1,80}", args.collection) or not 1 <= args.dimensions <= 1536:
        parser.error("Invalid collection/dimensions")
    rows = [json.loads(line) for line in args.corpus.read_text(encoding="utf-8-sig").splitlines() if line.strip()]
    version = validate_rows(rows)
    result = {"paragraphs": len(rows), "corpusVersion": version, "apply": args.apply}
    if args.apply:
        key = os.environ.get("OPENAI_API_KEY", "")
        if not key:
            parser.error("OPENAI_API_KEY required")
        result = upload(rows, os.environ.get("QDRANT_URL", "http://127.0.0.1:6333"), args.collection,
                        os.environ.get("QDRANT_API_KEY", ""), os.environ.get("OPENAI_BASE_URL", "https://api.openai.com/v1"),
                        key, os.environ.get("OPENAI_EMBEDDING_MODEL", DEFAULT_MODEL), args.dimensions, args.budget_usd)
    if args.output:
        args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(result, ensure_ascii=False))


if __name__ == "__main__":
    main()
