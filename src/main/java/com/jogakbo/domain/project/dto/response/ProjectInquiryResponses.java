package com.jogakbo.domain.project.dto.response;

import com.jogakbo.domain.translation.dto.TranslationView;
import com.jogakbo.domain.project.entity.ProjectInquiry;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.global.common.PageInfo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class ProjectInquiryResponses {
    private ProjectInquiryResponses() {}
    public static final String CATEGORY = "PROJECT";

    public record Created(Long inquiryId, String category, String title, Long projectId,
                          ProjectInquiry.Status status, LocalDateTime createdAt) {}
    public record Page(List<Item> content, PageInfo pageInfo, Map<String, Long> counts) {}
    public record ArtistPage(List<ArtistItem> content, PageInfo pageInfo, Map<String, Long> counts) {}
    public record Item(Long inquiryId, String title, String category, ProjectInquiry.Status status, LocalDateTime createdAt,
                       LocalDateTime answeredAt, Project project) {}
    @TranslationView(type="INQUIRY",id="inquiryId",fields={"content=preview"},previewLength=160)
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
    public record ArtistItem(Long inquiryId, String title, String category, ProjectInquiry.Status status,
                             LocalDateTime createdAt, LocalDateTime answeredAt, String memberNickname,
                             String memberType, Long memberId,
                             String projectTitle, Long projectId, boolean secret,
                             @io.swagger.v3.oas.annotations.media.Schema(description = "질문 본문 미리보기. Unicode 공백을 합친 최대160자. 번역은 translation.fields.content에 같은 길이로 제공") String preview) {}
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
    public record Project(Long projectId, String title) {}
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
    public record ProjectDetail(Long projectId, String title, ProjectStatus status) {}
    public record Answer(String content, String answeredBy, LocalDateTime answeredAt) {}
    @TranslationView(type="INQUIRY",id="inquiryId",fields={"content","answerContent=answer.content"})
    public record Detail(Long inquiryId, String category, String title, String content, boolean secret, ProjectInquiry.Status status,
                         LocalDateTime createdAt, Answer answer, ProjectDetail project) {}
    @TranslationView(type="INQUIRY",id="inquiryId",fields={"content","answerContent=answer.content"})
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
    public record ArtistDetail(Long inquiryId, String category, String title, String content, boolean secret, ProjectInquiry.Status status,
                               LocalDateTime createdAt, Answer answer, long version, Member member, Long projectId,
                               String projectTitle) {}
    public record Member(Long memberId, String nickname, String memberType) {}
    public record Delivery(String inApp) {}
    public record Answered(Long inquiryId, ProjectInquiry.Status status, LocalDateTime answeredAt,
                           Delivery delivery, long version) {}
}
