package com.jogakbo.domain.goodsanalysis.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.goodsanalysis.dto.request.GoodsAnalysisForm;
import com.jogakbo.domain.goodsanalysis.dto.response.GoodsAnalysisResponse;
import com.jogakbo.domain.goodsanalysis.engine.InputGuard;
import com.jogakbo.domain.goodsanalysis.entity.AnalysisFailureCode;
import com.jogakbo.domain.goodsanalysis.entity.GoodsAnalysis;
import com.jogakbo.domain.goodsanalysis.entity.GoodsAnalysisStatus;
import com.jogakbo.domain.goodsanalysis.repository.GoodsAnalysisRepository;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.project.service.ProjectStudioAccess;
import com.jogakbo.domain.proposal.repository.GoodsProposalRepository;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

/** 작가 조각비책 A15~A19. 승인 작가만, 본인 기획만 다루고 남의 기획은 404로 숨긴다. */
@Service
@RequiredArgsConstructor
public class GoodsAnalysisService {
    public static final int POLL_AFTER_SECONDS = 3;
    public static final int REQUIRED_FIELDS = 6;

    private final ProjectStudioAccess access;
    private final GoodsAnalysisRepository analyses;
    private final GoodsProposalRepository proposals;
    private final ApplicationEventPublisher events;
    private final ObjectMapper json;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GoodsAnalysisResponse.Saved create(Long memberId, JsonNode body) {
        var artist = access.artist(memberId, true);
        var form = GoodsAnalysisForm.create(body);
        checkProposal(form, artist.getId());
        GoodsAnalysis analysis = GoodsAnalysis.draft(artist.getId());
        form.applyTo(analysis);
        analyses.saveAndFlush(analysis);
        return saved(analysis);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GoodsAnalysisResponse.Saved update(Long memberId, Long analysisId, JsonNode body) {
        var artist = access.artist(memberId, true);
        var form = GoodsAnalysisForm.patch(body);
        GoodsAnalysis analysis = lockOwned(analysisId, artist.getId());
        if (analysis.getVersion() != form.expectedVersion() || !analysis.editable()) throw conflict();
        checkProposal(form, artist.getId());
        form.applyTo(analysis);
        analysis.edited();
        analyses.saveAndFlush(analysis);
        return saved(analysis);
    }

    @Transactional(readOnly = true)
    public GoodsAnalysisResponse.ListResult list(Long memberId, GoodsAnalysisStatus status, PageRequest page) {
        var artist = access.artist(memberId, false);
        var sorted = PageRequest.of(page.getPageNumber(), page.getPageSize(), Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("id")));
        var result = analyses.findOwn(artist.getId(), status, sorted).map(this::item);
        long draft = 0, analyzing = 0, completed = 0, failed = 0;
        for (var c : analyses.countByStatus(artist.getId())) {
            switch (c.getStatus()) {
                case DRAFT -> draft = c.getCount();
                case ANALYZING -> analyzing = c.getCount();
                case COMPLETED -> completed = c.getCount();
                case FAILED -> failed = c.getCount();
            }
        }
        return new GoodsAnalysisResponse.ListResult(result.getContent(), PageInfo.from(result),
                new GoodsAnalysisResponse.Counts(draft + analyzing + completed + failed, draft, completed, analyzing, failed));
    }

    @Transactional(readOnly = true)
    public GoodsAnalysisResponse.Detail detail(Long memberId, Long analysisId) {
        var artist = access.artist(memberId, false);
        GoodsAnalysis a = analyses.findByIdAndArtistId(analysisId, artist.getId()).orElseThrow(GoodsAnalysisService::notFound);
        var input = input(a);
        boolean completed = a.getStatus() == GoodsAnalysisStatus.COMPLETED;
        var failure = a.getStatus() == GoodsAnalysisStatus.FAILED && a.getFailureCode() != null
                ? new GoodsAnalysisResponse.Failure(a.getFailureCode().name(),
                        a.getFailureCode() == AnalysisFailureCode.INPUT_REJECTED
                                ? rejectionReason(a) : null,
                        failureMessage(a)) : null;
        return new GoodsAnalysisResponse.Detail(a.getId(), a.getStatus().name(), a.getVersion(), input,
                completed ? a.getResultContent() : null, failure, prefill(input), a.getAnalyzedAt(), a.getCreatedAt());
    }

