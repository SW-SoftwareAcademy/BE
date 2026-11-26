package com.jogakbo.domain.report.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.domain.report.dto.response.ReportResponses;
import com.jogakbo.domain.report.entity.*;
import com.jogakbo.domain.report.repository.*;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportQueryService {
    private final MemberAccess members;
    private final ReportTargetAccess access;
    private final ReportTargetRepository targets;
    private final ReportRepository reports;
    private final ReportResolutionRepository resolutions;
    private final ProjectRepository projects;
    private final com.jogakbo.domain.member.repository.MemberRepository memberRepository;

    public ReportResponses.Search search(Long adminId, ReportTargetType type, String keyword, Report.Status status, Pageable pageable) {
        return searchTypes(adminId,type==null?null:List.of(type),keyword,status,pageable);
    }

    public ReportResponses.Search searchTypes(Long adminId, List<ReportTargetType> types, String keyword, Report.Status status, Pageable pageable) {
        members.findAdmin(adminId);
        if (keyword.length() > 100) throw new InvalidInputException("keyword: 최대 100자입니다.");
        String term = keyword.strip().toLowerCase(Locale.ROOT);
        var page = targets.search(status, types==null||types.isEmpty(), types==null||types.isEmpty()?List.of(ReportTargetType.values()):types, term, pageable);
        var content = page.stream().map(group -> {
            var target = group.getTarget();
            var view = access.read(target.getTargetType(), target.getTargetId());
            var reasons = reports.findByTargetIdAndStatusOrderByCreatedAtAscIdAsc(target.getId(), status)
                    .stream().map(Report::getReason).distinct().toList();
            return new ReportResponses.Item(target.getTargetType(), target.getTargetId(), view.title(), group.getTotal(),
                    group.getOldest(), reasons, view.artist().getId(), view.artist().getArtistName(), view.thumbnail());
        }).toList();
        var counts = new EnumMap<ReportTargetType, Long>(ReportTargetType.class);
        targets.counts(status, null, term).forEach(row -> counts.put(row.getType(), row.getTotal()));
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        return new ReportResponses.Search(content, PageInfo.from(page), new ReportResponses.Counts(total,
                counts.getOrDefault(ReportTargetType.PROJECT, 0L), counts.getOrDefault(ReportTargetType.ARTIST, 0L),
                counts.getOrDefault(ReportTargetType.POST, 0L), counts.getOrDefault(ReportTargetType.REVIEW, 0L)));
    }

    private String actorName(Long id) { return memberRepository.findById(id).map(com.jogakbo.domain.member.entity.Member::getNickname).orElse(null); }

    public ReportResponses.Detail detail(Long adminId, ReportTargetType type, Long id) {
        members.findAdmin(adminId);
        var target = targets.findByTargetTypeAndTargetId(type, id).orElseThrow(ReportTargetAccess::notFound);
        var view = access.read(type, id);
        var rows = reports.findByTargetIdOrderByCreatedAtAscIdAsc(target.getId());
        var receptions = rows.stream().map(r -> new ReportResponses.Reception(r.getId(), r.getReason(), r.getDetail(),
                r.getReporterNickname(), r.getCreatedAt(), r.getStatus())).toList();
        var history = resolutions.findByArtistIdAndActionOrderByCreatedAtDescIdDesc(view.artist().getId(), ReportAction.WARN_ARTIST)
                .stream().map(r -> new ReportResponses.Warning(r.getId(), r.getReason(), r.getActorId(), r.getCreatedAt(), actorName(r.getActorId()))).toList();
        var artist = new ReportResponses.Artist(view.artist().getId(), view.artist().getWarningCount(), view.artist().isVerified(),
                projects.countByArtistIdAndStatusIn(view.artist().getId(), ReportTargetAccess.ONGOING),
                reports.countProcessed(view.artist().getId()), history);
        return new ReportResponses.Detail(type, id, target.getRevision(), receptions, artist,
                rows.stream().anyMatch(r -> r.getStatus() == Report.Status.RECEIVED) ? access.allowed(view) : List.of(), access.target(view),
                resolutions.findByReportTargetIdOrderByCreatedAtDescIdDesc(target.getId()).stream()
                    .map(r->new ReportResponses.Resolution(r.getId(),r.getAction(),r.getReason(),r.getCreatedAt(),r.getActorId(),actorName(r.getActorId()))).toList(),view.thumbnail(),view.artist().getArtistName());
    }
}
