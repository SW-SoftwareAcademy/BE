package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.artist.entity.ArtistWaitRequest;
import com.jogakbo.domain.artist.repository.ArtistWaitRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.text.Normalizer;
import java.util.*;

@Service @RequiredArgsConstructor
public class ArtistWaitService {
    private final MemberAccess members;
    private final ArtistWaitRepository waits;
    @io.swagger.v3.oas.annotations.media.Schema(name="ArtistWaitResponse")
    public record Result(String name,long count,boolean waiting) {}

    @Transactional(readOnly=true)
    public Result get(Long memberId,String name) {
        if(memberId!=null)members.findUser(memberId);
        String normalized=normalize(name),key=key(normalized);
        return result(memberId,normalized,key);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Result change(Long memberId,String name,boolean waiting) {
        members.lockUser(memberId);
        String normalized=normalize(name),key=key(normalized);
        var existing=waits.findByMemberIdAndNameKey(memberId,key);
        if(waiting && existing.isEmpty())waits.saveAndFlush(new ArtistWaitRequest(memberId,key,normalized));
        if(!waiting && existing.isPresent()){waits.delete(existing.get());waits.flush();}
        return result(memberId,normalized,key);
    }
    private Result result(Long memberId,String name,String key) {
        return new Result(name,waits.countActive(key),memberId!=null && waits.findByMemberIdAndNameKey(memberId,key).isPresent());
    }
    private static String normalize(String name) {
        if(name==null)throw new InvalidInputException("name: 작가 검색 이름을 입력해 주세요.");
        String value=Normalizer.normalize(name,Normalizer.Form.NFKC).replaceAll("[\\p{Z}\\s]+"," ").strip();
        if(value.isEmpty() || value.length()>100 || value.codePoints().anyMatch(Character::isISOControl))
            throw new InvalidInputException("name: 1~100자의 작가 검색 이름을 입력해 주세요.");
        return value;
    }
    private static String key(String name) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Normalizer.normalize(name.toLowerCase(Locale.ROOT),Normalizer.Form.NFKC).getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
}
