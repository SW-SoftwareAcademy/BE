package com.jogakbo.domain.participation.dto.request;

import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.global.common.PageQuery;
import com.jogakbo.global.exception.InvalidInputException;
import org.springframework.data.domain.PageRequest;

import java.util.Set;

public record TicketListRequest(boolean active, Set<ParticipationStatus> statuses, PageRequest page) {
    public static TicketListRequest parse(String tab, String status, String page, String size) {
        Set<ParticipationStatus> tabStatuses = switch (tab) {
            case "ACTIVE" -> ParticipationStatus.ACTIVE;
            case "PAST" -> ParticipationStatus.PAST;
            default -> throw new InvalidInputException("tab: ACTIVE 또는 PAST를 입력해 주세요.");
        };
        Set<ParticipationStatus> filter = tabStatuses;
        if (status != null) {
            if ("PAST".equals(tab) && "CANCELLED_OR_FAILED".equals(status)) {
                filter = ParticipationStatus.CANCELLED_OR_FAILED;
            } else if ("PAST".equals(tab) && "RECEIVED".equals(status)) {
                filter = Set.of(ParticipationStatus.RECEIVED);
            } else if ("ACTIVE".equals(tab) && tabStatuses.stream().anyMatch(value -> value.name().equals(status))) {
                filter = Set.of(ParticipationStatus.valueOf(status));
            } else {
                throw new InvalidInputException("status: 선택한 탭에서 조회할 수 없는 상태입니다.");
            }
        }
        return new TicketListRequest("ACTIVE".equals(tab), filter, PageQuery.parse(page, size));
    }

    public Set<ParticipationStatus> tabStatuses() {
        return active ? ParticipationStatus.ACTIVE : ParticipationStatus.PAST;
    }
}
