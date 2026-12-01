"""Network-free report extraction and MySQL ingestion regressions."""
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
import embed_report as er
from extract_report import chunks


class FakeCursor:
    def __init__(self, rows):
        self.rows = rows
        self.inserts = []

    def execute(self, sql, params):
        if sql.startswith("insert"):
            self.inserts.append(params)

    def fetchall(self):
        return self.rows

    def close(self):
        pass


class FakeConnection:
    def __init__(self, rows=()):
        self.cursors = []
        self.rows = rows
        self.commits = 0
        self.rollbacks = 0

    def cursor(self):
        cursor = FakeCursor(self.rows)
        self.cursors.append(cursor)
        return cursor

    def commit(self):
        self.commits += 1

    def rollback(self):
        self.rollbacks += 1


class ReportPipelineTest(unittest.TestCase):
    def setUp(self):
        self.row = {"id": "paragraph-one", "approved": True,
                    "text": "한국 문화콘텐츠의 스토리와 캐릭터, 접근성 및 번역 품질을 검토해요. " * 3,
                    "countryCodes": ["GLOBAL"], "sourceTitle": "공개 보고서",
                    "sourceUrl": "https://www.archivecenter.net/report", "sourceFile": "summary.pdf",
                    "page": "42", "pdfPage": 22, "sourceSha256": "a" * 64, "corpusVersion": "v1"}

    def test_unapproved_duplicate_and_missing_provenance_are_rejected(self):
        for key, value in (("approved", False), ("sourceSha256", ""), ("countryCodes", ["ZZ"]),
                           ("sourceUrl", "https://untrusted.test/report")):
            with self.subTest(key=key), self.assertRaises(ValueError):
                er.validate_rows([dict(self.row, **{key: value})])
        with self.assertRaises(ValueError):
            er.validate_rows([self.row, self.row])

    def test_chunks_preserve_complete_sentences_and_reject_oversized_sentence(self):
        self.assertEqual(["첫 문장이에요.", "다음 문장이에요."], chunks("첫 문장이에요. 다음 문장이에요.", 10))
        with self.assertRaises(ValueError):
            chunks("문장" * 600, 900)

    def test_budget_and_existing_metadata_protect_data(self):
        conn = FakeConnection()
        with patch.object(er, "request") as call, self.assertRaises(ValueError):
            er.upload([self.row], conn, "openai", "test", er.DEFAULT_MODEL, 1536, .00000001)
        call.assert_not_called()
        previous = list(er.values(self.row, er.DEFAULT_MODEL, 1536, [1] * 1536))
        previous[8] = "b" * 64
        conn = FakeConnection([tuple(previous)])
        with patch.object(er, "request") as call, self.assertRaises(ValueError):
            er.upload([self.row], conn, "openai", "test", er.DEFAULT_MODEL, 1536, .01)
        call.assert_not_called()
        self.assertEqual(1, conn.rollbacks)

    def test_insert_and_rerun_preserve_id_and_source(self):
        response = {"data": [{"index": 0, "embedding": [1] * 1536}], "usage": {"total_tokens": 30}}
        conn = FakeConnection()
        with patch.object(er, "request", return_value=response) as call:
            result = er.upload([self.row], conn, "openai", "test", er.DEFAULT_MODEL, 1536, .01)
        self.assertEqual(1, result["inserted"])
        self.assertEqual(1, call.call_count)
        inserted = conn.cursors[0].inserts[0]
        self.assertEqual(self.row["id"], inserted[0])
        self.assertEqual(self.row["sourceSha256"], inserted[8])
        conn = FakeConnection([inserted])
        with patch.object(er, "request") as call:
            result = er.upload([self.row], conn, "openai", "test", er.DEFAULT_MODEL, 1536, .01)
        self.assertEqual(0, result["inserted"])
        call.assert_not_called()

    def test_bundled_corpus_is_reviewed_and_stable(self):
        rows = er.read_rows(er.BUNDLED)
        self.assertEqual("hallyu-2026-summary-v1", er.validate_rows(rows))
        self.assertEqual(11, len(rows))
        self.assertEqual({"GLOBAL"}, {c for row in rows for c in row["countryCodes"]})


if __name__ == "__main__":
    unittest.main(verbosity=2)
