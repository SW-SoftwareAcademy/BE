package com.jogakbo.domain.goodsanalysis.dto.request;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.goodsanalysis.entity.AnalysisInputValues;
import com.jogakbo.domain.goodsanalysis.entity.GoodsAnalysis;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.*;

/**
 * A15·A16 본문. PATCH는 보낸 필드만 바꾸고 null은 선택값 해제라서, 필드가 왔는지와 값을 함께 다룬다.
 * 예시·조건에 없는 필드는 400으로 거부한다.
 */
public final class GoodsAnalysisForm {
    public enum Field {
        workTitle, workDescription, goodsType, contentGenres, concept, targetCountryCodes, targetAgeGroups, targetGender,
        productionCost, salePrice, minProductionQuantity, fixedCost, proposalId
    }

    private final EnumMap<Field, Object> values;
    private final Long expectedVersion;

    private GoodsAnalysisForm(EnumMap<Field, Object> values, Long expectedVersion) {
        this.values = values;
        this.expectedVersion = expectedVersion;
    }

    public static GoodsAnalysisForm create(JsonNode body) {
        return parse(body, false);
    }

    public static GoodsAnalysisForm patch(JsonNode body) {
        GoodsAnalysisForm form = parse(body, true);
        if (form.expectedVersion == null) throw new InvalidInputException("expectedVersion: 필수 입력입니다.");
        return form;
    }

    public long expectedVersion() { return expectedVersion; }

    public boolean has(Field field) { return values.containsKey(field); }

    public Long proposalId() { return (Long) values.get(Field.proposalId); }

    @SuppressWarnings("unchecked")
    public void applyTo(GoodsAnalysis a) {
        values.forEach((field, v) -> {
            switch (field) {
                case workTitle -> a.setWorkTitle((String) v);
                case workDescription -> a.setWorkDescription((String) v);
                case goodsType -> a.setGoodsType((String) v);
                case contentGenres -> a.setContentGenres((List<String>) v);
                case concept -> a.setConcept((String) v);
                case targetCountryCodes -> a.setTargetCountryCodes((List<String>) v);
                case targetAgeGroups -> a.setTargetAgeGroups((List<String>) v);
                case targetGender -> a.setTargetGender((String) v);
                case productionCost -> a.setProductionCost((Integer) v);
                case salePrice -> a.setSalePrice((Integer) v);
                case minProductionQuantity -> a.setMinProductionQuantity((Integer) v);
                case fixedCost -> a.setFixedCost((Integer) v);
                case proposalId -> a.setProposalId((Long) v);
            }
        });
    }

    private static GoodsAnalysisForm parse(JsonNode body, boolean patch) {
        if (body == null || !body.isObject()) throw new InvalidInputException("요청 본문: JSON 객체로 보내 주세요.");
        EnumMap<Field, Object> values = new EnumMap<>(Field.class);
        Long version = null;
        for (var it = body.properties().iterator(); it.hasNext(); ) {
            var e = it.next();
            String name = e.getKey();
            JsonNode v = e.getValue();
            if (patch && name.equals("expectedVersion")) {
                if (!v.canConvertToLong() || !v.isIntegralNumber() || v.asLong() < 0) {
                    throw new InvalidInputException("expectedVersion: 0 이상의 정수로 입력해 주세요.");
                }
                version = v.asLong();
                continue;
            }
            Field field = field(name);
            values.put(field, value(field, v));
        }
        return new GoodsAnalysisForm(values, version);
    }

    private static Field field(String name) {
        try {
            return Field.valueOf(name);
        } catch (IllegalArgumentException e) {
            throw new InvalidInputException(name + ": 입력할 수 없는 항목입니다.");
        }
    }

    private static Object value(Field f, JsonNode v) {
        if (v.isNull()) return null;
        String name = f.name();
        return switch (f) {
            case workTitle -> text(name, v, GoodsAnalysis.TITLE_MAX);
            case workDescription -> text(name, v, GoodsAnalysis.DESCRIPTION_MAX);
            case concept -> text(name, v, GoodsAnalysis.CONCEPT_MAX);
            case goodsType -> choice(name, v, AnalysisInputValues.GOODS_TYPES);
            case targetGender -> choice(name, v, AnalysisInputValues.GENDERS);
            case contentGenres -> list(name, v, AnalysisInputValues.CONTENT_GENRES, 1, AnalysisInputValues.GENRES_MAX);
            case targetCountryCodes -> list(name, v, AnalysisInputValues.COUNTRIES, 1, AnalysisInputValues.COUNTRIES_MAX);
            case targetAgeGroups -> list(name, v, AnalysisInputValues.AGE_GROUPS, 0, AnalysisInputValues.AGE_GROUPS.size());
            case productionCost, salePrice, minProductionQuantity -> integer(name, v, 1);
            case fixedCost -> integer(name, v, 0);
            case proposalId -> {
                if (!v.isIntegralNumber() || !v.canConvertToLong() || v.asLong() < 1) {
                    throw new InvalidInputException(name + ": 양의 정수로 입력해 주세요.");
                }
                yield v.asLong();
            }
        };
    }

