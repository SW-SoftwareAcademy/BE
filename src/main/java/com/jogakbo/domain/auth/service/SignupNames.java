package com.jogakbo.domain.auth.service;

import com.jogakbo.global.exception.InvalidInputException;
import com.jogakbo.domain.member.entity.AgeGroup;
import com.jogakbo.domain.member.entity.MemberType;
import java.text.Normalizer;
import java.util.Locale;

public final class SignupNames {
    private SignupNames() {}

    public static String normalize(String value, MemberType type) {
        if (value == null) throw new InvalidInputException("displayName: 이름은 필수입니다.");
        String name = Normalizer.normalize(value.trim(), Normalizer.Form.NFC);
        if (type == MemberType.ARTIST) {
            name = name.replaceAll(" +", " ");
        }
        String regex = type == MemberType.FAN
                ? "[가-힣A-Za-z0-9]+"
                : "[가-힣A-Za-z0-9]+(?: [가-힣A-Za-z0-9]+)*";
        if (name.length() < 2 || name.length() > 10 || !name.matches(regex)) {
            throw new InvalidInputException("displayName: 가입 유형의 이름 형식이 올바르지 않습니다.");
        }
        return name;
    }

    public static String validate(MemberType type, String nickname, String artistName, AgeGroup ageGroup) {
        if (type == null) throw new InvalidInputException("memberType: 필수입니다.");
        if (type == MemberType.FAN && (artistName != null || ageGroup == null)) {
            throw new InvalidInputException("artistName/ageGroup: FAN은 활동명 없이 연령대가 필요합니다.");
        }
        if (type == MemberType.ARTIST && (nickname != null || ageGroup != null)) {
            throw new InvalidInputException("nickname/ageGroup: ARTIST는 닉네임과 연령대를 보내지 않습니다.");
        }
        return normalize(type == MemberType.FAN ? nickname : artistName, type);
    }

    public static String key(String name) { return name.toLowerCase(Locale.ROOT); }
}
