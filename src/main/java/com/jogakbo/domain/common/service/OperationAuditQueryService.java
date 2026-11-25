package com.jogakbo.domain.common.service;

import com.jogakbo.domain.common.dto.request.AuditLogQuery;
import com.jogakbo.domain.common.dto.response.AuditLogResponses;
import com.jogakbo.domain.common.exception.OperationErrorCode;
import com.jogakbo.domain.common.repository.OperationAuditLogRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OperationAuditQueryService {
    private final MemberAccess access;
    private final OperationAuditLogRepository logs;

    public PageResponse<AuditLogResponses.Item> list(Long adminId, AuditLogQuery input) {
        access.findAdmin(adminId);
        return PageResponse.from(logs.search(input.category(), input.keyword(), input.from(), input.until(), input.page())
                .map(AuditLogResponses.Item::from));
    }

    public AuditLogResponses.Detail detail(Long adminId, long id) {
        access.findAdmin(adminId);
        return AuditLogResponses.Detail.from(logs.findById(id).orElseThrow(() -> new CustomException(OperationErrorCode.NOT_FOUND)));
    }
}
