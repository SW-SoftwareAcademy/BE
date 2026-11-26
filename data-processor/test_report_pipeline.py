"""Network-free regressions for report extraction and embedding ingestion."""
import copy
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import patch
sys.path.insert(0,str(Path(__file__).resolve().parent))
import embed_report as er
from extract_report import chunks


class ReportPipelineTest(unittest.TestCase):
    def setUp(self):
        self.row={"id":"paragraph-one","approved":True,"text":"한국 문화콘텐츠의 스토리와 캐릭터, 접근성 및 번역 품질을 검토해요. "*3,
                  "countryCodes":["GLOBAL"],"sourceTitle":"공개 보고서","sourceUrl":"https://www.archivecenter.net/report",
                  "page":"42","pdfPage":22,"sourceSha256":"a"*64,"corpusVersion":"v1"}

    def test_unapproved_duplicate_and_missing_provenance_are_rejected(self):
        for key,value in (("approved",False),("sourceSha256",""),("countryCodes",["ZZ"]),("sourceUrl","https://untrusted.test/report")):
            with self.subTest(key=key),self.assertRaises(ValueError):er.validate_rows([dict(self.row,**{key:value})])
        with self.assertRaises(ValueError):er.validate_rows([self.row,self.row])

    def test_chunks_preserve_complete_sentences_and_reject_oversized_sentence(self):
        self.assertEqual(["첫 문장이에요.","다음 문장이에요."],chunks("첫 문장이에요. 다음 문장이에요.",10))
        with self.assertRaises(ValueError):chunks("문장"*600,900)

    def test_budget_and_incompatible_collection_fail_before_embeddings(self):
        with patch.object(er,"request") as call,self.assertRaises(ValueError):
            er.upload([self.row],"local","reports","","openai","test",er.DEFAULT_MODEL,3,.00000001)
        call.assert_not_called()
        with patch.object(er,"request",return_value={"result":{"config":{"params":{"vectors":{"size":4,"distance":"Cosine"}}}}}) as call,self.assertRaises(ValueError):
            er.upload([self.row],"local","reports","","openai","test",er.DEFAULT_MODEL,3,.01)
        self.assertEqual(1,call.call_count)

    def test_reruns_upsert_same_ids_and_preserve_source_metadata(self):
        upserts=[]
        def request(base,path,method="GET",body=None,*args,**kwargs):
            if base=="openai":return {"data":[{"index":0,"embedding":[.1,.2,.3]}],"usage":{"total_tokens":30}}
            if path.endswith("/points/scroll"):return {"result":{"points":[]}}
            if path.endswith("/points/count"):return {"result":{"count":1}}
            if "/points?" in path:upserts.append(body);return {}
            if method=="GET":return {"result":{"config":{"params":{"vectors":{"size":3,"distance":"Cosine"}}}}}
            return {}
        with patch.object(er,"request",side_effect=request):
            for _ in range(2):er.upload([self.row],"local","reports","","openai","test",er.DEFAULT_MODEL,3,.01)
        self.assertEqual(upserts[0]["points"][0]["id"],upserts[1]["points"][0]["id"])
        self.assertEqual("a"*64,upserts[0]["points"][0]["payload"]["sourceSha256"])

    def test_bundled_corpus_is_reviewed_and_has_stable_country_and_page_scope(self):
        path=Path(__file__).resolve().parents[1]/"src/main/resources/jogakbichaek/report_corpus.jsonl"
        rows=[json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]
        self.assertEqual("hallyu-2026-summary-v1",er.validate_rows(rows))
        self.assertEqual(11,len(rows))
        self.assertEqual({"GLOBAL"},{c for row in rows for c in row["countryCodes"]})


if __name__=="__main__":unittest.main(verbosity=2)
