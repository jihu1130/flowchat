package io.github.jihu1130.flowchat.domain.message.service;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 메시지 글에서 멘션(@아이디) 찾기.
 *
 * - 아이디 규칙과 같음: 영문·숫자·_·. 4~20자 (아이디는 겹치지 않으므로 닉네임이 아니라 아이디로 멘션)
 * - 앞에 글자가 붙어 있으면 멘션이 아님 → 이메일 "a@b.com" 은 무시
 * - 문장 끝 마침표는 아이디에서 뺌 → "@alice." 는 alice
 * - 대소문자 무시 (소문자로 돌려줌)
 * 실제로 멘션되는지는 그 방 참여자인지 서비스에서 한 번 더 확인
 */
public final class MentionParser {

    private static final Pattern MENTION = Pattern.compile("(?<![A-Za-z0-9_.@])@([A-Za-z0-9_.]{4,25})");

    private MentionParser() {
    }

    public static Set<String> usernames(String content) {
        Set<String> result = new LinkedHashSet<>();
        if (content == null || content.indexOf('@') < 0) {
            return result;
        }
        Matcher m = MENTION.matcher(content);
        while (m.find()) {
            String name = m.group(1).replaceAll("\\.+$", ""); // 문장 끝 마침표
            if (name.length() >= 4 && name.length() <= 20) {
                result.add(name.toLowerCase(Locale.ROOT));
            }
        }
        return result;
    }
}
