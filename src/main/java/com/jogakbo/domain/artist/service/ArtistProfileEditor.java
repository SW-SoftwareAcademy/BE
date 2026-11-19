package com.jogakbo.domain.artist.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jogakbo.domain.artist.dto.request.ArtistProfileUpdateRequest;
import com.jogakbo.domain.artist.dto.response.ArtistProfileUpdateResponse;
import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.entity.ArtistRequest;
import com.jogakbo.domain.artist.exception.ArtistApplicationErrorCode;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.artist.repository.ArtistRequestRepository;
import com.jogakbo.domain.auth.service.SignupNames;
import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ArtistProfileEditor {
    private static final Set<String> FIELDS = Set.of("expectedVersion", "artistName", "romanizedName", "introduction",
            "worldview", "characters", "genres", "channels", "profileImageFileId", "coverImageFileId");
    private final MemberAccess members;
    private final ArtistRepository artists;
    private final ArtistRequestRepository requests;
    private final ArtistNames names;
    private final ArtistNameChanges nameChanges;
    private final ProfileFileService files;
    private final ObjectMapper mapper;
    private final Validator validator;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ArtistProfileUpdateResponse update(Long memberId, ObjectNode body) {
        var input = decode(body);
        var member = members.lockUser(memberId);
        if (member.getArtistStatus() != ArtistStatus.APPROVED) {
            throw new CustomException(ArtistApplicationErrorCode.APPROVED_ARTIST_REQUIRED);
        }
        Artist artist = artists.findLockedByMemberId(memberId)
                .orElseThrow(() -> new CustomException(ArtistApplicationErrorCode.APPROVED_ARTIST_REQUIRED));
        if (artist.getVersion() != input.expectedVersion()) throw conflict();

        String romanizedName = value(body, "romanizedName", input.romanizedName(), artist.getRomanizedName());
        ArtistRequest pending = queueNameChange(artist, input.artistName(), romanizedName);
        if (pending == null && !Objects.equals(romanizedName, artist.getRomanizedName())) {
            requests.findFirstByMemberIdAndTypeAndStatusOrderByIdDesc(
                            memberId, ArtistRequest.Type.NAME_CHANGE, ArtistRequest.Status.PENDING)
                    .filter(request -> Objects.equals(request.getBeforeValue(), artist.getArtistName()))
                    .ifPresent(request -> request.refreshRomanizedNameBeforeChange(romanizedName));
        }
        String genres = input.genres() == null ? null
                : input.genres().stream().distinct().map(Enum::name).collect(Collectors.joining(","));
        artist.updateProfile(pending == null ? romanizedName : artist.getRomanizedName(),
                value(body, "introduction", input.introduction(), artist.getIntroduction()),
                value(body, "worldview", input.worldview(), artist.getWorldview()),
                value(body, "characters", input.characters(), artist.getCharacters()),
                value(body, "genres", genres, artist.getGenres()),
                channels(body.get("channels"), input.channels(), artist.getChannels()),
                image(body, memberId, "profileImageFileId", input.profileImageFileId(),
                        ProfileFileService.ARTIST_PROFILE_IMAGE, artist.getProfileImageUrl()),
                image(body, memberId, "coverImageFileId", input.coverImageFileId(),
                        ProfileFileService.ARTIST_COVER_IMAGE, artist.getCoverImageUrl()));
        artists.flush();
        var change = pending == null ? null : new ArtistProfileUpdateResponse.PendingChange(pending.getId(),
                pending.getType(), pending.getArtistName(), pending.getStatus());
        return new ArtistProfileUpdateResponse(artist.getId(), artist.getVersion(), artist.getProfileImageUrl(),
                artist.getCoverImageUrl(), artist.getArtistName(), artist.getRomanizedName(), change);
    }

    private ArtistRequest queueNameChange(Artist artist, String input, String romanizedName) {
        if (input == null) return null;
        String name = SignupNames.normalize(input, MemberType.ARTIST);
        if (name.equals(artist.getArtistName())) return null;
        Long memberId = artist.getMember().getId();
        var pending = requests.findFirstByMemberIdAndTypeAndStatusOrderByIdDesc(
                memberId, ArtistRequest.Type.NAME_CHANGE, ArtistRequest.Status.PENDING);
        if (pending.isPresent()) {
            ArtistRequest request = pending.get();
            if (name.equals(request.getArtistName()) && Objects.equals(romanizedName, request.getRomanizedName())) {
                return request;
            }
            throw conflict();
        }
        if (!nameChanges.canChange(memberId, LocalDateTime.now())) throw conflict();
        names.requireAvailable(name, memberId);
        return requests.save(ArtistRequest.nameChange(artist, name, romanizedName));
    }

    private ArtistProfileUpdateRequest decode(ObjectNode body) {
        body.fieldNames().forEachRemaining(field -> {
            if (!FIELDS.contains(field)) throw new InvalidInputException(field + ": 수정할 수 없는 항목입니다.");
        });
        try {
            var request = mapper.treeToValue(body, ArtistProfileUpdateRequest.class);
            validator.validate(request).stream().findFirst().ifPresent(violation -> {
                throw new InvalidInputException(violation.getPropertyPath() + ": " + violation.getMessage());
            });
            return request;
        } catch (JsonProcessingException exception) {
            throw new InvalidInputException("profile: 프로필 입력 형식을 확인해 주세요.");
        }
    }

    private String image(ObjectNode body, Long memberId, String field, Long fileId, String purpose, String current) {
        if (!body.has(field)) return current;
        return fileId == null ? null : files.findOwnedArtistImageUrl(memberId, fileId, purpose);
    }

    private static Artist.Channels channels(JsonNode node, ArtistProfileUpdateRequest.ChannelChanges input, Artist.Channels current) {
        if (node == null) return current;
        if (node.isNull()) return null;
        return new Artist.Channels(channel(node.get("discord"), input.discord(), current == null ? null : current.discord()),
                channel(node.get("kakaoOpenChat"), input.kakaoOpenChat(), current == null ? null : current.kakaoOpenChat()));
    }

    private static Artist.Channel channel(JsonNode node, ArtistProfileUpdateRequest.ChannelUrl input, Artist.Channel current) {
        if (node == null) return current;
        if (node.isNull()) return null;
        if (!node.has("url")) return current;
        String url = ArtistApplicationService.optionalUrl("channels.url", input.url());
        if (url == null) return null;
        return new Artist.Channel(current == null ? null : current.name(), url, current == null ? null : current.memberCount());
    }

    private static <T> T value(ObjectNode body, String key, T input, T current) {
        return body.has(key) ? input : current;
    }

    private static CustomException conflict() {
        return new CustomException(ArtistApplicationErrorCode.PROFILE_CONFLICT);
    }
}
