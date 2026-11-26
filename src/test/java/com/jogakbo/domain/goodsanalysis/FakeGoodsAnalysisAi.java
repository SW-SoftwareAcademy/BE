package com.jogakbo.domain.goodsanalysis;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jogakbo.domain.goodsanalysis.ai.GoodsAnalysisAi;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 시험용 GPT. 서버가 넘긴 user 메시지(highlight_items, checks, output_languages)를 읽어 검증을 통과하는 출력을 만든다.
 * mode로 잘못된 출력·시간 초과·미설정을 흉내 낸다.
 */
public class FakeGoodsAnalysisAi implements GoodsAnalysisAi {
    public enum Mode { OK, BAD, BAD_THEN_OK, TIMEOUT, UNCONFIGURED }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern CHECKS = Pattern.compile("<checks country=\"(\\w+)\">\\n(.*?)\\n</checks>", Pattern.DOTALL);
    private static final Pattern HIGHLIGHTS = Pattern.compile("<highlight_items>\\n?(.*?)\\n?</highlight_items>", Pattern.DOTALL);
    private static final Pattern LANGS = Pattern.compile("<output_languages>(.*?)</output_languages>");

    public volatile Mode mode = Mode.OK;
    public volatile String screening = "GOODS_PLAN";
    public volatile boolean mixedInjection;
    public volatile boolean precheckFails;
    public volatile boolean invalidScope;
    public volatile String rightsMention;
    /** 값이 있으면 본 생성 호출이 이 신호를 기다린다(ANALYZING 상태를 붙잡아 두는 용도). */
    public volatile java.util.concurrent.CountDownLatch hold;
    public final List<Call> calls = new CopyOnWriteArrayList<>();

    public void reset() {
        mode = Mode.OK;
        rightsMention = null;
        screening = "GOODS_PLAN";
        mixedInjection = false;
        precheckFails = false;
        invalidScope = false;
        hold = null;
        calls.clear();
    }

    public long mainCalls() {
        return calls.stream().filter(c -> c.kind().equals("main")).count();
    }

    @Override
    public boolean configured() {
        return mode != Mode.UNCONFIGURED;
    }

    @Override
    public String model() {
        return "fake-gpt";
    }

