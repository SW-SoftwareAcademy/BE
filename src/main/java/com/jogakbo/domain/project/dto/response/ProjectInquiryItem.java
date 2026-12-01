package com.jogakbo.domain.project.dto.response;

import com.jogakbo.domain.translation.dto.TranslationView;

import com.jogakbo.domain.project.entity.ProjectInquiry;

import java.time.LocalDateTime;

@TranslationView(type="INQUIRY",id="inquiryId",fields={"content","answerContent=answer.content"})
public record ProjectInquiryItem(
        Long inquiryId,
        ProjectInquiry.Status status,
        boolean secret,
        boolean mine,
        String content,
        String writerNickname,
        LocalDateTime createdAt,
        Answer answer
) {
    public static ProjectInquiryItem from(ProjectInquiry inquiry, Long memberId, Long artistMemberId, String artistName) {
        boolean mine = inquiry.getWriter().getId().equals(memberId);
        boolean canRead = mine || artistMemberId != null && artistMemberId.equals(memberId) || !inquiry.isSecret();
        Answer answer = canRead && inquiry.getStatus() == ProjectInquiry.Status.ANSWERED && inquiry.getAnswerContent() != null
                ? new Answer(artistName, inquiry.getAnswerContent(), inquiry.getAnsweredAt()) : null;
        return new ProjectInquiryItem(inquiry.getId(), inquiry.getStatus(), inquiry.isSecret(), mine,
                canRead ? inquiry.getContent() : null, canRead ? inquiry.getWriter().getNickname() : null, inquiry.getCreatedAt(), answer);
    }

    public record Answer(String artistName, String content, LocalDateTime answeredAt) {}
}
