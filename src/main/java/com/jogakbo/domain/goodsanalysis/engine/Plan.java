package com.jogakbo.domain.goodsanalysis.engine;

import java.util.List;

/**
 * 점검 규칙이 보는 기획서 값. 정답 구현(Python)의 키 형식을 그대로 쓴다.
 *
 * @param goods         화면에 보이는 굿즈 이름(예: 키링)
 * @param goodsCategory 조사 품목: accessory, apparel, 그 밖은 연결 없음
 * @param targetAges    age10s~age50s (조사 범위 밖 값은 R0로 빠진다)
 * @param targetGender  female, male, null
 * @param targetInferred 타깃을 작가가 넣지 않아 사전 확인에서 추정했는지(Java 전용, 프롬프트 표기만 바뀐다)
 */
public record Plan(String name, String description, String concept, String goods, String goodsCategory,
                   List<String> contentGenres, List<String> countries, List<String> targetAges, String targetGender,
                   List<String> motifTags, Integer salePrice, Integer unitCost, Integer moldCost, Integer minQuantity,
                   boolean targetInferred, List<String> surveyGenres) {
    public Plan(String name, String description, String concept, String goods, String goodsCategory,
            List<String> contentGenres, List<String> countries, List<String> targetAges, String targetGender,
            List<String> motifTags, Integer salePrice, Integer unitCost, Integer moldCost, Integer minQuantity, boolean targetInferred) {
        this(name,description,concept,goods,goodsCategory,contentGenres,countries,targetAges,targetGender,motifTags,salePrice,unitCost,moldCost,minQuantity,targetInferred,null);
    }

    public Plan {
        contentGenres = contentGenres == null ? List.of() : List.copyOf(contentGenres);
        countries = countries == null ? List.of() : List.copyOf(countries);
        targetAges = targetAges == null ? List.of() : List.copyOf(targetAges);
        motifTags = motifTags == null ? List.of() : List.copyOf(motifTags);
        surveyGenres = surveyGenres == null ? null : List.copyOf(surveyGenres);
        targetGender = targetGender == null || targetGender.isEmpty() ? null : targetGender;
    }

    public boolean hasPrices() {
        return salePrice != null && unitCost != null && minQuantity != null;
    }

    public Plan withTarget(List<String> ages, String gender, boolean inferred) {
        return new Plan(name, description, concept, goods, goodsCategory, contentGenres, countries, ages, gender,
                motifTags, salePrice, unitCost, moldCost, minQuantity, inferred, surveyGenres);
    }
}