    @Override
    public Reply complete(Call call) {
        calls.add(call);
        try {
            if (call.kind().equals("precheck")) {
                if (precheckFails) throw new Timeout("fake precheck", null);
                return reply(precheck(call.user()));
            }
            var latch = hold;
            if (latch != null && !latch.await(20, java.util.concurrent.TimeUnit.SECONDS)) throw new Timeout("fake hold", null);
            if (mode == Mode.TIMEOUT) throw new Timeout("fake timeout", null);
            boolean bad = mode == Mode.BAD || (mode == Mode.BAD_THEN_OK && !call.user().contains("이전 출력의 문제:"));
            return reply(main(call.user(), bad));
        } catch (Timeout e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Reply reply(JsonNode out) {
        return new Reply(out, null, "fake-gpt", 100, 50, 0);
    }

    private JsonNode precheck(String user) {
        ObjectNode out = JSON.createObjectNode();
        out.putObject("screening").put("relevance", "INJECTION".equals(screening) ? "OFF_TOPIC" : Set.of("OUT_OF_SCOPE","INSUFFICIENT_DETAILS").contains(screening)?"GOODS_PLAN":screening)
                .put("injection", mixedInjection || "INJECTION".equals(screening)).put("reason", "평가 판정이에요.");
        ObjectNode scope=out.putObject("scope");
        scope.put("decision", "OUT_OF_SCOPE".equals(screening)?"OUT_OF_SCOPE":"INSUFFICIENT_DETAILS".equals(screening)?"NEEDS_DETAILS":"IN_SCOPE");
        ArrayNode supports=scope.putArray("supports");
        if("IN_SCOPE".equals(scope.path("decision").asText())) supports.addObject().put("category","ORIGINAL_CHARACTER").put("quote",user.substring(user.indexOf("작품명: ")+5,user.indexOf("\n",user.indexOf("작품명: "))));
        if(invalidScope) supports.removeAll().addObject().put("category","TRADITIONAL").put("quote","원문에 없는 연결 근거");
        ObjectNode rights = out.putObject("rights");
        if (rightsMention != null && user.contains(rightsMention)) {
            rights.put("flagged", true);
            rights.putArray("mentions").addObject().put("text", rightsMention).put("kind", "PERSON");
            rights.put("notice", "실존 인물 이름이 있어요. 권리자 허락 없이 쓰면 안 되니 오리지널 요소로 바꿔 주세요.");
        } else {
            rights.put("flagged", false);
            rights.putArray("mentions");
            rights.putNull("notice");
        }
        if (user.contains("<target_given>false</target_given>")) {
            ObjectNode t = out.putObject("inferredTarget");
            t.putArray("ageGroups").add("AGE_20S");
            t.putNull("gender");
            t.put("reason", "작품 설명이 20대 취향에 가까워요.");
        } else {
            out.putNull("inferredTarget");
        }
        return out;
    }

    private JsonNode main(String user, boolean bad) throws Exception {
        ObjectNode out = JSON.createObjectNode();
        ArrayNode hl = out.putArray("highlights");
        Matcher h = HIGHLIGHTS.matcher(user);
        if (h.find()) {
            for (String line : h.group(1).split("\n")) {
                if (line.isBlank()) continue;
                JsonNode item = JSON.readTree(line);
                String text = "%".equals(item.path("unit").asText()) && item.path("value").isNumber()
                        ? item.path("country").asText() + " 근거 값은 " + item.path("value").asText() + "%예요. 이 점을 먼저 살펴요."
                        : "이 점 " + item.path("id").asText() + "을 먼저 살펴요.";
                hl.addObject().put("itemId", item.path("id").asText()).put("text", text);
            }
        }
        out.put("planning", bad ? "이 기획은 잘 팔릴 거예요." : "작품 이야기가 분명해서 굿즈로 풀기 좋아요.");
        ArrayNode advices = out.putArray("conceptAdvices");
        Matcher c = CHECKS.matcher(user);
        while (c.find()) {
            ArrayNode used = JSON.createArrayNode();
            for (String line : c.group(2).split("\n")) {
                if (!line.isBlank()) used.add(JSON.readTree(line).path("id").asText());
            }
            ObjectNode a = advices.addObject();
            a.put("countryCode", c.group(1));
            String source = user.split("작품명: ", 2)[1].split("\n", 2)[0];
            a.put("text", switch (c.group(1)) {
                case "JP" -> source + "의 포장에 참고 수치를 반영해 작은 무대 장면을 넣어요. 구매 전 제작 과정과 마감 사진을 차례로 보여 주세요.";
                case "US" -> source + " 이야기를 영어 카드로 소개해요. 참고 자료를 바탕으로 배경 설정과 소재 설명을 곁들여요.";
                default -> source + " 색상 선택지를 비교할 수 있게 구성해요. 참고 수치는 조건과 함께 안내하고 묶음 구성을 점검해요.";
            });
            a.set("usedIds", used);
        }
        out.putObject("culturalMotif").put("patternId", bad ? "P99" : "P69").put("suggestion", "보름달 테두리에 달문의 둥근 선을 써요.");
        Matcher l = LANGS.matcher(user);
        Set<String> langs = new HashSet<>(l.find() ? Arrays.asList(l.group(1).split(",\\s*")) : List.of());
        ObjectNode intro = out.putObject("introTexts");
        if (langs.contains("ja")) intro.put("ja", "月のうさぎのキーホルダーです。");
        else intro.putNull("ja");
        if (langs.contains("en")) intro.put("en", "A moon rabbit keyring from a Korean folktale.");
        else intro.putNull("en");
        return out;
    }
}
