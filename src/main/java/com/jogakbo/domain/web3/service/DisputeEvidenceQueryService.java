package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.web3.dto.OrderResponses;
import com.jogakbo.domain.web3.entity.EscrowDisputeEvidence;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import com.jogakbo.domain.web3.repository.EscrowDisputeEvidenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.util.List;

/** 분쟁 판정 전에 관리자가 보는 증빙. 저장소 key 는 밖으로 내보내지 않는다. */
@Service
@RequiredArgsConstructor
public class DisputeEvidenceQueryService {
    private final MemberAccess members;
    private final ParticipationRepository tickets;
    private final EscrowDisputeEvidenceRepository evidences;
    private final DisputeEvidenceFiles files;

    public List<OrderResponses.Evidence> list(Long adminId, long participationId) {
        members.findAdmin(adminId);
        if (tickets.findMemberIdById(participationId).isEmpty()) throw new Web3Exception(Web3ErrorCode.NOT_FOUND);
        return evidences.findByParticipationIdOrderById(participationId).stream()
                .map(row -> new OrderResponses.Evidence(row.getEvidenceId(), row.getMemberId(), row.getChallengeId(),
                        row.getDescription(), keys(row).size(),
                        row.getCreatedAt().atZone(ZoneId.systemDefault()).toOffsetDateTime()))
                .toList();
    }

    public DisputeEvidenceFiles.StoredPhoto photo(Long adminId, long participationId, String evidenceId, int index) {
        members.findAdmin(adminId);
        var keys = evidences.findByParticipationIdAndEvidenceId(participationId, evidenceId)
                .map(DisputeEvidenceQueryService::keys)
                .orElseThrow(DisputeEvidenceQueryService::missing);
        if (index >= keys.size()) throw missing();
        return files.open(keys.get(index)).orElseThrow(DisputeEvidenceQueryService::missing);
    }

    private static List<String> keys(EscrowDisputeEvidence row) {
        return row.getPhotoKeys().isBlank() ? List.of() : List.of(row.getPhotoKeys().split(","));
    }

    private static Web3Exception missing() {
        return new Web3Exception(Web3ErrorCode.NOT_FOUND, "분쟁 증빙을 찾을 수 없어요.");
    }
}
