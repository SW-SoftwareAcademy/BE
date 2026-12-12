package com.jogakbo.domain.review.service;

import com.jogakbo.domain.review.dto.ReviewSubmission.*;
import com.jogakbo.domain.review.entity.Review;
import com.jogakbo.domain.review.repository.ReviewRepository;
import com.jogakbo.domain.review.exception.ReviewErrorCode;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.entity.*;
import com.jogakbo.domain.participation.repository.*;
import com.jogakbo.domain.participation.exception.ParticipationErrorCode;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.global.exception.*;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class ReviewWriteService {
    private final MemberAccess members;
    private final ParticipationRepository tickets;
    private final ParticipationPaymentRepository payments;
    private final ProjectRepository projects;
    private final ReviewRepository reviews;
    private final ProfileFileService files;
    private final EntityManager em;

    @Transactional(readOnly=true)
    public State get(Long memberId,long ticketId){
        members.findUser(memberId);
        var ticket=owned(memberId,ticketId);
        return state(ticket,reviews.findByParticipationId(ticketId).orElse(null));
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public State create(Long memberId,long ticketId,Create input){
        members.lockUser(memberId);
        long projectId=tickets.findOwnedProjectId(ticketId,memberId).orElseThrow(()->new CustomException(ParticipationErrorCode.NOT_FOUND));
        projects.findLockedByIdAndStatusIn(projectId,EnumSet.allOf(ProjectStatus.class)).orElseThrow(()->new CustomException(ParticipationErrorCode.NOT_FOUND));
        var ticket=owned(memberId,ticketId);
        String content=input.content().strip();var ratings=input.ratings();
        if(content.length()<10 || content.length()>500 || !Set.of("만족해요","보통이에요","아쉬워요").contains(ratings.goods())
                || !Set.of("잘 지켰어요","조금 늦었어요","많이 늦었어요").contains(ratings.schedule())
                || !Set.of("친절했어요","보통이에요","아쉬워요").contains(ratings.communication()))throw new InvalidInputException("ratings/content: 후기 항목과 본문 길이를 확인해 주세요.");
        List<String> images=input.imageUrls()==null?List.of():List.copyOf(input.imageUrls());
        var prior=reviews.findByParticipationId(ticketId);
        if(prior.isPresent()){
            var r=prior.get();
            if(!r.getContent().equals(content)||!r.getGoodsRating().equals(ratings.goods())||!r.getScheduleRating().equals(ratings.schedule())
                    ||!r.getCommunicationRating().equals(ratings.communication())||!r.getImageUrls().equals(images))throw new CustomException(ReviewErrorCode.ALREADY_WRITTEN);
            return state(ticket,r);
        }
        if(!eligible(ticket))throw new CustomException(ReviewErrorCode.NOT_ELIGIBLE);
        var imageIds=files.findOwnedImageFileIds(memberId,images,"REVIEW_IMAGE");
        if(images.size()!=new HashSet<>(images).size() || imageIds.size()!=images.size())
            throw new InvalidInputException("imageUrls: 본인이 REVIEW_IMAGE로 업로드한 서로 다른 이미지가 필요합니다.");
        for(String image:images)if(!image.equals(files.findOwnedArtistImageUrl(memberId,imageIds.get(image),"REVIEW_IMAGE")))
            throw new InvalidInputException("imageUrls: 파일 업로드 응답의 URL을 그대로 보내 주세요.");
        var review=new Review(ticket,ratings.goods(),ratings.schedule(),ratings.communication(),content,images);
        em.persist(review);em.flush();return state(ticket,review);
    }
    private Participation owned(Long memberId,long id){return tickets.findByIdAndMemberId(id,memberId).orElseThrow(()->new CustomException(ParticipationErrorCode.NOT_FOUND));}
    private boolean eligible(Participation t){return t.getStatus()==ParticipationStatus.RECEIVED && t.getProject().getStatus()!=ProjectStatus.TAKEN_DOWN
            && payments.findByParticipationId(t.getId()).filter(p->p.getStatus()==ParticipationPayment.Status.PAID).isPresent();}
    private State state(Participation ticket,Review review){
        return review==null?new State(ticket.getId(),null,false,eligible(ticket),null,null,List.of(),null)
                :new State(ticket.getId(),review.getId(),true,false,new Ratings(review.getGoodsRating(),review.getScheduleRating(),review.getCommunicationRating()),
                review.getContent(),review.getImageUrls(),review.getCreatedAt());
    }
}
