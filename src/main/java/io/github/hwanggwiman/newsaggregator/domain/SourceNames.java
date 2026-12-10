package io.github.hwanggwiman.newsaggregator.domain;

import java.util.regex.Pattern;

/**
 * 다른 곳에서 가져온 제목(피드 제목, OPML의 title)을 소스 이름 칸에 넣을 수 있게 다듬는다.
 *
 * <p>피드 찾기와 OPML 가져오기는 이 값으로 화면의 이름 칸을 채운다. 사용자가 그대로 등록해도 이름 검증(제어 문자 금지,
 * {@link Source#MAX_NAME_LENGTH}자)에 걸리지 않아야 하므로 같은 함수 하나로 다듬는다.
 */
public final class SourceNames {

    /** 제어 문자와 유니코드 공백(전각 공백, &nbsp; 포함)을 공백 하나로. */
    private static final Pattern SPACES = Pattern.compile("[\\p{Cc}\\p{Z}\\s]+");

    private SourceNames() {
    }

    /**
     * 공백·제어 문자를 공백 하나로 줄이고 앞뒤를 지운다. 이름 최대 길이를 넘으면 자른다(두 칸짜리 글자를 반으로 자르지 않음).
     *
     * @return 다듬은 이름. 비었거나 null이면 null (화면이 URL 등으로 채운다)
     */
    public static String suggest(String raw) {
        if (raw == null) {
            return null;
        }
        String name = SPACES.matcher(raw).replaceAll(" ").strip();
        if (name.isEmpty()) {
            return null;
        }
        if (name.length() > Source.MAX_NAME_LENGTH) {
            int end = Source.MAX_NAME_LENGTH;
            if (Character.isHighSurrogate(name.charAt(end - 1))) {
                end--;   // 이모지 등 두 칸짜리 글자를 반으로 자르지 않는다
            }
            name = name.substring(0, end).strip();
        }
        return name;
    }
}
