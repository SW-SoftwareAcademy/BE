package com.jogakbo.domain.support.dto;

import com.jogakbo.domain.support.entity.SupportInquiry;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.global.common.PageInfo;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class SupportInquiryResponses {
    private SupportInquiryResponses() {}
    public record Created(Long inquiryId, SupportInquiry.Category category, String title, Long projectId,
                          SupportInquiry.Status status, LocalDateTime createdAt) {}
    public record AdminPage(List<AdminItem> content, PageInfo pageInfo, Map<String,Long> counts) {}
    public record Page(List<Item> content, PageInfo pageInfo, Map<String,Long> counts) {}
    public record AdminItem(Long inquiryId, String title, SupportInquiry.Category category, SupportInquiry.Status status,
                            LocalDateTime createdAt, LocalDateTime answeredAt, String memberNickname, String memberType,
                            String projectTitle, Long projectId, Long memberId) {}
    public record Item(Long inquiryId, String title, SupportInquiry.Category category, SupportInquiry.Status status,
                       LocalDateTime createdAt, LocalDateTime answeredAt, Project project) {}
    public record Project(Long projectId, String title) {}
    public record ProjectDetail(Long projectId, String title, ProjectStatus status) {}
    public record Answer(String content, String answeredBy, LocalDateTime answeredAt) {}
    public record Detail(Long inquiryId, SupportInquiry.Category category, String title, String content,
                         SupportInquiry.Status status, LocalDateTime createdAt, Answer answer, ProjectDetail project) {}
    public record AdminDetail(Long inquiryId, SupportInquiry.Category category, String title, String content,
                              SupportInquiry.Status status, LocalDateTime createdAt, Answer answer, long version,
                              Member member, Long projectId, Context context, ReplyTemplate replyTemplate, String projectTitle) {}
    public record Member(Long memberId, String nickname, String memberType) {}
    public record Context(ProjectStatus projectStatus, String countryCode, String shipmentStatus, LocalDateTime lastAdminNotificationAt) {}
    public record ReplyTemplate(String type, String content) {}
    public record Delivery(String inApp, String email) {}
    public record Answered(Long inquiryId, SupportInquiry.Status status, LocalDateTime answeredAt, Delivery delivery, long version) {}
}