    private static String text(String name, JsonNode v, int max) {
        if (!v.isTextual()) throw new InvalidInputException(name + ": 문자열로 입력해 주세요.");
        String s = v.asText();
        if (s.codePointCount(0, s.length()) > max) throw new InvalidInputException(name + ": " + max + "자 이하로 입력해 주세요.");
        return s;
    }

    private static String choice(String name, JsonNode v, List<String> allowed) {
        if (!v.isTextual() || !allowed.contains(v.asText())) {
            throw new InvalidInputException(name + ": " + String.join(", ", allowed) + " 중 하나로 입력해 주세요.");
        }
        return v.asText();
    }

    private static List<String> list(String name, JsonNode v, List<String> allowed, int min, int max) {
        if (!v.isArray()) throw new InvalidInputException(name + ": 배열로 입력해 주세요.");
        if (v.size() < min || v.size() > max) throw new InvalidInputException(name + ": " + min + "~" + max + "개로 입력해 주세요.");
        Set<String> seen = new LinkedHashSet<>();
        for (JsonNode x : v) {
            if (!x.isTextual() || !allowed.contains(x.asText())) {
                throw new InvalidInputException(name + ": " + String.join(", ", allowed) + " 중에서 골라 주세요.");
            }
            if (!seen.add(x.asText())) throw new InvalidInputException(name + ": 같은 값을 두 번 넣을 수 없습니다.");
        }
        return List.copyOf(seen);
    }

    private static Integer integer(String name, JsonNode v, int min) {
        if (!v.isIntegralNumber() || !v.canConvertToInt() || v.asInt() < min) {
            throw new InvalidInputException(name + ": " + (min == 0 ? "0 이상의" : "양의") + " 정수로 입력해 주세요.");
        }
        return v.asInt();
    }

    /** Swagger 문서용 모양. 실제 요청은 위 파서가 읽는다. */
    @Schema(name = "GoodsAnalysisInput", description = "조각비책 기획 입력. 모든 필드는 선택이며 분석 실행(A19) 때 필수 6개를 검사합니다.")
    public record Doc(
            @Schema(example = "달토끼", maxLength = 100) String workTitle,
            @Schema(example = "한국 설화 속 달토끼 캐릭터", maxLength = 500) String workDescription,
            @Schema(allowableValues = {"KEYRING", "STICKER", "POSTCARD", "ACRYLIC_STAND", "OTHER"}) String goodsType,
            @Schema(description = "1~3개, 중복 불가. ORIGINAL_CHARACTER/KPOP/DRAMA_FILM/WEBTOON_ANIMATION/GAME/TRADITIONAL/K_LIFESTYLE/OTHER",
                    example = "[\"ORIGINAL_CHARACTER\",\"TRADITIONAL\"]") List<String> contentGenres,
            @Schema(example = "귀엽고 전통적인 분위기", maxLength = 255) String concept,
            @Schema(description = "JP/US/PH 중 1~3개", example = "[\"JP\",\"US\"]") List<String> targetCountryCodes,
            @Schema(description = "AGE_10S~AGE_50S 0~5개. 비면 분석 때 추정", example = "[\"AGE_10S\",\"AGE_20S\"]") List<String> targetAgeGroups,
            @Schema(allowableValues = {"FEMALE", "MALE"}, nullable = true, description = "null은 무관") String targetGender,
            @Schema(example = "5000", minimum = "1") Integer productionCost,
            @Schema(example = "12000", minimum = "1") Integer salePrice,
            @Schema(example = "30", minimum = "1") Integer minProductionQuantity,
            @Schema(example = "150000", minimum = "0", description = "판 제작비. 없으면 손익분기를 계산하지 않습니다.") Integer fixedCost,
            @Schema(nullable = true, description = "본인에게 온 굿즈 제안 ID") Long proposalId) {}

    @Schema(name = "GoodsAnalysisPatch", description = "A15의 모든 입력 필드를 같은 규칙으로 보낼 수 있습니다. 보낸 필드만 바꾸고 null은 선택값 해제입니다.")
    public record PatchDoc(
            @Schema(example = "해태") String workTitle,
            @Schema(example = "전통 수호동물") String concept,
            @Schema(example = "[\"TRADITIONAL\"]") List<String> contentGenres,
            @Schema(example = "[\"AGE_20S\",\"AGE_30S\"]") List<String> targetAgeGroups,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "3") Long expectedVersion) {}
}
