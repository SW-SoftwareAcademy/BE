package com.jogakbo.domain.goodsanalysis.entity;

import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 조각비책 기획 입력과 분석 결과(A15~A19). 결과는 분석 시점 값을 JSON 한 칸에 통째로 저장해
 * 공공데이터 JSON이 바뀌어도 지난 결과가 그대로 보이게 한다.
 */
@Getter
@Entity
@Table(name = "goods_analyses", indexes = {
        @Index(name = "idx_goods_analyses_artist_updated", columnList = "artist_id,updated_at,id"),
        @Index(name = "idx_goods_analyses_artist_status", columnList = "artist_id,status,updated_at,id"),
        @Index(name = "idx_goods_analyses_status_started", columnList = "status,analysis_started_at")
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GoodsAnalysis extends BaseTimeEntity {
    public static final int TITLE_MAX = 100;
    public static final int DESCRIPTION_MAX = 500;
    public static final int CONCEPT_MAX = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "artist_id", nullable = false, updatable = false)
    private Long artistId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private GoodsAnalysisStatus status;

    @Version
    private long version;

    @Column(length = TITLE_MAX)
    private String workTitle;
    @Column(length = DESCRIPTION_MAX)
    private String workDescription;
    @Column(length = 20)
    private String goodsType;
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> contentGenres;
    @Column(length = CONCEPT_MAX)
    private String concept;
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> targetCountryCodes;
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> targetAgeGroups;
    @Column(length = 10)
    private String targetGender;
    private Integer productionCost;
    private Integer salePrice;
    private Integer minProductionQuantity;
    private Integer fixedCost;
    private Long proposalId;
    /** 이 분석으로 등록한 공동제작. 등록 연결은 아직 범위 밖이라 비어 있다. */
    private Long projectId;

    /** 분석 실행 때의 입력 스냅샷(A18 input과 같은 모양). */
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> inputSnapshot;
    /** A18 result. COMPLETED에만 있다. */
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> resultContent;
    /** GPT에 넘긴 점검 항목 전체와 재시도 횟수 같은 실행 기록. 응답에는 내보내지 않는다. */
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> analysisTrace;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 30)
    private AnalysisFailureCode failureCode;
    @Column(length = 100)
    private String modelName;
    @Column(length = 30)
    private String promptVersion;
    @Column(length = 64)
    private String dataVersion;
    private LocalDateTime analysisStartedAt;
    private LocalDateTime analyzedAt;

    public static GoodsAnalysis draft(Long artistId) {
        GoodsAnalysis analysis = new GoodsAnalysis();
        analysis.artistId = artistId;
        analysis.status = GoodsAnalysisStatus.DRAFT;
        return analysis;
    }

    public boolean editable() {
        return status == GoodsAnalysisStatus.DRAFT || status == GoodsAnalysisStatus.FAILED;
    }

    /** FAILED에서 입력을 고치면 DRAFT로 돌리고 실패 정보를 지운다(A16). */
    public void edited() {
        if (status == GoodsAnalysisStatus.FAILED) {
            status = GoodsAnalysisStatus.DRAFT;
            failureCode = null;
        }
    }

    public void setWorkTitle(String value) { workTitle = value; }
    public void setWorkDescription(String value) { workDescription = value; }
    public void setGoodsType(String value) { goodsType = value; }
    public void setContentGenres(List<String> value) { contentGenres = value; }
    public void setConcept(String value) { concept = value; }
    public void setTargetCountryCodes(List<String> value) { targetCountryCodes = value; }
    public void setTargetAgeGroups(List<String> value) { targetAgeGroups = value; }
    public void setTargetGender(String value) { targetGender = value; }
    public void setProductionCost(Integer value) { productionCost = value; }
    public void setSalePrice(Integer value) { salePrice = value; }
    public void setMinProductionQuantity(Integer value) { minProductionQuantity = value; }
    public void setFixedCost(Integer value) { fixedCost = value; }
    public void setProposalId(Long value) { proposalId = value; }

    public void startAnalysis(Map<String, Object> snapshot, LocalDateTime now) {
        status = GoodsAnalysisStatus.ANALYZING;
        inputSnapshot = snapshot;
        resultContent = null;
        analysisTrace = null;
        failureCode = null;
        analyzedAt = null;
        analysisStartedAt = now;
    }

    public void complete(Map<String, Object> result, Map<String, Object> trace, String model, String prompt, String data,
                         LocalDateTime now) {
        status = GoodsAnalysisStatus.COMPLETED;
        resultContent = result;
        analysisTrace = trace;
        modelName = model;
        promptVersion = prompt;
        dataVersion = data;
        analyzedAt = now;
    }

    public void fail(AnalysisFailureCode code, Map<String, Object> trace, String model, String prompt, String data) {
        status = GoodsAnalysisStatus.FAILED;
        failureCode = code;
        resultContent = null;
        analysisTrace = trace;
        modelName = model;
        promptVersion = prompt;
        dataVersion = data;
    }
}