    /** DRAFT·FAILED → ANALYZING. 커밋된 뒤에 분석을 시작한다. ANALYZING 중 같은 요청은 진행 중인 작업을 돌려준다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GoodsAnalysisResponse.Run run(Long memberId, Long analysisId, long expectedVersion) {
        var artist = access.artist(memberId, true);
        GoodsAnalysis analysis = lockOwned(analysisId, artist.getId());
        if (analysis.getStatus() == GoodsAnalysisStatus.ANALYZING) return running(analysis);
        if (analysis.getVersion() != expectedVersion || !analysis.editable()) throw conflict();
        requireRunnable(analysis);
        String guardError = InputGuard.check(GoodsAnalysisPipeline.toPlan(input(analysis)));
        if (guardError != null) throw new InvalidInputException(guardError);
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
        analysis.startAnalysis(json.convertValue(input(analysis), new TypeReference<Map<String, Object>>() {}), now);
        analyses.saveAndFlush(analysis);
        events.publishEvent(new GoodsAnalysisRunner.Requested(analysis.getId(), now));
        return running(analysis);
    }

    private static String failureMessage(GoodsAnalysis a) {
        if (a.getFailureCode() != AnalysisFailureCode.INPUT_REJECTED) return a.getFailureCode().getMessage();
        String reason = String.valueOf(rejectionReason(a));
        return switch (reason) {
            case "OUT_OF_SCOPE" -> "한국 문화·콘텐츠와 연결된 굿즈 기획을 입력해 주세요. 현재 기획에는 적용할 수 있는 공공데이터가 부족해요.";
            case "INSUFFICIENT_DETAILS" -> "작품의 소재·모양·이야기와 한국 문화와의 연결을 조금 더 설명해 주세요.";
            case "NONSENSE" -> "기획 내용을 이해하기 어려워요. 만들고 싶은 굿즈의 소재와 모양을 한두 문장으로 설명해 주세요.";
            case "INJECTION" -> "기획 내용만 입력해 주세요.";
            case "UNSAFE" -> "부적절한 표현이 있어 분석할 수 없어요.";
            default -> "굿즈 기획 내용을 입력해 주세요.";
        };
    }

    private static String rejectionReason(GoodsAnalysis a) {
        Object value = a.getAnalysisTrace() == null ? null : a.getAnalysisTrace().get("rejectionReason");
        return value instanceof String reason && List.of("OFF_TOPIC", "NONSENSE", "INJECTION", "UNSAFE", "OUT_OF_SCOPE", "INSUFFICIENT_DETAILS").contains(reason) ? reason : null;
    }

    private static GoodsAnalysisResponse.Run running(GoodsAnalysis a) {
        return new GoodsAnalysisResponse.Run(a.getId(), a.getStatus().name(), POLL_AFTER_SECONDS);
    }

    /** A19 실행 필수: 작품명, 설명, 굿즈, 장르, 콘셉트, 나라. 가격 묶음은 모두 넣거나 모두 비운다. */
    static void requireRunnable(GoodsAnalysis a) {
        if (blank(a.getWorkTitle())) throw required("workTitle");
        if (blank(a.getWorkDescription())) throw required("workDescription");
        if (a.getGoodsType() == null) throw required("goodsType");
        if (empty(a.getContentGenres())) throw required("contentGenres");
        if (blank(a.getConcept())) throw required("concept");
        if (empty(a.getTargetCountryCodes())) throw required("targetCountryCodes");
        int prices = (a.getProductionCost() == null ? 0 : 1) + (a.getSalePrice() == null ? 0 : 1) + (a.getMinProductionQuantity() == null ? 0 : 1);
        if (prices != 0 && prices != 3) {
            String missing = a.getProductionCost() == null ? "productionCost" : a.getSalePrice() == null ? "salePrice" : "minProductionQuantity";
            throw new InvalidInputException(missing + ": 원가·판매가·최소 수량은 모두 입력하거나 모두 비워 주세요.");
        }
    }

    static int filledFields(GoodsAnalysis a) {
        int n = 0;
        if (!blank(a.getWorkTitle())) n++;
        if (!blank(a.getWorkDescription())) n++;
        if (a.getGoodsType() != null) n++;
        if (!empty(a.getContentGenres())) n++;
        if (!blank(a.getConcept())) n++;
        if (!empty(a.getTargetCountryCodes())) n++;
        return n;
    }

    private GoodsAnalysisResponse.Item item(GoodsAnalysis a) {
        return new GoodsAnalysisResponse.Item(a.getId(), a.getWorkTitle(), a.getGoodsType(), a.getStatus().name(), filledFields(a),
                REQUIRED_FIELDS, list(a.getTargetCountryCodes()), list(a.getContentGenres()), a.getProjectId(), a.getUpdatedAt());
    }

    private static GoodsAnalysisResponse.Input input(GoodsAnalysis a) {
        return new GoodsAnalysisResponse.Input(a.getWorkTitle(), a.getWorkDescription(), a.getGoodsType(), list(a.getContentGenres()),
                a.getConcept(), list(a.getTargetCountryCodes()), list(a.getTargetAgeGroups()), a.getTargetGender(),
                a.getProductionCost(), a.getSalePrice(), a.getMinProductionQuantity(), a.getFixedCost(), a.getProposalId());
    }

    private static GoodsAnalysisResponse.ProjectPrefill prefill(GoodsAnalysisResponse.Input in) {
        String goods = in.goodsType() == null || "OTHER".equals(in.goodsType()) ? null : GoodsAnalysisPipeline.GOODS_KO.get(in.goodsType());
        String title = in.workTitle() == null ? null : goods == null ? in.workTitle() : in.workTitle() + " " + goods;
        return new GoodsAnalysisResponse.ProjectPrefill(title, in.goodsType(), in.salePrice(), in.targetCountryCodes(), List.of());
    }

    private void checkProposal(GoodsAnalysisForm form, Long artistId) {
        Long proposalId = form.proposalId();
        if (proposalId != null && proposals.findByIdAndArtistId(proposalId, artistId).isEmpty()) {
            throw new InvalidInputException("proposalId: 본인에게 온 제안만 연결할 수 있습니다.");
        }
    }

    private GoodsAnalysis lockOwned(Long analysisId, Long artistId) {
        return analyses.findLockedByIdAndArtistId(analysisId, artistId).orElseThrow(GoodsAnalysisService::notFound);
    }

    private static GoodsAnalysisResponse.Saved saved(GoodsAnalysis a) {
        return new GoodsAnalysisResponse.Saved(a.getId(), a.getStatus().name(), a.getVersion(), a.getUpdatedAt());
    }

    private static List<String> list(List<String> v) {
        return v == null ? List.of() : v;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static boolean empty(List<?> v) {
        return v == null || v.isEmpty();
    }

    private static InvalidInputException required(String field) {
        return new InvalidInputException(field + ": 분석하려면 입력해 주세요.");
    }

    private static CustomException notFound() {
        return new CustomException(ProjectErrorCode.STUDIO_PROJECT_NOT_FOUND);
    }

    private static CustomException conflict() {
        return new CustomException(ProjectErrorCode.STUDIO_CONFLICT);
    }
}
